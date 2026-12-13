package com.pnkx.web.service.intent;

import com.pnkx.ai.AiMessages;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.runtime.AgentRunRequest;
import com.pnkx.ai.security.AiExecutionPrincipal;
import com.pnkx.ai.structured.StructuredAiService;
import com.pnkx.ai.structured.StructuredRequest;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.service.report.StructuredParseGate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 意图解析结构化公共辅助：统一封装 {@link StructuredAiService} 门控校验、请求上下文构建、
 * 超时控制与异常静默回退，供各 {@link IntentHandler} 平滑迁移使用。
 */
@Component
public class StructuredIntentParser {

    private static final Logger logger = LoggerFactory.getLogger(StructuredIntentParser.class);
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(15);

    @Autowired(required = false)
    private StructuredAiService structuredAiService;

    @Autowired(required = false)
    private StructuredParseGate structuredParseGate;

    public <T> Optional<T> parse(String schemaKey, String systemPrompt, String question, Class<T> type) {
        return parse(schemaKey, systemPrompt, question, type, DEFAULT_TIMEOUT);
    }

    public <T> Optional<T> parse(String schemaKey, String systemPrompt, String question,
                                 Class<T> type, Duration timeout) {
        if (structuredAiService == null || structuredParseGate == null) {
            return Optional.empty();
        }
        String userId;
        try {
            userId = SecurityUtils.getUserId();
        } catch (Exception noAuth) {
            return Optional.empty();
        }
        if (userId == null || !structuredParseGate.structuredParseAllowed(userId)) {
            return Optional.empty();
        }
        try {
            AiRequestContext context = AiRequestContext.create(
                    userId, null, "intent-parse-" + UUID.randomUUID(), null,
                    timeout == null ? DEFAULT_TIMEOUT : timeout);
            var messages = AiMessages.request(
                    systemPrompt + "\n请严格按既定 JSON Schema 输出，不要输出其他文字。",
                    List.of(), question);
            var request = new StructuredRequest(context, schemaKey, messages, null, AgentRunRequest.CHANNEL_LIFE);
            var principal = AiExecutionPrincipal.forUser(Long.parseLong(userId), Set.of("structured"));
            T result = structuredAiService.<T>generate(request, principal).block(context.remaining());
            return Optional.ofNullable(result);
        } catch (Exception e) {
            logger.warn("结构化意图解析未完成 schemaKey={}，回退原解析路径: {}", schemaKey, e.getMessage());
            return Optional.empty();
        }
    }
}
