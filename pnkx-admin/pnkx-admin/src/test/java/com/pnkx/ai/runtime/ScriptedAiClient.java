package com.pnkx.ai.runtime;

import com.pnkx.ai.AiClient;
import com.pnkx.ai.AiRequestContext;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ThinkingBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ChatUsage;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** 测试替身：模型行为由脚本给定，不访问数据库、缓存或网络。 */
public class ScriptedAiClient extends AiClient {

    public final ScriptedModel model = new ScriptedModel();
    public Long chainModelId;
    public Long singleModelId;

    @Override
    public Model agentModelChain(Long modelId, AiRequestContext context) {
        chainModelId = modelId;
        return model;
    }

    @Override
    public Model agentModel(Long modelId, AiRequestContext context) {
        singleModelId = modelId;
        return model;
    }

    public static final class ScriptedModel implements Model {
        public final List<List<Msg>> calls = new CopyOnWriteArrayList<>();
        public final List<List<ToolSchema>> toolSchemas = new CopyOnWriteArrayList<>();
        public volatile Function<List<Msg>, Flux<ChatResponse>> script = messages -> Flux.just(text("默认回答"));

        @Override
        public String getModelName() { return "scripted"; }

        @Override
        public Flux<ChatResponse> stream(List<Msg> messages, List<ToolSchema> tools, GenerateOptions requested) {
            calls.add(messages);
            toolSchemas.add(tools == null ? List.of() : tools);
            return script.apply(messages);
        }
    }

    public static ChatResponse text(String value) {
        return ChatResponse.builder().content(List.of(TextBlock.builder().text(value).build())).build();
    }

    public static ChatResponse thinking(String value) {
        return ChatResponse.builder().content(List.of(ThinkingBlock.builder().thinking(value).build())).build();
    }

    /** 流式收尾的 usage 块：模型适配器给出的形状是空 content 列表 + usage。 */
    public static ChatResponse usage(int inputTokens, int outputTokens) {
        return ChatResponse.builder().content(List.of())
                .usage(ChatUsage.builder().inputTokens(inputTokens).outputTokens(outputTokens).build()).build();
    }
}
