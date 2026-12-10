package com.pnkx.web.service.agent;

import com.pnkx.chat.knowledge.ChannelBindingService;
import com.pnkx.chat.knowledge.ChannelEventDedup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** C11 核心（绑定/去重/会话键）：一次性绑定码、错误码限流、解绑即未绑定、eventId 去重。 */
class ChannelBindingAndDedupTest {

    JdbcTemplate db;
    ChannelBindingService bindings;
    ChannelEventDedup dedup;

    @BeforeEach
    void setUp() {
        db = Mockito.mock(JdbcTemplate.class);
        bindings = new ChannelBindingService(db);
        dedup = new ChannelEventDedup(db);
    }

    @Test
    void 绑定码流程正确码成功并绑定() {
        Mockito.when(db.update(contains("INSERT INTO px_ai_channel_binding_code"), any(Object.class),
                any(Object.class), any(Object.class), any(Object.class), any(Object.class))).thenReturn(1);
        String code = bindings.startBinding(7L, "wecom", "ext-001");
        assertEquals(6, code.length());
        // confirm：查到匹配码
        Mockito.doReturn(List.of(java.util.Map.of(
                "id", 1L, "ownerId", 7L, "codeHash",
                checksum(code), "expiresAt", java.time.LocalDateTime.now().plusMinutes(5), "attempts", 0L)))
            .when(db).queryForList(contains("px_ai_channel_binding_code"), any(Object.class), any(Object.class));
        Mockito.when(db.update(contains("used_at=now(3)"), any(Object.class))).thenReturn(1);
        Mockito.when(db.update(contains("ON DUPLICATE KEY UPDATE owner_id"), any(Object.class),
                any(Object.class), any(Object.class))).thenReturn(1);
        assertTrue(bindings.confirmBinding("wecom", "ext-001", code));
        Mockito.verify(db).update(contains("INSERT INTO px_ai_channel_binding("),
                eq("wecom"), eq("ext-001"), eq(7L));
    }

    @Test
    void 错误码累计限流() {
        Mockito.doReturn(List.of(java.util.Map.of(
                "id", 1L, "ownerId", 7L, "codeHash", checksum("999999"),
                "expiresAt", java.time.LocalDateTime.now().plusMinutes(5), "attempts", 5L)))
            .when(db).queryForList(contains("px_ai_channel_binding_code"), any(Object.class), any(Object.class));
        // 已达 5 次错误：直接拒绝
        assertFalse(bindings.confirmBinding("wecom", "ext-001", "123456"));
        Mockito.verify(db, never()).update(contains("used_at=now(3)"), any(Object.class));
    }

    @Test
    void 解绑后身份为空() {
        Mockito.when(db.queryForList(contains("px_ai_channel_binding"), any(Object.class), any(Object.class)))
                .thenReturn(List.of());
        assertEquals(Optional.empty(), bindings.resolveSystemUser("wecom", "ext-9"));
    }

    @Test
    void 会话键按群与发送者隔离() {
        String groupA = ChannelBindingService.sessionKey("wecom", "bot1", "roomA", "user1", null);
        String groupB = ChannelBindingService.sessionKey("wecom", "bot1", "roomB", "user1", null);
        String direct = ChannelBindingService.sessionKey("wecom", "bot1", null, "user1", null);
        String sameGroupDifferentSender =
                ChannelBindingService.sessionKey("wecom", "bot1", "roomA", "user2", null);
        assertNotEquals(groupA, groupB);
        assertNotEquals(groupA, direct);
        assertNotEquals(groupA, sameGroupDifferentSender);
    }

    @Test
    void eventId去重与状态标记() {
        Mockito.when(db.update(contains("INSERT IGNORE INTO px_ai_channel_event"), any(Object.class),
                any(Object.class), any(Object.class), any(Object.class))).thenReturn(1).thenReturn(0);
        assertTrue(dedup.firstSeen("wecom", "bot1", "evt-1", "body"));
        assertFalse(dedup.firstSeen("wecom", "bot1", "evt-1", "body"), "重复事件必须被拒绝");
        dedup.markReplied("wecom", "bot1", "evt-1", "sent");
        Mockito.verify(db).update(contains("reply_status=?"), eq("sent"), eq("wecom"),
                eq("bot1"), eq("evt-1"));
    }

    private static String checksum(String code) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest
                    .getInstance("SHA-256").digest(code.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
