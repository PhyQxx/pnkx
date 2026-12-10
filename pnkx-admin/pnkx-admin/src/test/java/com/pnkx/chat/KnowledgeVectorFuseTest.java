package com.pnkx.chat;

import com.pnkx.ai.embedding.EmbeddingProvider;
import com.pnkx.chat.knowledge.KnowledgeRetrievalService.Hit;
import com.pnkx.chat.knowledge.KnowledgeVectorService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** A2b：余弦相似度、向量 JSON 反序列化与混合检索降级语义。 */
class KnowledgeVectorFuseTest {

    @Test
    void 余弦同向为一正交为零反向为负() {
        assertEquals(1.0, KnowledgeVectorService.cosine(new float[]{1, 0}, new float[]{1, 0}), 1e-9);
        assertEquals(0.0, KnowledgeVectorService.cosine(new float[]{1, 0}, new float[]{0, 1}), 1e-9);
        assertEquals(-1.0, KnowledgeVectorService.cosine(new float[]{1, 0}, new float[]{-1, 0}), 1e-9);
    }

    @Test
    void 维数不匹配或零向量安全为零() {
        assertEquals(0.0, KnowledgeVectorService.cosine(new float[]{1}, new float[]{1, 0}), 1e-9);
        assertEquals(0.0, KnowledgeVectorService.cosine(new float[]{0, 0}, new float[]{1, 0}), 1e-9);
    }

    @Test
    void 向量JSON文本可反序列化() {
        float[] vector = KnowledgeVectorService.parse("[0.5, -1.25, 2.0]");
        assertArrayEquals(new float[]{0.5f, -1.25f, 2.0f}, vector, 1e-6f);
    }

    @Test
    void 提供方不可用时向量检索返回空并降级() {
        // config 缺失 → available=false → search 返回空（检索自动走纯文本路径）
        var provider = new EmbeddingProvider() {
            @Override public String model() { return "fake"; }
            @Override public int dims() { return 0; }
            @Override public List<float[]> embed(List<String> texts) { return List.of(); }
        };
        var vectorService = new KnowledgeVectorService(
                org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class), provider);
        assertFalse(vectorService.available());
        assertTrue(vectorService.search(7L, "query", 5, Set.of("blog")).isEmpty());
    }

    @Test
    void Hit引用记录结构完整() {
        var hit = new Hit("cit-1", "public:blog:1", 0, "blog", "1", "标题", "摘要", 0.9, false);
        assertEquals("cit-1", hit.citationId());
        assertEquals("public:blog:1", hit.docId());
        assertFalse(hit.truncated());
    }
}
