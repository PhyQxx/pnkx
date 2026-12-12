package com.pnkx.ai.runtime;

import com.alibaba.fastjson2.JSON;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.security.AiExecutionPrincipal;
import com.pnkx.web.service.agent.profile.ChatProfile;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.ToolSchema;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TD-01 普通对话收敛：经真实 AgentScopeRuntime 与 SDK ReActAgent（空工具集）验证流式事件契约。
 * 模型由脚本替身提供，登记层无数据库（降级为不落库运行），因此不依赖外部环境。
 */
class ChatRuntimeStreamingTest {

    private ScriptedAiClient client;
    private AgentScopeRuntime runtime;

    @BeforeEach
    void setUp() {
        client = new ScriptedAiClient();
        runtime = new AgentScopeRuntime(client,
                new AgentProfileRegistry(List.of(new ChatProfile(), new TooledProfile())),
                new AiRunRegistry(null, null), List.of());
    }

    private static AgentRunRequest chatRequest(String prompt) {
        AiRequestContext context = AiRequestContext.create("7", "session-1", "req-" + System.nanoTime(), null,
                Duration.ofSeconds(20));
        return new AgentRunRequest(context, ChatProfile.KEY, AgentRunRequest.CHANNEL_CHAT,
                List.of(Msg.builder().role(MsgRole.USER).textContent("问题").build()), null, prompt, null);
    }

    private static AiExecutionPrincipal user() {
        return AiExecutionPrincipal.forUser(7L, Set.of("chat", "tooled"));
    }

    private static List<String> types(List<AiRunEvent> events) {
        return events.stream().map(AiRunEvent::type).toList();
    }

    @Test
    void 增量文本按序透出且不含思维链() {
        client.model.script = messages -> Flux.just(ScriptedAiClient.text("你"),
                ScriptedAiClient.thinking("内部推理不得外泄"), ScriptedAiClient.text("好"),
                ScriptedAiClient.usage(12, 5));

        RunExecution execution = runtime.execute(chatRequest("你是入口给定的助手"), user());
        List<AiRunEvent> events = execution.events().collectList().block(Duration.ofSeconds(15));

        assertNotNull(events);
        assertEquals(List.of(AiRunEvent.RUN_START, AiRunEvent.TEXT_DELTA, AiRunEvent.TEXT_DELTA,
                AiRunEvent.RESULT, AiRunEvent.DONE), types(events));
        assertEquals(List.of("你", "好"), events.stream()
                .filter(event -> AiRunEvent.TEXT_DELTA.equals(event.type()))
                .map(event -> event.data().getString("text")).toList());
        assertEquals("你好", execution.terminalResult().text());
        assertFalse(JSON.toJSONString(events).contains("内部推理"), "思维链不得出现在任何事件里");
        // 事件序号单调递增，前端据此排序
        for (int i = 1; i < events.size(); i++) assertTrue(events.get(i).seq() > events.get(i - 1).seq());
        // token 用量来自收尾的 usage 块
        assertEquals(12L, execution.terminalResult().usage().inputTokens());
        assertEquals(5L, execution.terminalResult().usage().outputTokens());
    }

    @Test
    void 入口提示词作为系统消息送达模型且不带工具() {
        client.model.script = messages -> Flux.just(ScriptedAiClient.text("好的"));

        runtime.execute(chatRequest("你是入口给定的助手"), user()).result().block(Duration.ofSeconds(15));

        List<Msg> sent = client.model.calls.get(0);
        assertEquals(MsgRole.SYSTEM, sent.get(0).getRole());
        assertTrue(sent.get(0).getTextContent().contains("你是入口给定的助手"));
        assertEquals(MsgRole.USER, sent.get(sent.size() - 1).getRole());
        assertEquals("问题", sent.get(sent.size() - 1).getTextContent());
        assertTrue(client.model.toolSchemas.get(0).isEmpty(), "普通对话不向模型暴露任何工具");
    }

    @Test
    void 带工具的运行只给最终文本() {
        client.model.script = messages -> Flux.just(ScriptedAiClient.text("直接回答"));
        AgentRunRequest base = chatRequest(null);
        AgentRunRequest request = new AgentRunRequest(base.context(), TooledProfile.KEY, "tooled",
                base.messages(), null);

        List<AiRunEvent> events = runtime.execute(request, user()).events().collectList().block(Duration.ofSeconds(15));

        assertEquals(List.of(AiRunEvent.RUN_START, AiRunEvent.RESULT, AiRunEvent.DONE), types(events));
        assertEquals("直接回答", events.get(1).data().getString("text"));
        assertFalse(client.model.toolSchemas.get(0).isEmpty());
    }

    @Test
    void 未登记Profile的预组装运行不透出增量() {
        client.model.script = messages -> Flux.just(ScriptedAiClient.text("直接回答"));
        AgentRunRequest base = chatRequest(null);
        AgentRunRequest request = new AgentRunRequest(base.context(), "life", AgentRunRequest.CHANNEL_LIFE,
                base.messages(), null);

        List<AiRunEvent> events = runtime.executePrepared(new AgentRuntime.PreparedRun(request, user(), null,
                client.model, List.of(), null, 1, 0, "hash", null, null))
                .events().collectList().block(Duration.ofSeconds(15));

        assertFalse(events.stream().anyMatch(event -> AiRunEvent.TEXT_DELTA.equals(event.type())));
    }

    @Test
    void 模型失败以错误事件收尾() {
        client.model.script = messages -> Flux.error(new IllegalStateException("offline"));

        RunExecution execution = runtime.execute(chatRequest(null), user());
        List<AiRunEvent> events = execution.events().collectList().block(Duration.ofSeconds(15));

        assertEquals(List.of(AiRunEvent.RUN_START, AiRunEvent.ERROR, AiRunEvent.DONE), types(events));
        assertEquals(AgentRunResult.Status.FAILED, execution.result().block(Duration.ofSeconds(5)).status());
        assertEquals("INTERNAL", events.get(1).data().getString("errorCode"));
    }

    @Test
    void 空回复以错误事件收尾而不是挂起() {
        client.model.script = messages -> Flux.empty();

        RunExecution execution = runtime.execute(chatRequest(null), user());
        List<AiRunEvent> events = execution.events().collectList().block(Duration.ofSeconds(15));

        assertNotNull(events, "空回复必须收尾");
        assertEquals(AiRunEvent.DONE, events.get(events.size() - 1).type());
        assertEquals(AgentRunResult.Status.FAILED, execution.terminalResult().status());
    }

    @Test
    void 没有对话能力的身份不能进入Profile() {
        assertThrows(SecurityException.class,
                () -> runtime.execute(chatRequest(null), AiExecutionPrincipal.forUser(7L, Set.of("report"))));
        assertTrue(client.model.calls.isEmpty());
    }

    @Test
    void 同一身份可停止本实例运行而他人不能() {
        client.model.script = messages -> Flux.concat(Flux.just(ScriptedAiClient.text("开头")), Flux.never());

        RunExecution execution = runtime.execute(chatRequest(null), user());
        AiRunEvent first = execution.events().filter(event -> AiRunEvent.TEXT_DELTA.equals(event.type()))
                .take(1).blockLast(Duration.ofSeconds(10));
        assertNotNull(first);
        assertEquals("开头", first.data().getString("text"));

        assertFalse(runtime.cancel(execution.runId(), AiExecutionPrincipal.forUser(8L, Set.of("chat"))));
        assertFalse(execution.isDone(), "他人不能停止这次运行");
        assertTrue(runtime.cancel(execution.runId(), AiExecutionPrincipal.forUser(7L, Set.of("chat"))));

        // 取消后流水线以取消态收尾，不会再产出文本
        assertEquals(AiRunEvent.DONE, execution.events().takeUntil(event -> AiRunEvent.DONE.equals(event.type()))
                .blockLast(Duration.ofSeconds(10)).type());
        assertEquals(AgentRunResult.Status.CANCELLED, execution.terminalResult().status());
    }

    /** 声明了增量透出但带工具的 Profile：运行时不得把模型中间文本当作对话增量下发。 */
    private static final class TooledProfile implements AgentProfile {
        static final String KEY = "tooled";

        @Override public String key() { return KEY; }

        @Override public Set<String> capabilities() { return Set.of(KEY); }

        @Override public String systemPrompt() { return "带工具的测试 Profile"; }

        @Override public boolean streamTextDelta() { return true; }

        @Override public AgentBudget budget() { return new AgentBudget(1, 1, 1, Duration.ofSeconds(20)); }

        @Override
        public List<AgentTool> createTools(AiRequestContext context, AiExecutionPrincipal principal) {
            return List.of(new AgentTool() {
                @Override public String getName() { return "noop"; }

                @Override public String getDescription() { return "测试用只读工具"; }

                @Override public Map<String, Object> getParameters() {
                    return Map.of("type", "object", "properties", Map.of());
                }

                @Override public boolean isReadOnly() { return true; }

                @Override public Mono<io.agentscope.core.message.ToolResultBlock> callAsync(ToolCallParam param) {
                    return Mono.just(io.agentscope.core.message.ToolResultBlock.text("unused"));
                }
            });
        }
    }
}
