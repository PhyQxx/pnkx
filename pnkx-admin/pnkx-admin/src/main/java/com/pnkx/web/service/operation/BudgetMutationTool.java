package com.pnkx.web.service.operation;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxBookkeepingBudget;
import com.pnkx.life.service.IPxBookkeepingBudgetService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** AI 预算设置与删除：预览时校验月份、金额、分类归属并绑定目标行状态，执行时加锁复核； 结果可撤销（本次新建的删行、改过的恢复原金额、删掉的复原）。 */
@Service
public class BudgetMutationTool implements CompensatingTool {
  static final String KIND = "budget";

  /** px_bookkeeping_budget.amount 为 DECIMAL(12,2) */
  private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");

  private final JdbcTemplate db;
  private final IPxBookkeepingBudgetService budgets;
  private final DataPermissionService permissions;

  public BudgetMutationTool(
      JdbcTemplate db, IPxBookkeepingBudgetService budgets, DataPermissionService permissions) {
    this.db = db;
    this.budgets = budgets;
    this.permissions = permissions;
  }

  public boolean supports(String code) {
    return Set.of("budget.set", "budget.delete").contains(code);
  }

  /** 本人可设置分类预算的支出二级分类（id、type_name）。 */
  public List<Map<String, Object>> expenseCategories(String owner) {
    return db.queryForList(
        "select id, type_name from px_bookkeeping_classification"
            + " where create_by=? and del_flag=0 and type_difference='1' and type_level='1'"
            + " order by order_num, id",
        owner);
  }

  /** 某月某分类本人预算的当前金额；没有则为 null。 */
  public String currentAmount(String month, long typeId, String owner) {
    Map<String, Object> row = existing(month, typeId, owner, false);
    return row == null || row.get("amount") == null
        ? null
        : ((BigDecimal) row.get("amount")).toPlainString();
  }

  /** 预算金额：大于 0、最多两位小数、不超过列宽；规范化为两位小数返回。 */
  public static BigDecimal amount(JSONObject a) {
    BigDecimal value;
    try {
      value = new BigDecimal(String.valueOf(a.get("amount")).trim());
    } catch (NumberFormatException | NullPointerException e) {
      throw new ServiceException("预算金额无法解析，请说明具体金额");
    }
    // 多出的小数位只有补零时不算超限；有效位超过两位则拒绝，而不是悄悄四舍五入
    if (value.stripTrailingZeros().scale() > 2) throw new ServiceException("预算金额最多保留两位小数");
    value = value.setScale(2, RoundingMode.UNNECESSARY);
    if (value.signum() <= 0) throw new ServiceException("预算金额必须大于 0");
    if (value.compareTo(MAX_AMOUNT) > 0) throw new ServiceException("预算金额超出可设置范围");
    return value;
  }

  public void validate(String code, JSONObject a, String owner, boolean lock) {
    if (!supports(code)) throw new ServiceException("不支持的计划工具");
    String month = a.getString("month");
    if (month == null || !month.matches("\\d{4}-(0[1-9]|1[0-2])"))
      throw new ServiceException("预算月份格式应为 yyyy-MM");
    Long typeId = a.getLong("typeId");
    if (typeId == null || typeId < 0) throw new ServiceException("预算分类无效");
    a.put("typeId", typeId);
    if (typeId != 0) {
      // 0 表示月度总预算；否则必须是本人的支出二级分类
      var categories =
          db.queryForList(
              "select id from px_bookkeeping_classification where id=? and create_by=?"
                  + " and del_flag=0 and type_difference='1' and type_level='1'"
                  + (lock ? " for update" : ""),
              typeId,
              owner);
      if (categories.isEmpty()) throw new ServiceException("分类不存在或不是本人的支出二级分类，请重新生成草稿");
    }
    if ("budget.set".equals(code)) {
      a.put("amount", amount(a).toPlainString());
      // 已有预算绑定当前金额（空串表示预览时还没有这行预算）：预览后被改过就不执行
      Map<String, Object> locked = lock ? existing(month, typeId, owner, true) : null;
      String current =
          lock
              ? (locked == null ? null : ((BigDecimal) locked.get("amount")).toPlainString())
              : currentAmount(month, typeId, owner);
      String expected = a.getString("expectedAmount");
      if (expected == null) a.put("expectedAmount", current == null ? "" : current);
      else if (!expected.equals(current == null ? "" : current))
        throw new ServiceException("预算已变化，请重新预览");
      return;
    }
    Long id = a.getLong("budgetId");
    if (id == null) throw new ServiceException("请指定要删除的预算");
    Map<String, Object> row = row(id, lock);
    if (RowSnapshots.deleted(row)) throw new ServiceException("预算已被删除，请重新生成草稿");
    if (!month.equals(row.get("month")) || typeId != ((Number) row.get("type_id")).longValue())
      throw new ServiceException("预算与指定的月份或分类不一致，请重新生成草稿");
    requireWritable(row);
  }

  public JSONObject run(String code, JSONObject a, String key, String owner) {
    String month = a.getString("month");
    long typeId = a.getLong("typeId");
    if ("budget.delete".equals(code)) {
      Long id = a.getLong("budgetId");
      Map<String, Object> before = row(id, true);
      requireWritable(before);
      if (budgets.deleteBudget(id) != 1) throw new ServiceException("预算删除失败");
      JSONObject result = result(id, "delete");
      result.put("before", new JSONObject(true));
      result.getJSONObject("before").putAll(before);
      result.put("afterHash", RowSnapshots.fingerprint(row(id, false)));
      return result;
    }
    Map<String, Object> before = existing(month, typeId, owner, true);
    PxBookkeepingBudget budget = new PxBookkeepingBudget();
    budget.setMonth(month);
    budget.setTypeId(typeId);
    budget.setAmount(amount(a));
    budget.setCreateBy(owner);
    if (budgets.saveBudget(budget) != 1) throw new ServiceException("预算保存失败");
    Long id = budget.getId();
    if (id == null) throw new ServiceException("预算保存未返回记录编号");
    JSONObject result = result(id, "set");
    result.put("month", month);
    result.put("typeId", typeId);
    // null 表示本次执行新建了这行预算
    result.put("beforeAmount", beforeAmount(before));
    result.put("afterHash", RowSnapshots.fingerprint(row(id, false)));
    return result;
  }

  private static String beforeAmount(Map<String, Object> before) {
    return before == null || before.get("amount") == null
        ? null
        : ((BigDecimal) before.get("amount")).toPlainString();
  }

  private static JSONObject result(Long id, String action) {
    JSONObject result = new JSONObject(true);
    result.put("sourceType", KIND);
    result.put("sourceId", id);
    result.put("action", action);
    return result;
  }

  @Override
  public boolean supportsCompensation(String kind) {
    return KIND.equals(kind);
  }

  @Override
  public void checkCompensation(String kind, JSONObject result, String owner, boolean lock) {
    Long id = result.getLong("sourceId");
    Map<String, Object> row = id == null ? null : row(id, lock);
    if (row == null) throw new ServiceException("预算已不存在，无法撤销");
    requireWritable(row);
    if (!RowSnapshots.fingerprint(row).equals(result.getString("afterHash")))
      throw new ServiceException("目标已发生变化，不能覆盖后续编辑");
  }

  @Override
  public void compensate(String kind, JSONObject result, String owner) {
    Long id = result.getLong("sourceId");
    if ("delete".equals(result.getString("action"))) {
      if (db.update("update px_bookkeeping_budget set del_flag=0 where id=? and del_flag=1", id)
          != 1) throw new ServiceException("撤销失败，预算未恢复");
      return;
    }
    String previous = result.getString("beforeAmount");
    if (previous == null) {
      // 本次执行新建的行：撤销即删行
      if (budgets.deleteBudget(id) != 1) throw new ServiceException("撤销失败，预算未删除");
      return;
    }
    Map<String, Object> row = row(id, false);
    PxBookkeepingBudget budget = new PxBookkeepingBudget();
    budget.setMonth((String) row.get("month"));
    budget.setTypeId(((Number) row.get("type_id")).longValue());
    budget.setAmount(new BigDecimal(previous));
    budget.setCreateBy((String) row.get("create_by"));
    if (budgets.saveBudget(budget) != 1) throw new ServiceException("撤销失败，预算金额未恢复");
  }

  private void requireWritable(Map<String, Object> row) {
    if (!permissions.canWrite((String) row.get("create_by"), "budget"))
      throw new ServiceException("预算不存在或无协作权限");
  }

  private Map<String, Object> row(Long id, boolean lock) {
    var rows =
        db.queryForList(
            "select * from px_bookkeeping_budget where id=?" + (lock ? " for update" : ""), id);
    if (rows.isEmpty()) throw new ServiceException("预算不存在或已被删除，请重新生成草稿");
    return rows.get(0);
  }

  private Map<String, Object> existing(String month, long typeId, String owner, boolean lock) {
    var rows =
        db.queryForList(
            "select * from px_bookkeeping_budget where month=? and type_id=? and create_by=?"
                + " and del_flag=0"
                + (lock ? " for update" : ""),
            month,
            typeId,
            owner);
    return rows.isEmpty() ? null : rows.get(0);
  }
}
