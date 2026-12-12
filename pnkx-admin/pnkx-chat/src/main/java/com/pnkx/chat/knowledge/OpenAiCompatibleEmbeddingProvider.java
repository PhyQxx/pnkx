package com.pnkx.chat.knowledge;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.embedding.EmbeddingProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenAI 兼容 /embeddings 端点实现。端点/密钥/模型从 sys_config 键
 * {@code ai.knowledge.embedding}（JSON：baseUrl/apiKey/model/dims）读取；
 * 配置缺失或不完整时 provider 不可用，检索降级文本路径（§6.5 降级语义）。
 * 密钥不进日志；单次批次 ≤16 条。
 */
@Component
@Primary
public class OpenAiCompatibleEmbeddingProvider implements EmbeddingProvider {

    private static final String CONFIG_KEY = "ai.knowledge.embedding";
    private static final int BATCH = 16;

    private final JdbcTemplate db;
    private final HttpClient http;

    @Value("${ai.knowledge.embedding-timeout-seconds:20}")
    private int timeoutSeconds = 20;

    public OpenAiCompatibleEmbeddingProvider(JdbcTemplate db) {
        this.db = db;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    private record Config(String baseUrl, String apiKey, String model, int dims) {
        boolean valid() {
            return baseUrl != null && !baseUrl.isBlank() && model != null && !model.isBlank() && dims > 0;
        }
    }

    private Config config() {
        try {
            var rows = db.queryForList(
                    "select config_value from sys_config where config_key=? order by config_id limit 1",
                    CONFIG_KEY);
            if (rows.isEmpty()) return null;
            JSONObject json = JSON.parseObject(String.valueOf(rows.get(0).get("config_value")));
            if (json == null) return null;
            Config config = new Config(json.getString("baseUrl"), json.getString("apiKey"),
                    json.getString("model"), json.getIntValue("dims"));
            return config.valid() ? config : null;
        } catch (Exception unavailable) {
            return null;
        }
    }

    @Override
    public String model() {
        Config config = config();
        return config == null ? "embedding-unconfigured" : config.model();
    }

    @Override
    public int dims() {
        Config config = config();
        return config == null ? 0 : config.dims();
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        Config config = config();
        if (config == null) throw new IllegalStateException("向量配置缺失，向量检索不可用");
        List<float[]> result = new ArrayList<>();
        for (int i = 0; i < texts.size(); i += BATCH) {
            result.addAll(embedBatch(config, texts.subList(i, Math.min(texts.size(), i + BATCH))));
        }
        return result;
    }

    /** 短文本探针：实测 HTTP 连通性、往返延迟与返回维度；维度与配置不一致时 ok=true 但附带告警。 */
    @Override
    public EmbeddingProvider.Health healthCheck() {
        Config config = config();
        if (config == null) {
            return new EmbeddingProvider.Health(false, 0, 0, model(),
                    "向量配置缺失或不完整（sys_config: " + CONFIG_KEY + "）");
        }
        long start = System.currentTimeMillis();
        try {
            List<float[]> vectors = embedBatch(config, List.of("ping"));
            long latency = System.currentTimeMillis() - start;
            int dims = vectors.isEmpty() ? 0 : vectors.get(0).length;
            if (dims == 0) {
                return new EmbeddingProvider.Health(false, latency, 0, config.model(), "端点返回空向量");
            }
            String warning = dims != config.dims()
                    ? "返回维度 " + dims + " 与配置 dims=" + config.dims() + " 不一致，必须以新 indexVersion 重建索引"
                    : null;
            return new EmbeddingProvider.Health(true, latency, dims, config.model(), warning);
        } catch (Exception e) {
            return new EmbeddingProvider.Health(false, System.currentTimeMillis() - start, 0,
                    config.model(), e.getMessage());
        }
    }

    private List<float[]> embedBatch(Config config, List<String> batch) {
        JSONObject body = new JSONObject();
        body.put("model", config.model());
        body.put("input", batch);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(config.baseUrl().replaceAll("/+$", "") + "/embeddings"))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + config.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(body.toJSONString()))
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("embedding 端点返回 " + response.statusCode());
            }
            JSONObject payload = JSON.parseObject(response.body());
            JSONArray data = payload.getJSONArray("data");
            if (data == null || data.size() != batch.size()) {
                throw new IllegalStateException("embedding 返回条数不匹配");
            }
            List<float[]> vectors = new ArrayList<>();
            for (int i = 0; i < data.size(); i++) {
                JSONArray embedding = data.getJSONObject(i).getJSONArray("embedding");
                float[] vector = new float[embedding.size()];
                for (int j = 0; j < embedding.size(); j++) {
                    vector[j] = embedding.getFloatValue(j);
                }
                vectors.add(vector);
            }
            return vectors;
        } catch (java.io.IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException("embedding 调用失败: " + e.getMessage(), e);
        }
    }
}
