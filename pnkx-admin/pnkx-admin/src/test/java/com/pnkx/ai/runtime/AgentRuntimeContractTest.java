package com.pnkx.ai.runtime;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.observability.UsageCollector;
import com.pnkx.ai.security.AiExecutionPrincipal;
import com.pnkx.web.service.agent.profile.ChatProfile;
import com.pnkx.web.service.agent.profile.ReportProfile;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** A0 运行契约：事件类型、身份派生、预算边界、用量口径与单次执行保证。 */
class AgentRuntimeContractTest {

    @Test
    void 事件类型只允许白名单() {
        assertDoesNotThrow(() -> AiRunEvent.of("1", 1, AiRunEvent.RUN_START, new JSONObject()));
        assertThrows(IllegalArgumentException.class,
                () -> AiRunEvent.of("1", 1, "model-thought", new JSONObject()));
    }

    @Test
    void 请求通道必须是命名空间标识且profile必填() {
        AiRequestContext context = AiRequestContext.create("1", null, "req-1", null, Duration.ofSeconds(10));
        assertThrows(IllegalArgumentException.class, () -> new AgentRunRequest(context, "report", "Bad Channel", List.of(), null));
        assertThrows(IllegalArgumentException.class, () -> new AgentRunRequest(context, "", "report", List.of(), null));
        assertDoesNotThrow(() -> new AgentRunRequest(context, "report", AgentRunRequest.CHANNEL_REPORT, List.of(), null));
    }

    @Test
    void 身份派生禁止伪造() {
        AiExecutionPrincipal user = AiExecutionPrincipal.forUser(42L, Set.of("report"));
        assertEquals("user:42", user.actorKey());
        assertTrue(user.can("report"));
        assertFalse(user.can("knowledge"));

        AiExecutionPrincipal task = AiExecutionPrincipal.forScheduledTask(42L, "aiLifeReportTask", Set.of("report"));
        assertTrue(task.actorKey().startsWith("task:"));
        assertTrue(task.identified());

        AiExecutionPrincipal channel = AiExecutionPrincipal.forChannelSubject("wecom", "ext-001", Set.of());
        assertNull(channel.userId());
        assertFalse(channel.actorKey().contains("ext-001"));
        assertFalse(channel.actorKey().equals("user:42"));
        assertThrows(IllegalArgumentException.class,
                () -> AiExecutionPrincipal.forChannelSubject("wecom", "  ", Set.of()));
    }

    @Test
    void 预算边界收紧() {
        assertThrows(IllegalArgumentException.class, () -> new AgentBudget(0, 1, 1, Duration.ofSeconds(10)));
        assertThrows(IllegalArgumentException.class, () -> new AgentBudget(2, 1, 1, Duration.ofSeconds(0)));
        assertThrows(IllegalArgumentException.class, () -> new AgentBudget(2, 1, 1, Duration.ofSeconds(601)));
        assertDoesNotThrow(() -> new AgentBudget(4, 6, 6, Duration.ofSeconds(90)));
    }

    @Test
    void 用量缺失记为未知而不是零() {
        UsageCollector collector = new UsageCollector();
        assertTrue(collector.isEmpty());
        assertEquals(AgentRunResult.UsageSource.UNKNOWN, collector.snapshot().usageSource());

        var response = io.agentscope.core.model.ChatResponse.builder()
                .usage(io.agentscope.core.model.ChatUsage.builder().inputTokens(10).outputTokens(5).build())
                .build();
        collector.accept(response);
        assertEquals(10L, collector.snapshot().inputTokens());
        assertEquals(AgentRunResult.UsageSource.MODEL_REPORTED, collector.snapshot().usageSource());
    }

    @Test
    void 运行只完成一次且事件可重放() {
        RunExecution execution = new RunExecution(7L);
        execution.emit(AiRunEvent.of(execution.runId(), execution.nextSeq(), AiRunEvent.RUN_START,
                new JSONObject().fluentPut("profile", "report")));
        // count()/collectList() 会等待流结束；未完成前只能取首条事件验证已开始推送
        assertNotNull(execution.events().take(1).next().block());

        JSONObject data = new JSONObject().fluentPut("text", "报告内容");
        execution.complete(new AgentRunResult(execution.runId(), AgentRunResult.Status.SUCCEEDED,
                "报告内容", null, AgentRunResult.AgentRunUsage.unknown()));
        assertTrue(execution.isDone());

        AgentRunResult first = execution.result().block();
        assertNotNull(first);
        assertEquals("报告内容", first.text());
        // 再次取结果命中同一终态，不触发第二次执行
        assertEquals(first, execution.result().block());

        // 迟到订阅者获得完整重放，包含 result 与 done
        List<AiRunEvent> replayed = execution.events().collectList().block();
        assertNotNull(replayed);
        assertTrue(replayed.stream().anyMatch(event -> AiRunEvent.RESULT.equals(event.type())));
        assertTrue(replayed.stream().anyMatch(event -> AiRunEvent.DONE.equals(event.type())));
    }

    @Test
    void 消息文本不可变() {
        List<Msg> messages = List.of(Msg.builder().role(MsgRole.USER).textContent("问题").build());
        AgentRunRequest request = new AgentRunRequest(
                AiRequestContext.create("1", null, "req-2", null, Duration.ofSeconds(10)),
                "report", "report", messages, null);
        assertThrows(UnsupportedOperationException.class,
                () -> request.messages().add(Msg.builder().role(MsgRole.USER).textContent("x").build()));
    }

    @Test
    void 文本增量事件可序列化且思维链事件名不在白名单() {
        AiRunEvent event = AiRunEvent.of("7", 2, AiRunEvent.TEXT_DELTA, new JSONObject().fluentPut("text", "你好"));
        JSONObject serialized = JSON.parseObject(JSON.toJSONString(event));
        assertEquals("text-delta", serialized.getString("type"));
        assertEquals(AiRunEvent.CURRENT_VERSION, serialized.getIntValue("eventVersion"));
        assertEquals("7", serialized.getString("runId"));
        assertEquals(2L, serialized.getLongValue("seq"));
        assertEquals("你好", serialized.getJSONObject("data").getString("text"));
        assertThrows(IllegalArgumentException.class,
                () -> AiRunEvent.of("7", 3, "thinking-delta", new JSONObject()));
    }

    @Test
    void 请求可携带单次提示词与模型且空白提示词回落Profile() {
        AiRequestContext context = AiRequestContext.create("1", null, "req-3", null, Duration.ofSeconds(10));
        AgentRunRequest full = new AgentRunRequest(context, "chat", AgentRunRequest.CHANNEL_CHAT,
                List.of(), null, "入口提示词", 9L);
        assertEquals("入口提示词", full.systemPrompt());
        assertEquals(9L, full.modelId());
        assertNull(new AgentRunRequest(context, "chat", AgentRunRequest.CHANNEL_CHAT, List.of(), null, "  ", null)
                .systemPrompt());
        // 既有的五参入口保持可用，且不覆盖 Profile 自身的提示词与模型
        AgentRunRequest legacy = new AgentRunRequest(context, "report", AgentRunRequest.CHANNEL_REPORT, List.of(), null);
        assertNull(legacy.systemPrompt());
        assertNull(legacy.modelId());
    }

    @Test
    void 游客身份只以来源摘要命名空间且不对应任何用户() {
        AiExecutionPrincipal guest = AiExecutionPrincipal.forGuest("203.0.113.7", Set.of("chat"));
        assertEquals(AiExecutionPrincipal.Kind.GUEST, guest.kind());
        assertTrue(guest.actorKey().startsWith("guest:"));
        assertFalse(guest.identified());
        assertTrue(guest.can("chat"));
        assertFalse(guest.can("report"));
        assertFalse(guest.actorKey().contains("203.0.113.7"), "actorKey 只保留来源摘要");
        assertEquals(guest.actorKey(), AiExecutionPrincipal.forGuest("203.0.113.7", Set.of("chat")).actorKey());
        assertNotEquals(guest.actorKey(), AiExecutionPrincipal.forGuest("203.0.113.8", Set.of()).actorKey());
        assertThrows(IllegalArgumentException.class, () -> AiExecutionPrincipal.forGuest(" ", Set.of("chat")));
    }

    @Test
    void 普通对话Profile可注册且键唯一() {
        ChatProfile chat = new ChatProfile();
        AgentProfileRegistry registry = new AgentProfileRegistry(List.of(chat, new ReportProfile()));
        assertSame(chat, registry.require(ChatProfile.KEY));
        assertEquals(1, chat.budget().maxIters());
        assertEquals(0, chat.budget().maxToolCalls());
        assertTrue(chat.createTools(null, null).isEmpty(), "普通对话不注册任何工具");
        assertTrue(chat.streamTextDelta());
        assertTrue(chat.modelFallback());
        // 其它 Profile 不默认透出增量文本，也不走回退链
        ReportProfile report = (ReportProfile) registry.require(ReportProfile.KEY);
        assertFalse(report.streamTextDelta());
        assertFalse(report.modelFallback());
        assertThrows(IllegalStateException.class,
                () -> new AgentProfileRegistry(List.of(new ChatProfile(), new ChatProfile())));
    }
}
