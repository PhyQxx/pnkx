package com.pnkx.chat.knowledge;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.embedding.EmbeddingProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TD-02 A2b 召回率评估（手动触发，不进 CI）：
 * 需同时设置 PNKX_TEST_MYSQL_URL（指向带知识索引数据的库）与 PNKX_EVAL_KNOWLEDGE=true，
 * 避免常规全量套件（仅带 PNKX_TEST_MYSQL_URL）误触。混合路径另需 sys_config 的
 * ai.knowledge.embedding 配置与可达的 embedding 端点（会真实调用并计费）。
 * 对比「纯 LIKE 检索」与「混合向量检索」的 Recall@5 与 MRR，结果仅打印，不做通过性断言。
 *
 * @author PHY
 */
@Tag("manual-eval")
@EnabledIfEnvironmentVariable(named = "PNKX_TEST_MYSQL_URL", matches = ".+")
@EnabledIfEnvironmentVariable(named = "PNKX_EVAL_KNOWLEDGE", matches = "true")
class KnowledgeRecallEvalTest {

    private static final long EVAL_OWNER_ID = 1L;
    private static KnowledgeRetrievalService retrieval;
    private static KnowledgeVectorService vectors;
    private static JdbcTemplate db;

    @BeforeAll
    static void wire() throws Exception {
        var ds = new DriverManagerDataSource(
                System.getenv("PNKX_TEST_MYSQL_URL"), "root", "pnkx_local_test_only");
        db = new JdbcTemplate(ds);
        EmbeddingProvider provider = new OpenAiCompatibleEmbeddingProvider(db);
        vectors = new KnowledgeVectorService(db, provider);
        var citations = new KnowledgeCitationService(db, "pnkx-citation-default-salt");
        var adapters = new KnowledgeSourceAdapters(db);
        retrieval = new KnowledgeRetrievalService(db, citations, adapters, vectors);
    }

    @Test
    void evalRecallAt5AndMrr() throws Exception {
        String raw = new ClassPathResource("ai-eval/knowledge-eval-cases.json")
                .getContentAsString(StandardCharsets.UTF_8);
        JSONArray cases = JSON.parseObject(raw).getJSONArray("cases");
        assertTrue(cases.size() >= 10, "评估集至少 10 条用例，当前 " + cases.size());

        // 期望来源：按标题关键词解析为 sourceId（sourceType:sourceId 去重）
        List<Set<String>> expected = new ArrayList<>();
        for (int i = 0; i < cases.size(); i++) {
            JSONObject item = cases.getJSONObject(i);
            Set<String> ids = new LinkedHashSet<>();
            for (Object keyword : item.getJSONArray("expectedTitleKeywords")) {
                String like = "%" + keyword + "%";
                db.queryForList(
                        "select source_type, source_id from px_ai_knowledge_document"
                                + " where index_state='indexed' and title like ? limit 20",
                        like).forEach(row -> ids.add(row.get("source_type") + ":" + row.get("source_id")));
            }
            expected.add(ids);
        }

        boolean vectorAvailable = vectors.available();
        System.out.printf("%n=== TD-02 知识召回评估：%d 条用例，向量可用=%s（模型=%s）===%n",
                cases.size(), vectorAvailable, vectorAvailable ? vectors.probe().get("model") : "-");
        System.out.printf("%-10s %-8s | %8s %8s | %8s %8s%n",
                "case", "category", "LIKE@5", "LIKE-MRR", "HYB@5", "HYB-MRR");

        double likeRecallSum = 0, likeMrrSum = 0, hybRecallSum = 0, hybMrrSum = 0;
        int evaluated = 0;
        for (int i = 0; i < cases.size(); i++) {
            JSONObject item = cases.getJSONObject(i);
            Set<String> wanted = expected.get(i);
            if (wanted.isEmpty()) {
                System.out.printf("%-10s %-8s | （评估库中无匹配标题，跳过）%n",
                        item.getString("id"), item.getString("category"));
                continue;
            }
            evaluated++;
            List<KnowledgeRetrievalService.Hit> likeHits = searchWithHybridGate(false,
                    item.getString("query"));
            List<KnowledgeRetrievalService.Hit> hybHits = searchWithHybridGate(true,
                    item.getString("query"));
            double likeRecall = recallAt5(likeHits, wanted), hybRecall = recallAt5(hybHits, wanted);
            double likeMrr = mrr(likeHits, wanted), hybMrr = mrr(hybHits, wanted);
            likeRecallSum += likeRecall;
            likeMrrSum += likeMrr;
            hybRecallSum += hybRecall;
            hybMrrSum += hybMrr;
            System.out.printf("%-10s %-8s | %8.2f %8.3f | %8.2f %8.3f%n",
                    item.getString("id"), item.getString("category"), likeRecall, likeMrr, hybRecall, hybMrr);
        }
        if (evaluated > 0) {
            System.out.printf("%n=== 汇总（%d 条有效用例）===%nLIKE   Recall@5=%.3f MRR=%.3f%nHYBRID Recall@5=%.3f MRR=%.3f%n",
                    evaluated, likeRecallSum / evaluated, likeMrrSum / evaluated,
                    hybRecallSum / evaluated, hybMrrSum / evaluated);
        } else {
            System.out.println("评估库无可评估用例：请先导入真实内容并重建知识索引（POST /ai/knowledge/rebuild/{sourceType}）。");
        }
    }

    /** 按门控开关执行检索；hybridEnabled=false 时为纯 LIKE 路径。 */
    private List<KnowledgeRetrievalService.Hit> searchWithHybridGate(boolean enabled, String query)
            throws Exception {
        Field gate = KnowledgeRetrievalService.class.getDeclaredField("hybridGate");
        gate.setAccessible(true);
        gate.set(retrieval, enabled ? (KnowledgeHybridGate) () -> true : null);
        return retrieval.search(EVAL_OWNER_ID, query, Set.of());
    }

    /** Recall@5：前 5 个命中来源覆盖期望来源的比例。 */
    private static double recallAt5(List<KnowledgeRetrievalService.Hit> hits, Set<String> wanted) {
        Set<String> top5 = new LinkedHashSet<>();
        for (KnowledgeRetrievalService.Hit hit : hits) {
            if (top5.size() >= 5) break;
            top5.add(hit.sourceType() + ":" + hit.sourceId());
        }
        top5.retainAll(wanted);
        return wanted.isEmpty() ? 0 : (double) top5.size() / wanted.size();
    }

    /** MRR：第一个期望来源的倒数排名。 */
    private static double mrr(List<KnowledgeRetrievalService.Hit> hits, Set<String> wanted) {
        int rank = 1;
        for (KnowledgeRetrievalService.Hit hit : hits) {
            if (rank > 10) break;
            if (wanted.contains(hit.sourceType() + ":" + hit.sourceId())) return 1.0 / rank;
            rank++;
        }
        return 0;
    }
}
