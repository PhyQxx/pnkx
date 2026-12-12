package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.web.service.operation.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;

/**
 * One catalogue drives advertised schemas, input validation and source binding. Execution remains
 * in domain tools.
 */
@Service
public class AgentExtendedActions {
  public record Action(
      String domain,
      Map<String, Object> properties,
      List<String> required,
      String source,
      String id,
      boolean destructive) {}

  static final Map<String, Action> ACTIONS = new LinkedHashMap<>();

  static {
    add(
        "reminder.create",
        "reminder",
        fields(
            "title",
            text(100),
            "remindTime",
            text(19),
            "repeatType",
            choice("none", "daily", "weekly", "monthly"),
            "repeatInterval",
            integer(1, 365),
            "repeatDays",
            text(64)),
        "title,remindTime",
        null,
        null,
        false);
    add(
        "reminder.toggle",
        "reminder",
        target("reminderId", fields("enabled", Map.of("type", "boolean"))),
        "reminderId,expectedSnapshot,enabled",
        "reminder",
        "reminderId",
        false);
    add(
        "reminder.delete",
        "reminder",
        target("reminderId", Map.of()),
        "reminderId,expectedSnapshot",
        "reminder",
        "reminderId",
        true);
    add(
        "commemoration.create",
        "reminder",
        fields("name", text(128), "date", text(10), "repeat", Map.of("type", "boolean")),
        "name,date,repeat",
        null,
        null,
        false);
    add(
        "gift.idea.create",
        "reminder",
        fields(
            "name",
            text(100),
            "recipient",
            text(50),
            "occurrenceDate",
            text(10),
            "budgetAmount",
            money(),
            "remark",
            text(500),
            "commemorationId",
            id(),
            "commemorationSnapshot",
            snapshot()),
        "name,occurrenceDate",
        null,
        null,
        false);
    add(
        "gift.idea.status",
        "reminder",
        target(
            "ideaId",
            fields(
                "status",
                choice("decided", "purchased", "given"),
                "bookkeepingRecordId",
                id(),
                "recordSnapshot",
                snapshot())),
        "ideaId,expectedSnapshot,status",
        "gift",
        "ideaId",
        false);
    add(
        "book.create",
        "reading",
        fields(
            "title",
            text(200),
            "author",
            text(100),
            "description",
            text(1000),
            "status",
            choice("reading", "finished", "shelved"),
            "targetFinishDate",
            text(10),
            "remark",
            text(255)),
        "title",
        null,
        null,
        false);
    add(
        "book.update",
        "reading",
        target(
            "bookId",
            fields(
                "title",
                text(200),
                "author",
                text(100),
                "description",
                text(1000),
                "status",
                choice("reading", "finished", "shelved"),
                "targetFinishDate",
                text(10),
                "remark",
                text(255))),
        "bookId,expectedSnapshot",
        "book",
        "bookId",
        false);
    add(
        "book.progress",
        "reading",
        target("bookId", fields("chapterId", id(), "chapterSnapshot", snapshot())),
        "bookId,expectedSnapshot,chapterId,chapterSnapshot",
        "book",
        "bookId",
        false);
    add(
        "book.excerpt.create",
        "reading",
        target("bookId", fields("content", text(2000), "chapterRef", text(100), "note", text(500))),
        "bookId,expectedSnapshot,content",
        "book",
        "bookId",
        false);
    var ingredients =
        array(
            object(fields("name", text(100), "quantity", text(32)), List.of("name", "quantity")),
            100);
    add(
        "recipe.create",
        "reading",
        fields(
            "title",
            text(100),
            "notes",
            text(20000),
            "servings",
            integer(1, 100),
            "ingredients",
            ingredients,
            "url",
            text(500)),
        "title,notes,servings,ingredients",
        null,
        null,
        false);
    var payload =
        object(
            fields(
                "title",
                text(255),
                "content",
                text(20000),
                "notes",
                text(20000),
                "servings",
                integer(1, 100),
                "ingredients",
                ingredients,
                "date",
                text(10),
                "mood",
                text(100),
                "author",
                text(100),
                "description",
                text(1000),
                "remark",
                text(255),
                "status",
                choice("reading", "finished", "shelved"),
                "targetFinishDate",
                text(10)),
            List.of());
    add(
        "web_to_content.convert",
        "reading",
        target(
            "articleId",
            fields("action", choice("to_note", "to_recipe", "to_reading"), "payload", payload)),
        "articleId,expectedSnapshot,action,payload",
        "web",
        "articleId",
        false);
    add(
        "content.publish",
        "reading",
        target(
            "sourceId",
            fields(
                "action",
                choice("book_to_note", "book_to_article", "note_to_article", "diary_to_article"),
                "title",
                text(255),
                "content",
                text(20000),
                "tags",
                text(255))),
        "sourceId,expectedSnapshot,action,title,content",
        "dynamic",
        "sourceId",
        false);
    add(
        "bookkeeping.create",
        "finance",
        fields(
            "money",
            money(),
            "type",
            choice("0", "1"),
            "typeId",
            id(),
            "typeSnapshot",
            snapshot(),
            "accountId",
            id(),
            "accountSnapshot",
            snapshot(),
            "payTime",
            text(19),
            "remark",
            text(255)),
        "money,type,typeId,typeSnapshot,accountId,accountSnapshot,payTime",
        null,
        null,
        false);
    var changes =
        object(
            fields(
                "money",
                money(),
                "typeId",
                id(),
                "accountId",
                id(),
                "payTime",
                text(19),
                "remark",
                text(255)),
            List.of());
    add(
        "bookkeeping.update",
        "finance",
        target(
            "recordId",
            fields("changes", changes, "typeSnapshot", snapshot(), "accountSnapshot", snapshot())),
        "recordId,expectedSnapshot,changes",
        "record",
        "recordId",
        false);
    add(
        "bookkeeping.delete",
        "finance",
        target("recordId", Map.of()),
        "recordId,expectedSnapshot",
        "record",
        "recordId",
        true);
    add(
        "budget.set",
        "finance",
        fields(
            "month",
            text(7),
            "typeId",
            Map.of("type", "string", "pattern", "^(0|[1-9][0-9]{0,18})$"),
            "amount",
            money(),
            "expectedAmount",
            text(40),
            "typeSnapshot",
            snapshot()),
        "month,typeId,amount,expectedAmount",
        null,
        null,
        false);
    add(
        "budget.delete",
        "finance",
        target("budgetId", Map.of()),
        "budgetId,expectedSnapshot",
        "budget",
        "budgetId",
        true);
    var quantity = Map.of("type", "number", "minimum", 0, "maximum", 999999999, "multipleOf", 0.01);
    add(
        "inventory.add",
        "inventory",
        target(
            "itemId",
            fields(
                "name",
                text(100),
                "unit",
                text(20),
                "category",
                text(50),
                "location",
                text(50),
                "expiryDate",
                text(10),
                "lowStockThreshold",
                quantity,
                "quantity",
                quantity)),
        "quantity",
        "inventory",
        "itemId",
        false);
    add(
        "inventory.use",
        "inventory",
        target("itemId", fields("quantity", quantity)),
        "itemId,expectedSnapshot,quantity",
        "inventory",
        "itemId",
        false);
    add(
        "inventory.adjust",
        "inventory",
        target("itemId", fields("targetQuantity", quantity)),
        "itemId,expectedSnapshot,targetQuantity",
        "inventory",
        "itemId",
        false);
  }

  static {
    add(
        "shopping.manage",
        "supply",
        target(
            "itemId",
            fields(
                "action",
                choice("claim", "release", "fulfillment"),
                "state",
                choice("needed", "available", "purchased"))),
        "itemId,expectedSnapshot,action",
        "shopping",
        "itemId",
        false);
    add(
        "shopping.generate",
        "supply",
        fields(
            "listId",
            id(),
            "startDate",
            text(10),
            "endDate",
            text(10),
            "expectedFingerprint",
            snapshot()),
        "listId,startDate,endDate,expectedFingerprint",
        null,
        null,
        false);
    add(
        "replenishment.add",
        "inventory",
        target(
            "itemId",
            fields(
                "listId",
                id(),
                "expectedListSnapshot",
                snapshot(),
                "quantity",
                Map.of(
                    "type",
                    "number",
                    "exclusiveMinimum",
                    0,
                    "maximum",
                    99999999,
                    "multipleOf",
                    0.01))),
        "itemId,expectedSnapshot,listId,expectedListSnapshot",
        "inventory",
        "itemId",
        false);
    add(
        "assignment.transfer",
        "assignment",
        fields(
            "sourceType",
            choice("todo", "shopping"),
            "sourceId",
            id(),
            "assignee",
            id(),
            "expectedAssignee",
            text(19),
            "reason",
            text(500)),
        "sourceType,sourceId,assignee,expectedAssignee,reason",
        null,
        null,
        false);
    add(
        "personal.export",
        "export",
        fields(
            "scopes",
            array(
                Map.of(
                    "type",
                    "string",
                    "enum",
                    PersonalExportService.SCOPES.keySet().stream().sorted().toList()),
                8),
            "format",
            choice("json", "csv"),
            "startDate",
            text(10),
            "endDate",
            text(10)),
        "scopes,format,startDate,endDate",
        null,
        null,
        false);
  }

  @org.springframework.beans.factory.annotation.Autowired
  private AgentSupplyCompilationService supplyCompilation;

  @org.springframework.beans.factory.annotation.Autowired private ShoppingManageTool shoppingManage;

  @org.springframework.beans.factory.annotation.Autowired
  private com.pnkx.web.service.operation.AssignmentTool assignments;

  @org.springframework.beans.factory.annotation.Autowired private PersonalExportService exports;
  @org.springframework.beans.factory.annotation.Autowired private AgentDomainSources sources;
  @org.springframework.beans.factory.annotation.Autowired private AiFeatureConfigService features;
  @org.springframework.beans.factory.annotation.Autowired private ContentPublishTool content;
  @org.springframework.beans.factory.annotation.Autowired private BookkeepingCreateTool bookkeeping;

  public static boolean supports(String code) {
    return ACTIONS.containsKey(code);
  }

  public boolean enabled(String code, AiRequestContext context) {
    return features.planEnabled(context, ACTIONS.get(code).domain())
        && AgentToolScope.allows(context, ACTIONS.get(code).domain());
  }

  public static Map<String, Object> schema(String code) {
    var action = ACTIONS.get(code);
    return object(action.properties(), action.required());
  }

  public static JSONObject normalize(String code, JSONObject args) {
    validate(schema(code), args, "input");
    return JSON.parseObject(args.toJSONString());
  }

  public JSONObject prepare(String code, JSONObject input, AiRequestContext context) {
    if (!enabled(code, context)) throw new ServiceException("当前领域草稿未开放");
    var action = ACTIONS.get(code);
    var args = JSON.parseObject(input.toJSONString());
    String owner = context.userId();
    JSONArray bindings = new JSONArray();
    if (code.equals("inventory.add") && !args.containsKey("itemId")) {
      if (args.getString("name") == null
          || args.getString("name").isBlank()
          || args.getString("unit") == null
          || args.getString("unit").isBlank())
        throw new ServiceException("新库存请明确名称和单位；已有库存请查询编号和快照");
      if (args.getBigDecimal("quantity").signum() <= 0) throw new ServiceException("入库数量须大于0");
      args.put("agentInventoryNewName", args.getString("name"));
      checkNewInventory(args.getString("name"), owner, false);
    }
    if (action.source() != null && args.containsKey(action.id())) {
      String kind =
          action.source().equals("dynamic")
              ? (args.getString("action").startsWith("book_")
                  ? "book"
                  : args.getString("action").startsWith("note_") ? "note" : "diary")
              : action.source();
      bind(bindings, kind, args.getString(action.id()), args.getString("expectedSnapshot"), owner);
      var row = sources.load(kind, args.getString(action.id()), owner, false);
      JSONObject target = new JSONObject();
      target.put("kind", kind);
      target.put("id", args.getString(action.id()));
      for (String key :
          List.of(
              "title",
              "name",
              "money",
              "pay_time",
              "month",
              "type_id",
              "amount",
              "current_stock",
              "unit",
              "remind_time",
              "enabled",
              "status")) if (row.get(key) != null) target.put(key, row.get(key));
      if (kind.equals("shopping")) args.put("agentShoppingListId", row.get("list_id"));
      args.put("agentTarget", target);
      args.remove("expectedSnapshot");
      if (code.equals("budget.delete")) {
        args.put("month", row.get("month"));
        args.put("typeId", row.get("type_id"));
      }
      if (code.startsWith("inventory.")) {
        args.put("name", row.get("name"));
        args.put("unit", row.get("unit"));
      }
    }
    if (code.equals("book.progress"))
      bind(bindings, "chapter", args.getString("chapterId"), args.remove("chapterSnapshot"), owner);
    if (code.equals("gift.idea.create") && args.containsKey("commemorationId"))
      bind(
          bindings,
          "commemoration",
          args.getString("commemorationId"),
          args.remove("commemorationSnapshot"),
          owner);
    if (code.equals("gift.idea.status") && args.containsKey("bookkeepingRecordId"))
      bind(
          bindings,
          "record",
          args.getString("bookkeepingRecordId"),
          args.remove("recordSnapshot"),
          owner);
    if (code.equals("bookkeeping.create") || code.equals("bookkeeping.update")) {
      JSONObject selected =
          code.equals("bookkeeping.create") ? args : args.getJSONObject("changes");
      if (selected.containsKey("typeId")) {
        bind(
            bindings, "category", selected.getString("typeId"), args.remove("typeSnapshot"), owner);
        var category = sources.load("category", selected.getString("typeId"), owner, false);
        if (!"1".equals(String.valueOf(category.get("type_level")))
            || !Set.of("0", "1").contains(String.valueOf(category.get("type_difference"))))
          throw new ServiceException("请选择本人有效二级收支分类");
        if (code.equals("bookkeeping.create")
            && !args.getString("type").equals(String.valueOf(category.get("type_difference"))))
          throw new ServiceException("分类与收支方向不一致");
        args.put("typeName", category.get("type_name"));
      }
      if (selected.containsKey("accountId")) {
        bind(
            bindings,
            "account",
            selected.getString("accountId"),
            args.remove("accountSnapshot"),
            owner);
        args.put(
            "accountName",
            sources
                .load("account", selected.getString("accountId"), owner, false)
                .get("account_name"));
      }
      if (code.equals("bookkeeping.create")) {
        args.put("secondaryType", args.remove("typeName"));
        args.put("account", args.remove("accountName"));
        bookkeeping.prepare(args, owner);
      }
    }
    if (code.equals("budget.set") && !"0".equals(args.getString("typeId")))
      bind(bindings, "category", args.getString("typeId"), args.remove("typeSnapshot"), owner);
    if (code.equals("content.publish")) {
      String actionName = args.getString("action"), id = args.getString("sourceId");
      var source = content.loadSource(actionName, Long.parseLong(id), owner);
      if (source == null) throw new ServiceException("来源不可用");
      var generated =
          new JSONObject()
              .fluentPut("generatedTitle", args.get("title"))
              .fluentPut("generatedContent", args.get("content"))
              .fluentPut("generatedTags", args.get("tags"));
      content.prepare(actionName, Long.parseLong(id), generated, source, owner);
      args = generated;
    }
    if (code.equals("recipe.create")
        && args.getString("url") != null
        && !args.getString("url").isBlank()) {
      var uri = java.net.URI.create(args.getString("url"));
      if (!Set.of("https", "http").contains(Objects.toString(uri.getScheme(), ""))
          || uri.getHost() == null
          || uri.getUserInfo() != null) throw new ServiceException("菜谱来源只接受无账号信息的HTTP(S)链接");
    }
    if (code.equals("shopping.manage")) shoppingManage.prepare(args, owner);
    if (code.equals("shopping.generate")) supplyCompilation.prepareGeneration(args, owner);
    if (code.equals("replenishment.add")) supplyCompilation.prepareReplenishment(args, owner);
    if (code.equals("assignment.transfer")) {
      var current = assignments.detail(args, owner);
      if (!Objects.toString(current.get("assignee"), "").equals(args.getString("expectedAssignee")))
        throw new ServiceException("负责人已变化，请重新查询");
      assignments.validate(args, owner, false);
      if (args.getString("sourceType").equals("shopping"))
        args.put("agentShoppingListId", sources.shoppingListId(args.getString("sourceId")));
    }
    if (code.equals("personal.export")) exports.validate(args);
    // No callback may replace this server-owned binding after preparation.
    args.put("agentSourceBindings", bindings);
    return args;
  }

  private void bind(JSONArray bindings, String kind, String id, Object snapshot, String owner) {
    if (!(snapshot instanceof String value) || !value.matches("[a-f0-9]{64}"))
      throw new ServiceException("关联对象请先查询并携带快照");
    bindings.add(sources.binding(kind, id, value, owner));
  }

  public void check(JSONObject args, String owner, boolean lock) {
    if (args.containsKey("agentInventoryNewName"))
      checkNewInventory(args.getString("agentInventoryNewName"), owner, lock);
    if (args.containsKey("agentShoppingFingerprint"))
      supplyCompilation.checkGeneration(args, owner, lock);
    if (args.containsKey("agentReplenishment"))
      supplyCompilation.checkReplenishment(args, owner, lock);
    JSONArray bindings = args.getJSONArray("agentSourceBindings");
    if (bindings == null) return;
    for (JSONObject binding : bindings.toJavaList(JSONObject.class))
      sources.check(binding, owner, lock);
  }

  private void checkNewInventory(String name, String owner, boolean lock) {
    sources.checkNewInventory(name, owner, lock);
  }

  private static void add(
      String code,
      String domain,
      Map<String, Object> properties,
      String required,
      String source,
      String id,
      boolean destructive) {
    ACTIONS.put(
        code,
        new Action(domain, properties, List.of(required.split(",")), source, id, destructive));
  }

  static Map<String, Object> fields(Object... pairs) {
    Map<String, Object> out = new LinkedHashMap<>();
    for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
    return out;
  }

  static Map<String, Object> text(int max) {
    return Map.of("type", "string", "maxLength", max);
  }

  static Map<String, Object> choice(String... choices) {
    return Map.of("type", "string", "enum", List.of(choices));
  }

  static Map<String, Object> id() {
    return Map.of("type", "string", "pattern", "^[1-9][0-9]{0,18}$");
  }

  static Map<String, Object> snapshot() {
    return Map.of(
        "type",
        "string",
        "pattern",
        "^[a-f0-9]{64}$",
        "description",
        "对应领域读取或business_record_query返回的snapshot原值，不可猜测");
  }

  static Map<String, Object> money() {
    return Map.of(
        "type",
        "string",
        "pattern",
        "^[0-9]{1,16}(\\.[0-9]{1,2})?$",
        "description",
        "精确十进制金额字符串，最多两位小数");
  }

  static Map<String, Object> integer(int min, int max) {
    return Map.of("type", "integer", "minimum", min, "maximum", max);
  }

  static Map<String, Object> object(Map<String, Object> fields, List<String> required) {
    return Map.of(
        "type",
        "object",
        "properties",
        fields,
        "required",
        required,
        "additionalProperties",
        false);
  }

  static Map<String, Object> array(Map<String, Object> items, int max) {
    return Map.of("type", "array", "minItems", 1, "maxItems", max, "items", items);
  }

  static Map<String, Object> target(String id, Map<String, Object> fields) {
    Map<String, Object> out = new LinkedHashMap<>(fields);
    out.put(id, id());
    out.put("expectedSnapshot", snapshot());
    return out;
  }

  @SuppressWarnings("unchecked")
  static void validate(Map<String, Object> schema, Object value, String path) {
    if (value == null) throw new ServiceException(path + "不能为null");
    String type = (String) schema.get("type");
    switch (type) {
      case "object" -> {
        if (!(value instanceof Map<?, ?> map)) throw new ServiceException(path + "须为对象");
        var fields = (Map<String, Object>) schema.get("properties");
        if (!fields.keySet().containsAll(map.keySet())
            || !map.keySet().containsAll((List<String>) schema.get("required")))
          throw new ServiceException(path + "含未知字段或缺少必填字段");
        map.forEach(
            (key, item) -> validate((Map<String, Object>) fields.get(key), item, path + "." + key));
      }
      case "array" -> {
        if (!(value instanceof List<?> rows)
            || rows.size() < (int) schema.get("minItems")
            || rows.size() > (int) schema.get("maxItems"))
          throw new ServiceException(path + "数组长度无效");
        for (Object row : rows) validate((Map<String, Object>) schema.get("items"), row, path);
      }
      case "string" -> {
        if (!(value instanceof String text)
            || text.length() > ((Number) schema.getOrDefault("maxLength", 2000)).intValue()
            || (schema.containsKey("pattern") && !text.matches((String) schema.get("pattern"))))
          throw new ServiceException(path + "文本无效");
      }
      case "boolean" -> {
        if (!(value instanceof Boolean)) throw new ServiceException(path + "须为布尔值");
      }
      case "number", "integer" -> {
        if (!(value instanceof Number number)) throw new ServiceException(path + "须为数字");
        BigDecimal n;
        try {
          n = new BigDecimal(number.toString());
        } catch (Exception invalid) {
          throw new ServiceException(path + "数字无效");
        }
        if (type.equals("integer") && n.stripTrailingZeros().scale() > 0)
          throw new ServiceException(path + "须为整数");
        if (schema.containsKey("exclusiveMinimum")
            && n.compareTo(new BigDecimal(schema.get("exclusiveMinimum").toString())) <= 0)
          throw new ServiceException(path + "数字须大于下限");
        if (schema.containsKey("minimum")
                && n.compareTo(new BigDecimal(schema.get("minimum").toString())) < 0
            || schema.containsKey("maximum")
                && n.compareTo(new BigDecimal(schema.get("maximum").toString())) > 0
            || schema.containsKey("multipleOf")
                && n.remainder(new BigDecimal(schema.get("multipleOf").toString())).signum() != 0)
          throw new ServiceException(path + "数字范围无效");
      }
      default -> throw new IllegalStateException("Unknown catalogue schema");
    }
    if (schema.containsKey("enum") && !((List<?>) schema.get("enum")).contains(value))
      throw new ServiceException(path + "选项无效");
  }
}
