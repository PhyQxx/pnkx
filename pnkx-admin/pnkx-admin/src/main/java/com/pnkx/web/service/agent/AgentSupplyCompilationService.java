package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.service.SupplyDraftSnapshots;
import com.pnkx.life.service.impl.IngredientQuantity;
import com.pnkx.life.service.impl.ShoppingWorkflowService;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Deterministic quantities. Only explicitly linked, compatible units consume preview pools; no
 * stock is written.
 */
@Service
public class AgentSupplyCompilationService {
  private final JdbcTemplate db;
  private final ShoppingWorkflowService workflow;
  private final SupplyDraftSnapshots snapshots;
  private final AgentDomainSources sources;

  public AgentSupplyCompilationService(
      JdbcTemplate db,
      ShoppingWorkflowService workflow,
      SupplyDraftSnapshots snapshots,
      AgentDomainSources sources) {
    this.db = db;
    this.workflow = workflow;
    this.snapshots = snapshots;
    this.sources = sources;
  }

  private JSONObject raw(long listId, String start, String end, String owner, boolean lock) {
    JSONObject data = workflow.inspect(listId, start, end, owner, lock);
    JSONArray ingredients = data.getJSONArray("sources");
    if (ingredients.size() > 500) throw new ServiceException("食材来源超过500条，请缩小日期范围");
    var pending =
        db.queryForList(
            "select i.id,i.name,i.quantity,i.inventory_item_id,i.revision from px_shopping_item i"
                + " join px_shopping_list l on l.id=i.list_id where l.create_by=? and l.del_flag=0"
                + " and i.del_flag=0 and i.fulfillment_state='needed' order by i.id limit 1001"
                + (lock ? " for update" : ""),
            owner);
    if (pending.size() > 1000) throw new ServiceException("待购超过1000条，请使用较小清单");
    Map<Long, Map<String, Object>> inventory = new TreeMap<>();
    Map<Long, BigDecimal> stocks = new HashMap<>(), inTransit = new HashMap<>();
    List<JSONObject> ordered =
        ingredients.toJavaList(JSONObject.class).stream()
            .sorted(
                Comparator.comparing((JSONObject row) -> row.getString("date"))
                    .thenComparingInt(row -> row.getIntValue("mealType"))
                    .thenComparingLong(row -> row.getLongValue("mealId"))
                    .thenComparingLong(row -> row.getLongValue("ingredientId")))
            .toList();
    Map<Long, Long> links = new HashMap<>();
    for (JSONObject ingredient : ordered) {
      Long ingredientId = ingredient.getLong("ingredientId");
      var linked =
          db.queryForList(
              "select g.inventory_item_id from px_recipe_ingredient g join px_recipe r on"
                  + " r.id=g.recipe_id where g.id=? and g.del_flag=0 and r.create_by=? and"
                  + " r.del_flag=0",
              ingredientId,
              owner);
      if (linked.isEmpty() || linked.getFirst().get("inventory_item_id") == null) continue;
      long id = ((Number) linked.getFirst().get("inventory_item_id")).longValue();
      links.put(ingredientId, id);
      if (!inventory.containsKey(id)) {
        var rows =
            db.queryForList(
                "select id,name,unit,current_stock,expiry_date from px_inventory_item where id=?"
                    + " and create_by=? and del_flag=0 and status='0'"
                    + (lock ? " for update" : ""),
                id,
                owner);
        if (!rows.isEmpty()) inventory.put(id, rows.getFirst());
      }
    }
    for (var entry : inventory.entrySet()) {
      long id = entry.getKey();
      var row = entry.getValue();
      var base =
          IngredientQuantity.parse(
              row.get("current_stock") + Objects.toString(row.get("unit"), ""), BigDecimal.ONE);
      boolean expired =
          row.get("expiry_date") != null
              && row.get("expiry_date")
                      .toString()
                      .compareTo(
                          java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString())
                  < 0;
      if (base.quantity() != null && !expired) stocks.put(id, base.quantity());
      BigDecimal awaiting = BigDecimal.ZERO;
      for (var item : pending)
        if (item.get("inventory_item_id") instanceof Number n && n.longValue() == id) {
          var q =
              IngredientQuantity.parse(Objects.toString(item.get("quantity"), ""), BigDecimal.ONE);
          if (q.quantity() != null && q.unit().equals(base.unit()))
            awaiting = awaiting.add(q.quantity());
        }
      inTransit.put(id, awaiting);
    }
    Map<String, JSONObject> groups = new LinkedHashMap<>();
    JSONArray allocations = new JSONArray();
    for (JSONObject ingredient : ordered) {
      Long inventoryId = links.get(ingredient.getLong("ingredientId"));
      var stock = inventoryId == null ? null : inventory.get(inventoryId);
      BigDecimal required = ingredient.getBigDecimal("quantity"),
          used = BigDecimal.ZERO,
          pendingUsed = BigDecimal.ZERO;
      boolean compatible =
          required != null
              && stock != null
              && IngredientQuantity.parse(
                      "1" + Objects.toString(stock.get("unit"), ""), BigDecimal.ONE)
                  .unit()
                  .equals(ingredient.getString("unit"));
      BigDecimal remaining = required;
      if (compatible) {
        used = stocks.getOrDefault(inventoryId, BigDecimal.ZERO).min(remaining);
        remaining = remaining.subtract(used);
        stocks.put(inventoryId, stocks.getOrDefault(inventoryId, BigDecimal.ZERO).subtract(used));
        pendingUsed = inTransit.getOrDefault(inventoryId, BigDecimal.ZERO).min(remaining);
        remaining = remaining.subtract(pendingUsed);
        inTransit.put(
            inventoryId,
            inTransit.getOrDefault(inventoryId, BigDecimal.ZERO).subtract(pendingUsed));
      }
      String key =
          compatible
              ? "inventory:" + inventoryId + ":" + ingredient.getString("unit")
              : ingredient.getString("key");
      var group =
          groups.computeIfAbsent(
              key,
              k ->
                  new JSONObject()
                      .fluentPut("key", k)
                      .fluentPut("name", ingredient.getString("name"))
                      .fluentPut("unit", ingredient.getString("unit"))
                      .fluentPut("required", BigDecimal.ZERO)
                      .fluentPut("stockUsed", BigDecimal.ZERO)
                      .fluentPut("pendingUsed", BigDecimal.ZERO)
                      .fluentPut("suggested", BigDecimal.ZERO)
                      .fluentPut("inventoryId", compatible ? inventoryId : null));
      if (required == null) {
        group.put("needsReview", true);
        group.put("raw", ingredient.getString("raw"));
      } else {
        for (String field : List.of("required", "stockUsed", "pendingUsed", "suggested")) {
          BigDecimal add =
              switch (field) {
                case "required" -> required;
                case "stockUsed" -> used;
                case "pendingUsed" -> pendingUsed;
                default -> remaining;
              };
          group.put(field, group.getBigDecimal(field).add(add));
        }
      }
      allocations.add(
          new JSONObject()
              .fluentPut("mealId", ingredient.get("mealId"))
              .fluentPut("ingredientId", ingredient.get("ingredientId"))
              .fluentPut("date", ingredient.get("date"))
              .fluentPut("required", required)
              .fluentPut("stockUsed", used)
              .fluentPut("pendingUsed", pendingUsed)
              .fluentPut("suggested", remaining));
    }
    var result =
        new JSONObject()
            .fluentPut("listId", Long.toString(listId))
            .fluentPut("startDate", start)
            .fluentPut("endDate", end)
            .fluentPut("groups", new JSONArray(new ArrayList<>(groups.values())))
            .fluentPut("allocations", allocations);
    result.put("inventorySourceIds", inventory.keySet().stream().map(String::valueOf).toList());
    result.put(
        "fingerprint",
        hash(
            new JSONObject()
                .fluentPut(
                    "asOfDate",
                    java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString())
                .fluentPut("source", data)
                .fluentPut("inventory", inventory)
                .fluentPut("pending", pending)
                .fluentPut("links", links)));
    return result;
  }

  public JSONObject preview(long listId, String start, String end, String owner) {
    JSONObject result = raw(listId, start, end, owner, false);
    JSONArray groups = result.getJSONArray("groups");
    result.put("groups", new JSONArray(groups.stream().limit(20).toList()));
    result.put("groupsTruncated", groups.size() > 20);
    result.remove("allocations");
    result.put("notice", "仅预览分配，不取用库存。只抵扣显式关联且单位兼容的有效库存及目标清单中的关联待购；未关联、单位不明或用量非数字项须核对。过期库存不参与抵扣。");
    return result;
  }

  public void prepareGeneration(JSONObject args, String owner) {
    JSONObject preview =
        raw(
            args.getLongValue("listId"),
            args.getString("startDate"),
            args.getString("endDate"),
            owner,
            false);
    if (!preview.getString("fingerprint").equals(args.getString("expectedFingerprint")))
      throw new ServiceException("采购来源或库存/待购已变化，请重新预览");
    JSONArray groups = preview.getJSONArray("groups");
    if (groups.size() > 20) throw new ServiceException("采购分组超过20个，请缩小范围");
    JSONArray items = new JSONArray();
    for (JSONObject group : groups.toJavaList(JSONObject.class)) {
      if (!group.getBooleanValue("needsReview") && group.getBigDecimal("suggested").signum() <= 0)
        continue;
      String quantity =
          group.getBooleanValue("needsReview")
              ? group.getString("raw")
              : group.getBigDecimal("suggested").stripTrailingZeros().toPlainString()
                  + group.getString("unit");
      if (quantity == null || quantity.length() > 32)
        throw new ServiceException("采购数量须人工核对，当前无法保存");
      items.add(
          new JSONObject()
              .fluentPut("name", group.getString("name"))
              .fluentPut("quantity", quantity)
              .fluentPut("inventoryId", group.get("inventoryId")));
    }
    if (items.isEmpty()) throw new ServiceException("没有需要新增的采购商品，现有库存或待购已覆盖需求");
    var target = snapshots.list(args.getLongValue("listId"), owner, false);
    checkPlannedNames(args.getLongValue("listId"), items, owner);
    args.put("listName", target.name());
    args.put("createList", false);
    args.put("items", items);
    args.put("agentInventorySources", preview.getJSONArray("inventorySourceIds"));
    args.put("shoppingPreview", groups);
    args.put("agentShoppingFingerprint", args.remove("expectedFingerprint"));
  }

  public void checkGeneration(JSONObject args, String owner, boolean lock) {
    var current =
        raw(
            args.getLongValue("listId"),
            args.getString("startDate"),
            args.getString("endDate"),
            owner,
            lock);
    if (!current.getString("fingerprint").equals(args.getString("agentShoppingFingerprint")))
      throw new ServiceException("采购来源或库存/待购已变化，请重新预览");
  }

  public JSONObject replenish(long id, long listId, String owner, boolean lock) {
    var item = sources.load("inventory", Long.toString(id), owner, lock);
    var target = snapshots.list(listId, owner, lock);
    BigDecimal stock = (BigDecimal) item.get("current_stock"),
        threshold = (BigDecimal) item.get("low_stock_threshold"),
        pending = BigDecimal.ZERO;
    String unit = Objects.toString(item.get("unit"), "");
    var one = IngredientQuantity.parse("1" + unit, BigDecimal.ONE);
    if (unit.isBlank() || one.quantity() == null) throw new ServiceException("库存单位不明确，不能自动生成补货数量");
    var rows =
        db.queryForList(
            "select i.id,i.quantity,i.revision from px_shopping_item i join px_shopping_list l on"
                + " l.id=i.list_id where l.create_by=? and l.del_flag=0 and i.inventory_item_id=?"
                + " and i.del_flag=0 and i.fulfillment_state='needed' order by i.id"
                + (lock ? " for update" : ""),
            owner,
            id);
    for (var row : rows) {
      var parsed =
          IngredientQuantity.parse(Objects.toString(row.get("quantity"), ""), BigDecimal.ONE);
      if (parsed.quantity() == null || !parsed.unit().equals(one.unit()))
        throw new ServiceException("关联待购数量或单位不明确，请先核对清单");
      pending =
          pending.add(parsed.quantity().divide(one.quantity(), 8, java.math.RoundingMode.HALF_UP));
    }
    BigDecimal suggested = threshold.subtract(stock).subtract(pending).max(BigDecimal.ZERO);
    return new JSONObject()
        .fluentPut("itemId", Long.toString(id))
        .fluentPut("snapshot", snapshot(id, owner))
        .fluentPut("listId", Long.toString(listId))
        .fluentPut("listSnapshot", target.snapshot())
        .fluentPut("pendingSnapshot", hash(rows))
        .fluentPut("listName", target.name())
        .fluentPut("name", item.get("name"))
        .fluentPut("unit", unit)
        .fluentPut("currentStock", stock.toPlainString())
        .fluentPut("pending", pending.toPlainString())
        .fluentPut("suggested", suggested.toPlainString());
  }

  private String snapshot(long id, String owner) {
    var args =
        new HashMap<String, Object>(
            Map.of(
                "id",
                Long.toString(id),
                "keyword",
                "",
                "parentId",
                "",
                "state",
                "all",
                "startDate",
                "",
                "endDate",
                "",
                "page",
                1,
                "pageSize",
                1));
    return sources
        .query("inventory", args, owner)
        .getJSONArray("items")
        .getJSONObject(0)
        .getString("snapshot");
  }

  public void prepareReplenishment(JSONObject args, String owner) {
    var preview = replenish(args.getLongValue("itemId"), args.getLongValue("listId"), owner, false);
    if (!preview.getString("listSnapshot").equals(args.getString("expectedListSnapshot")))
      throw new ServiceException("采购清单已变化，请重新预览");
    BigDecimal quantity =
        args.containsKey("quantity")
            ? args.getBigDecimal("quantity")
            : preview.getBigDecimal("suggested");
    if (quantity.signum() <= 0) throw new ServiceException("当前不需要补货");
    String text = quantity.stripTrailingZeros().toPlainString() + preview.getString("unit");
    if (text.length() > 32) throw new ServiceException("采购数量过长");
    args.put("listName", preview.getString("listName"));
    args.put("createList", false);
    args.put(
        "items",
        new JSONArray(
            List.of(
                new JSONObject()
                    .fluentPut("name", preview.getString("name"))
                    .fluentPut("quantity", text)
                    .fluentPut("inventoryId", args.getString("itemId")))));
    checkPlannedNames(args.getLongValue("listId"), args.getJSONArray("items"), owner);
    args.put("agentReplenishment", args.remove("expectedListSnapshot"));
    args.put("agentPendingSnapshot", preview.getString("pendingSnapshot"));
    args.put("replenishmentPreview", preview);
  }

  public void checkReplenishment(JSONObject args, String owner, boolean lock) {
    var current = replenish(args.getLongValue("itemId"), args.getLongValue("listId"), owner, lock);
    if (!current.getString("pendingSnapshot").equals(args.getString("agentPendingSnapshot"))
        || !current.getString("listSnapshot").equals(args.getString("agentReplenishment")))
      throw new ServiceException("采购清单或关联待购已变化，请重新预览");
  }

  private void checkPlannedNames(long listId, JSONArray items, String owner) {
    var existing =
        db.queryForList(
            "select id,name,quantity,inventory_item_id,create_by from px_shopping_item where"
                + " list_id=? and del_flag=0 and fulfillment_state='needed'",
            listId);
    Set<String> names = new HashSet<>();
    for (JSONObject item : items.toJavaList(JSONObject.class)) {
      String name = SupplyDraftSnapshots.name(item.getString("name"));
      if (!names.add(name)) throw new ServiceException("同名采购请合并来源或人工核对");
      for (var row : existing)
        if (name.equals(SupplyDraftSnapshots.name(row.get("name").toString()))) {
          var incoming = IngredientQuantity.parse(item.getString("quantity"), BigDecimal.ONE);
          var previous =
              IngredientQuantity.parse(Objects.toString(row.get("quantity"), ""), BigDecimal.ONE);
          if (item.getLong("inventoryId") == null
              || !Objects.equals(
                  item.getString("inventoryId"),
                  Objects.toString(row.get("inventory_item_id"), null))
              || !owner.equals(row.get("create_by"))
              || incoming.quantity() == null
              || previous.quantity() == null
              || !incoming.unit().equals(previous.unit()))
            throw new ServiceException("已有同名待购项，关联或单位不明确，请在清单中核对后重试");
        }
    }
  }

  public JSONObject apply(
      JSONObject args,
      String key,
      String owner,
      com.pnkx.web.service.operation.ShoppingCreateTool creates) {
    JSONArray ids = new JSONArray();
    int created = 0, updated = 0, index = 0;
    for (JSONObject item : args.getJSONArray("items").toJavaList(JSONObject.class)) {
      List<Map<String, Object>> existing =
          item.getLong("inventoryId") == null
              ? List.of()
              : db.queryForList(
                  "select id,quantity from px_shopping_item where list_id=? and inventory_item_id=?"
                      + " and create_by=? and del_flag=0 and fulfillment_state='needed' order by id"
                      + " for update",
                  args.getLong("listId"),
                  item.getLong("inventoryId"),
                  owner);
      if (existing.size() > 1) throw new ServiceException("同一库存存在多条关联待购，请先合并清单");
      if (existing.size() == 1) {
        var previous =
            IngredientQuantity.parse(
                Objects.toString(existing.getFirst().get("quantity"), ""), BigDecimal.ONE);
        var incoming = IngredientQuantity.parse(item.getString("quantity"), BigDecimal.ONE);
        if (previous.quantity() == null
            || incoming.quantity() == null
            || !previous.unit().equals(incoming.unit()))
          throw new ServiceException("待购数量或单位已变化，请重新预览");
        String quantity =
            previous.quantity().add(incoming.quantity()).stripTrailingZeros().toPlainString()
                + incoming.unit();
        if (quantity.length() > 32) throw new ServiceException("合并数量过长，请人工处理");
        db.update(
            "update px_shopping_item set quantity=?,revision=revision+1 where id=?",
            quantity,
            existing.getFirst().get("id"));
        ids.add(existing.getFirst().get("id"));
        updated++;
      } else {
        JSONObject single = JSON.parseObject(args.toJSONString());
        single.put("items", new JSONArray(List.of(item)));
        var result = creates.run(single, key + ":" + (++index), owner);
        long id = result.getJSONArray("itemIds").getLongValue(0);
        db.update(
            "update px_shopping_item set inventory_item_id=? where id=? and create_by=?",
            item.getLong("inventoryId"),
            id,
            owner);
        ids.add(id);
        created++;
      }
    }
    return new JSONObject()
        .fluentPut("sourceType", "shopping")
        .fluentPut("sourceId", args.getLong("listId"))
        .fluentPut("itemIds", ids)
        .fluentPut("createdCount", created)
        .fluentPut("updatedCount", updated)
        .fluentPut("affected", ids.size());
  }

  private static String hash(Object value) {
    return ShoppingWorkflowService.hash(JSON.toJSONString(canonical(value)));
  }

  private static Object canonical(Object value) {
    if (value instanceof Map<?, ?> map) {
      var out = new TreeMap<String, Object>();
      map.forEach((k, v) -> out.put(k.toString(), canonical(v)));
      return out;
    }
    if (value instanceof List<?> list)
      return list.stream().map(AgentSupplyCompilationService::canonical).toList();
    if (value instanceof java.sql.Timestamp time) return time.toLocalDateTime().toString();
    if (value instanceof java.sql.Date date) return date.toLocalDate().toString();
    return value;
  }
}
