package com.pnkx.chat.knowledge;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * 知识索引：清洗文本按段落分块（600–1000 字、重叠 100–150），每来源最多 200 块/200KB，
 * 超量标记 truncated 不静默宣称覆盖全文。按 (scope,sourceType,sourceId) 幂等更新；
 * 旧版本块在新版本写入时整体替换，乱序旧版本被 sourceVersion 去重拒绝。
 */
@Service
public class KnowledgeIndexService {

    public static final int TARGET_CHUNK = 800;
    public static final int MIN_CHUNK = 600;
    public static final int OVERLAP = 120;
    public static final int MAX_CHUNKS = 200;
    public static final int MAX_TOTAL_CHARS = 200 * 1000;

    private final JdbcTemplate db;
    private final KnowledgeSourceAdapters sourceAdapters;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private KnowledgeVectorService vectorService;

    public KnowledgeIndexService(JdbcTemplate db, KnowledgeSourceAdapters sourceAdapters) {
        this.db = db;
        this.sourceAdapters = sourceAdapters;
    }

    /** 应用一个来源版本：内容变化才重写；删除或不可索引清空索引。返回是否实际写入。 */
    @Transactional
    public boolean index(String sourceType, long sourceId, Long ownerId, String action) {
        String scope = "blog".equals(sourceType) ? "public" : "user";
        if ("delete".equals(action)) {
            deleteDocument(scope, sourceType, sourceId);
            return false;
        }
        KnowledgeDocument doc = sourceAdapters.export(sourceType, sourceId, ownerId);
        if (doc == null) {
            deleteDocument(scope, sourceType, sourceId);
            return false;
        }
        var existing = current(scope, sourceType, sourceId);
        if (!existing.isEmpty() && existing.get(0).version().equals(doc.sourceVersion())) {
            return false;
        }
        // 标题并入首块头部：标题词参与文本检索（此前标题不在块内导致标题词召回缺失）
        List<String> chunks = chunk(doc.title() + "\n" + doc.content());
        boolean truncated = chunks.size() > MAX_CHUNKS || doc.content().length() > MAX_TOTAL_CHARS;
        if (chunks.size() > MAX_CHUNKS) chunks = chunks.subList(0, MAX_CHUNKS);
        String docId = docIdOf(scope, sourceType, sourceId);
        db.update("DELETE FROM px_ai_knowledge_chunk WHERE doc_id=?", docId);
        if (existing.isEmpty()) {
            db.update("INSERT INTO px_ai_knowledge_document(doc_id,scope,source_type,source_id,owner_id,"
                            + "title,source_version,content_hash,index_state,chunk_count,truncated) "
                            + "VALUES(?,?,?,?,?,?,?,?,'indexed',?,?)",
                    docId, scope, sourceType, sourceId, doc.ownerId(), doc.title(),
                    doc.sourceVersion(), hash(doc.sourceVersion()), chunks.size(), truncated);
        } else {
            db.update("UPDATE px_ai_knowledge_document SET title=?,source_version=?,content_hash=?,"
                            + "index_state='indexed',chunk_count=?,truncated=?,owner_id=? WHERE id=?",
                    doc.title(), doc.sourceVersion(), hash(doc.sourceVersion()),
                    chunks.size(), truncated, doc.ownerId(), existing.get(0).id());
        }
        for (int i = 0; i < chunks.size(); i++) {
            String text = chunks.get(i);
            db.update("INSERT INTO px_ai_knowledge_chunk(doc_id,ordinal,heading_path,text,hash,"
                    + "source_version) VALUES(?,?,?,?,?,?)",
                    docId, i, headingPath(doc.title(), i), text, hash(text), doc.sourceVersion());
        }
        if (chunks.isEmpty()) {
            db.update("UPDATE px_ai_knowledge_document SET index_state='empty' WHERE doc_id=?", docId);
        }
        // A2b：向量补齐（失败不阻断文本索引；检索按可用性降级）
        if (vectorService != null) vectorService.indexDocument(docId);
        return true;
    }

    public void deleteDocument(String scope, String sourceType, long sourceId) {
        String docId = docIdOf(scope, sourceType, sourceId);
        db.update("DELETE FROM px_ai_knowledge_chunk WHERE doc_id=?", docId);
        db.update("DELETE FROM px_ai_knowledge_document WHERE doc_id=?", docId);
        if (vectorService != null) vectorService.deleteDocument(docId);
    }

    private record MapRow(long id, String version) {}

    private List<MapRow> current(String scope, String sourceType, long sourceId) {
        var rows = db.queryForList(
                "select id,source_version sourceVersion from px_ai_knowledge_document "
                        + "where scope=? and source_type=? and source_id=?",
                scope, sourceType, sourceId);
        return rows.stream()
                .map(r -> new MapRow(((Number) r.get("id")).longValue(),
                        String.valueOf(r.get("sourceVersion"))))
                .toList();
    }

    /** 段落分块：按行聚合到目标长度；单段超长按固定窗口+重叠切分。 */
    public static List<String> chunk(String content) {
        List<String> chunks = new ArrayList<>();
        if (content == null || content.isBlank()) return chunks;
        String[] paragraphs = content.split("\n+");
        StringBuilder current = new StringBuilder();
        for (String paragraph : paragraphs) {
            String p = paragraph.strip();
            if (p.isEmpty()) continue;
            if (p.length() > TARGET_CHUNK) {
                flush(current, chunks);
                for (int i = 0; i < p.length(); i += TARGET_CHUNK - OVERLAP) {
                    int end = Math.min(p.length(), i + TARGET_CHUNK);
                    if (end - i < MIN_CHUNK && i > 0 && end < p.length()) end = p.length();
                    chunks.add(p.substring(i, end));
                    if (end >= p.length()) break;
                }
                continue;
            }
            if (current.length() > 0 && current.length() + p.length() + 1 > TARGET_CHUNK) {
                flush(current, chunks);
            }
            if (current.length() > 0) current.append('\n');
            current.append(p);
        }
        flush(current, chunks);
        return chunks;
    }

    private static void flush(StringBuilder current, List<String> chunks) {
        if (current.length() == 0) return;
        if (chunks.isEmpty()) {
            chunks.add(current.toString());
        } else if (current.length() < MIN_CHUNK) {
            chunks.set(chunks.size() - 1, chunks.get(chunks.size() - 1) + "\n" + current);
        } else {
            chunks.add(current.toString());
        }
        current.setLength(0);
    }

    static String docIdOf(String scope, String sourceType, long sourceId) {
        return scope + ":" + sourceType + ":" + sourceId;
    }

    private static String headingPath(String title, int ordinal) {
        String safe = title == null ? "" : title.substring(0, Math.min(title.length(), 100));
        return safe + " #" + (ordinal + 1);
    }

    private static String hash(String value) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
