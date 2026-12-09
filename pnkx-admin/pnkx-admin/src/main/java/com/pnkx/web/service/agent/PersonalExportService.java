package com.pnkx.web.service.agent;

import com.alibaba.fastjson.*;
import com.pnkx.common.exception.ServiceException;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Personal exports stay server-side. The model receives only an opaque receipt, never the dataset.
 */
@Service
public class PersonalExportService {
  record Scope(String table, String date, String columns) {}

  static final Map<String, Scope> SCOPES =
      Map.of(
          "bookkeeping",
              new Scope(
                  "px_bookkeeping_record",
                  "pay_time",
                  "id,type,account,other_account,money,pay_time,remark"),
          "medicine",
              new Scope(
                  "px_medicine", "create_time", "id,name,barcode,unit,current_stock,expiry_date"),
          "inventory",
              new Scope(
                  "px_inventory_item",
                  "create_time",
                  "id,name,unit,category,current_stock,low_stock_threshold,expiry_date"),
          "reading",
              new Scope(
                  "px_book",
                  "create_time",
                  "id,title,author,description,status,target_finish_date"),
          "excerpt",
              new Scope("px_book_excerpt", "create_time", "id,book_id,content,chapter_ref,note"),
          "web",
              new Scope(
                  "px_web_article", "create_time", "id,title,url,domain,fetch_status,content_text"),
          "note", new Scope("px_note", "create_time", "id,title,content"),
          "diary", new Scope("px_diary", "date", "id,date,content,mood"));
  private final JdbcTemplate db;

  public PersonalExportService(JdbcTemplate db) {
    this.db = db;
  }

  public void validate(JSONObject args) {
    if (!(args.get("scopes") instanceof JSONArray scopes)
        || scopes.isEmpty()
        || scopes.size() > 8
        || new HashSet<>(scopes).size() != scopes.size()
        || scopes.stream()
            .anyMatch(value -> !(value instanceof String) || !SCOPES.containsKey(value)))
      throw new ServiceException("请选择有效且不重复的个人导出类型");
    if (!Set.of("json", "csv").contains(args.getString("format")))
      throw new ServiceException("仅支持JSON或CSV");
    LocalDate start = LocalDate.parse(args.getString("startDate")),
        end = LocalDate.parse(args.getString("endDate"));
    if (end.isBefore(start) || end.isAfter(start.plusDays(366)))
      throw new ServiceException("导出范围最多367天");
  }

  @Transactional
  public JSONObject create(JSONObject args, String key, String owner) {
    validate(args);
    var existing =
        db.queryForList(
            "select id,record_count,format from px_personal_export where owner_id=? and"
                + " request_key=?",
            owner,
            key);
    if (!existing.isEmpty())
      return receipt(
          existing.getFirst().get("id").toString(),
          ((Number) existing.getFirst().get("record_count")).intValue(),
          existing.getFirst().get("format").toString());
    JSONObject data = new JSONObject(true), manifest = new JSONObject(true);
    int total = 0;
    long estimatedBytes = 0;
    for (String name : args.getJSONArray("scopes").toJavaList(String.class)) {
      Scope scope = SCOPES.get(name);
      String parent =
          name.equals("excerpt")
              ? " and exists(select 1 from px_book b where b.id=px_book_excerpt.book_id and"
                    + " b.create_by=px_book_excerpt.create_by and b.del_flag=0)"
              : "";
      String where =
          " where create_by=? and del_flag=0 and "
              + scope.date()
              + ">=? and "
              + scope.date()
              + "<?"
              + parent;
      String jsonColumns =
          Arrays.stream(scope.columns().split(","))
              .map(column -> "'" + column + "'," + column)
              .collect(java.util.stream.Collectors.joining(","));
      var estimate =
          db.queryForMap(
              "select count(*) n,coalesce(sum(octet_length(json_object("
                  + jsonColumns
                  + "))),0) bytes from "
                  + scope.table()
                  + where,
              owner,
              args.getString("startDate"),
              LocalDate.parse(args.getString("endDate")).plusDays(1).toString());
      estimatedBytes += ((Number) estimate.get("bytes")).longValue();
      if (total + ((Number) estimate.get("n")).longValue() > 5000 || estimatedBytes > 10_000_000)
        throw new ServiceException("导出数据过多，请缩小日期或类型范围");
      var rows =
          db.queryForList(
              "select "
                  + scope.columns()
                  + " from "
                  + scope.table()
                  + " where create_by=? and del_flag=0 and "
                  + scope.date()
                  + ">=? and "
                  + scope.date()
                  + "<?"
                  + parent
                  + " order by id limit 5001",
              owner,
              args.getString("startDate"),
              LocalDate.parse(args.getString("endDate")).plusDays(1).toString());
      total += rows.size();
      if (total > 5000) throw new ServiceException("导出超过5000条，请缩小日期或类型范围");
      for (var row : rows)
        row.replaceAll(
            (column, value) ->
                value instanceof java.sql.Date date
                    ? date.toLocalDate().toString()
                    : value instanceof java.sql.Timestamp time
                        ? time.toLocalDateTime().toString()
                        : value instanceof java.math.BigDecimal number
                            ? number.toPlainString()
                            : value);
      data.put(name, rows);
      manifest.put(name, rows.stream().map(row -> row.get("id").toString()).toList());
    }
    String format = args.getString("format"), body;
    if (format.equals("json"))
      body =
          new JSONObject()
              .fluentPut("startDate", args.getString("startDate"))
              .fluentPut("endDate", args.getString("endDate"))
              .fluentPut("data", data)
              .toJSONString();
    else {
      StringBuilder csv = new StringBuilder("\ufeffscope,id,data_json\r\n");
      data.forEach(
          (scope, value) -> {
            for (Object row : (List<?>) value) {
              Map<?, ?> record = (Map<?, ?>) row;
              csv.append(cell(scope))
                  .append(',')
                  .append(cell(record.get("id").toString()))
                  .append(',')
                  .append(cell(JSON.toJSONString(row)))
                  .append("\r\n");
            }
          });
      body = csv.toString();
    }
    if (body.getBytes(StandardCharsets.UTF_8).length > 20_000_000)
      throw new ServiceException("导出超过20MB，请缩小范围");
    String id = UUID.randomUUID().toString();
    db.update(
        "insert into"
            + " px_personal_export(id,owner_id,request_key,format,record_count,manifest_json,payload,expires_at)"
            + " values(?,?,?,?,?,?,?,date_add(now(),interval 6 hour))",
        id,
        owner,
        key,
        format,
        total,
        manifest.toJSONString(),
        body);
    return receipt(id, total, format);
  }

  public record Download(String format, byte[] bytes) {}

  @Transactional(readOnly = true)
  public Download download(String id, String owner) {
    var rows =
        db.queryForList(
            "select format,manifest_json,payload from px_personal_export where id=? and owner_id=?"
                + " and expires_at>now()",
            id,
            owner);
    if (rows.size() != 1) throw new ServiceException("导出不存在、已过期或不属于本人");
    var row = rows.getFirst();
    JSONObject manifest = JSON.parseObject((String) row.get("manifest_json"));
    for (String name : manifest.keySet()) {
      Scope scope = SCOPES.get(name);
      if (scope == null) throw new ServiceException("导出类型已失效，请重新申请");
      var ids = manifest.getJSONArray(name).toJavaList(String.class);
      if (ids.isEmpty()) continue;
      String parent =
          name.equals("excerpt")
              ? " and exists(select 1 from px_book b where b.id=px_book_excerpt.book_id and"
                    + " b.create_by=px_book_excerpt.create_by and b.del_flag=0)"
              : "";
      List<Object> values = new ArrayList<>(List.of(owner));
      values.addAll(ids);
      int current =
          db.queryForObject(
              "select count(*) from "
                  + scope.table()
                  + " where create_by=? and del_flag=0 and id in ("
                  + String.join(",", Collections.nCopies(ids.size(), "?"))
                  + ")"
                  + parent,
              Integer.class,
              values.toArray());
      if (current != ids.size()) throw new ServiceException("导出来源权限或可用状态已变化，请重新申请");
    }
    return new Download(
        (String) row.get("format"), ((String) row.get("payload")).getBytes(StandardCharsets.UTF_8));
  }

  @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 3600000)
  public void purgeExpired() {
    db.update("delete from px_personal_export where expires_at<now()");
  }

  private static JSONObject receipt(String id, int count, String format) {
    return new JSONObject()
        .fluentPut("sourceType", "personal_export")
        .fluentPut("sourceId", id)
        .fluentPut("recordCount", count)
        .fluentPut("format", format)
        .fluentPut("expiresInHours", 6);
  }

  private static String cell(String text) {
    if (text.matches("^[=+@\\-].*")) text = "'" + text;
    return "\"" + text.replace("\"", "\"\"") + "\"";
  }
}
