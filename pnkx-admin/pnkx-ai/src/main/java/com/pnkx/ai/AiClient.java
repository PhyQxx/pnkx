package com.pnkx.ai;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.domain.po.PxAiModelConfig;
import com.pnkx.ai.mapper.PxAiModelConfigMapper;
import com.pnkx.common.constant.RedisConstants;
import com.pnkx.common.core.domain.model.LoginUser;
import com.pnkx.common.core.redis.RedisCache;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** OpenAI-compatible model access; domain operations remain outside this client. */
@Component
public class AiClient {
    private static final Logger logger = LoggerFactory.getLogger(AiClient.class);
    @Resource private PxAiModelConfigMapper aiModelConfigMapper;
    @Resource private RedisCache redisCache;
    @Value("${ai.model.idle-timeout-seconds:60}") private long idleTimeoutSeconds = 60;
    @Value("${ai.model.chunk-idle-timeout-seconds:60}") private long chunkIdleTimeoutSeconds = 60;
    @Value("${ai.model.request-timeout-seconds:180}") private long requestTimeoutSeconds = 180;
    private final ConcurrentHashMap<Long, Model> modelCache = new ConcurrentHashMap<>();
    // Compatibility bridge for existing synchronous handlers. New async entry points pass context explicitly.
    private static final ThreadLocal<Boolean> thinkingOverride = new ThreadLocal<>();
    private static final ThreadLocal<AiRequestContext> requestContext = new ThreadLocal<>();

    public AiRequestContext context() {
        AiRequestContext existing = requestContext.get();
        if (existing != null) return existing;
        String userId = null;
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof LoginUser login
                && login.getUser() != null && login.getUser().getUserId() != null) {
            userId = String.valueOf(login.getUser().getUserId());
        }
        return AiRequestContext.create(userId, null, null, thinkingOverride.get(), Duration.ofSeconds(requestTimeoutSeconds));
    }

    public static void setRequestContext(AiRequestContext context) { requestContext.set(context); }
    public static void clearRequestContext() { requestContext.remove(); }
    public static void setThinkingOverride(Boolean thinking) {
        if (thinking == null) thinkingOverride.remove(); else thinkingOverride.set(thinking);
    }
    public static void clearThinkingOverride() { thinkingOverride.remove(); }

    public JSONObject chat(String system, String question) {
        AiRequestContext context = context();
        for (PxAiModelConfig config : aiModelConfigMapper.selectEnabledModelsForFallback()) {
            JSONObject result = chatWithModel(config, system, question, context);
            if (result != null) return result;
            if (Thread.currentThread().isInterrupted() || expired(context)) return null;
        }
        return null;
    }

    public JSONObject chatWithModelId(String system, String question, Long modelId) {
        PxAiModelConfig config = aiModelConfigMapper.selectPxAiModelConfigById(modelId);
        return config == null ? null : chatWithModel(config, system, question, context());
    }

    private JSONObject chatWithModel(PxAiModelConfig config, String system, String question, AiRequestContext context) {
        String redisKey = context.identified() ? RedisConstants.AI_RESPONSE_CACHE
                + buildCacheKey(config, system, question, context.userId(), context.thinking()) : null;
        try {
            context.remaining();
            if (redisKey != null) {
                try {
                    JSONObject cached = redisCache.getCacheObject(redisKey);
                    if (cached != null) return cached;
                } catch (Exception e) { logger.warn("AI响应缓存读取失败，继续调用模型"); }
            }
            List<ChatResponse> responses = streamModel(config, AiMessages.request(system, List.of(), question), context)
                    .collectList().block(context.remaining());
            String content = responses == null ? "" : responses.stream().map(AiClient::text).reduce("", String::concat);
            if (content.isEmpty()) return null;
            JSONObject result = new JSONObject().fluentPut("content", content).fluentPut("model", config.getModelKey());
            if (redisKey != null) {
                try { redisCache.setCacheObject(redisKey, result, 1, TimeUnit.HOURS); }
                catch (Exception e) { logger.warn("AI响应缓存写入失败，仍返回模型结果"); }
            }
            return result;
        } catch (Exception e) {
            logger.warn("AI模型调用失败 id={} type={}", config.getId(), e.getClass().getSimpleName());
            return null;
        }
    }

    public Flux<ChatResponse> chatStream(String system, String question) {
        return chatStream(system, List.of(), question, null, context());
    }

    public Flux<ChatResponse> chatStreamWithModelId(String system, String question, Long modelId) {
        return chatStream(system, List.of(), question, modelId, context());
    }

    public Flux<ChatResponse> chatStream(String system, List<Msg> history, String question,
                                         Long modelId, AiRequestContext context) {
        List<Msg> messages = AiMessages.request(system, history, question);
        List<PxAiModelConfig> configs = modelId == null ? aiModelConfigMapper.selectEnabledModelsForFallback()
                : java.util.Optional.ofNullable(aiModelConfigMapper.selectPxAiModelConfigById(modelId))
                        .map(List::of).orElse(List.of());
        return streamFallback(configs, 0, messages, context);
    }

    private Flux<ChatResponse> streamFallback(List<PxAiModelConfig> configs, int index,
                                               List<Msg> messages, AiRequestContext context) {
        return Flux.defer(() -> {
            context.remaining();
            if (index >= configs.size()) return Flux.error(new IllegalStateException("所有启用的AI模型均不可用或未配置"));
            AtomicBoolean emitted = new AtomicBoolean();
            return streamModel(configs.get(index), messages, context).doOnNext(value -> emitted.set(true))
                    .onErrorResume(error -> emitted.get() || expired(context) ? Flux.error(error)
                            : streamFallback(configs, index + 1, messages, context));
        });
    }

    private Flux<ChatResponse> streamModel(PxAiModelConfig config, List<Msg> messages, AiRequestContext context) {
        return Flux.defer(() -> enforceDeadline(getOrCreateModel(config)
                .stream(messages, null, options(config, context.thinking()))
                .timeout(Duration.ofSeconds(chunkIdleTimeoutSeconds))
                .filter(response -> !text(response).isEmpty())
                .timeout(Duration.ofSeconds(idleTimeoutSeconds))
                .switchIfEmpty(Flux.error(new IllegalStateException("模型未返回文本"))), context));
    }

    public static <T> Flux<T> enforceDeadline(Flux<T> source, AiRequestContext context) {
        return Flux.defer(() -> source.timeout(deadlineTimer(context), ignored -> deadlineTimer(context)));
    }

    private static Mono<Long> deadlineTimer(AiRequestContext context) {
        return Mono.defer(() -> {
            long remaining = context.deadlineNanos() - System.nanoTime();
            return remaining <= 0 ? Mono.error(new java.util.concurrent.TimeoutException("AI请求总时限已到"))
                    : Mono.delay(Duration.ofNanos(remaining));
        });
    }

    private static boolean expired(AiRequestContext context) {
        try { context.remaining(); return false; } catch (IllegalStateException e) { return true; }
    }

    public static String text(ChatResponse response) {
        if (response == null || response.getContent() == null) return "";
        StringBuilder out = new StringBuilder();
        response.getContent().forEach(block -> {
            if (block instanceof TextBlock text && text.getText() != null) out.append(text.getText());
        });
        return out.toString();
    }

    public Long defaultModelId() {
        return aiModelConfigMapper.selectEnabledModelsForFallback().stream().findFirst().map(PxAiModelConfig::getId).orElse(null);
    }

    /** Agent runtime gets the same DB-selected model, without response caching. */
    public Model agentModel(Long modelId, AiRequestContext context) {
        PxAiModelConfig config = modelId == null ? aiModelConfigMapper.selectEnabledModelsForFallback().stream()
                .findFirst().orElseThrow(() -> new IllegalStateException("未配置启用模型"))
                : aiModelConfigMapper.selectPxAiModelConfigById(modelId);
        if (config == null || "0".equals(config.getIsEnabled())) throw new IllegalArgumentException("模型不可用");
        return runtimeModel(config, context);
    }

    /**
     * The {@link #chatStream} model fallback chain exposed as one runtime Model: until visible
     * text is produced, a failing, stalling or empty model hands over to the next enabled one.
     * Only the trailing usage-only chunk is kept (it carries the token accounting); reasoning-only
     * chunks are dropped exactly as {@link #chatStream} drops them.
     */
    public Model agentModelChain(Long modelId, AiRequestContext context) {
        List<PxAiModelConfig> configs = modelId == null ? aiModelConfigMapper.selectEnabledModelsForFallback()
                : java.util.Optional.ofNullable(aiModelConfigMapper.selectPxAiModelConfigById(modelId))
                        .map(List::of).orElse(List.of());
        AtomicReference<PxAiModelConfig> active = new AtomicReference<>(configs.isEmpty() ? null : configs.get(0));
        return new Model() {
            @Override public String getModelName() {
                PxAiModelConfig config = active.get();
                return config == null ? "unconfigured" : config.getModelKey();
            }

            @Override public Flux<ChatResponse> stream(List<Msg> messages,
                                                       List<io.agentscope.core.model.ToolSchema> tools,
                                                       GenerateOptions requested) {
                return fallbackChain(configs, 0, messages, tools, requested, context, active);
            }
        };
    }

    private Flux<ChatResponse> fallbackChain(List<PxAiModelConfig> configs, int index, List<Msg> messages,
                                             List<io.agentscope.core.model.ToolSchema> tools,
                                             GenerateOptions requested, AiRequestContext context,
                                             AtomicReference<PxAiModelConfig> active) {
        return Flux.defer(() -> {
            context.remaining();
            if (index >= configs.size()) {
                return Flux.error(new IllegalStateException("所有启用的AI模型均不可用或未配置"));
            }
            PxAiModelConfig config = configs.get(index);
            active.set(config);
            AtomicBoolean emittedText = new AtomicBoolean();
            AtomicReference<ChatResponse> trailingUsage = new AtomicReference<>();
            return runtimeModel(config, context).stream(messages, tools, requested)
                    .<ChatResponse>handle((response, sink) -> {
                        if (!text(response).isEmpty()) sink.next(response);
                        else if (response.getUsage() != null) trailingUsage.set(response);
                    })
                    // 可见文本空闲超时：只到达思考块不算“仍在输出”
                    .timeout(Duration.ofSeconds(idleTimeoutSeconds))
                    .doOnNext(ignored -> emittedText.set(true))
                    .switchIfEmpty(Flux.error(new IllegalStateException("模型未返回文本")))
                    // 没有产出文本就不下发 usage，保证切换到下一个模型时不残留上一个模型的分片
                    .concatWith(Flux.defer(() -> trailingUsage.get() == null
                            ? Flux.empty() : Flux.just(trailingUsage.get())))
                    .onErrorResume(error -> emittedText.get() || expired(context) ? Flux.error(error)
                            : fallbackChain(configs, index + 1, messages, tools, requested, context, active));
        });
    }

    private Model runtimeModel(PxAiModelConfig config, AiRequestContext context) {
        Model delegate = getOrCreateModel(config);
        return new Model() {
            public String getModelName() { return delegate.getModelName(); }
            public Flux<ChatResponse> stream(List<Msg> messages, List<io.agentscope.core.model.ToolSchema> tools,
                                              GenerateOptions requested) {
                return enforceDeadline(Flux.defer(() -> delegate.stream(messages, tools, GenerateOptions.mergeOptions(requested, options(config, context.thinking()))))
                        .timeout(Duration.ofSeconds(chunkIdleTimeoutSeconds)), context);
            }
        };
    }

    private GenerateOptions options(PxAiModelConfig config, Boolean thinking) {
        GenerateOptions.Builder builder = GenerateOptions.builder().temperature(config.getTemperature())
                .executionConfig(io.agentscope.core.model.ExecutionConfig.builder().maxAttempts(1).build());
        Boolean effective = thinking == null ? config.getThinking() : thinking;
        if (effective != null) builder.additionalBodyParam("thinking", Map.of("type", effective ? "enabled" : "disabled"));
        return builder.build();
    }

    private Model createModel(PxAiModelConfig config) {
        return OpenAIChatModel.builder().apiKey(config.getApiKey()).modelName(config.getModelKey())
                .baseUrl(config.getBaseUrl()).stream(true).generateOptions(options(config, null)).build();
    }

    private Model getOrCreateModel(PxAiModelConfig config) {
        return modelCache.computeIfAbsent(config.getId(), ignored -> createModel(config));
    }

    public void testConnection(PxAiModelConfig config) {
        AiRequestContext context = AiRequestContext.create(null, null, null, config.getThinking(), Duration.ofSeconds(30));
        List<ChatResponse> responses = enforceDeadline(createModel(config)
                .stream(AiMessages.request("你是一个连接测试助手。", List.of(), "请仅回复 OK"), null, null)
                .filter(response -> !text(response).isEmpty()), context).collectList().block(context.remaining());
        if (responses == null || responses.isEmpty()) throw new IllegalStateException("模型未返回文本");
    }

    public static String buildCacheKey(PxAiModelConfig config, String system, String question, Long userId) {
        return buildCacheKey(config, system, question, userId == null ? null : userId.toString(), null);
    }

    public static String buildCacheKey(PxAiModelConfig config, String system, String question,
                                        String userId, Boolean thinking) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("匿名调用不使用响应缓存");
        Boolean effective = thinking == null ? config.getThinking() : thinking;
        // Hash credentials as part of config identity; never include plaintext credentials in Redis keys/logs.
        String configFingerprint = sha256(JSONObject.toJSONString(java.util.Arrays.asList(config.getId(),
                config.getModelKey(), config.getBaseUrl(), config.getApiKey(), config.getTemperature(), effective)));
        return "ai:v2:" + userId + ":" + configFingerprint + ":"
                + sha256(JSONObject.toJSONString(List.of("system", system == null ? "" : system,
                        "user", question == null ? "" : question)));
    }

    private static String sha256(String value) {
        try { return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public void clearModelCache(Long modelId) { modelCache.remove(modelId); }
    public void clearAllModelCache() { modelCache.clear(); }
}
