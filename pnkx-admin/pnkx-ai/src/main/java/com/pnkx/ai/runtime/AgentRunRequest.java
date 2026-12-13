package com.pnkx.ai.runtime;

import com.pnkx.ai.AiRequestContext;
import io.agentscope.core.message.Msg;

import java.util.List;

/**
 * Immutable input for one agent run. {@code profileKey}/{@code outputSchemaKey} must resolve
 * against the server-side registry; clients or the model can never submit custom tools, system
 * prompts, SQL, arbitrary schemas or output class names. Extra run metadata travels in this
 * object, not inside the prompt.
 *
 * <p>{@code systemPrompt} and {@code modelId} are per-run overrides resolved by server code
 * (for example the prompt an entry point fixes for its visitors); {@code null} keeps the
 * profile's own prompt and model.
 */
public record AgentRunRequest(
        AiRequestContext context,
        String profileKey,
        String channel,
        List<Msg> messages,
        String outputSchemaKey,
        String systemPrompt,
        Long modelId) {

    public AgentRunRequest {
        if (context == null) throw new IllegalArgumentException("运行请求缺少请求上下文");
        if (profileKey == null || profileKey.isBlank()) throw new IllegalArgumentException("运行请求缺少 profileKey");
        if (channel == null || !channel.matches("[a-z][a-z0-9:_-]{0,63}")) {
            throw new IllegalArgumentException("channel 只能是小写命名空间标识");
        }
        messages = messages == null ? List.of() : List.copyOf(messages);
        // 空白提示词等同未提供，回落到 Profile 的默认提示词
        systemPrompt = systemPrompt == null || systemPrompt.isBlank() ? null : systemPrompt;
    }

    /** Profile 使用自身固定提示词与默认模型时的常规入口。 */
    public AgentRunRequest(AiRequestContext context, String profileKey, String channel,
                           List<Msg> messages, String outputSchemaKey) {
        this(context, profileKey, channel, messages, outputSchemaKey, null, null);
    }

    /** Server-side channel namespaces; sessions never mix across entries by default. */
    public static final String CHANNEL_REPORT = "report";
    public static final String CHANNEL_LIFE = "life";
    public static final String CHANNEL_KNOWLEDGE = "knowledge";
    public static final String CHANNEL_CHAT = "chat";
    public static final String CHANNEL_STRUCTURED = "structured";
}
