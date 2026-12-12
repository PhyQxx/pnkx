package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.common.exception.ServiceException;
import java.security.MessageDigest;
import java.sql.Types;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Fixed source catalogue: owner checks precede projection, snapshots and pagination. No user SQL.
 */
@Service
public class AgentDomainSources {
  record Spec(
      String table,
      String predicate,
      String title,
      String date,
      String state,
      String domain,
      List<String> fields) {}

  static final Map<String, Spec> SPECS =
      Map.ofEntries(
          spec(
              "reminder",
              "px_life_reminder",
              "t.user_id=? and t.source_type='custom'",
              "title",
              "remind_time",
              "enabled",
              "reminder",
              "source_type",
              "source_id",
              "title",
              "remind_time",
              "repeat_type",
              "repeat_interval",
              "repeat_days",
              "enabled",
              "last_triggered_time"),
          spec(
              "commemoration",
              "px_commemoration_day",
              "t.create_by=?",
              "name",
              "date",
              null,
              "reminder",
              "name",
              "date",
              "repeat"),
          spec(
              "gift",
              "px_gift_idea",
              "t.create_by=?",
              "name",
              "occurrence_date",
              "status",
              "reminder",
              "name",
              "recipient",
              "commemoration_id",
              "occurrence_date",
              "budget_amount",
              "status",
              "bookkeeping_record_id"),
          spec(
              "book",
              "px_book",
              "t.create_by=?",
              "title",
              null,
              "status",
              "reading",
              "title",
              "author",
              "status",
              "target_finish_date",
              "last_read_chapter_id",
              "description"),
          spec(
              "chapter",
              "px_book_chapter",
              "exists(select 1 from px_book b where b.id=t.book_id and b.create_by=? and"
                  + " b.del_flag=0)",
              "chapter_name",
              null,
              null,
              "reading",
              "book_id",
              "chapter_name",
              "chapter_no"),
          spec(
              "excerpt",
              "px_book_excerpt",
              "t.create_by=? and exists(select 1 from px_book b where b.id=t.book_id and"
                  + " b.create_by=t.create_by and b.del_flag=0)",
              "content",
              null,
              null,
              "reading",
              "book_id",
              "chapter_ref",
              "content",
              "note"),
          spec(
              "web",
              "px_web_article",
              "t.create_by=?",
              "title",
              null,
              "fetch_status",
              "reading",
              "title",
              "domain",
              "fetch_status",
              "ai_status",
              "read_flag",
              "content_text"),
          spec(
              "record",
              "px_bookkeeping_record",
              "t.create_by=?",
              "remark",
              "pay_time",
              null,
              "finance",
              "type",
              "account",
              "other_account",
              "money",
              "pay_time"),
          spec(
              "category",
              "px_bookkeeping_classification",
              "t.create_by=?",
              "type_name",
              null,
              null,
              "finance",
              "type_name",
              "type_difference",
              "type_level",
              "type_parent_id"),
          spec(
              "account",
              "px_bookkeeping_account",
              "t.create_by=?",
              "account_name",
              null,
              null,
              "finance",
              "account_name"),
          spec(
              "budget",
              "px_bookkeeping_budget",
              "t.create_by=?",
              "month",
              null,
              null,
              "finance",
              "month",
              "type_id",
              "amount"),
          spec(
              "inventory",
              "px_inventory_item",
              "t.create_by=? and t.status='0'",
              "name",
              "expiry_date",
              null,
              "inventory",
              "name",
              "unit",
              "category",
              "current_stock",
              "low_stock_threshold",
              "expiry_date"),
          spec(
              "shopping",
              "px_shopping_item",
              "exists(select 1 from px_shopping_list l where l.id=t.list_id and l.create_by=? and"
                  + " l.del_flag=0)",
              "name",
              null,
              "fulfillment_state",
              "supply",
              "name",
              "list_id",
              "quantity",
              "fulfillment_state",
              "revision"),
          spec(
              "medicine",
              "px_medicine",
              "t.create_by=? and t.status='0'",
              "name",
              "expiry_date",
              null,
              "medicine",
              "name",
              "unit",
              "current_stock",
              "expiry_date"),
          spec(
              "note",
              "px_note",
              "t.create_by=?",
              "title",
              null,
              null,
              "reading",
              "title",
              "content"),
          spec(
              "diary",
              "px_diary",
              "t.create_by=?",
              "content",
              "date",
              null,
              "reading",
              "date",
              "content",
              "mood"));
  private final JdbcTemplate db;

  public AgentDomainSources(JdbcTemplate db) {
    this.db = db;
  }

  private static Map.Entry<String, Spec> spec(
      String kind,
      String table,
      String predicate,
      String title,
      String date,
      String state,
      String domain,
      String... fields) {
    return Map.entry(kind, new Spec(table, predicate, title, date, state, domain, List.of(fields)));
  }

  public static String domain(String kind) {
    var spec = SPECS.get(kind);
    if (spec == null) throw new ServiceException("不支持的来源类型");
    return spec.domain();
  }

  public JSONObject query(String kind, Map<String, Object> input, String owner) {
    Spec spec = required(kind);
    String id = text(input, "id", 19),
        parent = text(input, "parentId", 19),
        keyword = text(input, "keyword", 100),
        state = text(input, "state", 24);
    String start = text(input, "startDate", 10), end = text(input, "endDate", 10);
    int page = integer(input, "page", 1, 50), size = integer(input, "pageSize", 1, 20);
    String where = " where " + spec.predicate() + " and t.del_flag=0";
    List<Object> args = new ArrayList<>(List.of(owner));
    if (!id.isEmpty()) {
      where += " and t.id=?";
      args.add(id(id));
    }
    if (!parent.isEmpty()) {
      if (!Set.of("chapter", "excerpt", "gift").contains(kind))
        throw new ServiceException("此来源不接受上级编号");
      where += " and t." + (kind.equals("gift") ? "commemoration_id" : "book_id") + "=?";
      args.add(id(parent));
    }
    if (!keyword.isEmpty()) {
      where += " and instr(t." + spec.title() + ",?)>0";
      args.add(keyword);
    }
    if (!state.equals("all")) {
      if (spec.state() == null) throw new ServiceException("此来源不接受状态筛选");
      Set<String> states =
          switch (kind) {
            case "reminder" -> Set.of("0", "1");
            case "gift" -> Set.of("idea", "decided", "purchased", "given");
            case "book" -> Set.of("reading", "finished", "shelved");
            case "shopping" -> Set.of("needed", "available", "purchased");
            default -> Set.of("0", "1", "2");
          };
      if (!states.contains(state)) throw new ServiceException("状态无效");
      where += " and t." + spec.state() + "=?";
      args.add(state);
    }
    String date = spec.date() == null ? null : "t.`" + spec.date() + "`";
    if (!start.isEmpty() || !end.isEmpty()) {
      LocalDate from = LocalDate.parse(start), to = LocalDate.parse(end);
      if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 90 || date == null)
        throw new ServiceException("日期范围须成对且跨度至多90天");
      if (kind.equals("commemoration")) {
        String year = "date_add(t.`date`,interval (year(?) - year(t.`date`)) year)";
        date =
            "(case when coalesce(t.`repeat`,0)=0 or t.`date`>=? then t.`date` when "
                + year
                + ">=? then "
                + year
                + " else date_add(t.`date`,interval (year(?) + 1 - year(t.`date`)) year) end)";
        // Evaluate occurrences before LIMIT, including Feb 29 -> Feb 28 and cross-year ranges.
        where += " and " + date + ">=? and " + date + "<?";
        for (int n = 0; n < 2; n++) {
          args.add(start);
          args.add(start);
          args.add(start);
          args.add(start);
          args.add(start);
          args.add(n == 0 ? start : to.plusDays(1).toString());
        }
      } else {
        where += " and " + date + ">=? and " + date + "<?";
        args.add(start);
        args.add(to.plusDays(1).toString());
      }
    }
    args.add(size + 1);
    args.add((page - 1) * size);
    String order =
        Set.of("medicine", "inventory").contains(kind)
            ? "t.expiry_date is null,t.expiry_date,t.id"
            : "t.id desc";
    var rows =
        rows(
            "select t.* from "
                + spec.table()
                + " t"
                + where
                + " order by "
                + order
                + " limit ? offset ?",
            args.toArray());
    JSONArray views = new JSONArray();
    for (var row : rows.stream().limit(size).toList()) {
      JSONObject view = projection(kind, row, !id.isEmpty());
      if (kind.equals("commemoration") && !start.isEmpty()) {
        var original = LocalDate.parse(Objects.toString(row.get("date")).substring(0, 10));
        view.put(
            "occurrenceDate",
            com.pnkx.life.service.impl.CommemorationSchedule.next(
                original, truth(row.get("repeat")), LocalDate.parse(start)));
      }
      views.add(view);
    }
    JSONObject result =
        new JSONObject()
            .fluentPut("source", kind)
            .fluentPut("scope", "本人有效记录")
            .fluentPut("items", views)
            .fluentPut("page", page)
            .fluentPut("pageSize", size)
            .fluentPut("hasMore", rows.size() > size)
            .fluentPut(
                "notice",
                kind.equals("reminder")
                    ? "仅独立自定义提醒；规则/下次时刻不代表消息已投递。事件state与渠道status分别返回，已读不等于事项完成"
                    : "只读结果，截断正文不作为完整原文；金额/数量保持原口径");
    result.put("startDate", start);
    result.put("endDate", end);
    result.put("state", state);
    result.put("timeZone", "Asia/Shanghai");
    result.put("asOfDate", LocalDate.now(ZoneId.of("Asia/Shanghai")).toString());
    if (kind.equals("reminder") && !id.isEmpty() && !views.isEmpty()) {
      var events =
          rows(
              "select id,occurrence_at,state,read_at,snooze_until from px_reminder_event where"
                  + " reminder_id=? and user_id=? and source_type='custom' order by id desc limit"
                  + " 21",
              id(id),
              owner);
      var deliveries =
          rows(
              "select n.id,n.event_id,n.channel,n.status,n.send_time from px_life_notification n"
                  + " join px_reminder_event e on e.id=n.event_id and e.user_id=n.user_id where"
                  + " e.reminder_id=? and e.user_id=? and n.user_id=? and e.source_type='custom'"
                  + " order by n.id desc limit 21",
              id(id),
              owner,
              owner);
      result.put("events", events.stream().limit(20).toList());
      result.put("eventsHasMore", events.size() > 20);
      result.put("deliveries", deliveries.stream().limit(20).toList());
      result.put("deliveriesHasMore", deliveries.size() > 20);
      result.put("deliveryStatusBasis", "渠道状态：0已发送、1失败、2已读；不是业务事项完成状态");
    }
    return result;
  }

  public String shoppingListId(String itemId) {
    var rows = db.queryForList("select list_id from px_shopping_item where id=?", id(itemId));
    if (rows.size() != 1) throw new ServiceException("商品不存在");
    return rows.getFirst().get("list_id").toString();
  }

  public void checkNewInventory(String name, String owner, boolean lock) {
    var rows =
        db.queryForList(
            "select name from px_inventory_item where create_by=? and del_flag=0 and status='0'"
                + " order by id"
                + (lock ? " for update" : ""),
            owner);
    String key = com.pnkx.web.service.operation.InventoryMutationTool.nameKey(name);
    if (rows.stream()
        .anyMatch(
            row ->
                key.equals(
                    com.pnkx.web.service.operation.InventoryMutationTool.nameKey(
                        row.get("name").toString()))))
      throw new ServiceException("已有同名库存，请先查询并指定编号");
  }

  public JSONObject binding(String kind, String id, String expected, String owner) {
    var row = load(kind, id, owner, false);
    if (!fingerprint(row).equals(expected)) throw new ServiceException("来源已变化，请重新查询后生成草稿");
    return new JSONObject()
        .fluentPut("kind", kind)
        .fluentPut("id", id)
        .fluentPut("snapshot", expected);
  }

  public void check(JSONObject binding, String owner, boolean lock) {
    if (!fingerprint(load(binding.getString("kind"), binding.getString("id"), owner, lock))
        .equals(binding.getString("snapshot"))) throw new ServiceException("来源已变化，请重新查询并生成草稿");
  }

  public Map<String, Object> load(String kind, String id, String owner, boolean lock) {
    Spec spec = required(kind);
    var rows =
        rows(
            "select t.* from "
                + spec.table()
                + " t where t.id=? and "
                + spec.predicate()
                + " and t.del_flag=0"
                + (lock ? " for update" : ""),
            id(id),
            owner);
    if (rows.size() != 1) throw new ServiceException("来源不存在、已删除或不属于本人");
    return rows.getFirst();
  }

  private JSONObject projection(String kind, Map<String, Object> row, boolean detail) {
    JSONObject out = new JSONObject();
    out.put("id", row.get("id").toString());
    out.put("snapshot", fingerprint(row));
    boolean truncated = false;
    for (String key : required(kind).fields()) {
      Object value = row.get(key);
      if (value instanceof String text) {
        int max =
            Set.of("content", "content_text", "description", "note").contains(key)
                ? (detail ? (kind.equals("web") ? 6000 : 2000) : 120)
                : 255;
        if (text.length() > max) {
          value = text.substring(0, max);
          truncated = true;
        }
      }
      if (value instanceof java.math.BigDecimal number) value = number.toPlainString();
      if (key.endsWith("_id") && value != null) value = value.toString();
      out.put(key, value);
    }
    out.put("truncated", truncated);
    return out;
  }

  private static Spec required(String kind) {
    var spec = SPECS.get(kind);
    if (spec == null) throw new ServiceException("不支持的来源类型");
    return spec;
  }

  private List<Map<String, Object>> rows(String sql, Object... args) {
    return db.query(
        sql,
        (rs, n) -> {
          Map<String, Object> row = new TreeMap<>();
          var meta = rs.getMetaData();
          for (int i = 1; i <= meta.getColumnCount(); i++) {
            int type = meta.getColumnType(i);
            Object value =
                switch (type) {
                  case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE, Types.DATE, Types.TIME ->
                      rs.getString(i);
                  default -> rs.getObject(i);
                };
            row.put(meta.getColumnLabel(i), value);
          }
          return row;
        },
        args);
  }

  private static String fingerprint(Map<String, Object> row) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(JSON.toJSONBytes(new TreeMap<>(row))));
    } catch (Exception error) {
      throw new IllegalStateException(error);
    }
  }

  private static boolean truth(Object value) {
    return Boolean.TRUE.equals(value) || "1".equals(String.valueOf(value));
  }

  private static long id(String value) {
    if (!value.matches("[1-9][0-9]{0,18}")) throw new ServiceException("编号无效");
    return Long.parseLong(value);
  }

  private static String text(Map<String, Object> in, String key, int max) {
    if (!(in.get(key) instanceof String value) || value.length() > max)
      throw new ServiceException("查询字段无效");
    return value.trim();
  }

  private static int integer(Map<String, Object> in, String key, int min, int max) {
    if (!(in.get(key) instanceof Number n)
        || n.doubleValue() != n.intValue()
        || n.intValue() < min
        || n.intValue() > max) throw new ServiceException("分页无效");
    return n.intValue();
  }
}
