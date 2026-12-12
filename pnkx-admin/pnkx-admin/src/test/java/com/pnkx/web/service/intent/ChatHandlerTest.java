package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.runtime.AgentProfileRegistry;
import com.pnkx.ai.runtime.AgentScopeRuntime;
import com.pnkx.ai.runtime.AiRunRegistry;
import com.pnkx.ai.runtime.ScriptedAiClient;
import com.pnkx.ai.security.AiContextFactory;
import com.pnkx.ai.security.AiExecutionPrincipal;
import com.pnkx.common.core.domain.entity.SysUser;
import com.pnkx.common.core.domain.model.LoginUser;
import com.pnkx.web.service.agent.profile.ChatProfile;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.model.ChatResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ChatHandler 经真实运行时执行，但对外保持旧版纯文本 SSE 协议：
 * data: 文本增量 … data:[DONE]。模型由脚本替身提供，不依赖数据库或网络。
 */
class ChatHandlerTest {

    private static final String DONE = "data:[DONE]\n\n";
    private static final String ERROR = "data:抱歉，AI 回复出错了，请重试。\n\n";

    private final ScriptedAiClient client = new ScriptedAiClient();
    private final ChatHandler handler = new ChatHandler();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(handler, "agentRuntime", new AgentScopeRuntime(client,
                new AgentProfileRegistry(List.of(new ChatProfile())), new AiRunRegistry(null, null), List.of()));
        ReflectionTestUtils.setField(handler, "principals", new AiContextFactory());
        ReflectionTestUtils.setField(handler, "aiClient", client);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static void login(long userId) {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setUserName("fixture");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new LoginUser(user, Set.of()), "fixture", List.of()));
    }

    /** 后台入口给出的意图数据：上下文、提示词、历史与所选模型都由服务端入口放入。 */
    private static JSONObject intent() {
        JSONObject data = new JSONObject();
        data.put("aiRequestContext", AiRequestContext.create("7", "session", "req-" + System.nanoTime(), null,
                Duration.ofSeconds(20)));
        data.put("systemPrompt", "你是生活助手");
        data.put("historyMessages", List.of(Msg.builder().role(MsgRole.ASSISTANT).textContent("上一轮回答").build()));
        data.put("modelId", 9L);
        return data;
    }

    private String handle(JSONObject data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(handler.handle("问题", data, out));
        return out.toString(StandardCharsets.UTF_8);
    }

    @Test
    void 登录用户对话保持旧版纯文本协议() throws IOException {
        login(7L);
        client.model.script = messages -> Flux.just(ScriptedAiClient.text("你"), ScriptedAiClient.text("好"));

        assertEquals("data:你\n\ndata:好\n\n" + DONE, handle(intent()));
        assertEquals(9L, client.chainModelId, "请求选择的模型原样交给运行时");
        assertEquals(List.of("你是生活助手", "上一轮回答", "问题"), client.model.calls.get(0).stream()
                .map(Msg::getTextContent).toList());
    }

    @Test
    void 多行增量按SSE规范逐行加前缀() throws IOException {
        login(7L);
        client.model.script = messages -> Flux.just(ScriptedAiClient.text("第一行\n第二行"));

        assertEquals("data:第一行\ndata:第二行\n\n" + DONE, handle(intent()));
    }

    @Test
    void 游客凭入口给出的身份对话() throws IOException {
        JSONObject data = new JSONObject();
        data.put("systemPrompt", "你是博客访客助手");
        data.put("principal", AiExecutionPrincipal.forGuest("203.0.113.7", Set.of(ChatProfile.KEY)));
        client.model.script = messages -> Flux.just(ScriptedAiClient.text("你好"));

        assertEquals("data:你好\n\n" + DONE, handle(data));
        List<Msg> sent = client.model.calls.get(0);
        assertEquals(MsgRole.SYSTEM, sent.get(0).getRole(), "游客提示词应作为系统消息送达模型");
        assertTrue(sent.get(0).getTextContent().contains("你是博客访客助手"));
        assertEquals(MsgRole.USER, sent.get(sent.size() - 1).getRole());
        assertEquals("问题", sent.get(sent.size() - 1).getTextContent());
    }

    @Test
    void 模型中途失败时已输出文本之后只补提示语() throws IOException {
        login(7L);
        client.model.script = messages -> Flux.concat(Flux.just(ScriptedAiClient.text("已输出的部分")),
                Flux.error(new IllegalStateException("offline")));

        assertEquals("data:已输出的部分\n\n" + ERROR, handle(intent()));
    }

    @Test
    void 模型启动即失败时只输出提示语() throws IOException {
        login(7L);
        client.model.script = messages -> Flux.error(new IllegalStateException("offline"));

        assertEquals(ERROR, handle(intent()));
    }

    @Test
    void 未登录且入口未给出身份时拒绝对话() throws IOException {
        client.model.script = messages -> Flux.just(ScriptedAiClient.text("不应到达"));

        assertEquals(ERROR, handle(intent()));
        assertTrue(client.model.calls.isEmpty(), "没有身份不得调用模型");
    }

    @Test
    void 身份缺少对话能力时拒绝() throws IOException {
        JSONObject data = intent();
        data.put("principal", AiExecutionPrincipal.forUser(7L, Set.of("report")));
        client.model.script = messages -> Flux.just(ScriptedAiClient.text("不应到达"));

        assertEquals(ERROR, handle(data));
        assertTrue(client.model.calls.isEmpty());
    }

    @Test
    void 客户端断开后停止生成() throws IOException {
        login(7L);
        AtomicBoolean cancelled = new AtomicBoolean();
        client.model.script = messages -> Flux
                .concat(Flux.just(ScriptedAiClient.text("开头")), Flux.<ChatResponse>never())
                .doOnCancel(() -> cancelled.set(true));
        OutputStream disconnected = new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("Broken pipe");
            }
        };

        assertTimeout(Duration.ofSeconds(15), () ->
                assertTrue(handler.handle("问题", intent(), disconnected)));

        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!cancelled.get() && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        assertTrue(cancelled.get(), "客户端断开后模型流应被取消，不再继续消耗额度");
    }
}
