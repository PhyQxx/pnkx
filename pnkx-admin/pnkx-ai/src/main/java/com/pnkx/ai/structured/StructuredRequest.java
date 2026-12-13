package com.pnkx.ai.structured;

import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.runtime.AgentRunRequest;
import io.agentscope.core.message.Msg;

import java.util.List;

/**
 * Typed structured generation input. The output DTO and schema always resolve from the
 * server-side {@link OutputSchemaRegistry} via {@code schemaKey}; callers never pass a raw
 * schema or class name. {@code parentRunId} attaches usage spans to the caller's run row;
 * when {@code null}, the structured service registers its own {@code px_ai_run} row.
 */
public record StructuredRequest(
        AiRequestContext context, String schemaKey, List<Msg> messages, Long parentRunId, String channel) {
    public StructuredRequest {
        if (context == null) throw new IllegalArgumentException("结构化请求缺少请求上下文");
        if (schemaKey == null || !schemaKey.matches("[a-z0-9]+(\\.[a-z0-9]+)*")) {
            throw new IllegalArgumentException("schemaKey 只能是小写注册键");
        }
        messages = messages == null ? List.of() : List.copyOf(messages);
        if (messages.isEmpty()) throw new IllegalArgumentException("结构化请求缺少消息内容");
        channel = (channel == null || channel.isBlank()) ? AgentRunRequest.CHANNEL_STRUCTURED : channel;
    }

    public StructuredRequest(AiRequestContext context, String schemaKey, List<Msg> messages) {
        this(context, schemaKey, messages, null, AgentRunRequest.CHANNEL_STRUCTURED);
    }

    public StructuredRequest(AiRequestContext context, String schemaKey, List<Msg> messages, Long parentRunId) {
        this(context, schemaKey, messages, parentRunId, AgentRunRequest.CHANNEL_STRUCTURED);
    }
}
