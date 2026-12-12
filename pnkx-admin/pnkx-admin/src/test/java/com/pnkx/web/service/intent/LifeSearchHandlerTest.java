package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.web.service.search.GlobalSearchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LifeSearchHandlerTest {
    private final AiClient ai = mock(AiClient.class);
    private final GlobalSearchService searchService = mock(GlobalSearchService.class);
    private final LifeSearchHandler handler = new LifeSearchHandler();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(handler, "aiClient", ai);
        ReflectionTestUtils.setField(handler, "searchService", searchService);
    }

    private String handle(JSONObject slots) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(handler.handle("问题", slots, out));
        return out.toString(StandardCharsets.UTF_8);
    }

    private static JSONObject item(String type, long id, String title, String subtitle) {
        return new JSONObject().fluentPut("type", type).fluentPut("id", id).fluentPut("title", title)
                .fluentPut("subtitle", subtitle).fluentPut("createdAt", "2026-11-20 10:00:00");
    }

    @Test
    void groupsResultsByModuleAndCapsEachGroupAtThree() throws IOException {
        when(searchService.search(eq("丽江"), isNull(), isNull(), isNull(), isNull())).thenReturn(List.of(
                item("book", 1L, "云南游记", "作者"),
                item("diary", 2L, "丽江古城", "晴"),
                item("diary", 3L, "束河古镇", "雨"),
                item("diary", 4L, "玉龙雪山", "雪"),
                item("diary", 5L, "拉市海", "风"),
                item("note", 6L, "丽江攻略", null)));

        String output = handle(new JSONObject().fluentPut("keyword", "丽江"));

        assertTrue(output.contains("data:**搜索「丽江」的结果**（共 6 条）"));
        // 日记组先于书籍组展示，且只列前三条
        assertTrue(output.indexOf("**日记**（4）") < output.indexOf("**书**（1）"));
        assertTrue(output.contains("- 丽江古城 · 晴 · 2026-11-20"));
        assertTrue(output.contains("- 束河古镇"));
        assertTrue(output.contains("- 玉龙雪山"));
        assertFalse(output.contains("拉市海"));
        assertTrue(output.contains("仅显示前 3 条"));
        assertTrue(output.contains("- 丽江攻略 · 2026-11-20"));
        assertTrue(output.contains("- 云南游记"));
        verify(searchService).search("丽江", null, null, null, null);
        // 有结果时才追加一句小结；意图已给出关键词，不再为提取关键词调用模型
        verify(ai, times(1)).chat(contains("一句话概括"), anyString());
    }

    @Test
    void limitedTypeIsPassedThroughAndUnknownTypeMeansEverything() throws IOException {
        when(searchService.search(any(), any(), any(), any(), any())).thenReturn(List.of());
        assertTrue(handler.handle("问题", new JSONObject().fluentPut("keyword", "粥").fluentPut("type", "recipe"),
                new ByteArrayOutputStream()));
        verify(searchService).search("粥", "recipe", null, null, null);

        assertEquals(null, LifeSearchHandler.normalizeType("all"));
        assertEquals(null, LifeSearchHandler.normalizeType("unknown"));
        assertEquals(null, LifeSearchHandler.normalizeType(" "));
        assertEquals("webArticle", LifeSearchHandler.normalizeType("webArticle"));

        assertTrue(handler.handle("问题", new JSONObject().fluentPut("keyword", "粥").fluentPut("type", "unknown"),
                new ByteArrayOutputStream()));
        verify(searchService).search("粥", null, null, null, null);
    }

    @Test
    void emptyKeywordIsAskedForInsteadOfSearchingTheWholeSentence() throws IOException {
        when(ai.chat(anyString(), anyString())).thenReturn(new JSONObject().fluentPut("content", "不是 JSON"));

        String output = handle(new JSONObject());

        assertTrue(output.contains("想找什么？告诉我关键词"));
        verifyNoInteractions(searchService);
    }

    @Test
    void keywordIsExtractedWhenIntentSlotsMissIt() throws IOException {
        when(ai.chat(anyString(), anyString())).thenReturn(new JSONObject().fluentPut("content",
                "{\"keyword\":\"丽江\",\"type\":\"diary\"}"));
        when(searchService.search(any(), any(), any(), any(), any())).thenReturn(List.of());

        handle(new JSONObject());

        verify(searchService).search("丽江", "diary", null, null, null);
    }

    @Test
    void noResultIsReportedWithoutAskingTheModel() throws IOException {
        when(searchService.search(any(), any(), any(), any(), any())).thenReturn(List.of());

        String output = handle(new JSONObject().fluentPut("keyword", "不存在的词"));

        assertTrue(output.contains("没有找到匹配的内容"));
        verifyNoInteractions(ai);
    }

    @Test
    void summaryIsAppendedAfterResultsAndFailureDoesNotLoseThem() throws IOException {
        when(searchService.search(any(), any(), any(), any(), any())).thenReturn(List.of(item("note", 6L, "丽江攻略", null)));
        when(ai.chat(anyString(), anyString()))
                .thenReturn(new JSONObject().fluentPut("content", "只有一条丽江攻略笔记。"))
                .thenThrow(new IllegalStateException("模型不可用"));

        String summarized = handle(new JSONObject().fluentPut("keyword", "丽江"));
        assertTrue(summarized.indexOf("data:- 丽江攻略") < summarized.indexOf("**小结**"));
        assertTrue(summarized.contains("只有一条丽江攻略笔记。"));
        assertTrue(summarized.endsWith("data:[DONE]\n\n"));

        String degraded = handle(new JSONObject().fluentPut("keyword", "丽江"));
        assertTrue(degraded.contains("- 丽江攻略"));
        assertFalse(degraded.contains("**小结**"));
        assertTrue(degraded.endsWith("data:[DONE]\n\n"));
    }

    @Test
    void searchFailureIsReportedAsUnavailable() throws IOException {
        when(searchService.search(any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("db down"));

        String output = handle(new JSONObject().fluentPut("keyword", "丽江"));

        assertTrue(output.contains("搜索暂时不可用"));
        verifyNoInteractions(ai);
    }

    @Test
    void descriptionTruncatesLongTitlesAndSkipsRepeatedSubtitles() {
        String longTitle = "字".repeat(80);
        JSONObject item = item("note", 1L, longTitle, "  ");
        assertEquals("字".repeat(60) + "… · 2026-11-20", LifeSearchHandler.describe(item));
        assertEquals("标题 · 2026-11-20", LifeSearchHandler.describe(item("note", 1L, "标题", "标题")));
        assertEquals("无标题 · 2026-11-20", LifeSearchHandler.describe(item("diary", 1L, "", null)));
    }

    @Test
    void everySearchTypeHasALabel() {
        for (String type : GlobalSearchService.TYPES) assertTrue(LifeSearchHandler.TYPE_LABELS.containsKey(type), type);
    }
}
