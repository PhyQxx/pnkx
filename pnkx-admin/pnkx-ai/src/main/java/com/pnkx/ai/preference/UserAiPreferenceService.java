package com.pnkx.ai.preference;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 用户明确确认的长期偏好。首期仅低敏感显式键（key 白名单注册表），不接受任意 key/value；
 * 所有记录绑定 owner；编辑比较 revision；删除写墓碑（值清空）并递增 memoryVersion，
 * 旧值不能覆盖新 revision，过期不自动恢复。注入只取本人、未过期、未删除且允许注入的键。
 */
@Service
public class UserAiPreferenceService {

    /** 首期注册的低敏感键；扩展键必须在此登记，不是自由 key/value 存储。 */
    public static final Map<String, String> ALLOWED_KEYS = Map.of(
            "diet.taste", "饮食口味偏好",
            "diet.dislike", "不喜欢食材",
            "reading.goal", "阅读目标",
            "response.length", "回复长度偏好",
            "report.format", "报告格式偏好");

    public static final int MAX_VALUE_LENGTH = 200;
    public static final int INJECTION_MAX_ENTRIES = 20;
    public static final int INJECTION_MAX_CHARS = 2000;
    private static final long PREVIEW_TTL_MINUTES = 15;

    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    public UserAiPreferenceService(JdbcTemplate db, PlatformTransactionManager manager) {
        this.db = db;
        this.tx = new TransactionTemplate(manager);
    }

    public record PreferenceView(long id, String namespace, String key, String value, long revision,
                                 String source, LocalDateTime confirmedAt, LocalDateTime expiresAt,
                                 boolean injectionEnabled) {}

    // ==================== 查询与注入 ====================

    /** 本人未删除偏好列表（含过期标记，供管理页展示）。 */
    public List<PreferenceView> list(long owner) {
        return db.query("""
                SELECT id, namespace, pref_key prefKey, pref_value prefValue, revision, source,
                       confirmed_at confirmedAt, expires_at expiresAt, injection_enabled injectionEnabled
                FROM px_ai_user_preference WHERE owner_id = ? AND deleted_at IS NULL ORDER BY namespace, pref_key
                """, (rs, i) -> new PreferenceView(rs.getLong("id"), rs.getString("namespace"),
                rs.getString("prefKey"), rs.getString("prefValue"), rs.getLong("revision"),
                rs.getString("source"),
                rs.getTimestamp("confirmedAt") == null ? null : rs.getTimestamp("confirmedAt").toLocalDateTime(),
                rs.getTimestamp("expiresAt") == null ? null : rs.getTimestamp("expiresAt").toLocalDateTime(),
                rs.getBoolean("injectionEnabled")), owner);
    }

    /** 注入读取：本人、未删除、未过期、注入开启；最多 20 条/2000 字符。 */
    public List<PreferenceView> activeForInjection(long owner) {
        List<PreferenceView> rows = db.query("""
                SELECT id, namespace, pref_key prefKey, pref_value prefValue, revision, source,
                       confirmed_at confirmedAt, expires_at expiresAt, injection_enabled injectionEnabled
                FROM px_ai_user_preference
                WHERE owner_id = ? AND deleted_at IS NULL AND injection_enabled = 1
                  AND (expires_at IS NULL OR expires_at > NOW(3))
                ORDER BY namespace, pref_key LIMIT ?
                """, (rs, i) -> new PreferenceView(rs.getLong("id"), rs.getString("namespace"),
                rs.getString("prefKey"), rs.getString("prefValue"), rs.getLong("revision"),
                rs.getString("source"), null,
                rs.getTimestamp("expiresAt") == null ? null : rs.getTimestamp("expiresAt").toLocalDateTime(),
                true), owner, INJECTION_MAX_ENTRIES + 1);
        int chars = 0;
        List<PreferenceView> bounded = new java.util.ArrayList<>();
        for (PreferenceView row : rows) {
            if (bounded.size() >= INJECTION_MAX_ENTRIES || chars + row.value().length() > INJECTION_MAX_CHARS) break;
            bounded.add(row);
            chars += row.value().length();
        }
        return bounded;
    }

    public long memoryVersion(long owner) {
        List<Long> versions = db.queryForList(
                "SELECT memory_version FROM px_ai_preference_memory WHERE owner_id = ?", Long.class, owner);
        return versions.isEmpty() ? 0L : versions.get(0);
    }

    public boolean injectionEnabled(long owner) {
        List<Long> flags = db.queryForList(
                "SELECT injection_enabled FROM px_ai_preference_memory WHERE owner_id = ?", Long.class, owner);
        return flags.isEmpty() || flags.get(0) != 0L;
    }

    /** 关闭注入只影响后续注入，不删除记录。 */
    public void setInjectionEnabled(long owner, boolean enabled) {
        db.update("INSERT INTO px_ai_preference_memory(owner_id, memory_version, injection_enabled) VALUES(?,0,?) "
                + "ON DUPLICATE KEY UPDATE injection_enabled = VALUES(injection_enabled)", owner, enabled ? 1 : 0);
    }

    // ==================== 确认写入 ====================

    /** 确认保存（页面提交或预览确认）：revision 比较防并发覆盖；删除后的键允许重新确认。 */
    public PreferenceView confirm(long owner, String namespace, String key, String value,
                                  LocalDateTime expiresAt, Long expectedRevision) {
        validateKey(namespace, key);
        if (value == null || value.isBlank() || value.length() > MAX_VALUE_LENGTH) {
            throw new IllegalArgumentException("偏好内容需为 1 至 " + MAX_VALUE_LENGTH + " 字");
        }
        return tx.execute(status -> {
            db.update("INSERT IGNORE INTO px_ai_preference_memory(owner_id, memory_version) VALUES(?,0)", owner);
            List<Map<String, Object>> rows = db.queryForList(
                    "SELECT id, revision, deleted_at deletedAt FROM px_ai_user_preference "
                            + "WHERE owner_id=? AND namespace=? AND pref_key=? FOR UPDATE", owner, namespace, key);
            if (!rows.isEmpty()) {
                Map<String, Object> row = rows.get(0);
                boolean deleted = row.get("deletedAt") != null;
                long currentRevision = ((Number) row.get("revision")).longValue();
                if (!deleted && expectedRevision != null && expectedRevision != currentRevision) {
                    throw new IllegalArgumentException("偏好已被修改，请刷新后重试");
                }
                long nextRevision = deleted ? 1 : Math.addExact(currentRevision, 1);
                db.update("UPDATE px_ai_user_preference SET pref_value=?, revision=?, confirmed_at=NOW(3), "
                        + "expires_at=?, deleted_at=NULL, update_time=NOW(3) WHERE id=?",
                        value.trim(), nextRevision, expiresAt, ((Number) row.get("id")).longValue());
                return find(owner, namespace, key);
            }
            db.update("INSERT INTO px_ai_user_preference(owner_id, namespace, pref_key, pref_value, revision, "
                    + "source, confirmed_at, expires_at) VALUES(?,?,?,?,1,'manual',NOW(3),?)",
                    owner, namespace, key, value.trim(), expiresAt);
            return find(owner, namespace, key);
        });
    }

    /** 删除：写墓碑（值清空）并递增 memoryVersion；已删除幂等返回。 */
    public void delete(long owner, String namespace, String key) {
        validateKey(namespace, key);
        tx.execute(status -> {
            int updated = db.update("UPDATE px_ai_user_preference SET deleted_at=NOW(3), pref_value='-', "
                    + "confirmed_at=NULL, update_time=NOW(3) "
                    + "WHERE owner_id=? AND namespace=? AND pref_key=? AND deleted_at IS NULL",
                    owner, namespace, key);
            if (updated > 0) {
                db.update("INSERT INTO px_ai_preference_memory(owner_id, memory_version) VALUES(?,1) "
                        + "ON DUPLICATE KEY UPDATE memory_version = memory_version + 1", owner);
            }
            return null;
        });
    }

    // ==================== 预览 ====================

    public record Preview(String previewId, String namespace, String key, String value,
                          LocalDateTime expiresAt, String status) {}

    /** 生成偏好预览：绑定用户与请求，短时有效；同内容同键复用未过期预览，反复生成不刷库。 */
    public Preview createPreview(long owner, String namespace, String key, String value, String requestId) {
        validateKey(namespace, key);
        if (value == null || value.isBlank() || value.length() > MAX_VALUE_LENGTH) {
            throw new IllegalArgumentException("偏好内容需为 1 至 " + MAX_VALUE_LENGTH + " 字");
        }
        String hash = sha256(namespace + "|" + key + "|" + value.trim());
        List<Map<String, Object>> existing = db.queryForList(
                "SELECT id, expires_at expiresAt FROM px_ai_preference_preview "
                        + "WHERE owner_id=? AND namespace=? AND pref_key=? AND value_hash=? AND status='pending' "
                        + "AND expires_at > NOW(3) ORDER BY create_time DESC LIMIT 1", owner, namespace, key, hash);
        if (!existing.isEmpty()) {
            String previewId = String.valueOf(existing.get(0).get("id"));
            LocalDateTime expiresAt = ((java.sql.Timestamp) existing.get(0).get("expiresAt")).toLocalDateTime();
            return new Preview(previewId, namespace, key, value.trim(), expiresAt, "pending");
        }
        String previewId = UUID.randomUUID().toString();
        LocalDateTime expiresAt = LocalDateTime.now().plusMinutes(PREVIEW_TTL_MINUTES);
        db.update("INSERT INTO px_ai_preference_preview(id, owner_id, namespace, pref_key, pref_value, "
                + "value_hash, request_id, status, expires_at) VALUES(?,?,?,?,?,?,?, 'pending', ?)",
                previewId, owner, namespace, key, value.trim(), hash, requestId, expiresAt);
        return new Preview(previewId, namespace, key, value.trim(), expiresAt, "pending");
    }

    /** 预览确认：幂等（已确认返回既有结果）；过期或他人预览拒绝。 */
    public PreferenceView confirmPreview(long owner, String previewId) {
        return tx.execute(status -> {
            List<Map<String, Object>> rows = db.queryForList(
                    "SELECT id, namespace, pref_key prefKey, pref_value prefValue, status, "
                            + "confirmed_preference_id confirmedId, expires_at expiresAt "
                            + "FROM px_ai_preference_preview WHERE id=? AND owner_id=? FOR UPDATE",
                    previewId, owner);
            if (rows.isEmpty()) throw new IllegalArgumentException("偏好预览不存在或已失效");
            Map<String, Object> row = rows.get(0);
            if ("confirmed".equals(row.get("status"))) {
                Long confirmedId = row.get("confirmedId") == null ? null : ((Number) row.get("confirmedId")).longValue();
                if (confirmedId != null) {
                    PreferenceView view = findById(owner, confirmedId);
                    if (view != null) return view;
                }
                throw new IllegalArgumentException("偏好预览已确认但记录不存在，请重新创建");
            }
            LocalDateTime expiresAt = ((java.sql.Timestamp) row.get("expiresAt")).toLocalDateTime();
            if (expiresAt.isBefore(LocalDateTime.now())) throw new IllegalArgumentException("偏好预览已过期，请重新生成");
            PreferenceView view = confirm(owner, String.valueOf(row.get("namespace")),
                    String.valueOf(row.get("prefKey")), String.valueOf(row.get("prefValue")), null, null);
            db.update("UPDATE px_ai_preference_preview SET status='confirmed', confirmed_preference_id=? WHERE id=?",
                    view.id(), previewId);
            return view;
        });
    }

    // ==================== 内部 ====================

    private PreferenceView find(long owner, String namespace, String key) {
        PreferenceView view = findById(owner, findId(owner, namespace, key));
        if (view == null) throw new IllegalStateException("偏好写入后读取失败");
        return view;
    }

    private long findId(long owner, String namespace, String key) {
        List<Long> ids = db.queryForList("SELECT id FROM px_ai_user_preference "
                + "WHERE owner_id=? AND namespace=? AND pref_key=?", Long.class, owner, namespace, key);
        if (ids.isEmpty()) throw new IllegalStateException("偏好记录不存在");
        return ids.get(0);
    }

    private PreferenceView findById(long owner, long id) {
        List<PreferenceView> views = db.query("""
                SELECT id, namespace, pref_key prefKey, pref_value prefValue, revision, source,
                       confirmed_at confirmedAt, expires_at expiresAt, injection_enabled injectionEnabled
                FROM px_ai_user_preference WHERE id = ? AND owner_id = ?
                """, (rs, i) -> new PreferenceView(rs.getLong("id"), rs.getString("namespace"),
                rs.getString("prefKey"), rs.getString("prefValue"), rs.getLong("revision"),
                rs.getString("source"),
                rs.getTimestamp("confirmedAt") == null ? null : rs.getTimestamp("confirmedAt").toLocalDateTime(),
                rs.getTimestamp("expiresAt") == null ? null : rs.getTimestamp("expiresAt").toLocalDateTime(),
                rs.getBoolean("injectionEnabled")), id, owner);
        return views.isEmpty() ? null : views.get(0);
    }

    private static void validateKey(String namespace, String key) {
        if (namespace == null || key == null || !ALLOWED_KEYS.containsKey(namespace + "." + key)) {
            throw new IllegalArgumentException("未注册的偏好键，只支持：" + String.join("、", ALLOWED_KEYS.keySet()));
        }
        // namespace 与 key 拆分校验，防止拼接注入
        if (!namespace.matches("[a-z]+") || !key.matches("[a-z][A-Za-z0-9]*")) {
            throw new IllegalArgumentException("偏好键格式无效");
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
