package com.pnkx.web.service.push;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class WebPushServicePayloadTest {

    @Test
    void reminderPayloadIncludesNormalizedTruncatedTitleAndBody() {
        String longTitle = "待办提醒：" + "测".repeat(120);
        String longBody = "正文内容\n包含换行\t和空格：" + "字".repeat(260);
        byte[] bytes = WebPushService.buildPayload("life-abc", false, longTitle, longBody);

        assertTrue(bytes.length < 3900);
        JSONObject json = JSON.parseObject(new String(bytes, StandardCharsets.UTF_8));
        assertEquals("reminder", json.getString("kind"));
        assertEquals("life-abc", json.getString("tag"));
        assertEquals(WebPushService.MAX_TITLE_CHARS, json.getString("title").length());
        assertTrue(json.getString("title").endsWith("…"));
        assertEquals(WebPushService.MAX_BODY_CHARS, json.getString("body").length());
        assertTrue(json.getString("body").endsWith("…"));
        assertFalse(json.getString("body").contains("\n"));
    }

    @Test
    void reminderPayloadOmitsBlankTitleAndBody() {
        byte[] bytes = WebPushService.buildPayload("life-empty", false, "   ", null);
        JSONObject json = JSON.parseObject(new String(bytes, StandardCharsets.UTF_8));
        assertEquals("reminder", json.getString("kind"));
        assertEquals("life-empty", json.getString("tag"));
        assertNull(json.getString("title"));
        assertNull(json.getString("body"));
    }

    @Test
    void testPayloadIgnoresCustomText() {
        byte[] bytes = WebPushService.buildPayload("test-123", true, "Ignored", "Ignored body");
        JSONObject json = JSON.parseObject(new String(bytes, StandardCharsets.UTF_8));
        assertEquals("test", json.getString("kind"));
        assertEquals("test-123", json.getString("tag"));
        assertNull(json.getString("title"));
        assertNull(json.getString("body"));
    }
}
