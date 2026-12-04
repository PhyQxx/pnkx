package com.pnkx.web.service.operation;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.service.IPxBookkeepingRecordService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * AI 修改与删除已有账单：仅本人账单可改可删（与记账接口的 requirePrivateOwner 同语义）；
 * 预览绑定账单指纹，执行时加锁复核，被并发改过就拒绝。结果可撤销（删除即恢复、修改即改回旧值）。
 */
@Service
public class BookkeepingMutationTool implements CompensatingTool {
  static final String KIND = "bookkeeping_mutation";
  /** 可修改字段白名单：金额、分类、消费时间、备注、账户 */
  static final Set<String> EDITABLE = Set.of("money", "typeId", "payTime", "remark", "accountId");
  private static final DateTimeFormatter PAY_TIME =
      DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
  /** px_bookkeeping_record.money 为 DECIMAL(18,2) */
  private static final BigDecimal MAX_MONEY = new BigDecimal("9999999999999999.99");

  private final JdbcTemplate db;
  private final IPxBookkeepingRecordService records;

  public BookkeepingMutationTool(JdbcTemplate db, IPxBookkeepingRecordService records) {
    this.db = db;
    this.records = records;
  }

  public boolean supports(String code) {
    return Set.of("bookkeeping.update", "bookkeeping.delete").contains(code);
  }

  /** 本人可用的收支分类（id、type_name），不含转账等特殊类型。 */
  public List<Map<String, Object>> classificationOptions(String owner) {
    return db.queryForList(
        "select id, type_name from px_bookkeeping_classification"
            + " where create_by=? and del_flag=0 and type_difference in ('0','1') order by order_num, id",
        owner);
  }

  /** 本人的账户（id、account_name）。 */
  public List<Map<String, Object>> accountOptions(String owner) {
    return db.queryForList(
        "select id, account_name from px_bookkeeping_account where create_by=? and del_flag=0"
            + " order by id",
        owner);
  }

  /** 金额：大于 0、最多两位小数、不超过列宽；规范化为两位小数返回。 */
  public static BigDecimal money(Object raw) {
    BigDecimal value;
    try {
      value = new BigDecimal(String.valueOf(raw).trim());
    } catch (NumberFormatException | NullPointerException e) {
      throw new ServiceException("金额无法解析，请说明具体金额");
    }
    if (value.stripTrailingZeros().scale() > 2) throw new ServiceException("金额最多保留两位小数");
    value = value.setScale(2, RoundingMode.UNNECESSARY);
    if (value.signum() <= 0) throw new ServiceException("金额必须大于零");
    if (value.compareTo(MAX_MONEY) > 0) throw new ServiceException("金额超出可记录范围");
    return value;
  }

  /** 消费时间：yyyy-MM-dd HH:mm:ss；只给日期时按当天零点。 */
  public static LocalDateTime payTime(String value) {
    if (value == null || value.isBlank()) throw new ServiceException("消费时间格式应为 yyyy-MM-dd HH:mm:ss");
    String text = value.trim();
    try {
      if (text.length() == 10) return java.time.LocalDate.parse(text).atStartOfDay();
      return LocalDateTime.parse(text, PAY_TIME);
    } catch (Exception e) {
      throw new ServiceException("消费时间格式应为 yyyy-MM-dd HH:mm:ss");
    }
  }

  public void validate(String code, JSONObject a, String owner, boolean lock) {
    if (!supports(code)) throw new ServiceException("不支持的计划工具");
    Long id = a.getLong("recordId");
    if (id == null) throw new ServiceException("请指定要操作的账单");
    Map<String, Object> row = row(id, lock);
    requireOwned(row, owner);
    if (RowSnapshots.deleted(row)) throw new ServiceException("账单已被删除，请重新生成草稿");
    // 预览时记下账单指纹：预览后被改过就不执行
    String fingerprint = RowSnapshots.fingerprint(row);
    String expected = a.getString("recordHash");
    if (expected == null) a.put("recordHash", fingerprint);
    else if (!expected.equals(fingerprint))
      throw new ServiceException("账单已被修改或删除，请重新生成草稿");
    if ("bookkeeping.delete".equals(code)) return;

    JSONObject changes = a.getJSONObject("changes");
    if (changes == null || changes.isEmpty()) throw new ServiceException("请提供要修改的字段");
    changes.values().removeIf(Objects::isNull);
    for (String key : changes.keySet())
      if (!EDITABLE.contains(key)) throw new ServiceException("包含不支持的修改字段：" + key);
    if (changes.containsKey("money")) changes.put("money", money(changes.get("money")).toPlainString());
    if (changes.containsKey("payTime")
        && payTime(changes.getString("payTime")).isAfter(LocalDateTime.now().plusMinutes(1)))
      throw new ServiceException("消费时间不能晚于当前时间");
    String remark = changes.getString("remark");
    if (remark != null && remark.length() > 255) throw new ServiceException("备注不能超过255字");
    // type=0 为转账：需要同时给出转入账户，AI 修改不支持
    boolean transfer = number(row.get("type")) == 0L;
    if (changes.containsKey("typeId")) {
      Long typeId = changes.getLong("typeId");
      if (typeId == null || typeId == 0L)
        throw new ServiceException("暂不支持改为转账类型，请在记账页面修改");
      if (transfer) throw new ServiceException("转账类账单暂不支持修改分类，请在记账页面修改");
      var categories =
          db.queryForList(
              "select id from px_bookkeeping_classification where id=? and create_by=? and"
                  + " del_flag=0 and type_difference in ('0','1')"
                  + (lock ? " for update" : ""),
              typeId,
              owner);
      if (categories.isEmpty()) throw new ServiceException("分类不存在或不是本人的收支分类，请重新生成草稿");
    }
    if (changes.containsKey("accountId")) {
      Long accountId = changes.getLong("accountId");
      var accounts =
          accountId == null
              ? List.<Map<String, Object>>of()
              : db.queryForList(
                  "select id from px_bookkeeping_account where id=? and create_by=? and del_flag=0"
                      + (lock ? " for update" : ""),
                  accountId,
                  owner);
      if (accounts.isEmpty()) throw new ServiceException("账户不存在或不是本人的账户，请重新生成草稿");
    }
  }

  public JSONObject run(String code, JSONObject a, String key, String owner) {
    Long id = a.getLong("recordId");
    Map<String, Object> before = row(id, true);
    requireOwned(before, owner);
    JSONObject result = new JSONObject(true);
    result.put("sourceType", KIND);
    result.put("sourceId", id);
    if ("bookkeeping.delete".equals(code)) {
      if (records.deletePxBookkeepingRecordById(id) != 1) throw new ServiceException("账单删除失败");
      result.put("action", "delete");
      result.put("afterHash", RowSnapshots.fingerprint(row(id, false)));
      return result;
    }
    JSONObject changes = a.getJSONObject("changes");
    PxBookkeepingRecord update = new PxBookkeepingRecord();
    update.setId(id);
    JSONObject previous = new JSONObject(true);
    if (changes.containsKey("money")) {
      previous.put("money", ((BigDecimal) before.get("money")).toPlainString());
      update.setMoney(money(changes.get("money")));
    }
    if (changes.containsKey("typeId")) {
      previous.put("typeId", number(before.get("type")));
      update.setType(changes.getLong("typeId"));
    }
    if (changes.containsKey("payTime")) {
      previous.put("payTime", RowSnapshots.timeText(before.get("pay_time")));
      update.setPayTime(Timestamp.valueOf(payTime(changes.getString("payTime"))));
    }
    if (changes.containsKey("remark")) {
      // 备注原本为空时无法经服务层恢复为空，记下来由撤销直接置空
      if (before.get("remark") == null) result.put("remarkWasNull", true);
      else previous.put("remark", String.valueOf(before.get("remark")));
      update.setRemark(changes.getString("remark"));
    }
    if (changes.containsKey("accountId")) {
      previous.put("accountId", number(before.get("account")));
      update.setAccount(changes.getLong("accountId"));
    }
    if (records.updatePxBookkeepingRecord(update) != 1) throw new ServiceException("账单修改失败");
    result.put("action", "update");
    result.put("before", previous);
    result.put("afterHash", RowSnapshots.fingerprint(row(id, false)));
    return result;
  }

  @Override
  public boolean supportsCompensation(String kind) {
    return KIND.equals(kind);
  }

  @Override
  public void checkCompensation(String kind, JSONObject result, String owner, boolean lock) {
    Long id = result.getLong("sourceId");
    Map<String, Object> row = id == null ? null : rowOrNull(id, lock);
    if (row == null) throw new ServiceException("账单已不存在，无法撤销");
    requireOwned(row, owner);
    if (!RowSnapshots.fingerprint(row).equals(result.getString("afterHash")))
      throw new ServiceException("目标已发生变化，不能覆盖后续编辑");
  }

  @Override
  public void compensate(String kind, JSONObject result, String owner) {
    Long id = result.getLong("sourceId");
    if ("delete".equals(result.getString("action"))) {
      // 删除是逻辑删除：原行仍在，直接恢复而不是重插一条新记录
      if (db.update("update px_bookkeeping_record set del_flag=0 where id=? and del_flag=1", id) != 1)
        throw new ServiceException("撤销失败，账单未恢复");
      return;
    }
    JSONObject previous = result.getJSONObject("before");
    if (previous == null || previous.isEmpty())
      throw new ServiceException("缺少修改前的快照，无法撤销");
    PxBookkeepingRecord update = new PxBookkeepingRecord();
    update.setId(id);
    if (previous.containsKey("money")) update.setMoney(new BigDecimal(previous.getString("money")));
    if (previous.containsKey("typeId")) update.setType(previous.getLong("typeId"));
    if (previous.containsKey("payTime"))
      update.setPayTime(Timestamp.valueOf(LocalDateTime.parse(previous.getString("payTime"), PAY_TIME)));
    if (previous.containsKey("remark")) update.setRemark(previous.getString("remark"));
    if (previous.containsKey("accountId")) update.setAccount(previous.getLong("accountId"));
    if (records.updatePxBookkeepingRecord(update) != 1) throw new ServiceException("撤销失败，账单未恢复");
    if (result.getBooleanValue("remarkWasNull"))
      db.update("update px_bookkeeping_record set remark=null where id=?", id);
  }

  private static void requireOwned(Map<String, Object> row, String owner) {
    if (!owner.equals(row.get("create_by"))) throw new ServiceException("账单不存在或无权访问");
  }

  private static long number(Object value) {
    return value == null ? 0L : ((Number) value).longValue();
  }

  private Map<String, Object> row(Long id, boolean lock) {
    Map<String, Object> row = rowOrNull(id, lock);
    if (row == null) throw new ServiceException("账单不存在或无权访问");
    return row;
  }

  private Map<String, Object> rowOrNull(Long id, boolean lock) {
    var rows =
        db.queryForList(
            "select * from px_bookkeeping_record where id=?" + (lock ? " for update" : ""), id);
    return rows.isEmpty() ? null : rows.get(0);
  }
}
