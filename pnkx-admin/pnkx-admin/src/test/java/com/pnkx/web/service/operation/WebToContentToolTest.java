package com.pnkx.web.service.operation;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WebToContentToolTest {
    private static final String OWNER = "1";
    private static final String CONTENT = "红烧肉的做法正文";

    JdbcTemplate db = mock(JdbcTemplate.class);
    LocalCreateTools localCreates = mock(LocalCreateTools.class);
    BookMutationTool bookMutations = mock(BookMutationTool.class);
    WebToContentTool tool = new WebToContentTool(db, localCreates, bookMutations);

    private void article(String owner, Object fetchStatus, String contentText) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 7L);
        row.put("create_by", owner);
        row.put("fetch_status", fetchStatus);
        row.put("content_text", contentText);
        when(db.queryForList(contains("from px_web_article"), any(Object[].class))).thenAnswer(invocation -> List.of(row));
    }

    private static JSONObject input(String action) {
        JSONObject payload = new JSONObject().fluentPut("title", "标题").fluentPut("content", "正文");
        return new JSONObject().fluentPut("action", action).fluentPut("articleId", 7L).fluentPut("payload", payload);
    }

    @Test
    void validateChecksOwnerFetchStatusAndBindsTheSourceHash() {
        article("2", "1", CONTENT);
        assertThrows(ServiceException.class, () -> tool.validate(WebToContentTool.CODE, input("to_note"), OWNER, false));

        article(OWNER, "0", CONTENT);
        assertThrows(ServiceException.class, () -> tool.validate(WebToContentTool.CODE, input("to_note"), OWNER, false));

        article(OWNER, 1, CONTENT);
        assertThrows(ServiceException.class, () -> tool.validate(WebToContentTool.CODE, input("to_blog"), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate(WebToContentTool.CODE, input("to_note").fluentPut("articleId", null), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate(WebToContentTool.CODE, input("to_note").fluentPut("payload", null), OWNER, false));

        JSONObject note = input("to_note");
        tool.validate(WebToContentTool.CODE, note, OWNER, false);
        assertEquals(WebToContentTool.sourceHash(CONTENT), note.getString("sourceHash"));
        // 长度与取值限制交给目标自己的创建工具
        verify(localCreates).validate("note.create", note.getJSONObject("payload"), OWNER, false);
        verifyNoInteractions(bookMutations);

        JSONObject recipe = input("to_recipe");
        tool.validate(WebToContentTool.CODE, recipe, OWNER, true);
        verify(localCreates).validate(eq("recipe.create"), any(), eq(OWNER), eq(true));

        JSONObject reading = input("to_reading");
        tool.validate(WebToContentTool.CODE, reading, OWNER, false);
        verify(bookMutations).validate("book.create", reading.getJSONObject("payload"), OWNER, false);
    }

    @Test
    void refetchedSourceIsRejected() {
        article(OWNER, "1", CONTENT);
        JSONObject input = input("to_note");
        tool.validate(WebToContentTool.CODE, input, OWNER, false);

        article(OWNER, "1", CONTENT + "（重新抓取后多出来的内容）");
        assertThrows(ServiceException.class, () -> tool.validate(WebToContentTool.CODE, input, OWNER, true));
    }

    @Test
    void runSavesThroughTheTargetToolAndTagsTheResult() {
        JSONObject created = new JSONObject().fluentPut("sourceType", "note").fluentPut("sourceId", 31L);
        when(localCreates.run(eq("note.create"), any(), eq("key-1"), eq(OWNER))).thenReturn(created);

        JSONObject result = tool.run(WebToContentTool.CODE, input("to_note"), "key-1", OWNER);

        // 结果沿用目标的类型：撤销、引用检查走笔记既有的逻辑
        assertEquals("note", result.getString("sourceType"));
        assertEquals(31L, result.getLong("sourceId"));
        assertEquals("note", result.getString("targetType"));
        assertEquals("web_article", result.getString("convertedFrom"));
        assertEquals(7L, result.getLong("articleId"));

        JSONObject book = new JSONObject().fluentPut("sourceType", "book").fluentPut("sourceId", 12L);
        when(bookMutations.run(eq("book.create"), any(), eq("key-2"), eq(OWNER))).thenReturn(book);
        assertEquals("book", tool.run(WebToContentTool.CODE, input("to_reading"), "key-2", OWNER).getString("targetType"));
        verify(localCreates, times(1)).run(anyString(), any(), anyString(), anyString());

        assertThrows(ServiceException.class, () -> tool.run(WebToContentTool.CODE, input("to_note").fluentPut("payload", null), "k", OWNER));
    }

    @Test
    void longSourcesAreCutWithANoteAndShortOnesLeftAlone() {
        WebToContentTool.Source shortSource = WebToContentTool.limit("短正文", 6000);
        assertFalse(shortSource.truncated());
        assertEquals("短正文", shortSource.text());

        WebToContentTool.Source longSource = WebToContentTool.limit("字".repeat(7000), 6000);
        assertTrue(longSource.truncated());
        assertTrue(longSource.text().startsWith("字".repeat(6000) + "\n\n（长文已截断，仅保留前 6000 字）"));
        assertEquals("", WebToContentTool.limit(null, 6000).text());
    }

    @Test
    void labelsAndCodesCoverTheThreeTargets() {
        assertEquals("note.create", WebToContentTool.targetCode("to_note"));
        assertEquals("recipe.create", WebToContentTool.targetCode("to_recipe"));
        assertEquals("book.create", WebToContentTool.targetCode("to_reading"));
        assertEquals("笔记", WebToContentTool.targetLabel("to_note"));
        assertEquals("菜谱", WebToContentTool.targetLabel("to_recipe"));
        assertEquals("书单条目", WebToContentTool.targetLabel("to_reading"));
        assertThrows(ServiceException.class, () -> WebToContentTool.targetCode("to_blog"));
        assertTrue(tool.supports("web_to_content.convert"));
        assertFalse(tool.supports("note.create"));
        // 正文指纹对空值稳定
        assertEquals(WebToContentTool.sourceHash(""), WebToContentTool.sourceHash(null));
        assertNotEquals(WebToContentTool.sourceHash("a"), WebToContentTool.sourceHash("b"));
    }
}
