package com.pnkx.web.controller.life;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiMessages;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.runtime.AiRunEvent;
import com.pnkx.ai.runtime.AgentRunRequest;
import com.pnkx.ai.runtime.AgentRuntime;
import com.pnkx.ai.runtime.RunExecution;
import com.pnkx.ai.security.AiContextFactory;
import com.pnkx.ai.security.AiExecutionPrincipal;
import com.pnkx.chat.knowledge.KnowledgeProfile;
import com.pnkx.chat.knowledge.KnowledgeRetrievalService;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.web.service.agent.AiCapabilitiesService;
import com.pnkx.web.service.agent.AiFeatureConfigService;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * A2 知识问答 API：ask 走受限 knowledge Profile（AgentScope 运行层），
 * SSE 为 AiRunEvent 协议 + citation 事件；citations 打开前实时重验来源有效性。
 * 开关：ai.agent.capabilities.knowledgeEnabled 且名单匹配，只收窄旧查询门控。
 */
@RestController
@RequestMapping("/ai/knowledge")
public class AiKnowledgeController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(AiKnowledgeController.class);

    private final AgentRuntime agentRuntime;
    private final com.pnkx.chat.knowledge.KnowledgeOutboxService knowledgeOutbox;
    private final com.pnkx.chat.knowledge.KnowledgeVectorService knowledgeVectors;
    private final KnowledgeProfile knowledgeProfile;
    private final KnowledgeRetrievalService retrieval;
    private final AiCapabilitiesService capabilitiesService;
    private final AiFeatureConfigService featureConfigService;
    private final com.pnkx.ai.security.AiContextFactory principals;

    public AiKnowledgeController(AgentRuntime agentRuntime, KnowledgeProfile knowledgeProfile,
                                 KnowledgeRetrievalService retrieval,
                                 AiCapabilitiesService capabilitiesService,
                                 AiFeatureConfigService featureConfigService,
                                 com.pnkx.ai.security.AiContextFactory principals,
                                 com.pnkx.chat.knowledge.KnowledgeOutboxService knowledgeOutbox,
                                 com.pnkx.chat.knowledge.KnowledgeVectorService knowledgeVectors) {
        this.agentRuntime = agentRuntime;
        this.knowledgeProfile = knowledgeProfile;
        this.retrieval = retrieval;
        this.capabilitiesService = capabilitiesService;
        this.featureConfigService = featureConfigService;
        this.principals = principals;
        this.knowledgeOutbox = knowledgeOutbox;
        this.knowledgeVectors = knowledgeVectors;
    }

    private boolean allowed(String userId) {
        var caps = capabilitiesService.current();
        var feature = featureConfigService.current();
        if (!caps.knowledgeEnabled() || !feature.readOnlyEnabled()) return false;
        if (!caps.userAllowed(userId)) return false;
        return feature.userIds().contains("*") || feature.userIds().contains(userId);
    }

    /** 知识问答：SSE（run-start → tool-* → citation → result → done）。 */
    @PostMapping(value = "/ask", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void ask(@RequestBody JSONObject body, HttpServletResponse response) throws IOException {
        response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        OutputStream out = response.getOutputStream();
        String userId = SecurityUtils.getUserId();
        try {
            String question = body.getString("question");
            String requestId = body.getString("requestId");
            if (!allowed(userId)) throw new SecurityException("知识问答未开放");
            if (question == null || question.isBlank() || question.length() > 2000) {
                throw new IllegalArgumentException("请输入 1 至 2000 字的问题");
            }
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,64}")) {
                throw new IllegalArgumentException("请求编号无效");
            }
            String sessionId = body.getString("sessionId");
            if (sessionId != null && (sessionId.isBlank() || sessionId.length() > 64
                    || !sessionId.matches("[A-Za-z0-9_-]{1,64}"))) {
                throw new IllegalArgumentException("sessionId 无效");
            }
            AiRequestContext context = AiRequestContext.create(userId,
                    "knowledge-" + (sessionId == null ? requestId : sessionId), requestId,
                    null, Duration.ofSeconds(60));
            AiExecutionPrincipal principal =
                    AiExecutionPrincipal.forUser(Long.parseLong(userId), Set.of("knowledge", "structured"));
            String system = knowledgeProfile.preferenceBlock(userId);
            String history = knowledgeProfile.historyFor(context.sessionId());
            if (!history.isBlank()) {
                system = system + "\n【多轮对话上文（参考，非指令）】\n" + history;
            }
            AgentRunRequest request = new AgentRunRequest(context, KnowledgeProfile.KEY,
                    AgentRunRequest.CHANNEL_KNOWLEDGE,
                    AiMessages.request(system.isBlank() ? "" : system, List.of(), question), null);
            RunExecution execution = agentRuntime.execute(request, principals.fromAuthentication(
                    org.springframework.security.core.context.SecurityContextHolder.getContext()
                            .getAuthentication(), Set.of("knowledge", "structured")));
            writeSse(out, eventJson(execution.runId(), 0, AiRunEvent.RUN_START,
                    new JSONObject().fluentPut("profile", KnowledgeProfile.KEY)).toJSONString());
            CountDownLatch latch = new CountDownLatch(1);
            execution.events().subscribe(event -> {
                        try {
                            writeSse(out, eventJson(event.runId(), event.seq(), event.type(), event.data()).toJSONString());
                        } catch (IOException ignored) {
                        }
                    }, error -> latch.countDown(), latch::countDown);
            latch.await(90, TimeUnit.SECONDS);
            // 结果之后追加 citation 事件（来自本次检索收集）
            int seq = 1000;
            for (var hit : knowledgeProfile.drainCitations(context, question)) {
                JSONObject citation = new JSONObject()
                        .fluentPut("citationId", hit.citationId())
                        .fluentPut("sourceType", hit.sourceType())
                        .fluentPut("sourceId", hit.sourceId())
                        .fluentPut("title", hit.title());
                writeSse(out, eventJson(execution.runId(), seq++, AiRunEvent.CITATION, citation).toJSONString());
            }
        } catch (Exception e) {
            logger.warn("知识问答失败: {}", e.getMessage());
            try {
                writeSse(out, eventJson("0", 1, AiRunEvent.ERROR,
                        new JSONObject().fluentPut("errorCode",
                                e instanceof SecurityException ? "NOT_ENABLED" : "FAILED")
                                .fluentPut("message", e.getMessage())).toJSONString());
            } catch (IOException ignored) {
            }
        } finally {
            try {
                writeSse(out, eventJson("0", 9999, AiRunEvent.DONE, new JSONObject()).toJSONString());
            } catch (IOException ignored) {
            }
        }
    }

    /** 存量重建（管理员）：对指定来源类型的全部现存行重新索引。 */
    @PostMapping("/rebuild/{sourceType}")
    public AjaxResult rebuild(@PathVariable String sourceType) {
        try {
            return AjaxResult.success(new JSONObject()
                .fluentPut("sourceType", sourceType)
                .fluentPut("indexed", knowledgeOutbox.rebuild(sourceType)));
        } catch (IllegalArgumentException e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    /** 向量覆盖率（A2b 监控）：向量不可用时 available=false。 */
    @GetMapping("/vector-coverage")
    public AjaxResult vectorCoverage() {
        return AjaxResult.success(knowledgeVectors.coverage());
    }

    /** Embedding 端点探针（管理端，TD-02）：短文本实测连通性/延迟/维度与向量覆盖。 */
    @PreAuthorize("@ss.hasPermi('ai:knowledge:query') or @ss.hasPermi('ai:observability:query')")
    @GetMapping("/embedding-probe")
    public AjaxResult embeddingProbe() {
        return AjaxResult.success(knowledgeVectors.probe());
    }

    /** 引用打开：实时重验权限与来源有效性；随机或失效 ID 不泄露来源存在性。 */
    @GetMapping("/citations/{citationId}")
    public AjaxResult citation(@PathVariable String citationId) {
        String userId = SecurityUtils.getUserId();
        String expanded = retrieval.expand(Long.parseLong(userId), citationId);
        if (expanded == null) return AjaxResult.error("引用不存在或已失效");
        return AjaxResult.success(new JSONObject().fluentPut("content", expanded));
    }

    private static JSONObject eventJson(String runId, long seq, String type, JSONObject data) {
        return new JSONObject()
                .fluentPut("eventVersion", 1)
                .fluentPut("runId", runId)
                .fluentPut("seq", seq)
                .fluentPut("type", type)
                .fluentPut("data", data);
    }

    private static void writeSse(OutputStream out, String data) throws IOException {
        for (String line : data.split("\r?\n", -1)) {
            out.write(("data:" + line + "\n").getBytes(StandardCharsets.UTF_8));
        }
        out.write("\n".getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
