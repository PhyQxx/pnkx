package com.pnkx.web.service.operation;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxBook;
import com.pnkx.life.domain.po.PxBookExcerpt;
import com.pnkx.life.mapper.PxBookMapper;
import com.pnkx.life.service.IPxBookExcerptService;
import com.pnkx.life.service.IPxBookService;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
 * AI 管理书单：添加书、修改书的信息或阅读状态、更新阅读进度、新增读书摘录。
 * 只操作本人的书；除新增摘录外都要求书仍处于生成草稿时的状态（bookHash），避免覆盖之后的阅读或编辑。
 * 全部结果可撤销：新建的删除，修改的改回旧值。
 */
@Service
public class BookMutationTool implements CompensatingTool {
  static final String KIND = "book";
  static final String KIND_EXCERPT = "book_excerpt";
  /** px_book.status 取值：在读 / 已读完 / 书架 */
  static final Set<String> STATUSES = Set.of("reading", "finished", "shelved");
  /** book.update 可修改的字段；可选字段传空串表示清空，缺省表示不改 */
  static final List<String> EDITABLE =
      List.of("title", "author", "description", "status", "targetFinishDate", "remark");
  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

  private final JdbcTemplate db;
  private final IPxBookService books;
  private final IPxBookExcerptService excerpts;
  private final PxBookMapper bookMapper;

  public BookMutationTool(
      JdbcTemplate db, IPxBookService books, IPxBookExcerptService excerpts, PxBookMapper bookMapper) {
    this.db = db;
    this.books = books;
    this.excerpts = excerpts;
    this.bookMapper = bookMapper;
  }

  public boolean supports(String code) {
    return Set.of("book.create", "book.update", "book.progress", "book.excerpt.create").contains(code);
  }

  /** 书的状态标签 */
  public static String statusLabel(String status) {
    if (status == null) return "在读";
    return switch (status) {
      case "finished" -> "已读完";
      case "shelved" -> "书架";
      default -> "在读";
    };
  }

  public void validate(String code, JSONObject a, String owner, boolean lock) {
    if (!supports(code)) throw new ServiceException("不支持的计划工具");
    if ("book.create".equals(code)) {
      normalizeFields(a, true);
      return;
    }
    Long id = a.getLong("bookId");
    if (id == null) throw new ServiceException("请指定要操作的书");
    Map<String, Object> row = bookRow(id, lock);
    requireOwned(row, owner);
    if (RowSnapshots.deleted(row)) throw new ServiceException("书已被删除，请重新生成草稿");
    switch (code) {
      case "book.update" -> {
        if (EDITABLE.stream().noneMatch(a::containsKey))
          throw new ServiceException("请说明要修改的内容（书名、作者、简介、状态或目标完成日期）");
        bindHash(row, a);
        normalizeFields(a, false);
      }
      case "book.progress" -> {
        Long chapterId = a.getLong("chapterId");
        Map<String, Object> chapter = chapter(chapterId, owner, lock);
        if (!id.equals(number(chapter.get("book_id"))))
          throw new ServiceException("章节不存在或不属于这本书");
        if (chapterId.equals(number(row.get("last_read_chapter_id"))))
          throw new ServiceException("阅读进度已经在这一章了");
        bindHash(row, a);
      }
      case "book.excerpt.create" -> {
        // 摘录必须挂在本计划/预览时看到的那本书上：带指纹则重验，防止两步之间被外部修改
        // （V2 依赖计划的父回执指纹在执行前注入 bookHash）。
        bindHash(row, a);
        String content = a.getString("content");
        if (content == null || content.isBlank()) throw new ServiceException("请填写摘录内容（最多2000字）");
        content = content.trim();
        if (content.length() > 2000) throw new ServiceException("摘录内容不能超过2000字");
        a.put("content", content);
        limit(a, "chapterRef", 100, "章节或页码引用");
        limit(a, "note", 500, "感想");
      }
      default -> throw new ServiceException("不支持的计划工具");
    }
  }

  /** 预览时记下书的指纹；预览后被阅读或编辑过就不执行 */
  private static void bindHash(Map<String, Object> row, JSONObject a) {
    String fingerprint = RowSnapshots.fingerprint(row);
    String expected = a.getString("bookHash");
    if (expected == null) a.put("bookHash", fingerprint);
    else if (!expected.equals(fingerprint))
      throw new ServiceException("这本书的阅读进度或信息已变化，请重新生成草稿");
  }

  /** 校验并规范化书的文本字段。新增时书名必填；修改时只处理传入的字段。 */
  private static void normalizeFields(JSONObject a, boolean creating) {
    if (creating || a.containsKey("title")) {
      String title = a.getString("title");
      if (title == null || title.isBlank()) throw new ServiceException("请填写书名（最多200字）");
      title = title.trim();
      if (title.length() > 200) throw new ServiceException("书名不能超过200字");
      a.put("title", title);
    }
    if (creating || a.containsKey("author")) a.put("author", optional(a, "author", 100, "作者"));
    if (creating || a.containsKey("description"))
      a.put("description", optional(a, "description", 1000, "简介"));
    if (creating || a.containsKey("remark")) a.put("remark", optional(a, "remark", 255, "备注"));
    String status = a.getString("status");
    if ((status == null || status.isBlank()) && creating) status = "reading";
    if (status != null && !status.isBlank()) {
      status = status.trim().toLowerCase(java.util.Locale.ROOT);
      if (!STATUSES.contains(status)) throw new ServiceException("阅读状态只能是：在读、已读完或书架");
      a.put("status", status);
    } // 修改时未传状态：保持原值
    if (a.containsKey("targetFinishDate")) {
      String day = a.getString("targetFinishDate");
      if (day == null || day.isBlank()) {
        a.put("targetFinishDate", ""); // 空串表示清空目标日期
        return;
      }
      try {
        LocalDate.parse(day.trim(), DAY);
      } catch (Exception e) {
        throw new ServiceException("目标完成日期格式应为 yyyy-MM-dd");
      }
      a.put("targetFinishDate", day.trim());
    }
  }

  /** 可选文本字段：空白归一为空串（表示清空），并限制长度；返回规范化后的值。 */
  private static String optional(JSONObject a, String key, int max, String label) {
    String value = a.getString(key);
    if (value == null || value.isBlank()) return "";
    value = value.trim();
    if (value.length() > max) throw new ServiceException(label + "不能超过" + max + "字");
    return value;
  }

  private static void limit(JSONObject a, String key, int max, String label) {
    String value = a.getString(key);
    if (value != null && value.trim().length() > max)
      throw new ServiceException(label + "不能超过" + max + "字");
    if (value != null) a.put(key, value.trim());
  }

  public JSONObject run(String code, JSONObject a, String key, String owner) {
    if ("book.create".equals(code)) {
      PxBook book = new PxBook();
      book.setClientUuid("plan:" + key);
      book.setTitle(a.getString("title"));
      book.setAuthor(text(a.getString("author")));
      book.setDescription(text(a.getString("description")));
      book.setRemark(text(a.getString("remark")));
      book.setStatus(a.getString("status"));
      book.setTargetFinishDate(day(a.getString("targetFinishDate")));
      book.setCreateBy(owner);
      if (books.insertBook(book) != 1 || book.getId() == null)
        throw new ServiceException("书籍保存失败");
      return result(KIND, book.getId(), "create", RowSnapshots.fingerprint(bookRow(book.getId(), false)));
    }
    Long id = a.getLong("bookId");
    // run 在事务内执行：先锁书所在行，再按快照写回或更新
    Map<String, Object> before = bookRow(id, true);
    requireOwned(before, owner);
    switch (code) {
      case "book.update" -> {
        // updateBook 会写入全部可编辑列：先取当前值再覆盖传入的字段
        PxBook book = new PxBook();
        book.setId(id);
        book.setTitle(merged(a, before, "title"));
        book.setAuthor(merged(a, before, "author"));
        book.setDescription(merged(a, before, "description"));
        book.setRemark(merged(a, before, "remark"));
        // 状态不能为空：未传或传空都保持原值
        book.setStatus(
            text(a.getString("status")) == null ? String.valueOf(before.get("status")) : a.getString("status"));
        book.setTargetFinishDate(
            a.containsKey("targetFinishDate")
                ? day(a.getString("targetFinishDate"))
                : toDate(before.get("target_finish_date")));
        book.setUpdateBy(owner);
        if (books.updateBook(book) != 1) throw new ServiceException("书籍更新失败");
        JSONObject result = result(KIND, id, "update", RowSnapshots.fingerprint(bookRow(id, false)));
        JSONObject previous = new JSONObject(true);
        previous.put("title", before.get("title"));
        previous.put("author", before.get("author"));
        previous.put("description", before.get("description"));
        previous.put("status", before.get("status"));
        previous.put("targetFinishDate",
            before.get("target_finish_date") == null ? null : dayText(before.get("target_finish_date")));
        previous.put("remark", before.get("remark"));
        result.put("before", previous);
        return result;
      }
      case "book.progress" -> {
        Long chapterId = a.getLong("chapterId");
        if (books.updateReadingProgress(chapterId, owner) != 1)
          throw new ServiceException("阅读进度更新失败");
        JSONObject result = result(KIND, id, "progress", RowSnapshots.fingerprint(bookRow(id, false)));
        result.put("chapterId", chapterId);
        JSONObject previous = new JSONObject(true);
        previous.put("lastReadChapterId", numberOrNull(before.get("last_read_chapter_id")));
        Object lastReadTime = before.get("last_read_time");
        previous.put("lastReadTime", lastReadTime == null ? null : RowSnapshots.timeText(lastReadTime));
        result.put("before", previous);
        return result;
      }
      case "book.excerpt.create" -> {
        PxBookExcerpt excerpt = new PxBookExcerpt();
        excerpt.setBookId(id);
        excerpt.setContent(a.getString("content"));
        excerpt.setChapterRef(text(a.getString("chapterRef")));
        excerpt.setNote(text(a.getString("note")));
        excerpt.setCreateBy(owner);
        if (excerpts.insertExcerpt(excerpt) != 1 || excerpt.getId() == null)
          throw new ServiceException("摘录保存失败");
        JSONObject result =
            result(KIND_EXCERPT, excerpt.getId(), "create", RowSnapshots.fingerprint(excerptRow(excerpt.getId(), false)));
        result.put("bookId", id);
        return result;
      }
      default -> throw new ServiceException("不支持的计划工具");
    }
  }

  /** 传入的字段取新值（空串即清空），未传的取当前值。 */
  private static String merged(JSONObject a, Map<String, Object> before, String column) {
    if (!a.containsKey(column)) {
      Object value = before.get(column);
      return value == null ? null : String.valueOf(value);
    }
    return text(a.getString(column));
  }

  private static JSONObject result(String kind, Long id, String action, String afterHash) {
    JSONObject result = new JSONObject(true);
    result.put("sourceType", kind);
    result.put("sourceId", id);
    result.put("action", action);
    result.put("afterHash", afterHash);
    return result;
  }

  @Override
  public boolean supportsCompensation(String kind) {
    return KIND.equals(kind) || KIND_EXCERPT.equals(kind);
  }

  @Override
  public void checkCompensation(String kind, JSONObject result, String owner, boolean lock) {
    Long id = result.getLong("sourceId");
    Map<String, Object> row = id == null ? null : rowOf(kind, id, lock);
    if (row == null)
      throw new ServiceException(KIND_EXCERPT.equals(kind) ? "摘录已不存在，无法撤销" : "书已不存在，无法撤销");
    requireOwned(row, owner);
    if (!RowSnapshots.fingerprint(row).equals(result.getString("afterHash")))
      throw new ServiceException("目标已发生变化，不能覆盖后续编辑");
    // 撤销“添加书”会连章节一起删除：已有章节或摘录时不能自动撤销
    if (KIND.equals(kind) && "create".equals(result.getString("action"))
        && (count("select count(*) from px_book_chapter where book_id=? and del_flag='0'", id) > 0
            || count("select count(*) from px_book_excerpt where book_id=? and del_flag='0'", id) > 0))
      throw new ServiceException("这本书已添加章节或摘录，不能自动撤销，请在书城处理");
  }

  @Override
  public void compensate(String kind, JSONObject result, String owner) {
    Long id = result.getLong("sourceId");
    String action = result.getString("action");
    if (KIND_EXCERPT.equals(kind)) {
      if (excerpts.deleteExcerptByIds(new Long[] {id}, owner) != 1)
        throw new ServiceException("撤销失败，摘录未删除");
      return;
    }
    if ("create".equals(action)) {
      if (books.deleteBooks(new Long[] {id}, owner) != 1)
        throw new ServiceException("撤销失败，书未删除");
      return;
    }
    JSONObject previous = result.getJSONObject("before");
    if (previous == null) throw new ServiceException("缺少修改前的状态，无法撤销");
    if ("progress".equals(action)) {
      Long chapterId = previous.getLong("lastReadChapterId");
      Object time = previous.get("lastReadTime");
      if (bookMapper.restoreReadingProgress(
              id,
              owner,
              chapterId,
              time == null ? null : Timestamp.valueOf(previous.getString("lastReadTime")))
          != 1) throw new ServiceException("撤销失败，阅读进度未恢复");
      return;
    }
    PxBook book = new PxBook();
    book.setId(id);
    book.setTitle(previous.getString("title"));
    book.setAuthor(previous.getString("author"));
    book.setDescription(previous.getString("description"));
    book.setRemark(previous.getString("remark"));
    book.setStatus(previous.getString("status"));
    book.setTargetFinishDate(day(previous.getString("targetFinishDate")));
    book.setUpdateBy(owner);
    if (books.updateBook(book) != 1) throw new ServiceException("撤销失败，书籍信息未恢复");
  }

  private int count(String sql, Long id) {
    Integer value = db.queryForObject(sql, Integer.class, id);
    return value == null ? 0 : value;
  }

  private static void requireOwned(Map<String, Object> row, String owner) {
    if (!owner.equals(row.get("create_by"))) throw new ServiceException("书不存在或无权访问");
  }

  private static String text(String value) {
    return value == null || value.isBlank() ? null : value;
  }

  /** 目标完成日期：空值表示未设置 */
  private static Date day(String value) {
    return text(value) == null ? null : java.sql.Date.valueOf(value.trim());
  }

  /** 快照里的日期列（驱动可能返回 Date / LocalDateTime / 字符串）转 yyyy-MM-dd */
  private static String dayText(Object value) {
    if (value instanceof Date) return new java.sql.Date(((Date) value).getTime()).toString();
    if (value instanceof LocalDate date) return date.toString();
    if (value instanceof LocalDateTime time) return time.toLocalDate().toString();
    return String.valueOf(value).substring(0, 10);
  }

  private static Date toDate(Object value) {
    if (value == null) return null;
    if (value instanceof Date date) return date;
    if (value instanceof LocalDateTime time)
      return Date.from(time.atZone(ZoneId.systemDefault()).toInstant());
    if (value instanceof LocalDate date)
      return Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    return day(String.valueOf(value));
  }

  /** JDBC 的 BIGINT 可能是 Long 或 BigInteger：统一成 Long */
  private static Long number(Object value) {
    return value instanceof Number n ? n.longValue() : null;
  }

  private static Long numberOrNull(Object value) {
    return value == null ? null : number(value);
  }

  private Map<String, Object> bookRow(Long id, boolean lock) {
    Map<String, Object> row = rowOf(KIND, id, lock);
    if (row == null) throw new ServiceException("书不存在或无权访问");
    return row;
  }

  private Map<String, Object> excerptRow(Long id, boolean lock) {
    Map<String, Object> row = rowOf(KIND_EXCERPT, id, lock);
    if (row == null) throw new ServiceException("摘录不存在或无权访问");
    return row;
  }

  private Map<String, Object> rowOf(String kind, Long id, boolean lock) {
    String table = KIND_EXCERPT.equals(kind) ? "px_book_excerpt" : "px_book";
    List<Map<String, Object>> rows =
        db.queryForList("select * from " + table + " where id=?" + (lock ? " for update" : ""), id);
    return rows.isEmpty() ? null : rows.get(0);
  }

  /**
   * 某本书的章节目录（只取编号、序号、名称，不加载正文）：给了序号按序号取，否则按名称包含匹配。
   * 最多返回 51 条，调用方据此判断是否超出展示上限。
   */
  public List<Map<String, Object>> chapters(Long bookId, String owner, Integer chapterNo, String keyword) {
    boolean byNo = chapterNo != null;
    return db.queryForList(
        "select id, chapter_no, chapter_name from px_book_chapter"
            + " where book_id=? and create_by=? and del_flag='0' and "
            + (byNo ? "chapter_no=?" : "chapter_name like concat('%', ?, '%')")
            + " order by chapter_no, id limit 51",
        bookId,
        owner,
        byNo ? chapterNo : keyword);
  }

  /** 章节归属校验：只取 id / book_id，不加载正文 */
  private Map<String, Object> chapter(Long chapterId, String owner, boolean lock) {
    if (chapterId == null) throw new ServiceException("请指定读到的章节");
    List<Map<String, Object>> rows =
        db.queryForList(
            "select id, book_id from px_book_chapter where id=? and create_by=? and del_flag='0'"
                + (lock ? " for update" : ""),
            chapterId,
            owner);
    if (rows.isEmpty()) throw new ServiceException("章节不存在或无权访问");
    return rows.get(0);
  }
}
