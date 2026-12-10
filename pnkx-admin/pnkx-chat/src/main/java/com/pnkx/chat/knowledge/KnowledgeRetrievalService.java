package com.pnkx.chat.knowledge;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ACL 过滤召回（文档 §6.4）：先应用 public/owner 范围再查询（不在 topK 后过滤），
 * 数据库侧有界候选，转义参数化 LIKE（FULLTEXT/ngram 未确认前不启用），
 * 候选 ≤30 块、每来源 ≤3 块、摘要 ≤500 字。返回前由调用方再次实时核验来源有效性。
 */
@Service
public class KnowledgeRetrievalService {

    static final int MAX_QUERY = 200;
    static final int MAX_CANDIDATES = 30;
    static final int PER_SOURCE = 3;
    static final int SNIPPET = 500;
    static final int TOP_K = 8;

    private final JdbcTemplate db;
    private final KnowledgeCitationService citations;
    private final KnowledgeSourceAdapters sourceAdapters;
    private final KnowledgeVectorService vectors;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private KnowledgeHybridGate hybridGate;

    /** RRF 常数（文档 §6.5：排序融合去重，不直接相加不同量纲分数）。 */
    static final int RRF_K = 60;

    public KnowledgeRetrievalService(JdbcTemplate db, KnowledgeCitationService citations,
                                     KnowledgeSourceAdapters sourceAdapters, KnowledgeVectorService vectors) {
        this.db = db;
        this.citations = citations;
        this.sourceAdapters = sourceAdapters;
        this.vectors = vectors;
    }

    public record Hit(String citationId, String docId, int ordinal, String sourceType, String sourceId,
                      String title, String snippet, double score, boolean truncated) {}

    /**
     * 检索：owner 的 user 范围 + public 范围；sourceTypes 为空查全部注册类型。
     * 每个 token 独立 LIKE（AND 语义），按命中 token 数排序。
     */
    public List<Hit> search(long ownerId, String query, Set<String> sourceTypes) {
        String normalized = query == null ? "" : query.strip();
        if (normalized.isEmpty()) return List.of();
        if (normalized.length() > MAX_QUERY) normalized = normalized.substring(0, MAX_QUERY);
        List<String> tokens = tokenize(normalized);
        if (tokens.isEmpty()) return List.of();
        Set<String> types = (sourceTypes == null || sourceTypes.isEmpty())
                ? KnowledgeSourceAdapters.SUPPORTED : sourceTypes;

        // scope 条件在最内层：先限定可见范围，再做关键词匹配与限额
        StringBuilder sql = new StringBuilder(
                "select d.doc_id docId,d.source_type sourceType,d.source_id sourceId,d.title,"
                + "c.ordinal,c.text,d.truncated ");
        sql.append("from px_ai_knowledge_chunk c join px_ai_knowledge_document d on d.doc_id=c.doc_id ");
        sql.append("where d.index_state='indexed' and d.source_type in (");
        for (int i = 0; i < types.size(); i++) sql.append(i == 0 ? "?" : ",?");
        sql.append(") and (d.scope='public' or (d.scope='user' and d.owner_id=?)) ");
        var params = new ArrayList<Object>();
        params.addAll(types);
        params.add(ownerId);
        for (String token : tokens) {
            sql.append(" and (c.text like ? or d.title like ?)");
            params.add("%" + escapeLike(token) + "%");
            params.add("%" + escapeLike(token) + "%");
        }
        sql.append(" order by d.update_time desc limit ?");
        params.add(MAX_CANDIDATES * 2);

        var rows = db.queryForList(sql.toString(), params.toArray());
        // 每来源限 3 块 + 总量 30 块
        Map<String, Integer> perSource = new LinkedHashMap<>();
        List<Map<String, Object>> bounded = new ArrayList<>();
        for (var row : rows) {
            String sourceKey = row.get("sourceType") + ":" + row.get("sourceId");
            int count = perSource.getOrDefault(sourceKey, 0);
            if (count >= PER_SOURCE) continue;
            perSource.put(sourceKey, count + 1);
            bounded.add(row);
            if (bounded.size() >= MAX_CANDIDATES) break;
        }
        // 简单相关性：命中 token 数（全部 token 已由 SQL AND 保证）+ 标题命中加权
        List<Hit> hits = new ArrayList<>();
        for (var row : bounded) {
            String text = String.valueOf(row.get("text"));
            String title = String.valueOf(row.get("title"));
            long tokenHits = tokens.stream().filter(token ->
                    title.contains(token) || text.contains(token)).count();
            double score = 0.5 + 0.5 * ((double) tokenHits / tokens.size())
                    + (title.contains(normalized) ? 0.3 : 0);
            String docId = String.valueOf(row.get("docId"));
            int ordinal = ((Number) row.get("ordinal")).intValue();
            String citationId = citations.sign(docId, ordinal, ownerId);
            hits.add(new Hit(citationId, docId, ordinal,
                    String.valueOf(row.get("sourceType")), String.valueOf(row.get("sourceId")),
                    title, snippet(text), score, Boolean.parseBoolean(String.valueOf(row.get("truncated")))));
        }
        boolean hybrid = hybridGate != null && hybridGate.hybridEnabled()
                && vectors != null && vectors.available();
        if (!hybrid) {
            // 纯文本路径：读取路径实时重验（§6.3）后按文本分数返回
            List<Hit> verified = new ArrayList<>();
            for (Hit hit : hits) {
                if (reverify(ownerId, hit)) verified.add(hit);
            }
            verified.sort((a, b) -> Double.compare(b.score(), a.score()));
            return verified.subList(0, Math.min(TOP_K, verified.size()));
        }
        // 混合路径：向量召回 + RRF 排序融合去重（两路分数不同量纲，只按排名融合）
        List<KnowledgeVectorService.VectorHit> vectorHits =
                vectors.search(ownerId, normalized, TOP_K, types);
        return fuse(ownerId, hits, vectorHits);
    }

    /** 读取路径实时重验：来源转私有/删除后立即拒绝，异步清理不是权限生效前提。 */
    private boolean reverify(long ownerId, Hit hit) {
        Long hitOwner = "blog".equals(hit.sourceType()) ? null : ownerId;
        return sourceAdapters.indexable(hit.sourceType(),
                Long.parseLong(hit.sourceId()), hitOwner);
    }

    /** Reciprocal Rank Fusion：文本与向量两路按排名融合去重，融合后再做实时重验。 */
    private List<Hit> fuse(long ownerId, List<Hit> textHits,
                           List<KnowledgeVectorService.VectorHit> vectorHits) {
        Map<String, Double> scores = new LinkedHashMap<>();
        Map<String, Hit> byCitation = new LinkedHashMap<>();
        for (int i = 0; i < textHits.size(); i++) {
            Hit hit = textHits.get(i);
            scores.merge(hit.citationId(), 1.0 / (RRF_K + i + 1), Double::sum);
            byCitation.put(hit.citationId(), hit);
        }
        for (int i = 0; i < vectorHits.size(); i++) {
            var vectorHit = vectorHits.get(i);
            String citationId = citations.sign(vectorHit.docId(), vectorHit.ordinal(), ownerId);
            scores.merge(citationId, 1.0 / (RRF_K + i + 1), Double::sum);
            if (!byCitation.containsKey(citationId)) {
                var rows = db.queryForList(
                        "select d.title,d.source_type sourceType,d.source_id sourceId,d.truncated,"
                                + "c.text from px_ai_knowledge_chunk c "
                                + "join px_ai_knowledge_document d on d.doc_id=c.doc_id "
                                + "where c.doc_id=? and c.ordinal=?",
                        vectorHit.docId(), vectorHit.ordinal());
                if (!rows.isEmpty()) {
                    var row = rows.get(0);
                    byCitation.put(citationId, new Hit(citationId, vectorHit.docId(),
                            vectorHit.ordinal(), String.valueOf(row.get("sourceType")),
                            String.valueOf(row.get("sourceId")), String.valueOf(row.get("title")),
                            snippet(String.valueOf(row.get("text"))), 0,
                            Boolean.parseBoolean(String.valueOf(row.get("truncated")))));
                }
            }
        }
        List<Hit> fused = new ArrayList<>();
        scores.entrySet().stream()
                .sorted(java.util.Map.Entry.<String, Double>comparingByValue().reversed())
                .forEach(entry -> {
                    Hit hit = byCitation.get(entry.getKey());
                    if (hit == null) return;
                    if (!reverify(ownerId, hit)) return;
                    if (fused.size() < TOP_K) fused.add(hit);
                });
        return fused;
    }

    /** detail：重验权限与来源有效性后，最多 2 个相邻块、总计 ≤6000 字符。 */
    public String expand(long ownerId, String citationId) {
        String[] parts = citations.verify(ownerId, citationId);
        if (parts == null) return null;
        String docId = parts[0];
        int ordinal = Integer.parseInt(parts[1]);
        var rows = db.queryForList(
                "select c.ordinal,c.text,d.scope,d.owner_id ownerId,d.source_type sourceType,"
                        + "d.source_id sourceId from px_ai_knowledge_chunk c "
                        + "join px_ai_knowledge_document d on d.doc_id=c.doc_id "
                        + "where c.doc_id=? and c.ordinal between ? and ? order by c.ordinal",
                docId, Math.max(0, ordinal - 1), ordinal + 1);
        if (rows.isEmpty()) return null;
        // 返回前实时重验来源：来源转私有/删除后引用立即失效
        for (var row : rows) {
            String scope = String.valueOf(row.get("scope"));
            if ("user".equals(scope)) {
                Long docOwner = row.get("ownerId") == null ? null : ((Number) row.get("ownerId")).longValue();
                if (docOwner == null || docOwner != ownerId) return null;
            }
        }
        var head = rows.get(0);
        if (!sourceAdapters.indexable(String.valueOf(head.get("sourceType")),
                Long.parseLong(String.valueOf(head.get("sourceId"))),
                head.get("ownerId") == null ? null : ((Number) head.get("ownerId")).longValue())) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        for (var row : rows) {
            if (text.length() >= 6000) break;
            if (text.length() > 0) text.append('\n');
            text.append(row.get("text"));
        }
        return text.length() > 6000 ? text.substring(0, 6000) : text.toString();
    }

    static List<String> tokenize(String query) {
        // 中文按 2-gram + 空格分词的保守组合；单字 token 不参与（噪声过大）
        List<String> tokens = new ArrayList<>();
        for (String part : query.split("[\\s，。？！、；：,.?!;:]+")) {
            if (part.isEmpty()) continue;
            if (part.chars().anyMatch(c -> c > 0x4E00 && c < 0x9FFF) && part.length() > 2) {
                // 中文长词：切 2-gram 提升召回
                for (int i = 0; i + 2 <= part.length(); i++) tokens.add(part.substring(i, i + 2));
            } else if (part.length() > 1) {
                tokens.add(part);
            }
        }
        return tokens.stream().distinct().limit(16).toList();
    }

    static String escapeLike(String token) {
        return token.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String snippet(String text) {
        String normalized = text.replaceAll("\\s+", " ").trim();
        return normalized.length() <= SNIPPET ? normalized : normalized.substring(0, SNIPPET) + "…";
    }
}
