package com.pnkx.web.service.operation;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxInventoryFlow;
import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.service.IPxInventoryFlowService;
import com.pnkx.life.service.IPxInventoryService;
import com.pnkx.life.service.impl.PxInventoryFlowServiceImpl;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * AI 管理家庭库存：登记入库、记录取用、盘点校正。库存由流水驱动，写入都走库存流水服务
 * （同事务维护 current_stock）。入库时没有对应库存项就建档；取用要求库存充足。
 * 结果可撤销：新建的删项，其余写反向流水；库存此后又有变动就不覆盖。
 */
@Service
public class InventoryMutationTool implements CompensatingTool {
  static final String KIND = "inventory";
  static final String TABLE = "px_inventory_item";
  /** 流水来源：AI 助手 */
  static final String SOURCE_AI = "ai";
  /** 库存项行里不参与指纹的列：提醒状态由每日扫描改写，与库存变动无关 */
  private static final Set<String> VOLATILE = Set.of("remind_stage", "low_stock_last_time");
  /** px_inventory_flow.quantity 是 DECIMAL(10,2) */
  private static final int INTEGER_DIGITS = 8;
  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

  private final JdbcTemplate db;
  private final IPxInventoryService items;
  private final IPxInventoryFlowService flows;
  private final DataPermissionService permissions;

  public InventoryMutationTool(
      JdbcTemplate db,
      IPxInventoryService items,
      IPxInventoryFlowService flows,
      DataPermissionService permissions) {
    this.db = db;
    this.items = items;
    this.flows = flows;
    this.permissions = permissions;
  }

  public boolean supports(String code) {
    return Set.of("inventory.add", "inventory.use", "inventory.adjust").contains(code);
  }

  /** 某个人自己登记的、未删除的库存项 */
  public List<PxInventoryItem> ownedItems(String owner) {
    return items.selectOwnedItems(owner);
  }

  /** 物品名称归一（同购物结算入库）：NFKC、去空白、忽略大小写 */
  public static String nameKey(String name) {
    return PxInventoryFlowServiceImpl.nameKey(name);
  }

  /** 展示用数量：2.00 → 2，0.50 → 0.5 */
  public static String plain(BigDecimal value) {
    return PxInventoryFlowServiceImpl.plain(value);
  }

  public void validate(String code, JSONObject a, String owner, boolean lock) {
    if (!supports(code)) throw new ServiceException("不支持的计划工具");
    String name = a.getString("name");
    if (name == null || name.isBlank()) {
      if (a.getLong("itemId") == null) throw new ServiceException("请说明物品名称");
    } else {
      name = name.trim();
      if (name.length() > 100) throw new ServiceException("物品名称不能超过100字");
      a.put("name", name);
    }
    Long id = a.getLong("itemId");
    if (id == null) {
      if (!"inventory.add".equals(code)) throw new ServiceException("请指定要操作的库存项");
      // 新建入库：预览到执行之间若已有同名库存项，归入该条目而不是重复建档
      List<PxInventoryItem> same = sameName(name, owner);
      if (same.size() > 1) throw new ServiceException("有多个同名的库存项，请说明是哪一个");
      if (!same.isEmpty()) {
        id = same.get(0).getId();
        a.put("itemId", id);
      }
    }
    Map<String, Object> row = id == null ? null : itemRow(id, lock);
    if (row != null) requireUsable(row, owner);
    if ("inventory.adjust".equals(code)) {
      if (row == null) throw new ServiceException("库存项不存在或无权访问");
      BigDecimal target = quantity(a, "targetQuantity", true);
      if (target.compareTo(stock(row)) == 0)
        throw new ServiceException("库存已经是 " + plain(target) + "，无需校正");
      return;
    }
    BigDecimal quantity = quantity(a, "quantity", false);
    if ("inventory.use".equals(code)) {
      if (row == null) throw new ServiceException("库存项不存在或无权访问");
      BigDecimal current = stock(row);
      if (current.compareTo(quantity) < 0)
        throw new ServiceException(
            "库存不足：当前 " + plain(current) + "，取用 " + plain(quantity));
      return;
    }
    if (row == null) validateNewItemFields(a);
  }

  /** 新建库存项时的档案字段 */
  private static void validateNewItemFields(JSONObject a) {
    limit(a, "unit", 20, "单位");
    limit(a, "category", 50, "品类");
    limit(a, "location", 50, "存放位置");
    String expiry = a.getString("expiryDate");
    if (expiry != null && !expiry.isBlank()) {
      try {
        LocalDate.parse(expiry.trim(), DAY);
      } catch (Exception e) {
        throw new ServiceException("保质期格式应为 yyyy-MM-dd");
      }
      a.put("expiryDate", expiry.trim());
    }
    BigDecimal threshold = a.getBigDecimal("lowStockThreshold");
    if (threshold != null) {
      if (threshold.signum() < 0 || threshold.stripTrailingZeros().scale() > 2)
        throw new ServiceException("低库存阈值不能为负，最多两位小数");
      a.put("lowStockThreshold", threshold.setScale(2, RoundingMode.UNNECESSARY));
    }
  }

  private static void limit(JSONObject a, String key, int max, String label) {
    String value = a.getString(key);
    if (value != null && value.trim().length() > max)
      throw new ServiceException(label + "不能超过" + max + "字");
    if (value != null) a.put(key, value.trim());
  }

  /**
   * 数量校验并统一成两位小数：最多两位小数、8 位整数；取用量必须大于 0，校正目标允许为 0。
   */
  private static BigDecimal quantity(JSONObject a, String key, boolean allowZero) {
    BigDecimal value;
    try {
      value = a.getBigDecimal(key);
    } catch (Exception e) {
      throw new ServiceException("数量请用数字表示");
    }
    if (value == null) throw new ServiceException(allowZero ? "请说明清点后的数量" : "请说明数量");
    try {
      value = value.setScale(2, RoundingMode.UNNECESSARY);
    } catch (ArithmeticException e) {
      throw new ServiceException("数量最多两位小数");
    }
    if (value.precision() - value.scale() > INTEGER_DIGITS) throw new ServiceException("数量过大");
    if (value.signum() < 0 || (value.signum() == 0 && !allowZero))
      throw new ServiceException(allowZero ? "目标库存不能为负" : "数量必须大于0");
    a.put(key, value);
    return value;
  }

  private List<PxInventoryItem> sameName(String name, String owner) {
    String key = nameKey(name);
    return items.selectOwnedItems(owner).stream()
        .filter(item -> item.getStatus() == null || "0".equals(item.getStatus()))
        .filter(item -> key.equals(nameKey(item.getName())))
        .toList();
  }

  public JSONObject run(String code, JSONObject a, String key, String owner) {
    if (!supports(code)) throw new ServiceException("不支持的计划工具");
    Long id = a.getLong("itemId");
    boolean created = false;
    if (id == null) {
      PxInventoryItem item = new PxInventoryItem();
      item.setName(a.getString("name"));
      item.setUnit(text(a.getString("unit")));
      item.setCategory(text(a.getString("category")));
      item.setLocation(text(a.getString("location")));
      String expiry = text(a.getString("expiryDate"));
      if (expiry != null) item.setExpiryDate(java.sql.Date.valueOf(expiry));
      BigDecimal threshold = a.getBigDecimal("lowStockThreshold");
      item.setLowStockThreshold(threshold == null ? BigDecimal.ZERO : threshold);
      item.setCreateBy(owner);
      if (items.insertPxInventoryItem(item) != 1 || item.getId() == null)
        throw new ServiceException("库存项保存失败");
      id = item.getId();
      created = true;
    }
    Map<String, Object> before = itemRow(id, true);
    BigDecimal beforeStock = stock(before);
    PxInventoryFlow flow = new PxInventoryFlow();
    flow.setItemId(id);
    flow.setSourceType(SOURCE_AI);
    flow.setCreateBy(owner);
    switch (code) {
      case "inventory.add" -> {
        flow.setType("purchase");
        flow.setQuantity(a.getBigDecimal("quantity"));
        flow.setRemark("AI 助手登记入库");
      }
      case "inventory.use" -> {
        flow.setType("use");
        flow.setQuantity(a.getBigDecimal("quantity").negate());
        flow.setRemark("AI 助手记录取用");
      }
      case "inventory.adjust" -> {
        flow.setType("adjust");
        flow.setQuantity(a.getBigDecimal("targetQuantity"));
        flow.setRemark("AI 助手盘点校正");
      }
      default -> throw new ServiceException("不支持的计划工具");
    }
    BigDecimal afterStock = flows.insertPxInventoryFlow(flow);
    JSONObject result = new JSONObject(true);
    result.put("sourceType", KIND);
    result.put("sourceId", id);
    result.put("action", code.substring(code.indexOf('.') + 1));
    result.put("created", created);
    result.put("quantity", flow.getQuantity());
    result.put("beforeStock", beforeStock);
    result.put("afterStock", afterStock);
    result.put("afterHash", fingerprint(itemRow(id, false)));
    return result;
  }

  @Override
  public boolean supportsCompensation(String kind) {
    return KIND.equals(kind);
  }

  @Override
  public void checkCompensation(String kind, JSONObject result, String owner, boolean lock) {
    Long id = result.getLong("sourceId");
    Map<String, Object> row = id == null ? null : itemRow(id, lock);
    if (row == null || !"0".equals(String.valueOf(row.get("del_flag"))))
      throw new ServiceException("库存项已不存在，无法撤销");
    if (!owner.equals(String.valueOf(row.get("create_by"))))
      throw new ServiceException("库存项不存在或无权访问");
    if (!fingerprint(row).equals(result.getString("afterHash")))
      throw new ServiceException("库存此后又有变动，不能自动撤销，请在库存流水核对");
  }

  @Override
  public void compensate(String kind, JSONObject result, String owner) {
    Long id = result.getLong("sourceId");
    String action = result.getString("action");
    // 本次新建的库存项：连同档案一起移除（流水保留在流水表里）
    if ("add".equals(action) && Boolean.TRUE.equals(result.getBoolean("created"))) {
      if (items.deletePxInventoryItemByIds(new Long[] {id}) < 1)
        throw new ServiceException("撤销失败，库存项未删除");
      return;
    }
    PxInventoryFlow flow = new PxInventoryFlow();
    flow.setItemId(id);
    flow.setSourceType(SOURCE_AI);
    flow.setCreateBy(owner);
    switch (action) {
      case "add" -> {
        flow.setType("use");
        flow.setQuantity(result.getBigDecimal("quantity").negate());
        flow.setRemark("撤销入库");
      }
      case "use" -> {
        flow.setType("purchase");
        flow.setQuantity(result.getBigDecimal("quantity").negate());
        flow.setRemark("撤销取用");
      }
      case "adjust" -> {
        flow.setType("adjust");
        flow.setQuantity(result.getBigDecimal("beforeStock"));
        flow.setRemark("撤销盘点校正");
      }
      default -> throw new ServiceException("缺少撤销所需的信息，无法撤销");
    }
    flows.insertPxInventoryFlow(flow);
  }

  /** 行指纹：忽略提醒状态与更新人/时间（见 RowSnapshots） */
  static String fingerprint(Map<String, Object> row) {
    Map<String, Object> copy = new HashMap<>(row);
    VOLATILE.forEach(copy::remove);
    return RowSnapshots.fingerprint(copy);
  }

  private void requireUsable(Map<String, Object> row, String owner) {
    if (!"0".equals(String.valueOf(row.get("del_flag")))) throw new ServiceException("库存项已不存在，请重新生成草稿");
    if ("1".equals(String.valueOf(row.get("status")))) throw new ServiceException("该库存项已停用");
    if (!permissions.canWrite(String.valueOf(row.get("create_by")), "inventory"))
      throw new ServiceException("库存项不存在或无权访问");
    if (!owner.equals(String.valueOf(row.get("create_by"))))
      throw new ServiceException("只能操作本人登记的库存");
  }

  private static BigDecimal stock(Map<String, Object> row) {
    Object value = row.get("current_stock");
    return value instanceof BigDecimal decimal ? decimal : BigDecimal.ZERO;
  }

  private static String text(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  private Map<String, Object> itemRow(Long id, boolean lock) {
    List<Map<String, Object>> rows =
        db.queryForList(
            "select * from " + TABLE + " where id=?" + (lock ? " for update" : ""), id);
    return rows.isEmpty() ? null : rows.get(0);
  }
}
