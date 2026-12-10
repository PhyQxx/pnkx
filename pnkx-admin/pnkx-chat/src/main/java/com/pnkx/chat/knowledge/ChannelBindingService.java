package com.pnkx.chat.knowledge;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;

/**
 * 渠道身份与绑定（文档 §9.1）：外部渠道主体不等于系统用户；绑定只能由用户在已登录
 * 管理端发起（一次性短时绑定码，只存哈希），渠道回调不能携带任意 ownerId。
 * 绑定码短时、一次性、失败限流。
 */
@Service
public class ChannelBindingService {

    static final int CODE_TTL_MINUTES = 10;
    static final int MAX_ATTEMPTS = 5;
    static final Set<String> PROVIDERS = Set.of("wecom", "wechat", "telegram");

    private final JdbcTemplate db;
    private final SecureRandom random = new SecureRandom();

    public ChannelBindingService(JdbcTemplate db) {
        this.db = db;
    }

    /** 已登录管理端发起绑定：生成一次性绑定码（明文只此一次返回，服务端只存哈希）。 */
    public String startBinding(long ownerUserId, String provider, String externalSubject) {
        validate(provider, externalSubject);
        String code = String.format("%06d", random.nextInt(1_000_000));
        db.update("INSERT INTO px_ai_channel_binding_code(owner_id,provider,external_subject,"
                        + "code_hash,expires_at) VALUES(?,?,?,?,?)",
                ownerUserId, provider, externalSubject, sha256(code),
                LocalDateTime.now().plusMinutes(CODE_TTL_MINUTES));
        return code;
    }

    /** 渠道回调携带绑定码确认：一次性、过期拒绝、错误次数限流。 */
    @Transactional
    public boolean confirmBinding(String provider, String externalSubject, String code) {
        validate(provider, externalSubject);
        var rows = db.queryForList(
                "select id,owner_id ownerId,code_hash codeHash,expires_at expiresAt,attempts "
                        + "from px_ai_channel_binding_code where provider=? and external_subject=? "
                        + "and used_at is null and expires_at > now(3) order by id desc limit 1 "
                        + "for update",
                provider, externalSubject);
        if (rows.isEmpty()) return false;
        var row = rows.get(0);
        long attempts = ((Number) row.get("attempts")).longValue();
        if (attempts >= MAX_ATTEMPTS) return false;
        if (!sha256(code).equals(row.get("codeHash"))) {
            db.update("update px_ai_channel_binding_code set attempts=attempts+1 where id=?",
                    row.get("id"));
            return false;
        }
        long owner = ((Number) row.get("ownerId")).longValue();
        db.update("update px_ai_channel_binding_code set used_at=now(3) where id=?", row.get("id"));
        db.update("INSERT INTO px_ai_channel_binding(provider,external_subject,owner_id,status,"
                + "bound_at) VALUES(?,?,?, 'active', now(3)) "
                + "ON DUPLICATE KEY UPDATE owner_id=VALUES(owner_id), status='active',"
                + "bound_at=now(3), unbound_at=NULL",
                provider, externalSubject, owner);
        return true;
    }

    /** 渠道主体 → 系统用户；未绑定/已解绑返回空。 */
    public Optional<Long> resolveSystemUser(String provider, String externalSubject) {
        var rows = db.queryForList(
                "select owner_id ownerId from px_ai_channel_binding where provider=? and"
                        + " external_subject=? and status='active'",
                provider, externalSubject);
        return rows.isEmpty() ? Optional.empty()
                : Optional.of(((Number) rows.get(0).get("ownerId")).longValue());
    }

    /** 已登录管理端解绑：立即生效，渠道侧下次回调按未绑定处理。 */
    public void unbind(long ownerUserId, String provider, String externalSubject) {
        db.update("update px_ai_channel_binding set status='unbound', unbound_at=now(3) "
                + "where owner_id=? and provider=? and external_subject=? and status='active'",
                ownerUserId, provider, externalSubject);
    }

    /** 本人的绑定列表（管理端展示）。 */
    public List<Map<String, Object>> listMine(long ownerUserId) {
        return db.queryForList(
                "select provider,external_subject externalSubject,status,bound_at boundAt "
                        + "from px_ai_channel_binding where owner_id=? and status='active' "
                        + "order by bound_at desc",
                ownerUserId);
    }

    /**
     * 渠道会话键（纯函数）：provider/bot/room(direct)/sender/thread 分离，
     * 群聊与私聊分开、同一用户在两个群的历史不混用。
     */
    public static String sessionKey(String provider, String botId, String roomKey,
                                    String senderSubject, String threadId) {
        return String.join("|", provider,
                botId == null ? "-" : botId,
                roomKey == null ? "direct" : roomKey,
                senderSubject == null ? "-" : senderSubject,
                threadId == null ? "-" : threadId);
    }

    private static void validate(String provider, String externalSubject) {
        if (provider == null || !PROVIDERS.contains(provider)) {
            throw new IllegalArgumentException("未支持的渠道提供方");
        }
        if (externalSubject == null || externalSubject.isBlank()
                || externalSubject.length() > 128) {
            throw new IllegalArgumentException("渠道主体标识无效");
        }
    }

    private static String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
