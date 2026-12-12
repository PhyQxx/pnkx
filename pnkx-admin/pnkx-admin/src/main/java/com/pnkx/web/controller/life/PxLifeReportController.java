package com.pnkx.web.controller.life;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.service.AiLifeReportDataService;
import com.pnkx.life.domain.po.PxLifeReportHistory;
import com.pnkx.life.service.report.ReportDocument;
import com.pnkx.life.service.report.ReportGenerationPort;
import com.pnkx.life.service.report.ReportResult;
import com.pnkx.web.service.report.AgentReportApplicationService;
import com.alibaba.fastjson2.JSON;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 生活报告控制器。旧 /data、/history、/stream 协议保持不变；新运行 API 仅在新路径
 * 显式开启时可用，旧客户端不受影响。
 */
@RestController
@RequestMapping("/lifeReport")
public class PxLifeReportController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(PxLifeReportController.class);

    @Resource
    private AiLifeReportDataService lifeReportDataService;

    @Resource
    private AiClient aiClient;

    @Resource
    private ReportGenerationPort reportGenerationPort;

    @Resource
    private AgentReportApplicationService reportApplicationService;

    @GetMapping("/history")
    public AjaxResult history(@RequestParam(defaultValue = "20") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return AjaxResult.success(lifeReportDataService.selectRecentReports(SecurityUtils.getUserId().toString(), safeLimit));
    }

    /**
     * 获取生活报告结构化数据
     */
    @GetMapping("/data")
    public AjaxResult getReportData(
            @RequestParam(defaultValue = "week") String period,
            @RequestParam(defaultValue = "summary") String reportType) {
        try {
            String userId = SecurityUtils.getUserId().toString();
            JSONObject data = lifeReportDataService.buildReportData(userId, period, reportType);
            return AjaxResult.success(data);
        } catch (Exception e) {
            logger.error("获取生活报告数据失败", e);
            return AjaxResult.error("获取报告数据失败");
        }
    }

    /**
     * 新路径：建立一次报告运行。owner 一律从登录身份取得。
     */
    @PostMapping("/runs")
    public AjaxResult createRun(@RequestBody JSONObject body) {
        try {
            ReportGenerationPort.ReportRequest request = readRunRequest(body);
            ReportGenerationPort.Handle handle = reportGenerationPort.start(request);
            JSONObject data = new JSONObject();
            data.put("runId", handle.runId());
            data.put("status", handle.status());
            return AjaxResult.success(data);
        } catch (Exception e) {
            logger.warn("建立报告运行失败: {}", e.getMessage());
            return AjaxResult.error(e.getMessage() == null ? "建立报告运行失败" : e.getMessage());
        }
    }

    /** 本人运行状态；跨用户返回一致的不可用错误。 */
    @GetMapping("/runs/{runId}")
    public AjaxResult runStatus(@PathVariable long runId) {
        try {
            ReportGenerationPort.Handle handle =
                    reportGenerationPort.status(Long.parseLong(SecurityUtils.getUserId()), runId);
            JSONObject data = new JSONObject();
            data.put("runId", handle.runId());
            data.put("status", handle.status());
            data.put("reportId", handle.reportId());
            data.put("errorCode", handle.errorCode());
            return AjaxResult.success(data);
        } catch (Exception e) {
            return AjaxResult.error("运行不存在或不可用");
        }
    }

    /** 鉴权 SSE 事件流；断线后可用 runId 查询终态，不提供 Last-Event-ID 重放。 */
    @GetMapping(value = "/runs/{runId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void runEvents(@PathVariable long runId, HttpServletResponse response) throws IOException {
        response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        OutputStream out = response.getOutputStream();
        try {
            Flux<com.pnkx.ai.runtime.AiRunEvent> events =
                    reportApplicationService.events(Long.parseLong(SecurityUtils.getUserId()), runId);
            CountDownLatch latch = new CountDownLatch(1);
            events.subscribe(
                    event -> {
                        try {
                            JSONObject payload = new JSONObject();
                            payload.put("eventVersion", event.eventVersion());
                            payload.put("runId", event.runId());
                            payload.put("seq", event.seq());
                            payload.put("type", event.type());
                            payload.put("data", event.data());
                            writeSse(out, payload.toJSONString());
                        } catch (IOException ignored) {
                        }
                    },
                    error -> latch.countDown(),
                    latch::countDown);
            latch.await(180, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.warn("报告事件流中断: {}", e.getMessage());
        } finally {
            try {
                writeSse(out, "[DONE]");
            } catch (IOException ignored) {
            }
        }
    }

    /** 仅本人取消，幂等；不是业务回滚。 */
    @PostMapping("/runs/{runId}/cancel")
    public AjaxResult cancelRun(@PathVariable long runId) {
        boolean cancelled = reportGenerationPort.cancel(Long.parseLong(SecurityUtils.getUserId()), runId);
        JSONObject data = new JSONObject().fluentPut("cancelled", cancelled);
        return AjaxResult.success(data);
    }

    /** 报告追问：校验归属并重新授权证据。 */
    @PostMapping("/{reportId}/follow-ups")
    public AjaxResult followUp(@PathVariable long reportId, @RequestBody JSONObject body) {
        try {
            String requestId = body.getString("requestId");
            String question = body.getString("question");
            if (requestId == null || requestId.isBlank() || !requestId.matches("[A-Za-z0-9_-]{1,64}")) {
                return AjaxResult.error("请求编号无效");
            }
            String answer = reportGenerationPort.followUp(Long.parseLong(SecurityUtils.getUserId()), reportId,
                    requestId, body.getString("sessionId"), question);
            return AjaxResult.success(new JSONObject().fluentPut("answer", answer));
        } catch (Exception e) {
            logger.warn("报告追问失败: {}", e.getMessage());
            return AjaxResult.error(e.getMessage() == null ? "追问失败" : e.getMessage());
        }
    }

    /** 报告详情：携带证据清单的旧报告返回范围与限制说明。 */
    @GetMapping("/{reportId}")
    public AjaxResult reportDetail(@PathVariable long reportId) {
        try {
            ReportDocument document = reportGenerationPort.loadReport(Long.parseLong(SecurityUtils.getUserId()), reportId);
            JSONObject data = JSON.parseObject(JSON.toJSONString(document));
            return AjaxResult.success(data);
        } catch (Exception e) {
            return AjaxResult.error("报告不存在或不可用");
        }
    }

    private ReportGenerationPort.ReportRequest readRunRequest(JSONObject body) {
        String requestId = body.getString("requestId");
        if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("请求编号无效");
        }
        List<String> sections = null;
        if (body.get("sections") instanceof List<?> rawSections) {
            sections = rawSections.stream().map(String::valueOf).toList();
        }
        return new ReportGenerationPort.ReportRequest(
                Long.parseLong(SecurityUtils.getUserId()),
                requestId,
                body.getString("period"),
                body.getString("reportType"),
                ReportGenerationPort.LocalDateParam.of(body.getString("startDate")),
                ReportGenerationPort.LocalDateParam.of(body.getString("endDate")),
                body.getString("compareMode"),
                sections,
                "report",
                null);
    }

    /**
     * SSE 流式生成生活报告。兼容适配：新路径开启时调用统一 Port，输出渲染后的报告；
     * 未开启时保持旧的单次模型调用行为不变。
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void streamReport(
            @RequestParam(defaultValue = "week") String period,
            @RequestParam(defaultValue = "summary") String reportType,
            HttpServletResponse response) throws IOException {
        response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");

        OutputStream out = response.getOutputStream();

        try {
            String userId = SecurityUtils.getUserId().toString();
            // 兼容适配：新路径显式开启时调用统一 Port，保持 data/DONE 输出协议不变；
            // 未开启或新路径失败时回退旧单次模型生成（与升级前行为一致）。
            if (tryStreamViaPort(userId, period, reportType, out)) {
                return;
            }
            JSONObject reportData = lifeReportDataService.buildReportData(userId, period, reportType);
            StringBuilder generatedContent = new StringBuilder();

            String promptText;
            if ("year".equals(period)) {
                promptText = "你是一个生活分析专家。根据以下用户全年数据，生成一份温暖走心的「年度报告」。\n"
                        + "数据：" + reportData.toJSONString() + "\n\n"
                        + "报告要求：\n"
                        + "1. 年度关键词（3 个词概括这一年）\n"
                        + "2. 年度消费盘点：总额、月度分布亮点、支出最多的分类与有趣洞察\n"
                        + "3. 这一年记录了什么：日记与待办里的高光时刻\n"
                        + "4. 写给明年的一小段话（口语化、有温度，像朋友写的）\n"
                        + "请用 Markdown 格式输出，语气亲切自然，避免流水账。";
            } else {
                String periodLabel = "week".equals(period) ? "周" : "月";
                promptText = "你是一个生活分析专家。根据以下用户" + periodLabel + "度数据，生成一份生活报告。\n"
                        + "数据：" + reportData.toJSONString() + "\n\n"
                        + "报告要求：\n"
                        + "1. 消费总览与建议\n"
                        + "2. 心情与日记关键词\n"
                        + "3. 待办完成情况\n"
                        + "4. 下期建议\n"
                        + "请用 Markdown 格式输出，突出重点。";
            }

            CountDownLatch latch = new CountDownLatch(1);
            Flux<ChatResponse> flux = aiClient.chatStream("你是一个专业的生活助理和数据分析师。", promptText);
            flux.subscribe(resp -> {
                if (resp.getContent() != null) {
                    for (ContentBlock block : resp.getContent()) {
                        if (block instanceof TextBlock textBlock) {
                            try {
                                String text = textBlock.getText();
                                generatedContent.append(text);
                                writeSse(out, text);
                            } catch (IOException e) {
                                logger.error("发送报告流式数据失败: {}", e.getMessage());
                            }
                        }
                    }
                }
            }, error -> {
                logger.error("生成生活报告流式调用出错: {}", error.getMessage());
                latch.countDown();
            }, () -> {
                try {
                    writeSse(out, "[DONE]");
                } catch (IOException ignored) {
                }
                latch.countDown();
            });

            try {
                latch.await(180, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (!generatedContent.isEmpty()) {
                PxLifeReportHistory history = new PxLifeReportHistory();
                history.setUserId(userId);
                history.setPeriod(period);
                history.setReportType(reportType);
                history.setSource("manual");
                history.setContent(generatedContent.toString());
                lifeReportDataService.saveReportHistory(history);
            }
        } catch (Exception e) {
            logger.error("生成生活报告失败", e);
            writeSse(out, "生成报告失败，请稍后重试。");
            writeSse(out, "[DONE]");
        }
    }

    /** 新路径可用时经统一 Port 生成并按旧协议分块输出；不可用或失败返回 false 以回退旧路径。 */
    private boolean tryStreamViaPort(String userId, String period, String reportType, OutputStream out) {
        try {
            ReportResult result = reportGenerationPort.generate(new ReportGenerationPort.ReportRequest(
                    Long.parseLong(userId),
                    java.util.UUID.randomUUID().toString(),
                    period,
                    reportType,
                    null, null, "none", null,
                    "report",
                    null));
            if (!ReportGenerationPort.Handle.SUCCEEDED.equals(result.getStatus())
                    || result.getDocument() == null
                    || result.getDocument().getRenderedMarkdown() == null) {
                return false;
            }
            String markdown = result.getDocument().getRenderedMarkdown();
            for (int i = 0; i < markdown.length(); i += 512) {
                writeSse(out, markdown.substring(i, Math.min(markdown.length(), i + 512)));
            }
            writeSse(out, "[DONE]");
            return true;
        } catch (Exception e) {
            logger.info("报告新路径不可用，回退旧生成入口: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 写 SSE 数据
     */
    private void writeSse(OutputStream out, String data) throws IOException {
        if (data == null) {
            return;
        }
        String[] lines = data.split("\r?\n");
        for (String line : lines) {
            out.write(("data:" + line + "\n").getBytes(StandardCharsets.UTF_8));
        }
        out.write("\n".getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
