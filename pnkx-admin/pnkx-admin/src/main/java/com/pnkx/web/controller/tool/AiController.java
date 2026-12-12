package com.pnkx.web.controller.tool;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.ai.AiMessages;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.web.service.agent.LifeAssistantAgent;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.web.service.intent.AiPendingActionService;
import com.pnkx.web.service.intent.AiToolRegistry;
import com.pnkx.web.service.intent.ConfirmableIntentHandler;
import com.pnkx.web.service.intent.IntentHandler;
import com.pnkx.web.service.intent.IntentDetectionService;
import com.pnkx.web.service.intent.IntentDetectionResult;
import com.pnkx.life.service.IPxAiOperationLogService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/ai")
public class AiController extends BaseController {
    @jakarta.annotation.Resource
    private com.pnkx.web.service.operation.OperationPlanService operationPlans;


    private static final String SYSTEM_PROMPT = "你是一个智能生活助手，可以帮助用户管理记账、日记、笔记、待办事项等。\n"
            + "你可以：\n"
            + "1. 回答各种问题\n"
            + "2. 分析用户的数据\n"
            + "3. 提供生活建议\n"
            + "请用简洁友好的中文回复。";

    @Resource
    private AiClient aiClient;

    @Resource
    private AiPendingActionService pendingActionService;

    @Resource
    private IPxAiOperationLogService aiOperationLogService;

    @Resource
    private IntentDetectionService intentDetectionService;

    @Resource
    private AiToolRegistry toolRegistry;

    @Resource
    private LifeAssistantAgent lifeAssistantAgent;

    public static Long resolveModelId(Map<String, Object> body) {
        if (body == null) {
            return null;
        }
        Object value = body.get("modelId");
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof String) {
            String text = ((String) value).trim();
            if (!text.isEmpty()) {
                try {
                    return Long.parseLong(text);
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    public static Boolean resolveThinking(Map<String, Object> body) {
        if (body == null) {
            return null;
        }
        Object value = body.get("thinking");
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof String) {
            return Boolean.parseBoolean(((String) value).trim());
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        return null;
    }

    @RequestMapping("/chat")
    public AjaxResult chat(String question) {
        try {
            JSONObject result = aiClient.chat("你是一个可以管理记账、日记、笔记、待办事项等生活工具的 AI 助手。", question);
            if (result != null) {
                String content = result.getString("content");
                if (content != null && !content.isEmpty()) {
                    return AjaxResult.success(content);
                }
            }
            return AjaxResult.error("AI未返回结果");
        } catch (Exception e) {
            return AjaxResult.error("请求失败: " + e.getMessage());
        }
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void chatStream(@RequestBody Map<String, Object> body, HttpServletResponse response) throws IOException {
        if (!(body.get("question") instanceof String question) || question.isBlank() || question.length() > 12000)
            throw new com.pnkx.common.exception.ServiceException("请输入1至12000字的问题");
        for (String field : List.of("sessionId", "requestId")) {
            if (body.get(field) != null && (!(body.get(field) instanceof String value)
                    || !value.matches("[A-Za-z0-9_-]{1,64}")))
                throw new com.pnkx.common.exception.ServiceException("会话或请求编号无效");
        }
        String requestId = UUID.randomUUID().toString().replace("-", "");
        long startTime = System.currentTimeMillis();
        Long modelId = resolveModelId(body);
        Boolean thinking = resolveThinking(body);
        aiOperationLogService.start(requestId, question, modelId, true);
        logger.info("AI请求开始 requestId={} 模型={} 思考={} 问题={}", requestId, modelId, thinking, question);

        // 按请求覆盖思考模式：意图识别与各 handler 的 AI 调用都会读取该覆盖值
        AiClient.setThinkingOverride(thinking);
        AiRequestContext context = aiClient.context();
        context = new AiRequestContext(context.userId(), body.get("sessionId") instanceof String id
                && id.matches("[A-Za-z0-9_-]{1,64}") ? id : requestId, requestId, thinking, context.deadlineNanos(),
                body.get("requestId") instanceof String turnId && turnId.matches("[A-Za-z0-9_-]{1,64}") ? turnId : requestId);
        AiClient.setRequestContext(context);
        try {
            lifeAssistantAgent.captureConfiguration(context);
            long tCtx = System.currentTimeMillis();
            String userInfo = SYSTEM_PROMPT;
            var history = AiMessages.history(body.get("messages"));
            logger.info("AI构建上下文 requestId={} 耗时={}ms", requestId, System.currentTimeMillis() - tCtx);

            setupSseResponse(response);
            OutputStream out = response.getOutputStream();

            long tDetect = System.currentTimeMillis();
            IntentDetectionResult detection = intentDetectionService.detect(aiClient, toolRegistry.handlers(), question);
            logger.info("AI意图识别完成 requestId={} 耗时={}ms intent={} source={} confidence={}",
                    requestId, System.currentTimeMillis() - tDetect, detection.getIntent(), detection.getSource(), detection.getConfidence());
            if (toolRegistry.get("operation_plan") != null && body.get("planId") instanceof String
                    && "chat".equals(detection.getIntent()) && question != null
                    && java.util.regex.Pattern.compile("修改|改成|调整|刚才.*(改|加|删)").matcher(question).find()) {
                detection = IntentDetectionResult.builder().intent("operation_plan")
                        .confidence(java.math.BigDecimal.ONE).slots(new JSONObject()).source("keyword")
                        .reason("当前会话草稿修订").build();
            }
            String intent = detection.getIntent();

            aiOperationLogService.finishDetection(
                    requestId,
                    intent,
                    detection.getConfidence(),
                    detection.getSlots() != null ? detection.getSlots().toJSONString() : null,
                    System.currentTimeMillis() - startTime
            );

            long tHandle = System.currentTimeMillis();
            if (detection.isLowConfidence()) {
                IntentHandler.writeSse(out, "我还不太确定你的意思。你是想记账、写日记、创建待办，还是普通聊天？请再补充一点信息。");
                IntentHandler.writeSse(out, "[DONE]");
                return;
            }

            Long agentModelId = lifeAssistantAgent.selectModel(context, modelId);
            if (lifeAssistantAgent.eligible(context, agentModelId, intent,
                    detection.getSlots() == null ? null : detection.getSlots().getString("action"))) {
                String answer = null;
                try {
                    answer = lifeAssistantAgent.answer(userInfo, history, question, agentModelId, context,
                            SecurityUtils.getAuthentication(), new com.pnkx.web.service.agent.AgentToolProgress(out));
                } catch (Exception e) {
                    logger.warn("只读Agent失败，回到原处理流程 requestId={} type={}", requestId, e.getClass().getSimpleName());
                    if (e instanceof java.io.UncheckedIOException io) throw io.getCause();
                    if (e instanceof com.pnkx.web.service.agent.AgentConversationService.Failure) {
                        IntentHandler.writeSse(out, e.getMessage());
                        IntentHandler.writeSse(out, "[DONE]");
                        return;
                    }
                    if (Thread.currentThread().isInterrupted()) return;
                    context.remaining();
                }
                // Output errors must propagate: never replay a request after partial SSE output.
                if (answer != null) {
                    IntentHandler.writeSse(out, answer);
                    IntentHandler.writeSse(out, "[DONE]");
                    return;
                }
            }

            IntentHandler handler = toolRegistry.get(intent);

            JSONObject intentData = detection.getSlots() != null ? (JSONObject) detection.getSlots().clone() : new JSONObject();
            intentData.put("requestId", requestId);
            intentData.put("confidence", detection.getConfidence());
            intentData.put("intentSource", detection.getSource());
            intentData.put("intentReason", detection.getReason());
            intentData.put("systemPrompt", userInfo);
            intentData.put("historyMessages", history);
            intentData.put("aiRequestContext", context);
            if (body.get("planId") instanceof String id && id.matches("[A-Za-z0-9_-]{1,64}")) intentData.put("activePlanId", id);
            if (modelId != null) {
                intentData.put("modelId", modelId);
            }

            if (handler != null && handler.handle(question, intentData, out)) {
                logger.info("AI回答阶段完成 requestId={} handler={} 耗时={}ms", requestId, intent, System.currentTimeMillis() - tHandle);
                return;
            }

            IntentHandler chatHandler = toolRegistry.get("chat");
            if (chatHandler != null) {
                chatHandler.handle(question, intentData, out);
                logger.info("AI回答阶段完成 requestId={} handler=chat 耗时={}ms", requestId, System.currentTimeMillis() - tHandle);
            }
        } finally {
            AiClient.clearThinkingOverride();
            AiClient.clearRequestContext();
            logger.info("AI请求结束 requestId={} 总耗时={}ms", requestId, System.currentTimeMillis() - startTime);
        }
    }

    @PostMapping(value = "/pending/confirm", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void confirmPendingAction(HttpServletResponse response) throws IOException {
        setupSseResponse(response);
        confirmPendingAction(response.getOutputStream());
    }

    @PostMapping(value = "/pending/cancel", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void cancelPendingAction(HttpServletResponse response) throws IOException {
        setupSseResponse(response);
        cancelPendingAction(response.getOutputStream());
    }

    private void setupSseResponse(HttpServletResponse response) {
        response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
    }

    private void cancelPendingAction(OutputStream out) throws IOException {
        AiPendingActionService.PendingAction pendingAction = pendingActionService.getCurrent();
        if (pendingAction == null) {
            IntentHandler.writeSse(out, "没有待确认的草稿。");
        } else {
            String planId = pendingAction.draft().getString("operationPlanId");
            if (planId != null) operationPlans.cancel(planId, SecurityUtils.getUserId());
            pendingActionService.clearCurrent();
            aiOperationLogService.finishWriteDetail(pendingAction.requestId(), "cancelled",
                    pendingAction.draft().toJSONString(), statusJson("cancelled"),
                    rollbackJson(pendingAction.draft()), null);
            IntentHandler.writeSse(out, "已取消，本次草稿不会保存。");
        }
        IntentHandler.writeSse(out, "[DONE]");
    }

    private void confirmPendingAction(OutputStream out) throws IOException {
        AiPendingActionService.PendingAction pendingAction = pendingActionService.getCurrentIncludingExpired();
        if (pendingAction == null) {
            IntentHandler.writeSse(out, "没有待确认的草稿。");
            IntentHandler.writeSse(out, "[DONE]");
            return;
        }
        if (pendingActionService.isExpired(pendingAction)) {
            aiOperationLogService.finishWriteDetail(pendingAction.requestId(), "expired",
                    pendingAction.draft().toJSONString(), statusJson("expired"),
                    rollbackJson(pendingAction.draft()), "draft expired");
            pendingActionService.clearCurrent();
            IntentHandler.writeSse(out, "草稿已过期，请重新发起。");
            IntentHandler.writeSse(out, "[DONE]");
            return;
        }

        IntentHandler handler = toolRegistry.get(pendingAction.intent());
        if (handler instanceof ConfirmableIntentHandler confirmableIntentHandler) {
            try {
                if (confirmableIntentHandler.confirm(pendingAction.draft(), out)) {
                    String persistedStatus="confirmed";
                    var execution=pendingAction.draft().getJSONObject("_result");
                    if(pendingAction.draft().containsKey("operationPlanId")&&execution!=null&&!"succeeded".equals(execution.getString("status")))persistedStatus="failed";
                    aiOperationLogService.finishWriteDetail(pendingAction.requestId(), persistedStatus,
                            pendingAction.draft().toJSONString(), resultJson(pendingAction.draft()),
                            rollbackJson(pendingAction.draft()), null);
                    pendingActionService.clearCurrent();
                    return;
                }
            } catch (Exception e) {
                aiOperationLogService.finishWriteDetail(pendingAction.requestId(), "failed",
                        pendingAction.draft().toJSONString(), statusJson("failed"),
                        rollbackJson(pendingAction.draft()), e.getMessage());
                throw e;
            }
        }

        aiOperationLogService.finishWriteDetail(pendingAction.requestId(), "failed",
                pendingAction.draft().toJSONString(), statusJson("failed"),
                rollbackJson(pendingAction.draft()), "草稿已失效");
        pendingActionService.clearCurrent();
        IntentHandler.writeSse(out, "草稿已失效，请重新发起。");
        IntentHandler.writeSse(out, "[DONE]");
    }

    @RequestMapping("/tools")
    public AjaxResult tools() {
        return AjaxResult.success(toolRegistry.descriptors());
    }

    private String jsonValue(JSONObject draft, String key) {
        Object value = draft.get(key);
        return value == null ? null : JSON.toJSONString(value);
    }

    private String resultJson(JSONObject draft) {
        String result = jsonValue(draft, "_result");
        return result == null ? statusJson("confirmed") : result;
    }

    private String rollbackJson(JSONObject draft) {
        String rollback = jsonValue(draft, "_rollback");
        return rollback == null
                ? "{\"available\":false,\"strategy\":\"manual_compensation\"}"
                : rollback;
    }

    private String statusJson(String status) {
        return "{\"status\":\"" + status + "\"}";
    }

}
