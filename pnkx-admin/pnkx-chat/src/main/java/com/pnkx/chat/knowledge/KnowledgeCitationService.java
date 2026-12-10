package com.pnkx.chat.knowledge;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * citationId 签发与重验：HMAC(owner|docId|ordinal, per-instance salt) 前缀，可重算不可伪造。
 * 随机或失效 ID 直接验签失败，不泄露来源存在性；重验仍需来源实时有效。
 */
@Service
public class KnowledgeCitationService {

    private final JdbcTemplate db;
    private final byte[] salt;

    public KnowledgeCitationService(JdbcTemplate db,
                                    @Value("${ai.knowledge.citation-salt:pnkx-citation-default-salt}") String salt) {
        this.db = db;
        this.salt = salt.getBytes(StandardCharsets.UTF_8);
    }

    public String sign(String docId, int ordinal, long ownerId) {
        return hex(ownerId + "|" + docId + "|" + ordinal).substring(0, 16);
    }

    /** 验签并解析出 docId 与 ordinal；无效返回 null。来源有效性由调用方继续核验。 */
    public String[] verify(long ownerId, String citationId) {
        if (citationId == null || citationId.length() != 16) return null;
        var rows = db.queryForList(
                "select doc_id docId,ordinal from px_ai_knowledge_chunk where doc_id in "
                        + "(select doc_id from px_ai_knowledge_document where scope='public' or owner_id=?)",
                ownerId);
        for (var row : rows) {
            String docId = String.valueOf(row.get("docId"));
            int ordinal = ((Number) row.get("ordinal")).intValue();
            if (sign(docId, ordinal, ownerId).equals(citationId)) {
                return new String[]{docId, String.valueOf(ordinal)};
            }
        }
        return null;
    }

    private String hex(String value) {
        try {
            var mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(salt, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
