package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxBook;
import com.pnkx.life.domain.po.PxBookExcerpt;
import com.pnkx.life.service.IPxBookExcerptService;
import com.pnkx.life.service.IPxBookService;
import com.pnkx.web.service.operation.BookMutationTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReadingManageHandlerTest {
    private static final String OWNER = "1";

    private final AiClient ai = mock(AiClient.class);
    private final IPxBookService bookService = mock(IPxBookService.class);
    private final IPxBookExcerptService excerptService = mock(IPxBookExcerptService.class);
    private final BookMutationTool tool = mock(BookMutationTool.class);
    private final LocalIntentPlanService plans = mock(LocalIntentPlanService.class);
    private final AiPendingActionService pending = mock(AiPendingActionService.class);
    private final ReadingManageHandler handler = new ReadingManageHandler();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(handler, "aiClient", ai);
        ReflectionTestUtils.setField(handler, "bookService", bookService);
        ReflectionTestUtils.setField(handler, "excerptService", excerptService);
        ReflectionTestUtils.setField(handler, "books", tool);
        ReflectionTestUtils.setField(handler, "localPlans", plans);
        ReflectionTestUtils.setField(handler, "pendingActionService", pending);
        doAnswer(invocation -> {
            ((JSONObject) invocation.getArgument(0)).put("operationPlanId", "plan-1");
            return null;
        }).when(plans).prepare(any(), anyString(), anyString());
    }

    private String handle(String json, JSONObject... slots) throws IOException {
        when(ai.chat(anyString(), anyString())).thenReturn(new JSONObject().fluentPut("content", json));
        JSONObject intentData = slots.length == 0 ? new JSONObject() : slots[0];
        intentData.put("requestId", "req-1");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(OWNER);
            assertTrue(handler.handle("问题", intentData, out));
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static PxBook book(long id, String title, String author, String status, int chapters, Integer lastReadNo) {
        PxBook book = new PxBook();
        book.setId(id);
        book.setTitle(title);
        book.setAuthor(author);
        book.setStatus(status);
        book.setChapterCount(chapters);
        book.setLastReadChapterNo(lastReadNo);
        book.setLastReadChapterId(lastReadNo == null ? null : 100L + lastReadNo);
        book.setLastReadChapterName(lastReadNo == null ? null : "第" + lastReadNo + "章 黑暗森林");
        book.setCreateBy(OWNER);
        return book;
    }

    private static PxBook santi() {
        return book(12, "三体", "刘慈欣", "reading", 20, 9);
    }

    private static Map<String, Object> chapter(long id, int no, String name) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("chapter_no", no);
        row.put("chapter_name", name);
        return row;
    }

    /** 最近一次为该工具生成的草稿 */
    private JSONObject lastDraft(String code, String title) {
        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans, atLeastOnce()).prepare(draft.capture(), eq(code), eq(title));
        verify(pending, atLeastOnce()).save(eq("req-1"), eq("reading_manage"), any());
        return draft.getAllValues().get(draft.getAllValues().size() - 1);
    }

    @Test
    void queryListsBooksWithReadingProgress() throws IOException {
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of(
                santi(),
                book(13, "活着", null, "shelved", 0, null),
                book(14, "百年孤独", "马尔克斯", "reading", 30, null)));

        String output = handle("{\"action\":\"query\",\"keyword\":\"三\"}");

        assertTrue(output.contains("**我的书单**（共 3 本）"));
        assertTrue(output.contains("- #12 三体 · 刘慈欣 · 在读 · 已读到第9章（共20章，约45%）"));
        assertTrue(output.contains("- #13 活着 · 书架 · 还没有章节"));
        assertTrue(output.contains("- #14 百年孤独 · 马尔克斯 · 在读 · 还没开始读（共30章）"));
        ArgumentCaptor<PxBook> query = ArgumentCaptor.forClass(PxBook.class);
        verify(bookService).selectBookList(query.capture());
        assertEquals(OWNER, query.getValue().getCreateBy());
        assertEquals("三", query.getValue().getTitle());
        verifyNoInteractions(plans);

        String finished = handle("{\"action\":\"query\",\"status\":\"finished\"}");
        assertTrue(finished.contains("**我的已读完的书**"));
        verify(bookService, times(2)).selectBookList(query.capture());
        assertEquals("finished", query.getValue().getStatus());
    }

    @Test
    void emptyQueryTellsHowToAddABook() throws IOException {
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of());
        assertTrue(handle("{\"action\":\"query\"}").contains("书单里还没有匹配的书"));
        assertTrue(handle("{\"action\":\"query\",\"status\":\"finished\"}").contains("没有已读完的书"));
    }

    @Test
    void progressIsResolvedByOrdinalOrName() throws IOException {
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of(santi()));
        when(tool.chapters(12L, OWNER, 10, null)).thenReturn(List.of(chapter(110, 10, "第十章 黑暗森林")));

        String output = handle("{\"action\":\"update_progress\",\"title\":\"三体\",\"chapter\":\"读到第10章了\"}");

        // 解析模型原样带回用户的话：也能从“第10章”识别出序号
        JSONObject draft = lastDraft("book.progress", "更新阅读进度");
        assertEquals(12L, draft.getLong("bookId"));
        assertEquals(110L, draft.getLong("chapterId"));
        assertEquals("三体", draft.getString("title"));
        assertTrue(output.contains("**阅读进度草稿（确认后更新）**"));
        assertTrue(output.contains("第9章「第9章 黑暗森林」 → 第10章「第十章 黑暗森林」"));
        assertTrue(output.contains("[PENDING_CONFIRM]"));

        // 按章节名：去掉“第三章”这类前缀后按包含匹配
        Map<String, Object> named = chapter(111, 11, "第三章 面壁者");
        when(tool.chapters(12L, OWNER, null, "面壁者")).thenReturn(List.of(named));
        when(bookService.selectBookById(12L, OWNER)).thenReturn(santi());
        handle("{\"action\":\"update_progress\",\"bookId\":12,\"chapter\":\"第三章 面壁者\"}");
        assertEquals(111L, lastDraft("book.progress", "更新阅读进度").getLong("chapterId"));
    }

    @Test
    void progressAsksWhenTheChapterIsAmbiguousMissingOrAlreadyCurrent() throws IOException {
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of(santi()));

        when(tool.chapters(12L, OWNER, 10, null)).thenReturn(List.of(
                chapter(110, 10, "第十章 黑暗森林"), chapter(210, 10, "第十章 黑暗森林（修订）")));
        assertTrue(handle("{\"action\":\"update_progress\",\"title\":\"三体\",\"chapter\":\"10\"}")
                .contains("找到多个匹配的章节"));
        // 名称完全相等的那一章优先
        when(tool.chapters(12L, OWNER, null, "黑暗森林")).thenReturn(List.of(
                chapter(110, 10, "第十章 黑暗森林"), chapter(130, 13, "黑暗森林")));
        handle("{\"action\":\"update_progress\",\"title\":\"三体\",\"chapter\":\"黑暗森林\"}");
        assertEquals(130L, lastDraft("book.progress", "更新阅读进度").getLong("chapterId"));

        when(tool.chapters(12L, OWNER, 99, null)).thenReturn(List.of());
        assertTrue(handle("{\"action\":\"update_progress\",\"title\":\"三体\",\"chapter\":\"第99章\"}")
                .contains("《三体》没有第 99 章（共 20 章）"));

        when(tool.chapters(12L, OWNER, null, "不存在的章节")).thenReturn(List.of());
        String missing = handle("{\"action\":\"update_progress\",\"title\":\"三体\",\"chapter\":\"不存在的章节\"}");
        assertTrue(missing.contains("没有找到章节「不存在的章节」"), missing);

        when(tool.chapters(12L, OWNER, 9, null)).thenReturn(List.of(chapter(109, 9, "第9章 黑暗森林")));
        assertTrue(handle("{\"action\":\"update_progress\",\"title\":\"三体\",\"chapter\":\"第9章\"}")
                .contains("已经记在第9章"));

        // 没说读到哪：只告知当前进度
        assertTrue(handle("{\"action\":\"update_progress\",\"title\":\"三体\"}").contains("已读到第9章（共20章，约45%）"));
        verify(plans, times(1)).prepare(any(), anyString(), anyString());
    }

    @Test
    void addBookBuildsADraftAndSkipsBooksAlreadyInTheList() throws IOException {
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of());

        String output = handle("{\"action\":\"add_book\",\"title\":\"《三体》\",\"author\":\"刘慈欣\","
                + "\"status\":\"finished\",\"targetFinishDate\":\"" + YearMonth.now().plusMonths(3) + "\"}");

        JSONObject draft = lastDraft("book.create", "添加书籍");
        assertEquals("三体", draft.getString("title"));
        assertEquals("刘慈欣", draft.getString("author"));
        assertEquals("finished", draft.getString("status"));
        // 只给到月份：目标日期取当月最后一天
        assertEquals(YearMonth.now().plusMonths(3).atEndOfMonth().toString(), draft.getString("targetFinishDate"));
        assertTrue(output.contains("**书籍草稿（确认后加入书单）**"));
        assertTrue(output.contains("- 状态：已读完"));

        // 缺省是在读；没有目标日期时不带该字段
        handle("{\"action\":\"add_book\",\"title\":\"活着\"}");
        JSONObject minimal = lastDraft("book.create", "添加书籍");
        assertEquals("reading", minimal.getString("status"));
        assertFalse(minimal.containsKey("targetFinishDate"));
        assertFalse(minimal.containsKey("author"));

        // 已在书单里：不重复添加
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of(santi()));
        String duplicate = handle("{\"action\":\"add_book\",\"title\":\"三体\"}");
        assertTrue(duplicate.contains("《三体》已经在书单里了"));
        assertTrue(duplicate.contains("#12 三体"));
        // 同名但作者不同：视为另一本书，照常生成草稿
        handle("{\"action\":\"add_book\",\"title\":\"三体\",\"author\":\"别人\"}");
        assertEquals("别人", lastDraft("book.create", "添加书籍").getString("author"));

        assertTrue(handle("{\"action\":\"add_book\"}").contains("请说明书名"));
        assertTrue(handle("{\"action\":\"add_book\",\"title\":\"活着\",\"targetFinishDate\":\"2020-01-01\"}")
                .contains("已经过去了"));
        assertTrue(handle("{\"action\":\"add_book\",\"title\":\"活着\",\"status\":\"burned\"}").contains("阅读状态只能是"));
        // 过去的日期、无法识别的状态都只是反问，不生成草稿
        verify(plans, times(3)).prepare(any(), anyString(), anyString());
    }

    @Test
    void updateStatusChangesOnlyWhatDiffers() throws IOException {
        PxBook current = santi();
        current.setTargetFinishDate(java.sql.Date.valueOf("2027-03-31"));
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of(current));
        when(bookService.selectBookById(12L, OWNER)).thenReturn(current);

        handle("{\"action\":\"update_status\",\"title\":\"三体\",\"status\":\"读完\"}");
        JSONObject draft = lastDraft("book.update", "更新阅读状态");
        assertEquals(12L, draft.getLong("bookId"));
        assertEquals("finished", draft.getString("status"));
        assertFalse(draft.containsKey("targetFinishDate"));

        String output = handle("{\"action\":\"update_status\",\"bookId\":12,\"targetFinishDate\":\"2028-01-15\"}");
        JSONObject targetOnly = lastDraft("book.update", "更新阅读状态");
        assertEquals("2028-01-15", targetOnly.getString("targetFinishDate"));
        assertFalse(targetOnly.containsKey("status"));
        assertTrue(output.contains("- 目标完成：2027-03-31 → 2028-01-15"));

        assertTrue(handle("{\"action\":\"update_status\",\"bookId\":12,\"status\":\"在读\"}").contains("不需要修改"));
        assertTrue(handle("{\"action\":\"update_status\",\"bookId\":12}").contains("请说明要把《三体》改成什么状态"));
        verify(plans, times(2)).prepare(any(), anyString(), anyString());
    }

    @Test
    void addExcerptBuildsADraftAndEnforcesTheLengthLimit() throws IOException {
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of(santi()));

        String output = handle("{\"action\":\"add_excerpt\",\"title\":\"三体\",\"content\":\"给岁月以文明\","
                + "\"chapter\":\"第一章\",\"note\":\"很触动\"}");

        JSONObject draft = lastDraft("book.excerpt.create", "添加摘录");
        assertEquals(12L, draft.getLong("bookId"));
        assertEquals("给岁月以文明", draft.getString("content"));
        assertEquals("第一章", draft.getString("chapterRef"));
        assertEquals("很触动", draft.getString("note"));
        assertTrue(output.contains("**摘录草稿（确认后保存）**"));
        assertTrue(output.contains("- 摘录：「给岁月以文明」"));

        assertTrue(handle("{\"action\":\"add_excerpt\",\"title\":\"三体\",\"content\":\""
                + "字".repeat(2001) + "\"}").contains("摘录最多 2000 字，这段有 2001 字"));
        assertTrue(handle("{\"action\":\"add_excerpt\",\"title\":\"三体\"}").contains("请告诉我摘录的原文"));
        verify(plans, times(1)).prepare(any(), anyString(), anyString());
    }

    @Test
    void listExcerptsGroupsByBookOrKeyword() throws IOException {
        PxBookExcerpt excerpt = new PxBookExcerpt();
        excerpt.setId(31L);
        excerpt.setBookId(12L);
        excerpt.setBookTitle("三体");
        excerpt.setContent("给岁月以文明，而不是给文明以岁月");
        excerpt.setChapterRef("第一章 疯狂年代");
        excerpt.setNote("很触动");
        excerpt.setCreateTime(new Date(Timestamp.valueOf("2026-12-01 22:00:00").getTime()));
        when(excerptService.selectExcerptList(any(PxBookExcerpt.class))).thenReturn(List.of(excerpt));

        String output = handle("{\"action\":\"list_excerpts\",\"keyword\":\"岁月\"}");
        assertTrue(output.contains("**读书摘录**（共 1 条）"));
        assertTrue(output.contains("- 《三体》「给岁月以文明，而不是给文明以岁月」 · 第一章 疯狂年代 · 感想：很触动 · 12-01"));
        ArgumentCaptor<PxBookExcerpt> query = ArgumentCaptor.forClass(PxBookExcerpt.class);
        verify(excerptService).selectExcerptList(query.capture());
        assertEquals(OWNER, query.getValue().getCreateBy());
        assertEquals("岁月", query.getValue().getContent());

        // 按书名查某本书的摘录
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of(santi()));
        handle("{\"action\":\"list_excerpts\",\"title\":\"三体\"}");
        verify(excerptService, times(2)).selectExcerptList(query.capture());
        assertEquals(12L, query.getValue().getBookId());

        when(excerptService.selectExcerptList(any(PxBookExcerpt.class))).thenReturn(List.of());
        assertTrue(handle("{\"action\":\"list_excerpts\",\"title\":\"三体\"}").contains("这本书还没有摘录"));
        assertTrue(handle("{\"action\":\"list_excerpts\",\"keyword\":\"岁月\"}").contains("没有找到包含“岁月”的摘录"));
        verifyNoInteractions(plans);
    }

    @Test
    void locateBookListsCandidatesWhenSeveralMatch() throws IOException {
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of(
                santi(), book(15, "三体", "别人", "reading", 25, null)));

        String output = handle("{\"action\":\"update_status\",\"title\":\"三体\",\"status\":\"finished\"}");
        assertTrue(output.contains("找到多本匹配的书"));
        assertTrue(output.contains("- #12 三体"));
        assertTrue(output.contains("- #15 三体 · 别人"));
        verifyNoInteractions(plans);

        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of());
        assertTrue(handle("{\"action\":\"update_status\",\"title\":\"三体\",\"status\":\"finished\"}")
                .contains("书单里没有找到《三体》"));
        assertTrue(handle("{\"action\":\"update_status\",\"status\":\"finished\"}").contains("请说明是哪本书"));

        when(bookService.selectBookById(99L, OWNER)).thenReturn(null);
        assertTrue(handle("{\"action\":\"update_status\",\"bookId\":99,\"status\":\"finished\"}").contains("书不存在或无权访问"));
    }

    @Test
    void slotsFromIntentDetectionAreUsedWhenTheParserReturnsNothingUsable() throws IOException {
        when(ai.chat(anyString(), anyString())).thenReturn(new JSONObject().fluentPut("content", "不是 JSON"));
        when(bookService.selectBookList(any(PxBook.class))).thenReturn(List.of(santi()));

        String output = handle("不是 JSON", new JSONObject().fluentPut("action", "query"));

        assertTrue(output.contains("#12 三体"));
        // 书名号里的才算书名，外面的是用户的话
        assertTrue(handle("不是 JSON", new JSONObject().fluentPut("action", "list_excerpts")
                .fluentPut("title", "帮我看看《三体》的摘录")).contains("这本书还没有摘录"));
        assertTrue(handle("不是 JSON", new JSONObject()).contains("未能解析阅读操作"));
        assertTrue(handle("{\"action\":\"convert\"}").contains("请说明具体要做什么"));
        assertTrue(handle("{\"action\":\"unsupported\"}").contains("把网页转成书单条目"));
    }

    @Test
    void progressTextClampsThePercentageAndLabelsFollowThePages() {
        assertEquals("已读到第9章（共20章，约45%）", ReadingManageHandler.progressText(santi()));
        PxBook odd = book(1, "x", null, "reading", 5, 8);
        assertEquals("已读到第5章（共5章，约100%）", ReadingManageHandler.progressText(odd));
        assertEquals("还没开始读（共20章）", ReadingManageHandler.progressText(book(1, "x", null, "reading", 20, null)));
        assertEquals("还没有章节", ReadingManageHandler.progressText(book(1, "x", null, "reading", 0, null)));
        assertEquals("已读完", BookMutationTool.statusLabel("finished"));
        assertEquals("书架", BookMutationTool.statusLabel("shelved"));
        assertEquals("reading_manage", new ReadingManageHandler().intentName());
    }

    @Test
    void promptDescriptionDeclaresSlotsAndBoundaries() {
        String description = new ReadingManageHandler().promptDescription();
        for (String action : List.of("add_book", "update_status", "update_progress", "add_excerpt", "query", "list_excerpts")) {
            assertTrue(description.contains(action), action);
        }
        assertTrue(description.contains("web_to_content"));
        assertTrue(description.contains("content_publish"));
        assertTrue(description.contains("确认"));
    }

    @Test
    void confirmDelegatesToThePlanService() throws IOException {
        JSONObject draft = new JSONObject().fluentPut("operationPlanId", "plan-1");
        when(plans.confirm(eq(draft), any())).thenReturn(true);
        assertTrue(handler.confirm(draft, new ByteArrayOutputStream()));
        verify(plans).confirm(eq(draft), any());
    }
}
