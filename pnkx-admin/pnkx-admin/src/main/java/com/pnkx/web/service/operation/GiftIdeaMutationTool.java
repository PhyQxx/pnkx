package com.pnkx.web.service.operation;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxGiftIdea;
import com.pnkx.life.service.IPxGiftIdeaService;
import com.pnkx.life.service.impl.CommemorationSchedule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * AI 管理礼物想法：把建议存为想法（gift.idea.create）、推进准备进度（gift.idea.status）。
 * 纪念日、预算、记账、筹备待办都不在这里写：只校验引用是否归属本人。
 * 结果可撤销：新建的删掉，状态改动恢复到之前的状态；想法此后又有变动就不覆盖。
 */
@Service
public class GiftIdeaMutationTool implements CompensatingTool {
  static final String KIND = "gift_idea";
  static final String TABLE = "px_gift_idea";
  /** 状态先后顺序：只能向后推进，允许跨级 */
  static final List<String> STATUS_ORDER = List.of("idea", "decided", "purchased", "given");
  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

  private final JdbcTemplate db;
  private final IPxGiftIdeaService ideas;
  private final DataPermissionService permissions;

  public GiftIdeaMutationTool(JdbcTemplate db, IPxGiftIdeaService ideas, DataPermissionService permissions) {
    this.db = db;
    this.ideas = ideas;
    this.permissions = permissions;
  }

  public boolean supports(String code) {
    return Set.of("gift.idea.create", "gift.idea.status").contains(code);
  }

  /** 某个人自己的、未删除的礼物想法 */
  public List<PxGiftIdea> ownedIdeas(String owner) {
    return ideas.selectOwnedIdeas(owner);
  }

  public static int rank(String status) {
    return STATUS_ORDER.indexOf(status == null ? "idea" : status);
  }

  public void validate(String code, JSONObject a, String owner, boolean lock) {
    if (!supports(code)) throw new ServiceException("不支持的计划工具");
    if ("gift.idea.create".equals(code)) validateCreate(a, owner);
    else validateStatus(a, owner, lock);
  }

  private void validateCreate(JSONObject a, String owner) {
    String name = a.getString("name");
    if (name == null || name.isBlank()) throw new ServiceException("请说明想送什么");
    name = name.trim();
    if (name.length() > 100) throw new ServiceException("礼物名称不能超过100字");
    a.put("name", name);
    limit(a, "recipient", 50, "送予对象");
    limit(a, "remark", 500, "备注");
    BigDecimal budget = a.getBigDecimal("budgetAmount");
    if (budget != null) {
      if (budget.signum() < 0) throw new ServiceException("预算不能为负");
      try {
        budget = budget.setScale(2, RoundingMode.UNNECESSARY);
      } catch (ArithmeticException e) {
        throw new ServiceException("预算金额最多两位小数");
      }
      if (budget.precision() - budget.scale() > 16) throw new ServiceException("预算金额过大");
      a.put("budgetAmount", budget);
    }
    Map<String, Object> day = null;
    Long commemorationId = a.getLong("commemorationId");
    if (commemorationId != null) {
      day = commemorationRow(commemorationId);
      if (day == null) throw new ServiceException("纪念日不存在或无权访问");
      if (!owner.equals(String.valueOf(day.get("create_by"))))
        throw new ServiceException("只能关联本人的纪念日");
      // A4 父行锁定：带指纹则重验，防止两步之间纪念日被外部修改（语义同 BookMutationTool.bindHash）
      String expectedSnapshot = a.getString("commemorationSnapshot");
      String fingerprint = RowSnapshots.fingerprint(day);
      if (expectedSnapshot == null) a.put("commemorationSnapshot", fingerprint);
      else if (!expectedSnapshot.equals(fingerprint))
        throw new ServiceException("这个纪念日刚被修改过，请重新生成草稿");
    }
    String date = a.getString("occurrenceDate");
    if (date == null || date.isBlank()) {
      // 没说日期：按关联纪念日的下一次出现推算
      if (day == null) throw new ServiceException("请说明赠送日期");
      LocalDate occurrence = CommemorationSchedule.next(
          toLocalDate(day.get("date")), truth(day.get("repeat")), today());
      if (occurrence == null) throw new ServiceException("这个纪念日的日期已经过去了，请说明赠送日期");
      a.put("occurrenceDate", occurrence.toString());
      return;
    }
    LocalDate occurrence;
    try {
      occurrence = LocalDate.parse(date.trim(), DAY);
    } catch (Exception e) {
      throw new ServiceException("赠送日期格式应为 yyyy-MM-dd");
    }
    if (occurrence.isBefore(today())) throw new ServiceException("赠送日期 " + occurrence + " 已经过去了");
    a.put("occurrenceDate", occurrence.toString());
  }

  private void validateStatus(JSONObject a, String owner, boolean lock) {
    Long id = a.getLong("ideaId");
    if (id == null) throw new ServiceException("请指定要更新的礼物想法");
    Map<String, Object> row = ideaRow(id, lock);
    if (row == null) throw new ServiceException("礼物想法不存在或无权访问");
    requireOwned(row, owner);
    String status = a.getString("status");
    int target = STATUS_ORDER.indexOf(status);
    if (target <= 0) {
      if (target == 0) throw new ServiceException("礼物想法已经是「想法」状态");
      throw new ServiceException("状态只能是已定、已购买或已送出");
    }
    if (rank(String.valueOf(row.get("status"))) >= target)
      throw new ServiceException("礼物状态只能向后推进（想法 → 已定 → 已购买 → 已送出）");
    Long recordId = a.getLong("bookkeepingRecordId");
    if (recordId != null) {
      List<Map<String, Object>> records =
          db.queryForList("select create_by, del_flag from px_bookkeeping_record where id=?", recordId);
      if (records.isEmpty() || !isLive(records.get(0).get("del_flag")))
        throw new ServiceException("账单不存在或无权访问");
      if (!permissions.canWrite(String.valueOf(records.get(0).get("create_by")), "bookkeeping"))
        throw new ServiceException("账单不存在或无权访问");
    }
    a.put("ideaHash", RowSnapshots.fingerprint(row));
  }

  public JSONObject run(String code, JSONObject a, String key, String owner) {
    if (!supports(code)) throw new ServiceException("不支持的计划工具");
    if ("gift.idea.create".equals(code)) {
      PxGiftIdea idea = new PxGiftIdea();
      idea.setName(a.getString("name"));
      idea.setRecipient(text(a.getString("recipient")));
      idea.setCommemorationId(a.getLong("commemorationId"));
      idea.setOccurrenceDate(Date.from(LocalDate.parse(a.getString("occurrenceDate"), DAY)
          .atStartOfDay(ZoneId.systemDefault()).toInstant()));
      idea.setBudgetAmount(a.getBigDecimal("budgetAmount"));
      idea.setRemark(text(a.getString("remark")));
      idea.setStatus("idea");
      idea.setCreateBy(owner);
      if (ideas.insertPxGiftIdea(idea) != 1 || idea.getId() == null)
        throw new ServiceException("礼物想法保存失败");
      JSONObject result = new JSONObject(true);
      result.put("sourceType", KIND);
      result.put("sourceId", idea.getId());
      result.put("action", "create");
      Map<String, Object> saved = ideaRow(idea.getId(), false);
      if (saved == null) throw new ServiceException("礼物想法保存失败");
      result.put("afterHash", RowSnapshots.fingerprint(saved));
      return result;
    }
    Long id = a.getLong("ideaId");
    Map<String, Object> before = ideaRow(id, true);
    if (before == null) throw new ServiceException("礼物想法不存在或无权访问");
    requireOwned(before, owner);
    String status = a.getString("status");
    Long recordId = a.getLong("bookkeepingRecordId");
    if (ideas.updateStatus(id, status, recordId, owner) != 1)
      throw new ServiceException("礼物状态更新失败");
    JSONObject result = new JSONObject(true);
    result.put("sourceType", KIND);
    result.put("sourceId", id);
    result.put("action", "status");
    result.put("status", status);
    result.put("beforeStatus", before.get("status"));
    result.put("beforeRecordId", before.get("bookkeeping_record_id"));
    Map<String, Object> after = ideaRow(id, false);
    if (after == null) throw new ServiceException("礼物状态更新失败");
    result.put("afterHash", RowSnapshots.fingerprint(after));
    return result;
  }

  @Override
  public boolean supportsCompensation(String kind) {
    return KIND.equals(kind);
  }

  @Override
  public void checkCompensation(String kind, JSONObject result, String owner, boolean lock) {
    Long id = result.getLong("sourceId");
    Map<String, Object> row = id == null ? null : ideaRow(id, lock);
    if (row == null) throw new ServiceException("礼物想法已不存在，无法撤销");
    requireOwned(row, owner);
    if (!RowSnapshots.fingerprint(row).equals(result.getString("afterHash")))
      throw new ServiceException("礼物想法此后又有变动，不能自动撤销，请在礼物准备页面核对");
  }

  @Override
  public void compensate(String kind, JSONObject result, String owner) {
    Long id = result.getLong("sourceId");
    if ("create".equals(result.getString("action"))) {
      if (ideas.deletePxGiftIdeaByIds(new Long[] {id}) < 1)
        throw new ServiceException("撤销失败，礼物想法未删除");
      return;
    }
    if (!"status".equals(result.getString("action")) || result.getString("beforeStatus") == null)
      throw new ServiceException("缺少撤销所需的信息，无法撤销");
    // 状态是单向流转的，恢复上一状态不能走 updateStatus，这里直接写回
    Object beforeRecord = result.get("beforeRecordId");
    db.update(
        "update px_gift_idea set status=?, bookkeeping_record_id=?, update_by=?, update_time=now()"
            + " where id=? and del_flag='0'",
        result.getString("beforeStatus"),
        beforeRecord instanceof Number number ? number.longValue() : null,
        owner,
        id);
  }

  private static void limit(JSONObject a, String key, int max, String label) {
    String value = a.getString(key);
    if (value == null) return;
    value = value.trim();
    if (value.length() > max) throw new ServiceException(label + "不能超过" + max + "字");
    a.put(key, value);
  }

  private Map<String, Object> commemorationRow(Long id) {
    List<Map<String, Object>> rows =
        db.queryForList("select id, name, date, `repeat`, create_by from px_commemoration_day where id=?"
            + " and del_flag=0", id);
    return rows.isEmpty() ? null : rows.get(0);
  }

  /** 礼物想法的一行；不存在返回 null */
  private Map<String, Object> ideaRow(Long id, boolean lock) {
    List<Map<String, Object>> rows =
        db.queryForList("select * from " + TABLE + " where id=?" + (lock ? " for update" : ""), id);
    return rows.isEmpty() ? null : rows.get(0);
  }

  private void requireOwned(Map<String, Object> row, String owner) {
    if (!"0".equals(String.valueOf(row.get("del_flag"))))
      throw new ServiceException("礼物想法已不存在，请重新生成草稿");
    if (!owner.equals(String.valueOf(row.get("create_by"))))
      throw new ServiceException("只能操作本人的礼物想法");
  }

  private static boolean isLive(Object delFlag) {
    // 记账单的删除标志是 tinyint：驱动可能读成布尔或数字
    if (delFlag instanceof Boolean value) return !value;
    if (delFlag instanceof Number value) return value.intValue() == 0;
    return delFlag == null || "0".equals(String.valueOf(delFlag));
  }

  private static boolean truth(Object value) {
    return Boolean.TRUE.equals(value) || "1".equals(String.valueOf(value));
  }

  private static LocalDate toLocalDate(Object value) {
    if (value instanceof java.sql.Date date) return date.toLocalDate();
    if (value instanceof java.sql.Timestamp time) return time.toLocalDateTime().toLocalDate();
    if (value instanceof java.util.Date date) return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    return LocalDate.parse(String.valueOf(value).substring(0, 10));
  }

  static LocalDate today() {
    return LocalDate.now(ZoneId.systemDefault());
  }

  private static String text(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
