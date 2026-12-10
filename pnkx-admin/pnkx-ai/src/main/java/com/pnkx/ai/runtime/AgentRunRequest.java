package com.pnkx.ai.runtime;

import com.pnkx.ai.AiRequestContext;
import io.agentscope.core.message.Msg;

import java.util.List;

/**
 * Immutable input for one agent run. {@code profileKey}/{@code outputSchemaKey} must resolve
 * against the server-side registry; clients or the model can never submit custom tools, system
 * prompts, SQL, arbitrary schemas or output class names. Extra run metadata travels in this
 * object, not inside the prompt.
 */
public record AgentRunRequest(
        AiRequestContext context,
        String profileKey,
        String channel,
        List<Msg> messages,
        String outputSchemaKey) {

    public AgentRunRequest {
        if (context == null) throw new IllegalArgumentException("运行请求缺少请求上下文");
        if (profileKey == null || profileKey.isBlank()) throw new IllegalArgumentException("运行请求缺少 profileKey");
        if (channel == null || !channel.matches("[a-z][a-z0-9:_-]{0,63}")) {
            throw new IllegalArgumentException("channel 只能是小写命名空间标识");
        }
        messages = messages == null ? List.of() : List.copyOf(messages);
    }

    /** Server-side channel namespaces; sessions never mix across entries by default. */
    public static final String CHANNEL_REPORT = "report";
    public static final String CHANNEL_LIFE = "life";
    public static final String CHANNEL_KNOWLEDGE = "knowledge";
}
