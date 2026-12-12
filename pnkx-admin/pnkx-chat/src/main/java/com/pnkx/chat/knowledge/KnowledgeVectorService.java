package com.pnkx.chat.knowledge;

import com.pnkx.ai.embedding.EmbeddingProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 向量索引与检索（A2b）。索引跟随文本索引调用（失败不阻断文本索引，向量缺失仅降级）；
 * 维数或模型变化产生新 indexVersion，检索只读当前版本，禁止混写。
 * 相似度为余弦相似度（向量写入时按 model 归一与否由提供方保证；余弦对长度不敏感）。
 */
@Service
public class KnowledgeVectorService {

    private static final Logger logger = LoggerFactory.getLogger(KnowledgeVectorService.class);

    private final JdbcTemplate db;
    private final com.pnkx.ai.embedding.EmbeddingProvider provider;

    public KnowledgeVectorService(JdbcTemplate db, com.pnkx.ai.embedding.EmbeddingProvider provider) {
        this.db = db;
        this.provider = provider;
    }

    /** 提供方可用（配置完整）时才启用混合模式；否则检索自动降级文本。 */
    public boolean available() {
        try {
            return provider.dims() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** 为文档当前块生成向量；失败只记录日志（文本索引不受影响，重索引时补齐）。 */
    public void indexDocument(String docId) {
        if (!available()) return;
        try {
            var rows = db.queryForList(
                    "select ordinal,text from px_ai_knowledge_chunk where doc_id=? order by ordinal",
                    docId);
            if (rows.isEmpty()) return;
            List<String> texts = rows.stream().map(r -> String.valueOf(r.get("text"))).toList();
            List<float[]> vectors = provider.embed(texts);
            String version = provider.indexVersion();
            int dims = provider.dims();
            db.update("DELETE FROM px_ai_knowledge_vector WHERE doc_id=? AND index_version=?",
                    docId, version);
            for (int i = 0; i < rows.size(); i++) {
                int ordinal = ((Number) rows.get(i).get("ordinal")).intValue();
                db.update("INSERT INTO px_ai_knowledge_vector(doc_id,ordinal,embedding,dims,model,"
                        + "index_version) VALUES(?,?,?,?,?,?)",
                        docId, ordinal, serialize(vectors.get(i)), dims, provider.model(), version);
            }
        } catch (Exception failure) {
            logger.warn("向量索引失败 docId={} : {}", docId, failure.getMessage());
        }
    }

    public record VectorHit(String docId, int ordinal, double similarity) {}

    public void deleteDocument(String docId) {
        db.update("DELETE FROM px_ai_knowledge_vector WHERE doc_id=?", docId);
    }

    /** 当前版本内向量召回（余弦 top-K）；不可用返回空。 */
    public List<VectorHit> search(long ownerId, String query, int topK, Set<String> sourceTypes) {
        if (!available()) return List.of();
        try {
            float[] queryVector = provider.embed(List.of(query)).get(0);
            String version = provider.indexVersion();
            var rows = db.queryForList(
                    "select v.doc_id docId,v.ordinal,v.embedding,d.source_type sourceType,"
                            + "d.source_id sourceId,d.owner_id ownerId "
                            + "from px_ai_knowledge_vector v "
                            + "join px_ai_knowledge_document d on d.doc_id=v.doc_id "
                            + "where v.index_version=? and v.dims=? "
                            + "and (d.scope='public' or (d.scope='user' and d.owner_id=?))",
                    version, provider.dims(), ownerId);
            // scope 先过滤（与文本召回一致），余弦相似度排序，每来源限 3 块
            Map<String, Integer> perSource = new java.util.LinkedHashMap<>();
            List<VectorHit> hits = new ArrayList<>();
            for (var row : rows) {
                String sourceType = String.valueOf(row.get("sourceType"));
                if (sourceTypes != null && !sourceTypes.contains(sourceType)) continue;
                String sourceKey = sourceType + ":" + row.get("sourceId");
                int count = perSource.getOrDefault(sourceKey, 0);
                if (count >= 3) continue;
                double similarity = cosine(parse(row.get("embedding")), queryVector);
                hits.add(new VectorHit(String.valueOf(row.get("docId")),
                        ((Number) row.get("ordinal")).intValue(), similarity));
                perSource.put(sourceKey, count + 1);
            }
            hits.sort((a, b) -> Double.compare(b.similarity(), a.similarity()));
            return hits.subList(0, Math.min(topK, hits.size()));
        } catch (Exception failure) {
            logger.warn("向量检索失败，降级文本: {}", failure.getMessage());
            return List.of();
        }
    }

    public static float[] parse(Object embedding) {
        // MEDIUMTEXT 存储 JSON 数组文本
        String text = String.valueOf(embedding).replaceAll("[\\[\\]\\s]", "");
        String[] parts = text.split(",");
        float[] vector = new float[parts.length];
        for (int i = 0; i < parts.length; i++) vector[i] = Float.parseFloat(parts[i]);
        return vector;
    }

    public static double cosine(float[] a, float[] b) {
        if (a.length != b.length || a.length == 0) return 0;
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        if (normA == 0 || normB == 0) return 0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private static String serialize(float[] vector) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) out.append(',');
            out.append(vector[i]);
        }
        return out.append(']').toString();
    }
    /** 向量覆盖率（A2b 监控）：已索引文本块中有向量（当前版本）的占比。 */
    public Map<String, Object> coverage() {
        if (!available()) {
            return Map.of("available", false);
        }
        String version = provider.indexVersion();
        var rows = db.queryForList(
                "select (select count(*) from px_ai_knowledge_chunk) textChunks,"
                    + "(select count(*) from px_ai_knowledge_vector where index_version=?) vectorChunks",
                version);
        long textChunks = rows.isEmpty() || rows.get(0).get("textChunks") == null
                ? 0 : ((Number) rows.get(0).get("textChunks")).longValue();
        long vectorChunks = rows.isEmpty() || rows.get(0).get("vectorChunks") == null
                ? 0 : ((Number) rows.get(0).get("vectorChunks")).longValue();
        double ratio = textChunks == 0 ? 1.0 : (double) vectorChunks / textChunks;
        return Map.of("available", true, "textChunks", textChunks,
                "vectorChunks", vectorChunks, "coverageRatio", Math.round(ratio * 100) / 100.0,
                "indexVersion", version);
    }

    /** 管理端探针（TD-02）：端点连通性/延迟/维度 + 覆盖率与未向量化分块数。 */
    public Map<String, Object> probe() {
        EmbeddingProvider.Health health = provider.healthCheck();
        Map<String, Object> result = new LinkedHashMap<>(coverage());
        result.put("probeOk", health.ok());
        result.put("probeLatencyMs", health.latencyMs());
        result.put("returnedDims", health.returnedDims());
        result.put("configuredDims", available() ? provider.dims() : 0);
        result.put("model", health.model());
        result.put("error", health.error() == null ? "" : health.error());
        if (Boolean.TRUE.equals(result.get("available"))) {
            long text = ((Number) result.getOrDefault("textChunks", 0)).longValue();
            long vectorized = ((Number) result.getOrDefault("vectorChunks", 0)).longValue();
            result.put("unvectorizedChunks", Math.max(0, text - vectorized));
        } else {
            result.put("unvectorizedChunks", null);
        }
        return result;
    }

}
