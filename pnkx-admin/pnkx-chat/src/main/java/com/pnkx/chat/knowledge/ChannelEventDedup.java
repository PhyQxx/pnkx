package com.pnkx.chat.knowledge;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 渠道事件去重（文档 §9.1）：校验 eventId，重复回调不重复调用模型或发送相同业务计划。
 * 首次登记返回 true；重复返回 false。event_hash 记录请求体摘要用于审计比对。
 */
@Service
public class ChannelEventDedup {

    private final JdbcTemplate db;

    public ChannelEventDedup(JdbcTemplate db) {
        this.db = db;
    }

    /** provider/bot/eventId 唯一；INSERT IGNORE 原子去重。 */
    public boolean firstSeen(String provider, String botId, String eventId, String requestBody) {
        if (eventId == null || eventId.isBlank() || eventId.length() > 128) return false;
        int inserted = db.update(
                "INSERT IGNORE INTO px_ai_channel_event(provider,bot_id,event_id,event_hash,status) "
                        + "VALUES(?,?,?,?, 'received')",
                provider, botId == null ? "-" : botId, eventId, sha256(requestBody));
        return inserted > 0;
    }

    /** 标记回复已发送；渠道发送能力不足时保持 null 表示未回复。 */
    public void markReplied(String provider, String botId, String eventId, String replyStatus) {
        db.update("update px_ai_channel_event set reply_status=?, status='replied' "
                + "where provider=? and bot_id=? and event_id=?",
                replyStatus, provider, botId == null ? "-" : botId, eventId);
    }

    private static String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
