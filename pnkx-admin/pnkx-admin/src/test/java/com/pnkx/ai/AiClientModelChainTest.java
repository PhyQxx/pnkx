package com.pnkx.ai;

import com.pnkx.ai.domain.po.PxAiModelConfig;
import com.pnkx.ai.mapper.PxAiModelConfigMapper;
import com.pnkx.common.core.redis.RedisCache;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ChatUsage;
import io.agentscope.core.model.Model;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.ThinkingBlock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** agentModelChain：普通对话收敛到运行时后，保持与 chatStream 相同的多模型回退口径。 */
public class AiClientModelChainTest {
    private AiClient client;
    private PxAiModelConfigMapper mapper;
    private Model primary;
    private Model backup;
    private ChatResponse text;
    private ChatResponse usageOnly;

    @BeforeEach
    public void setUp() {
        client = new AiClient();
        mapper = mock(PxAiModelConfigMapper.class);
        primary = mock(Model.class);
        backup = mock(Model.class);
        ReflectionTestUtils.setField(client, "aiModelConfigMapper", mapper);
        ReflectionTestUtils.setField(client, "redisCache", mock(RedisCache.class));
        Map<Long, Model> cache = (Map<Long, Model>) ReflectionTestUtils.getField(client, "modelCache");
        cache.put(1L, primary);
        cache.put(2L, backup);
        when(mapper.selectEnabledModelsForFallback()).thenReturn(List.of(config(1L), config(2L)));
        when(mapper.selectPxAiModelConfigById(2L)).thenReturn(config(2L));
        text = chunk(TextBlock.builder().text("备用回答").build());
        usageOnly = ChatResponse.builder()
                .usage(ChatUsage.builder().inputTokens(12).outputTokens(5).build()).build();
        when(backup.stream(anyList(), any(), any())).thenReturn(Flux.just(text, usageOnly));
    }

    private static PxAiModelConfig config(long id) {
        PxAiModelConfig config = new PxAiModelConfig();
        config.setId(id);
        config.setModelKey("model-" + id);
        config.setTemperature(0.7);
        return config;
    }

    private static ChatResponse chunk(io.agentscope.core.message.ContentBlock block) {
        return ChatResponse.builder().content(List.of(block)).build();
    }

    private List<ChatResponse> run(Long modelId) {
        return client.agentModelChain(modelId, AiRequestContext.create("1", null, "req", null,
                Duration.ofSeconds(20))).stream(List.of(), null, null).collectList().block();
    }

    /** 只看可见文本分片；收尾的 usage 块没有文本。 */
    private static List<String> texts(List<ChatResponse> responses) {
        return responses.stream().map(AiClient::text).filter(value -> !value.isEmpty()).toList();
    }

    @Test
    public void 主模型成功时不启用备用模型且保留收尾用量() {
        when(primary.stream(anyList(), any(), any())).thenReturn(Flux.just(chunk(TextBlock.builder().text("主回答").build()), usageOnly));

        List<ChatResponse> responses = run(null);

        assertEquals(List.of("主回答"), texts(responses));
        assertEquals(1, responses.stream().filter(response -> response.getUsage() != null).count());
        verifyNoInteractions(backup);
    }

    @Test
    public void 主模型失败时切换备用模型() {
        when(primary.stream(anyList(), any(), any())).thenReturn(Flux.error(new IllegalStateException("offline")));

        assertEquals(List.of("备用回答"), texts(run(null)));
    }

    @Test
    public void 主模型只有思考块或只有用量块时同样切换() {
        when(primary.stream(anyList(), any(), any()))
                .thenReturn(Flux.just(chunk(ThinkingBlock.builder().thinking("只思考").build()), usageOnly));
        assertEquals(List.of("备用回答"), texts(run(null)));
        verify(primary, times(1)).stream(anyList(), any(), any());

        when(primary.stream(anyList(), any(), any())).thenReturn(Flux.just(usageOnly));
        assertEquals(List.of("备用回答"), texts(run(null)));
    }

    @Test
    public void 已输出文本后出错不再切换模型() {
        when(primary.stream(anyList(), any(), any())).thenReturn(Flux.concat(
                Flux.just(chunk(TextBlock.builder().text("部分回答").build())),
                Flux.error(new IllegalStateException("broken"))));

        assertThrows(IllegalStateException.class, () -> run(null));
        verifyNoInteractions(backup);
    }

    @Test
    public void 可见文本空闲超时切换备用模型且思考块不能续命() {
        ReflectionTestUtils.setField(client, "idleTimeoutSeconds", 1L);
        ChatResponse reasoning = chunk(ThinkingBlock.builder().thinking("…").build());
        when(primary.stream(anyList(), any(), any())).thenReturn(
                Flux.concat(Flux.just(reasoning), Flux.interval(Duration.ofMillis(50)).map(ignored -> reasoning)));

        assertEquals(List.of("备用回答"), texts(run(null)));
    }

    @Test
    public void 全部失败时终止() {
        when(primary.stream(anyList(), any(), any())).thenReturn(Flux.error(new IllegalStateException("offline")));
        when(backup.stream(anyList(), any(), any())).thenReturn(Flux.error(new IllegalStateException("offline")));

        assertThrows(IllegalStateException.class, () -> run(null));
    }

    @Test
    public void 未配置启用模型时终止() {
        when(mapper.selectEnabledModelsForFallback()).thenReturn(List.of());

        assertThrows(IllegalStateException.class, () -> run(null));
        verifyNoInteractions(primary, backup);
    }

    @Test
    public void 显式选择的模型不回退() {
        when(backup.stream(anyList(), any(), any())).thenReturn(Flux.error(new IllegalStateException("offline")));

        assertThrows(IllegalStateException.class, () -> run(2L));
        verifyNoInteractions(primary);
    }

    @Test
    public void 链上实际使用的模型名随切换更新() {
        Model chain = client.agentModelChain(null, AiRequestContext.create("1", null, "req", null, Duration.ofSeconds(20)));
        when(primary.stream(anyList(), any(), any())).thenReturn(Flux.error(new IllegalStateException("offline")));
        assertEquals("model-1", chain.getModelName());

        chain.stream(List.of(), null, null).collectList().block();

        assertEquals("model-2", chain.getModelName());
    }
}
