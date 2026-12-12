package com.pnkx.ai.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

/**
 * Server-verified execution identity. Built only from an authenticated login, an explicit
 * schedule subscription, a verified channel subject or the anonymous guest entry; never from
 * model output or a request body field. {@code actorKey} namespaces dedup and sessions; external
 * channel subjects and guests must never collide with a system user key.
 */
public record AiExecutionPrincipal(String actorKey, Long userId, Kind kind, Set<String> capabilities) {

    public enum Kind { LOGIN_USER, SCHEDULED_TASK, CHANNEL_SUBJECT, GUEST }

    public AiExecutionPrincipal {
        if (actorKey == null || actorKey.isBlank() || actorKey.length() > 128) {
            throw new IllegalArgumentException("执行主体缺少 actorKey 或超出长度限制");
        }
        if (kind == null) throw new IllegalArgumentException("执行主体缺少身份类型");
        capabilities = capabilities == null ? Set.of() : Set.copyOf(capabilities);
    }

    public boolean identified() { return userId != null; }

    /** Capability names are server-registered profile keys; the model cannot request more. */
    public boolean can(String capability) { return capabilities.contains(capability); }

    public static AiExecutionPrincipal forUser(long userId, Set<String> capabilities) {
        return new AiExecutionPrincipal("user:" + userId, userId, Kind.LOGIN_USER, capabilities);
    }

    /** Task identity only holds the owner's read capabilities granted by an explicit subscription. */
    public static AiExecutionPrincipal forScheduledTask(long ownerUserId, String taskKey, Set<String> capabilities) {
        if (taskKey == null || taskKey.isBlank()) throw new IllegalArgumentException("任务身份缺少任务标识");
        return new AiExecutionPrincipal("task:" + taskKey + ":" + ownerUserId, ownerUserId,
                Kind.SCHEDULED_TASK, capabilities);
    }

    /** Public channel subject; userId stays null so group chats can never resolve to a private user. */
    public static AiExecutionPrincipal forChannelSubject(String provider, String externalSubject,
                                                         Set<String> capabilities) {
        if (provider == null || provider.isBlank() || externalSubject == null || externalSubject.isBlank()) {
            throw new IllegalArgumentException("渠道主体缺少提供方或外部标识");
        }
        return new AiExecutionPrincipal("channel:" + provider + ":" + sha256(externalSubject), null,
                Kind.CHANNEL_SUBJECT, capabilities);
    }

    /**
     * Anonymous visitor of a public entry: {@code userId} stays null so a guest can never resolve
     * to a private user. {@code visitorKey} is the server-observed client address; only its digest
     * becomes the actor key, which namespaces audit rows and per-visitor limits.
     */
    public static AiExecutionPrincipal forGuest(String visitorKey, Set<String> capabilities) {
        if (visitorKey == null || visitorKey.isBlank()) throw new IllegalArgumentException("访客身份缺少来源标识");
        return new AiExecutionPrincipal("guest:" + sha256(visitorKey), null, Kind.GUEST, capabilities);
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
