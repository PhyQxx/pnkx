package com.pnkx.web.service.operation;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxBook;
import com.pnkx.life.domain.po.PxBookExcerpt;
import com.pnkx.life.mapper.PxBookMapper;
import com.pnkx.life.service.IPxBookExcerptService;
import com.pnkx.life.service.IPxBookService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BookMutationToolTest {
    private static final String OWNER = "1";
    private static final String BOOK = "from px_book where id=?";

    JdbcTemplate db = mock(JdbcTemplate.class);
    IPxBookService books = mock(IPxBookService.class);
    IPxBookExcerptService excerpts = mock(IPxBookExcerptService.class);
    PxBookMapper mapper = mock(PxBookMapper.class);
    BookMutationTool tool = new BookMutationTool(db, books, excerpts, mapper);

    /** px_book 的一行：在读《三体》，读到第 5 章，目标 2027-03-31 */
    private static Map<String, Object> book(String owner, String status, long lastReadChapterId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 12L);
        row.put("client_uuid", null);
        row.put("title", "三体");
        row.put("author", "刘慈欣");
        row.put("description", "地球往事");
        row.put("status", status);
        row.put("del_flag", "0");
        row.put("last_read_chapter_id", lastReadChapterId == 0 ? null : lastReadChapterId);
        row.put("last_read_time", lastReadChapterId == 0 ? null : Timestamp.valueOf("2026-12-01 22:10:00"));
        row.put("target_finish_date", java.sql.Date.valueOf("2027-03-31"));
        row.put("create_by", owner);
        row.put("create_time", Timestamp.valueOf("2026-11-01 09:00:00"));
        row.put("update_by", "1");
        row.put("update_time", Timestamp.valueOf("2026-12-01 22:10:05"));
        row.put("remark", null);
        return row;
    }

    private AtomicReference<Map<String, Object>> stored(Map<String, Object> initial) {
        AtomicReference<Map<String, Object>> ref = new AtomicReference<>(initial);
        when(db.queryForList(contains(BOOK), any(Object[].class))).thenAnswer(invocation ->
                ref.get() == null ? List.of() : List.of(ref.get()));
        return ref;
    }

    private static Map<String, Object> excerptRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 31L);
        row.put("book_id", 12L);
        row.put("content", "给岁月以文明");
        row.put("chapter_ref", "第一章");
        row.put("note", "共鸣");
        row.put("del_flag", "0");
        row.put("create_by", OWNER);
        row.put("create_time", Timestamp.valueOf("2026-12-01 22:00:00"));
        return row;
    }

    /** 第 7 章属于第 12 本书 */
    private void chapter(long id, long bookId) {
        Map<String, Object> chapter = new LinkedHashMap<>();
        chapter.put("id", id);
        chapter.put("book_id", bookId);
        when(db.queryForList(contains("from px_book_chapter where id=?"), any(Object[].class)))
                .thenReturn(List.of(chapter));
    }

    private void counts(int chapters, int excerptsOfBook) {
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenAnswer(invocation ->
                ((String) invocation.getArgument(0)).contains("px_book_chapter") ? chapters : excerptsOfBook);
    }

    private static JSONObject target(long bookId) {
        return new JSONObject().fluentPut("bookId", bookId);
    }

    @Test
    void createNormalizesFieldsAndSavesAnOwnedBook() {
        assertThrows(ServiceException.class, () -> tool.validate("book.create", target(0).fluentPut("title", " "), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("book.create", target(0).fluentPut("title", "字".repeat(201)), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("book.create", target(0).fluentPut("title", "三体").fluentPut("author", "字".repeat(101)), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("book.create", target(0).fluentPut("title", "三体").fluentPut("status", "reading2"), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("book.create", target(0).fluentPut("title", "三体").fluentPut("targetFinishDate", "2027-02-30"), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("book.create", target(0).fluentPut("title", "三体").fluentPut("targetFinishDate", "明年3月"), OWNER, false));

        JSONObject input = target(0).fluentPut("title", " 三体 ").fluentPut("author", " 刘慈欣 ").fluentPut("status", " FINISHED ")
                .fluentPut("targetFinishDate", "2027-03-31").fluentPut("remark", "来源：example.com");
        tool.validate("book.create", input, OWNER, false);
        assertEquals("三体", input.getString("title"));
        assertEquals("刘慈欣", input.getString("author"));
        assertEquals("finished", input.getString("status"));

        doAnswer(invocation -> {
            ((PxBook) invocation.getArgument(0)).setId(12L);
            return 1;
        }).when(books).insertBook(any(PxBook.class));
        stored(book(OWNER, "finished", 0));
        JSONObject result = tool.run("book.create", input, "key-1", OWNER);

        ArgumentCaptor<PxBook> saved = ArgumentCaptor.forClass(PxBook.class);
        verify(books).insertBook(saved.capture());
        assertEquals(OWNER, saved.getValue().getCreateBy());
        assertEquals("plan:key-1", saved.getValue().getClientUuid());
        assertEquals("2027-03-31", saved.getValue().getTargetFinishDate().toString());
        assertEquals("book", result.getString("sourceType"));
        assertEquals(12L, result.getLong("sourceId"));
        assertEquals("create", result.getString("action"));
        assertNotNull(result.getString("afterHash"));

        // 缺省状态是在读；没给作者、简介时存空值而不是 "null"
        JSONObject minimal = target(0).fluentPut("title", "活着");
        tool.validate("book.create", minimal, OWNER, false);
        assertEquals("reading", minimal.getString("status"));
        assertEquals("", minimal.getString("author"));
    }

    @Test
    void updateBindsThePreviewedStateAndOnlyTouchesGivenFields() {
        AtomicReference<Map<String, Object>> ref = stored(book(OWNER, "reading", 5));
        JSONObject input = target(12).fluentPut("status", "finished");

        // 什么都没给、别人（上一步）已经把书改成读完：都不能执行
        assertThrows(ServiceException.class, () -> tool.validate("book.update", target(12), OWNER, false));
        tool.validate("book.update", input, OWNER, false);
        assertNotNull(input.getString("bookHash"));
        assertEquals("reading", ref.get().get("status"));

        when(books.updateBook(any(PxBook.class))).thenReturn(1);
        tool.run("book.update", input, "key-2", OWNER);

        // updateBook 会写全部可编辑列：未传的书名、作者、简介、目标日期必须原样带回
        ArgumentCaptor<PxBook> saved = ArgumentCaptor.forClass(PxBook.class);
        verify(books).updateBook(saved.capture());
        assertEquals("三体", saved.getValue().getTitle());
        assertEquals("刘慈欣", saved.getValue().getAuthor());
        assertEquals("地球往事", saved.getValue().getDescription());
        assertEquals("finished", saved.getValue().getStatus());
        assertEquals("2027-03-31", saved.getValue().getTargetFinishDate().toString());
        assertEquals(OWNER, saved.getValue().getUpdateBy());
    }

    @Test
    void updateRejectsOtherOwnersDeletedBooksAndStaleDrafts() {
        stored(book("2", "reading", 5));
        assertThrows(ServiceException.class, () -> tool.validate("book.update", target(12).fluentPut("status", "finished"), OWNER, false));

        Map<String, Object> deleted = book(OWNER, "reading", 5);
        deleted.put("del_flag", "1");
        stored(deleted);
        assertThrows(ServiceException.class, () -> tool.validate("book.update", target(12).fluentPut("status", "finished"), OWNER, false));

        AtomicReference<Map<String, Object>> ref = stored(book(OWNER, "reading", 5));
        JSONObject input = target(12).fluentPut("title", "三体（新版）");
        tool.validate("book.update", input, OWNER, false);
        // 预览后用户读了下一章：草稿失效
        ref.set(book(OWNER, "reading", 6));
        assertThrows(ServiceException.class, () -> tool.validate("book.update", input, OWNER, true));
        // 只是重新保存了同一条记录（更新人/时间变化）不算变化
        Map<String, Object> touched = book(OWNER, "reading", 5);
        touched.put("update_by", "9");
        touched.put("update_time", Timestamp.valueOf("2026-12-02 08:00:00"));
        ref.set(touched);
        tool.validate("book.update", input, OWNER, true);
    }

    @Test
    void updateCanClearOptionalFieldsAndChangeTheTargetDate() {
        stored(book(OWNER, "reading", 5));
        JSONObject input = target(12).fluentPut("author", "").fluentPut("description", "新的简介")
                .fluentPut("targetFinishDate", "2028-01-15");
        tool.validate("book.update", input, OWNER, false);
        when(books.updateBook(any(PxBook.class))).thenReturn(1);
        JSONObject result = tool.run("book.update", input, "key-3", OWNER);

        ArgumentCaptor<PxBook> saved = ArgumentCaptor.forClass(PxBook.class);
        verify(books).updateBook(saved.capture());
        assertNull(saved.getValue().getAuthor());
        assertEquals("新的简介", saved.getValue().getDescription());
        assertEquals("2028-01-15", saved.getValue().getTargetFinishDate().toString());
        // 状态未传时保持原值，不会被置空
        assertEquals("reading", saved.getValue().getStatus());
        JSONObject before = result.getJSONObject("before");
        assertEquals("刘慈欣", before.getString("author"));
        assertEquals("2027-03-31", before.getString("targetFinishDate"));
        assertEquals("reading", before.getString("status"));
    }

    @Test
    void progressRequiresAChapterOfThisBookThatIsNotTheCurrentOne() {
        stored(book(OWNER, "reading", 5));
        assertThrows(ServiceException.class, () -> tool.validate("book.progress", target(12), OWNER, false));

        chapter(7, 13);
        assertThrows(ServiceException.class, () -> tool.validate("book.progress", target(12).fluentPut("chapterId", 7), OWNER, false));

        when(db.queryForList(contains("from px_book_chapter where id=?"), any(Object[].class))).thenReturn(List.of());
        assertThrows(ServiceException.class, () -> tool.validate("book.progress", target(12).fluentPut("chapterId", 7), OWNER, false));

        chapter(5, 12);
        assertThrows(ServiceException.class, () -> tool.validate("book.progress", target(12).fluentPut("chapterId", 5), OWNER, false));

        chapter(7, 12);
        JSONObject input = target(12).fluentPut("chapterId", 7);
        tool.validate("book.progress", input, OWNER, false);
        when(books.updateReadingProgress(7L, OWNER)).thenReturn(1);
        JSONObject result = tool.run("book.progress", input, "key-4", OWNER);

        assertEquals("progress", result.getString("action"));
        assertEquals(7L, result.getLong("chapterId"));
        assertEquals(5L, result.getJSONObject("before").getLong("lastReadChapterId"));
        assertEquals("2026-12-01 22:10:00", result.getJSONObject("before").getString("lastReadTime"));
    }

    @Test
    void excerptChecksLengthsAndOnlyNeedsAnOwnedLiveBook() {
        stored(book(OWNER, "reading", 0));
        assertThrows(ServiceException.class, () -> tool.validate("book.excerpt.create", target(12).fluentPut("content", " "), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("book.excerpt.create", target(12).fluentPut("content", "字".repeat(2001)), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("book.excerpt.create", target(12).fluentPut("content", "给岁月以文明").fluentPut("chapterRef", "字".repeat(101)), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("book.excerpt.create", target(12).fluentPut("content", "给岁月以文明").fluentPut("note", "字".repeat(501)), OWNER, false));

        JSONObject input = target(12).fluentPut("content", " 给岁月以文明 ").fluentPut("chapterRef", " 第一章 ").fluentPut("note", "共鸣");
        tool.validate("book.excerpt.create", input, OWNER, false);
        assertEquals("给岁月以文明", input.getString("content"));
        assertEquals("第一章", input.getString("chapterRef"));
        // A4 父行锁定：摘录挂在本计划看到的那本书上，校验时注入父书指纹；保存仍是追加一行
        assertTrue(input.containsKey("bookHash"));

        doAnswer(invocation -> {
            ((PxBookExcerpt) invocation.getArgument(0)).setId(31L);
            return 1;
        }).when(excerpts).insertExcerpt(any(PxBookExcerpt.class));
        when(db.queryForList(contains("from px_book_excerpt where id=?"), any(Object[].class)))
                .thenReturn(List.of(excerptRow()));
        JSONObject result = tool.run("book.excerpt.create", input, "key-5", OWNER);

        ArgumentCaptor<PxBookExcerpt> saved = ArgumentCaptor.forClass(PxBookExcerpt.class);
        verify(excerpts).insertExcerpt(saved.capture());
        assertEquals(12L, saved.getValue().getBookId());
        assertEquals(OWNER, saved.getValue().getCreateBy());
        assertEquals("book_excerpt", result.getString("sourceType"));
        assertEquals(31L, result.getLong("sourceId"));
        assertEquals(12L, result.getLong("bookId"));
    }

    @Test
    void compensationUndoesUpdateAndProgressFromTheStoredSnapshot() {
        AtomicReference<Map<String, Object>> ref = stored(book(OWNER, "reading", 5));
        // 保存后数据库里是执行后的状态
        when(books.updateBook(any(PxBook.class))).thenAnswer(invocation -> {
            PxBook saved = invocation.getArgument(0);
            Map<String, Object> changed = book(OWNER, saved.getStatus(), 5);
            changed.put("title", saved.getTitle());
            ref.set(changed);
            return 1;
        });
        JSONObject update = target(12).fluentPut("status", "finished");
        tool.validate("book.update", update, OWNER, false);
        JSONObject updateResult = tool.run("book.update", update, "key-6", OWNER);

        tool.checkCompensation("book", updateResult, OWNER, true);
        // 执行后又被改过：不能覆盖
        ref.set(book(OWNER, "shelved", 5));
        assertThrows(ServiceException.class, () -> tool.checkCompensation("book", updateResult, OWNER, false));
        ref.set(book(OWNER, "finished", 5));
        tool.compensate("book", updateResult, OWNER);

        ArgumentCaptor<PxBook> restored = ArgumentCaptor.forClass(PxBook.class);
        verify(books, times(2)).updateBook(restored.capture());
        assertEquals("reading", restored.getValue().getStatus());
        assertEquals("2027-03-31", restored.getValue().getTargetFinishDate().toString());

        // 进度：从第 5 章记到第 7 章，撤销时把指针写回第 5 章与原时间
        ref.set(book(OWNER, "reading", 5));
        chapter(7, 12);
        JSONObject progress = target(12).fluentPut("chapterId", 7);
        tool.validate("book.progress", progress, OWNER, false);
        when(books.updateReadingProgress(7L, OWNER)).thenAnswer(invocation -> {
            Map<String, Object> moved = book(OWNER, "reading", 7);
            moved.put("last_read_time", Timestamp.valueOf("2026-12-04 21:30:00"));
            ref.set(moved);
            return 1;
        });
        JSONObject progressResult = tool.run("book.progress", progress, "key-7", OWNER);
        assertEquals(5L, progressResult.getJSONObject("before").getLong("lastReadChapterId"));
        tool.checkCompensation("book", progressResult, OWNER, true);
        when(mapper.restoreReadingProgress(12L, OWNER, 5L, Timestamp.valueOf("2026-12-01 22:10:00"))).thenReturn(1);
        tool.compensate("book", progressResult, OWNER);
        verify(mapper).restoreReadingProgress(12L, OWNER, 5L, Timestamp.valueOf("2026-12-01 22:10:00"));
    }

    @Test
    void compensationRemovesACreatedBookOnlyWhileItIsStillEmpty() {
        AtomicReference<Map<String, Object>> ref = stored(book(OWNER, "reading", 0));
        JSONObject input = target(0).fluentPut("title", "三体");
        tool.validate("book.create", input, OWNER, false);
        doAnswer(invocation -> {
            ((PxBook) invocation.getArgument(0)).setId(12L);
            return 1;
        }).when(books).insertBook(any(PxBook.class));
        JSONObject result = tool.run("book.create", input, "key-8", OWNER);

        counts(0, 0);
        when(books.deleteBooks(any(), eq(OWNER))).thenReturn(1);
        tool.checkCompensation("book", result, OWNER, true);
        tool.compensate("book", result, OWNER);
        verify(books).deleteBooks(new Long[]{12L}, OWNER);

        // 之后导入了章节或添加了摘录：撤销会连带删除，只能在书城处理
        counts(3, 0);
        assertThrows(ServiceException.class, () -> tool.checkCompensation("book", result, OWNER, false));
        counts(0, 1);
        assertThrows(ServiceException.class, () -> tool.checkCompensation("book", result, OWNER, false));

        // 书已被删除或属于他人
        ref.set(null);
        assertThrows(ServiceException.class, () -> tool.checkCompensation("book", result, OWNER, false));
    }

    @Test
    void excerptCompensationChecksOwnerAndStateThenDeletes() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 31L);
        row.put("book_id", 12L);
        row.put("content", "给岁月以文明");
        row.put("chapter_ref", null);
        row.put("note", null);
        row.put("del_flag", "0");
        row.put("create_by", OWNER);
        row.put("create_time", Timestamp.valueOf("2026-12-01 22:00:00"));
        AtomicReference<Map<String, Object>> ref = new AtomicReference<>(row);
        when(db.queryForList(contains("from px_book_excerpt where id=?"), any(Object[].class)))
                .thenAnswer(invocation -> List.of(ref.get()));

        JSONObject result = new JSONObject().fluentPut("sourceType", "book_excerpt").fluentPut("sourceId", 31L)
                .fluentPut("action", "create").fluentPut("afterHash", RowSnapshots.fingerprint(row));
        row.put("create_by", "2");
        assertThrows(ServiceException.class, () -> tool.checkCompensation("book_excerpt", result, OWNER, false));
        row.put("create_by", OWNER);
        row.put("note", "后来补的感想");
        assertThrows(ServiceException.class, () -> tool.checkCompensation("book_excerpt", result, OWNER, false));
        row.put("note", null);

        when(excerpts.deleteExcerptByIds(any(), eq(OWNER))).thenReturn(1);
        tool.checkCompensation("book_excerpt", result, OWNER, true);
        tool.compensate("book_excerpt", result, OWNER);
        verify(excerpts).deleteExcerptByIds(new Long[]{31L}, OWNER);
    }

    @Test
    void chapterDirectoryQueriesByNumberOrNameWithoutLoadingContent() {
        tool.chapters(12L, OWNER, 10, null);
        verify(db).queryForList(contains("chapter_no=?"), eq(12L), eq(OWNER), eq(10));
        tool.chapters(12L, OWNER, null, "黑暗森林");
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(db).queryForList(sql.capture(), eq(12L), eq(OWNER), eq("黑暗森林"));
        assertTrue(sql.getValue().contains("chapter_name like"));
        assertTrue(sql.getValue().startsWith("select id, chapter_no, chapter_name"));
        assertTrue(sql.getValue().contains("limit 51"));
    }

    @Test
    void statusLabelsFollowTheBookPages() {
        assertEquals("在读", BookMutationTool.statusLabel("reading"));
        assertEquals("已读完", BookMutationTool.statusLabel("finished"));
        assertEquals("书架", BookMutationTool.statusLabel("shelved"));
        assertEquals("在读", BookMutationTool.statusLabel(null));
    }
}
