package com.pnkx.ai.runtime;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.observability.UsageCollector;
import com.pnkx.ai.security.AiExecutionPrincipal;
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
}
