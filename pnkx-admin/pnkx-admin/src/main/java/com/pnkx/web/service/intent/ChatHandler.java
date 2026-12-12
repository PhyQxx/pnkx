package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.runtime.AgentRunRequest;
import com.pnkx.ai.runtime.AgentRuntime;
import com.pnkx.ai.runtime.AiRunEvent;
import com.pnkx.ai.runtime.RunExecution;
import com.pnkx.ai.security.AiContextFactory;
import com.pnkx.ai.security.AiExecutionPrincipal;
import com.pnkx.web.service.agent.profile.ChatProfile;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 普通对话意图处理器（兜底）
 * 不匹配任何特定意图时的默认处理。
 *
 * <p>对话经 AgentScopeRuntime 的 chat Profile 执行：每次运行登记 px_ai_run 并记录 token
 * 用量，模型回复以 text-delta 事件透出。对前端保持既有 SSE 协议不变——{@code data:} 文本
 * 增量，最后一条为 {@code data:[DONE]}；失败时输出固定提示语且不带结束标记（与旧行为一致）。
 *
 * @author PHY
 */
@Component
public class ChatHandler implements IntentHandler {

    private static final Logger logger = LoggerFactory.getLogger(ChatHandler.class);

    /** 三端前端均以该纯文本判定回复结束。 */
    static final String DONE_MARKER = "[DONE]";
    static final String ERROR_TEXT = "抱歉，AI 回复出错了，请重试。";

    @Resource
    private AgentRuntime agentRuntime;

    @Resource
    private AiContextFactory principals;

    /** 仅用于补齐请求上下文（游客入口没有现成的上下文）；对话本身不再直接调用模型。 */
    @Resource
    private AiClient aiClient;

    @Override
    public String intentName() {
        return "chat";
    }

    @Override
    public String promptDescription() {
        return "- {\"intent\":\"chat\"} — 其他普通对话";
    }

    @Override
    public boolean handle(String question, JSONObject intentData, OutputStream out) throws IOException {
        JSONObject data = intentData == null ? new JSONObject() : intentData;
        ChatTurn turn;
        RunExecution execution;
        try {
            AiRequestContext context = data.get("aiRequestContext") instanceof AiRequestContext value
                    ? value : aiClient.context();
            turn = new ChatTurn(request(question, data, context), principalOf(data, context));
            execution = agentRuntime.execute(turn.request(), turn.principal());
        } catch (RuntimeException e) {
            // 未登录、缺少能力、重复请求或模型未配置：给用户固定提示语
            logger.error("AI对话启动失败: {}", e.getMessage());
            IntentHandler.writeSse(out, ERROR_TEXT);
            return true;
        }

        CountDownLatch finished = new CountDownLatch(1);
        AtomicReference<Disposable> subscription = new AtomicReference<>();
        // 失败后不再输出结束标记：前端以「提示语 + 无 [DONE]」识别回复失败（与旧行为一致）
        AtomicBoolean failed = new AtomicBoolean();
        subscription.set(execution.events().subscribe(
                event -> {
                    try {
                        relay(event, out, failed);
                    } catch (IOException disconnected) {
                        // 客户端已断开：停止生成，避免继续消耗模型额度
                        stop(execution, turn.principal(), subscription.get(), finished);
                    }
                },
                error -> finished.countDown(),
                finished::countDown));
        if (!await(finished, turn.request().context())) {
            // 运行未在总时限内收尾：不再占用请求线程等待
            stop(execution, turn.principal(), subscription.get(), finished);
        }
        return true;
    }

    private static AgentRunRequest request(String question, JSONObject data, AiRequestContext context) {
        @SuppressWarnings("unchecked")
        List<Msg> history = data.get("historyMessages") instanceof List<?> messages
                ? (List<Msg>) messages : List.of();
        List<Msg> messages = new ArrayList<>(history);
        messages.add(Msg.builder().role(MsgRole.USER)
                .textContent(question == null ? "" : question).build());
        return new AgentRunRequest(context, ChatProfile.KEY, AgentRunRequest.CHANNEL_CHAT, messages, null,
                data.getString("systemPrompt"), data.getLong("modelId"));
    }

    /** 入口显式给出的身份（博客游客）优先；其余一律从登录态派生，绝不从意图数据推断。 */
    private AiExecutionPrincipal principalOf(JSONObject data, AiRequestContext context) {
        if (data.get("principal") instanceof AiExecutionPrincipal explicit) {
            if (!explicit.can(ChatProfile.KEY)) {
                throw new SecurityException("执行主体不具备 Profile 能力: " + ChatProfile.KEY);
            }
            return explicit;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new SecurityException(context.identified() ? "对话上下文已识别用户但缺少登录身份" : "普通对话缺少执行身份");
        }
        return principals.fromAuthentication(authentication, Set.of(ChatProfile.KEY));
    }

    /** 旧版纯文本 SSE：只转发增量文本、失败提示与结束标记；RESULT 已含完整文本，不重复输出。 */
    private void relay(AiRunEvent event, OutputStream out, AtomicBoolean failed) throws IOException {
        switch (event.type()) {
            case AiRunEvent.TEXT_DELTA -> IntentHandler.writeSse(out, event.data().getString("text"));
            case AiRunEvent.ERROR -> {
                failed.set(true);
                logger.error("AI流式对话失败 runId={} errorCode={}", event.runId(),
                        event.data().getString("errorCode"));
                IntentHandler.writeSse(out, ERROR_TEXT);
            }
            // 运行失败后运行时仍会以 done 收尾，此处不再输出结束标记
            case AiRunEvent.DONE -> {
                if (!failed.get()) IntentHandler.writeSse(out, DONE_MARKER);
            }
            default -> { }
        }
    }

    /** 幂等：运行已结束或非本人时 cancel 返回 false。 */
    private void stop(RunExecution execution, AiExecutionPrincipal principal, Disposable subscription,
                      CountDownLatch finished) {
        agentRuntime.cancel(execution.runId(), principal);
        if (subscription != null && !subscription.isDisposed()) subscription.dispose();
        finished.countDown();
    }

    /** 等待运行收尾，总时限之外留少量余量；返回 false 表示未在时限内结束。 */
    private static boolean await(CountDownLatch finished, AiRequestContext context) {
        long graceMillis = TimeUnit.SECONDS.toMillis(5);
        long waitMillis = graceMillis;
        try {
            waitMillis = context.remaining().toMillis() + graceMillis;
        } catch (IllegalStateException expired) {
            // 总时限已到：运行会自行以超时收尾，只等余量
        }
        boolean done = false;
        try {
            done = finished.await(waitMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        return done;
    }

    private record ChatTurn(AgentRunRequest request, AiExecutionPrincipal principal) {
    }
}
