package com.pnkx.web.service.report;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiMessages;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.structured.StructuredAiService;
import com.pnkx.ai.structured.StructuredRequest;
import com.pnkx.ai.runtime.AiRunEvent;
import com.pnkx.ai.runtime.AiRunRegistry;
import com.pnkx.ai.runtime.AgentRunRequest;
import com.pnkx.ai.runtime.AgentRunResult;
import com.pnkx.ai.runtime.AgentRuntime;
import com.pnkx.ai.security.AiExecutionPrincipal;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxLifeReportHistory;
import com.pnkx.life.mapper.PxLifeReportHistoryMapper;
import com.pnkx.life.mapper.PxAiReportEvidenceMapper;
import com.pnkx.life.mapper.PxAiReportRecordMapper;
import com.pnkx.life.service.report.ReportDocument;
import com.pnkx.life.service.report.ReportDraft;
import com.pnkx.life.service.report.ReportEvidenceRegistry;
import com.pnkx.life.service.report.ReportGenerationPort;
import com.pnkx.life.service.report.ReportPeriodResolver;
import com.pnkx.life.service.report.ReportQueryService;
import com.pnkx.life.service.report.ReportResult;
import com.pnkx.web.service.agent.AiCapabilitiesService;
import com.pnkx.web.service.agent.AiFeatureConfigService;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 统一报告应用服务：三个入口（HTTP/聊天/任务）共用。生成完整、Schema 与证据校验通过后
 * 只保存一次；失败/取消只保存 run 状态，不保存半份成功历史。敏感领域默认不进入模型输入。
 */
@Service
public class AgentReportApplicationService implements ReportGenerationPort {

    private static final Logger logger = LoggerFactory.getLogger(AgentReportApplicationService.class);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{m:([A-Za-z0-9-]+)}");
    private static final Set<String> REPORT_TYPES = Set.of("summary", "expense", "mood");
    private static final Set<String> COMPARE_MODES = Set.of("none", "same_elapsed", "full_previous");
    private static final Duration REPORT_BUDGET = Duration.ofSeconds(90);
    public static final String SCHEMA_VERSION = "report.v1";

    private static final String REPORT_SYSTEM =
            "你是生活数据分析专家。你只能依据给定的证据表撰写报告：所有金额、日期、百分比必须用"
                    + "{m:evN} 占位符引用证据表条目，不得自行书写或改写具体数值；证据表没有的数据如实说明缺失，"
                    + "不得编造。样本数据不能描述成完整统计结论。";

    @Resource private ReportQueryService reportQueryService;
    @Resource private StructuredAiService structuredAiService;
    @Resource private AgentRuntime agentRuntime;
    @Resource private AiRunRegistry runRegistry;
    @Resource private PxAiReportRecordMapper reportRecords;
    @Resource private PxAiReportEvidenceMapper evidenceMapper;
    @Resource private PxLifeReportHistoryMapper historyMapper;
    @Resource private AiCapabilitiesService capabilitiesService;
    @Resource private AiFeatureConfigService featureConfigService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.pnkx.ai.preference.UserAiPreferenceService userPreferences;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.pnkx.system.service.ISysNoticeService noticeService;
    private final TransactionTemplate tx;

    /** 进行中的运行：取消标志 + 事件源；结束后保留终态事件供 SSE 重放（无 Last-Event-ID 语义）。 */
    private final Map<Long, RunState> activeRuns = new ConcurrentHashMap<>();

    public AgentReportApplicationService(PlatformTransactionManager transactionManager) {
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    public Handle start(ReportRequest request) {
        RunState state = prepare(request);
        Mono.fromRunnable(() -> execute(state))
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe();
        return new Handle(state.runRowId, Handle.RUNNING, null, null);
    }

    @Override
    public ReportResult generate(ReportRequest request) {
        RunState state = prepare(request);
        execute(state);
        return state.awaitResult();
    }

    /** 准备：门控、范围解析、幂等登记；两个入口共用。 */
    private RunState prepare(ReportRequest request) {
        var capabilities = capabilitiesService.current();
        var features = featureConfigService.current();
        String owner = String.valueOf(request.ownerUserId());
        // 新路径受旧查询总开关与名单约束，新名单只能进一步收窄。
        if (!features.readOnlyEnabled() || !capabilities.reportEnabled()
                || !capabilities.userAllowed(owner)
                || !(contains(features.userIds(), "*") || contains(features.userIds(), owner))) {
            throw new ServiceException("报告新路径未开放");
        }
        if (request.startDate() != null || request.endDate() != null) {
            if (request.startDate() == null || request.endDate() == null) {
                throw new ServiceException("自定义范围必须同时提供开始与结束日期");
            }
        }
        String reportType = REPORT_TYPES.contains(request.reportType()) ? request.reportType() : "summary";
        String compareMode = request.compareMode() == null || request.compareMode().isBlank()
                ? "none" : request.compareMode().toLowerCase();
        if (!COMPARE_MODES.contains(compareMode)) throw new ServiceException("比较口径无效");

        LocalDate today = LocalDate.now(ReportPeriodResolver.ZONE);
        ReportPeriodResolver.Range current;
        if (request.startDate() != null) {
            LocalDate start = request.startDate().resolve();
            LocalDate end = request.endDate().resolve();
            if (end.isBefore(start) || start.isAfter(today)) throw new ServiceException("自定义范围无效");
            if (start.plusDays(366).isBefore(end)) throw new ServiceException("自定义范围最长一年");
            current = ReportPeriodResolver.resolveCustom(start, end);
        } else {
            current = ReportPeriodResolver.resolveCurrent(request.period(), today);
        }
        ReportPeriodResolver.Range previous = ReportPeriodResolver.resolvePrevious(current,
                "same_elapsed".equals(compareMode) ? ReportPeriodResolver.CompareMode.SAME_ELAPSED
                        : "full_previous".equals(compareMode) ? ReportPeriodResolver.CompareMode.FULL_PREVIOUS
                        : ReportPeriodResolver.CompareMode.NONE);

        String idempotencyKey = AiRunRegistry.sha256(String.join("|",
                owner, current.period(), current.start().toString(), current.endInclusive().toString(),
                compareMode, reportType, "v1"));

        Long existingId = null;
        Map<String, Object> existing = reportRecords.selectByIdempotencyKey(request.ownerUserId(), idempotencyKey);
        if (existing != null) existingId = ((Number) existing.get("id")).longValue();

        AiRequestContext context = AiRequestContext.create(owner, null, request.requestId(),
                null, REPORT_BUDGET);
        AgentRunRequest registration = new AgentRunRequest(context, "report", AgentRunRequest.CHANNEL_REPORT,
                List.of(), null);
        AiRunRegistry.Registration run = runRegistry.begin(registration,
                AiExecutionPrincipal.forUser(request.ownerUserId(), Set.of("report", "structured")),
                AiRunRegistry.sha256(idempotencyKey), null, "report-pipeline-v1", SCHEMA_VERSION, null);
        if (run.reused()) {
            // 同请求编号重放不重新生成；幂等复用由上方 report_run 分支负责。
            throw new ServiceException("相同请求编号的报告运行已存在，请更换请求编号后重试");
        }

        RunState state = new RunState(run.runId(), request.ownerUserId(), context, request, current,
                previous, compareMode, reportType, idempotencyKey, existingId);
        // 运行行同步登记：句柄返回后 status/cancel 立即可查，不存在先跑后登记的窗口。
        try {
            if (existingId == null) {
                reportRecords.insertRun(state.runRowId, state.ownerUserId, current.period(),
                        current.start().toString(), current.endInclusive().toString(),
                        "none".equals(compareMode) ? null : compareMode,
                        reportType, null, "v1", request.scheduleId(), idempotencyKey);
            } else {
                Map<String, Object> existingRow = reportRecords.selectById(existingId);
                if (existingRow == null || !"succeeded".equals(existingRow.get("status"))) {
                    restartFailedRun(existingId, state.runRowId);
                }
            }
        } catch (Exception race) {
            // 同条件并发请求由唯一键争抢：挂到既有行复用判断，不重复登记。
            Map<String, Object> raced = reportRecords.selectByIdempotencyKey(request.ownerUserId(), idempotencyKey);
            if (raced == null) throw race;
            state.setExistingReportRunId(((Number) raced.get("id")).longValue());
        }
        activeRuns.put(state.runRowId, state);
        state.events().emitStart();
        return state;
    }

    /** 执行：统计 → 结构化草稿 → 占位符校验与渲染 → 单事务落库；失败不保存半份报告。 */
    private void execute(RunState state) {
        Long reportRunId = state.existingReportRunId;
        try {
            if (reportRunId != null) {
                Map<String, Object> existing = reportRecords.selectById(reportRunId);
                if (existing != null) {
                    String status = String.valueOf(existing.get("status"));
                    if ("succeeded".equals(status)) {
                        // 幂等复用：同条件已成功，直接返回既有报告。
                        ReportResult reused = loadReportResult(state.ownerUserId,
                                ((Number) existing.get("reportId")).longValue(), state.runRowId);
                        finish(state, reused);
                        return;
                    }
                    if ("running".equals(status)) {
                        Number ownerRun = (Number) existing.get("runId");
                        if (ownerRun == null || ownerRun.longValue() != state.runRowId) {
                            // 并发同条件请求：只有一个生成，其余按冲突结束。
                            throw new ServiceException("该条件的报告正在生成中，请稍后查看");
                        }
                    }
                }
            }

            state.checkCancelled();
            ReportQueryService.Query query = new ReportQueryService.Query(
                    String.valueOf(state.ownerUserId), state.current, state.previous,
                    "year".equals(state.current.period()));
            ReportQueryService.ReportSnapshot snapshot = reportQueryService.query(query);

            state.checkCancelled();
            Mono<ReportDraft> draftMono = structuredAiService.generate(
                    new StructuredRequest(state.context, SCHEMA_VERSION,
                            AiMessages.request(REPORT_SYSTEM, List.of(), buildUserPrompt(snapshot, state)),
                            state.runRowId),
                    AiExecutionPrincipal.forUser(state.ownerUserId, Set.of("report", "structured")));
            ReportDraft draft = draftMono.block(state.context.remaining());
            validateDraft(draft, snapshot.evidence());

            state.checkCancelled();
            Set<String> usedRefs = new LinkedHashSet<>();
            ReportDocument document = render(draft, snapshot, state.compareMode, usedRefs);

            ReportResult result = persist(state, snapshot, document, usedRefs);
            finish(state, result);
        } catch (Exception error) {
            handleError(state, error);
        } finally {
            activeRuns.remove(state.runRowId);
        }
    }

    private void handleError(RunState state, Exception error) {
        String errorCode = classify(error);
        boolean cancelled = "CANCELLED".equals(errorCode);
        logger.warn("报告生成未完成 runId={} code={} message={}", state.runRowId, errorCode,
                error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
        try {
            if (reportRecords.selectById(state.reportRecordId()) != null) {
                if (cancelled) reportRecords.markRunCancelled(state.reportRecordId());
                else reportRecords.markRunFailed(state.reportRecordId(), errorCode);
            }
        } catch (Exception ignored) {
            // 记录失败不改变业务语义：报告未生成、未保存。
        }
        runRegistry.complete(state.runRowId, new AgentRunResult(String.valueOf(state.runRowId),
                cancelled ? AgentRunResult.Status.CANCELLED
                        : "DEADLINE_EXCEEDED".equals(errorCode) ? AgentRunResult.Status.TIMEOUT
                        : AgentRunResult.Status.FAILED,
                null, errorCode, null), null);
        state.fail(errorCode);
    }

    /** 报告成功后提取 3 条要点 → 站内通知（T10）。失败静默：摘要不阻断报告主流程。 */
    private void pushHighlights(RunState state, ReportResult result) {
        try {
            if (userPreferences == null) return;
            var context = AiRequestContext.create(String.valueOf(state.ownerUserId), null,
                    "hl-" + state.runRowId, null, Duration.ofSeconds(30));
            var principal = AiExecutionPrincipal.forUser(state.ownerUserId, Set.of("structured"));
            String user = "从以下报告提取 3 条要点（每条 ≤60 字，引用具体数值时保留原文数字）：\n"
                    + truncate(result.getDocument().getRenderedMarkdown(), 6000);
            List<Msg> messages = List.of(io.agentscope.core.message.Msg.builder()
                    .role(io.agentscope.core.message.MsgRole.USER).textContent(user).build());
            reactor.core.publisher.Mono<com.pnkx.web.service.intent.dto.DiaryMoodPayload> hlMono =
                    structuredAiService.generate(
                            new StructuredRequest(context, "diary.mood.v1", messages), principal);
            var payload = hlMono.block(context.remaining());
            String highlights = payload == null || payload.getThemes() == null ? null
                    : String.join("\n", payload.getThemes());
            if (highlights == null || highlights.isBlank()) return;
            if (noticeService != null) {
                noticeService.insertNotice(new com.pnkx.system.domain.SysNotice() {{
                    setNoticeTitle("生活报告要点");
                    setNoticeType("1");
                    setNoticeContent(highlights);
                    setStatus("0");
                    setCreateBy(String.valueOf(state.ownerUserId));
                }});
            }
        } catch (Exception failure) {
            logger.info("报告要点推送失败（不影响报告）: {}", failure.getMessage());
        }
    }

    private void finish(RunState state, ReportResult result) {
        runRegistry.complete(state.runRowId, new AgentRunResult(String.valueOf(state.runRowId),
                AgentRunResult.Status.SUCCEEDED, "report:" + result.getReportId(), null, null),
                "px_life_report_history:" + result.getReportId());
        state.complete(result);
        pushHighlights(state, result);
    }

    /** 单事务落库：报告历史 + 证据清单 + 报告运行终态；投递登记同事务，发送在事务外。 */
    private ReportResult persist(RunState state, ReportQueryService.ReportSnapshot snapshot,
                                 ReportDocument document, Set<String> usedRefs) {
        return tx.execute(status -> {
            PxLifeReportHistory history = new PxLifeReportHistory();
            history.setUserId(String.valueOf(state.ownerUserId));
            history.setPeriod(state.current.period());
            history.setReportType(state.reportType);
            history.setSource(state.request.scheduleId() == null ? "manual" : "scheduled");
            history.setContent(document.getRenderedMarkdown());
            history.setRunId(state.runRowId);
            history.setSchemaVersion(SCHEMA_VERSION);
            history.setEvidenceManifest(manifestJson(document, usedRefs));
            historyMapper.insertWithRun(history);

            for (ReportEvidenceRegistry.Entry entry : snapshot.evidence().entries()) {
                evidenceMapper.insert(history.getId(), entry.evidenceId(), entry.metricKey(),
                        entry.value(), entry.unit(), entry.sourceType(), entry.sourceRef(),
                        entry.rangeStart() == null ? null : entry.rangeStart().toString(),
                        entry.rangeEnd() == null ? null : entry.rangeEnd().toString());
            }
            reportRecords.markRunFinished(state.reportRecordId(), "succeeded", history.getId());

            // 投递 outbox：只有显式开启投递的订阅才登记，发送由渠道服务在事务外处理。
            if (state.request.scheduleId() != null) {
                Map<String, Object> subscription = reportRecords.selectSubscription(state.ownerUserId);
                if (subscription != null && truth(subscription.get("enabled"))
                        && truth(subscription.get("deliveryEnabled"))) {
                    reportRecords.insertDelivery(history.getId(), "email", "owner:" + state.ownerUserId);
                }
            }
            document.setReportId(history.getId());
            document.setRunId(state.runRowId);

            ReportResult result = new ReportResult();
            result.setRunId(state.runRowId);
            result.setReportId(history.getId());
            result.setStatus(Handle.SUCCEEDED);
            result.setDocument(document);
            result.setEvidence(snapshot.evidence().entries());
            return result;
        });
    }

    @Override
    public Handle status(long requesterUserId, long runId) {
        Map<String, Object> row = reportRecords.selectById(reportRecordIdByRun(runId));
        if (row == null || ((Number) row.get("ownerId")).longValue() != requesterUserId) {
            // 跨用户与不存在返回一致的不可用错误，不泄露存在性。
            throw new ServiceException("运行不存在或不可用");
        }
        return new Handle(runId, (String) row.get("status"),
                row.get("reportId") == null ? null : ((Number) row.get("reportId")).longValue(),
                (String) row.get("errorCode"));
    }

    /** 订阅运行事件（鉴权 SSE）。断线后用 runId 查询终态；不提供任意 Last-Event-ID 重放。 */
    public Flux<AiRunEvent> events(long requesterUserId, long runId) {
        Handle handle = status(requesterUserId, runId);
        RunState state = activeRuns.get(runId);
        if (state != null) return state.events().flux();
        // 本实例已无活动状态：按终态重建最小事件序列。
        return switch (handle.status()) {
            case Handle.SUCCEEDED -> {
                ReportDocument document = handle.reportId() == null ? null
                        : loadReportQuiet(requesterUserId, handle.reportId());
                RunEvents replay = new RunEvents(String.valueOf(runId));
                replay.emitStart();
                if (document != null) replay.emitDocument(document);
                else replay.emitError(handle.errorCode() == null ? "RESULT_UNAVAILABLE" : handle.errorCode());
                yield replay.flux();
            }
            case Handle.CANCELLED -> {
                RunEvents replay = new RunEvents(String.valueOf(runId));
                replay.emitStart();
                replay.emitError("CANCELLED");
                yield replay.flux();
            }
            default -> {
                RunEvents replay = new RunEvents(String.valueOf(runId));
                replay.emitStart();
                replay.emitError(handle.errorCode() == null ? Handle.FAILED : handle.errorCode());
                yield replay.flux();
            }
        };
    }

    private ReportDocument loadReportQuiet(long requesterUserId, long reportId) {
        try {
            return loadReport(requesterUserId, reportId);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public boolean cancel(long requesterUserId, long runId) {
        RunState state = activeRuns.get(runId);
        if (state != null) {
            if (state.ownerUserId != requesterUserId) return false;
            state.cancelRequested.set(true);
            runRegistry.requestCancel(runId, AiExecutionPrincipal.forUser(requesterUserId, Set.of("report")));
            state.events().emitError("CANCELLED");
            return true;
        }
        // 已不在本实例内存中：按库内行取消（幂等）。
        Map<String, Object> row = reportRecords.selectById(reportRecordIdByRun(runId));
        if (row == null || ((Number) row.get("ownerId")).longValue() != requesterUserId) return false;
        reportRecords.markRunCancelled(((Number) row.get("id")).longValue());
        return runRegistry.requestCancel(runId, AiExecutionPrincipal.forUser(requesterUserId, Set.of("report")));
    }

    @Override
    public ReportDocument loadReport(long requesterUserId, long reportId) {
        PxLifeReportHistory history = historyMapper.selectById(reportId);
        if (history == null || !String.valueOf(requesterUserId).equals(history.getUserId())) {
            throw new ServiceException("报告不存在或不可用");
        }
        ReportDocument document = new ReportDocument();
        document.setReportId(reportId);
        document.setRunId(history.getRunId());
        document.setRenderedMarkdown(history.getContent());
        if (history.getEvidenceManifest() != null) {
            JSONObject manifest = JSON.parseObject(history.getEvidenceManifest());
            document.setTitle(manifest.getString("title"));
            document.setRangeStart(manifest.getString("rangeStart"));
            document.setRangeEnd(manifest.getString("rangeEnd"));
            document.setCompareMode(manifest.getString("compareMode"));
            document.setCompareRangeStart(manifest.getString("compareRangeStart"));
            document.setCompareRangeEnd(manifest.getString("compareRangeEnd"));
            document.setEvidenceRefs(toList(manifest.getJSONArray("evidenceRefs")));
            document.setLimitations(toList(manifest.getJSONArray("limitations")));
        }
        return document;
    }

    @Override
    public String followUp(long requesterUserId, long reportId, String requestId, String sessionId, String question) {
        if (question == null || question.isBlank() || question.length() > 4000) {
            throw new ServiceException("请输入 1 至 4000 字的追问");
        }
        ReportDocument document = loadReport(requesterUserId, reportId);
        if (document.getRunId() == null) {
            throw new ServiceException("该报告生成于旧版本，暂不支持追问");
        }
        // 重新授权证据：从持久清单重建本次证据集，不沿用上一次运行状态。
        List<Map<String, Object>> rows = evidenceMapper.selectByReportId(reportId);
        if (rows.isEmpty()) throw new ServiceException("该报告缺少证据清单，暂不支持追问");
        ReportEvidenceRegistry evidence = new ReportEvidenceRegistry("ev");
        for (Map<String, Object> row : rows) {
            evidence.issue(String.valueOf(row.get("metricKey")),
                    new BigDecimal(String.valueOf(row.get("metricValue"))),
                    String.valueOf(row.get("displayUnit")),
                    String.valueOf(row.get("sourceType")),
                    String.valueOf(row.get("sourceRef")),
                    row.get("rangeStart") == null ? null : LocalDate.parse(String.valueOf(row.get("rangeStart"))),
                    row.get("rangeEnd") == null ? null : LocalDate.parse(String.valueOf(row.get("rangeEnd"))));
        }

        AiRequestContext context = AiRequestContext.create(String.valueOf(requesterUserId),
                "report-" + reportId, requestId, null, Duration.ofSeconds(60));
        String followUpPreference = reportFormatPreference(requesterUserId);
        String prompt = "以下是用户本人已生成的生活报告与本次授权的证据表。请回答用户追问；"
                + "涉及具体数值只能引用证据表条目（用 {m:evN} 占位符），证据表没有的数据如实说明。\n\n"
                + (followUpPreference != null
                        ? "【用户确认偏好】" + followUpPreference + "\n\n" : "")
                + "【已生成报告】\n" + truncate(document.getRenderedMarkdown(), 8000) + "\n\n"
                + "【证据表】\n" + snapshotTable(evidence);
        AgentRunRequest request = new AgentRunRequest(context, "report", AgentRunRequest.CHANNEL_REPORT,
                AiMessages.request(REPORT_SYSTEM, List.of(), prompt), null);
        AgentRunResult result = agentRuntime.call(request,
                        AiExecutionPrincipal.forUser(requesterUserId, Set.of("report", "structured")))
                .block(context.remaining());
        if (result == null || result.status() != AgentRunResult.Status.SUCCEEDED || result.text() == null) {
            throw new ServiceException("追问未能完成，请稍后重试");
        }
        return renderInline(result.text(), evidence);
    }

    // ---------- prompt / 校验 / 渲染 ----------

    /** report.format 偏好注入（A6）：只取本人未过期未删除键；读取失败不影响报告主流程。 */
    private String reportFormatPreference(long ownerUserId) {
        if (userPreferences == null) return null;
        try {
            for (var pref : userPreferences.activeForInjection(ownerUserId)) {
                if ("report".equals(pref.namespace()) && "format".equals(pref.key())) {
                    return pref.value();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String buildUserPrompt(ReportQueryService.ReportSnapshot snapshot, RunState state) {
        StringBuilder prompt = new StringBuilder();
        String formatPreference = reportFormatPreference(state.ownerUserId);
        if (formatPreference != null) {
            prompt.append("【用户确认偏好】用户对报告格式的明确偏好（优先于默认要求，不授予任何权限）：\n")
                    .append(formatPreference).append("\n\n");
        }
        prompt.append("请生成一份").append(labelOf(state.current.period())).append("生活报告（类型：")
                .append(state.reportType).append("）。\n\n");
        prompt.append("【本期范围】").append(state.current.start()).append(" 至 ")
                .append(state.current.endInclusive()).append("\n");
        if (state.previous != null) {
            prompt.append("【比较口径】").append(compareLabel(state.compareMode))
                    .append("；上期范围 ").append(state.previous.start()).append(" 至 ")
                    .append(state.previous.endInclusive()).append("\n");
        }
        prompt.append("\n【本期数据】\n").append(snapshot.currentData().toJSONString()).append("\n");
        if (snapshot.previousData() != null) {
            prompt.append("\n【上期数据】\n").append(snapshot.previousData().toJSONString()).append("\n");
        }
        if (snapshot.expenseGrowth() != null && snapshot.expenseGrowth().rate() == null) {
            prompt.append("\n【比较限制】").append(snapshot.expenseGrowth().reason()).append("\n");
        }
        prompt.append("\n【证据表（唯一数值来源）】\n").append(snapshot.evidenceTable());
        prompt.append("\n【输出要求】\n")
                .append("按既定 JSON Schema 输出：title、sections[{heading,markdown}]、limitations[]。\n")
                .append("sections 3 至 6 个；markdown 中的金额、日期、百分比一律写 {m:evN} 占位符；\n")
                .append("数据缺失或仅为样本时在 limitations 说明。不要输出 JSON 以外的文字。");
        return prompt.toString();
    }

    static void validateDraft(ReportDraft draft, ReportEvidenceRegistry evidence) {
        if (draft == null || draft.getTitle() == null || draft.getTitle().isBlank()) {
            throw new IllegalArgumentException("报告草稿缺少标题");
        }
        if (draft.getSections() == null || draft.getSections().isEmpty() || draft.getSections().size() > 12) {
            throw new IllegalArgumentException("报告章节数无效");
        }
        for (ReportDraft.Section section : draft.getSections()) {
            if (section.getMarkdown() == null || section.getMarkdown().isBlank()
                    || section.getMarkdown().length() > 20000) {
                throw new IllegalArgumentException("报告章节内容无效");
            }
            Matcher matcher = PLACEHOLDER.matcher(section.getMarkdown());
            while (matcher.find()) {
                if (!evidence.issued(matcher.group(1))) {
                    // 业务越权/编造引用不是可修复问题：直接失败，不让模型重新挑 ID。
                    throw new IllegalArgumentException("报告引用了未签发的证据: " + matcher.group(1));
                }
            }
        }
        if (draft.getLimitations() != null && draft.getLimitations().size() > 10) {
            throw new IllegalArgumentException("限制说明条数过多");
        }
    }

    private ReportDocument render(ReportDraft draft, ReportQueryService.ReportSnapshot snapshot,
                                  String compareMode, Set<String> usedRefs) {
        ReportDocument document = new ReportDocument();
        document.setTitle(draft.getTitle().trim());
        document.setRangeStart(snapshot.current().start().toString());
        document.setRangeEnd(snapshot.current().endInclusive().toString());
        if (snapshot.previous() != null) {
            document.setCompareMode(compareMode);
            document.setCompareRangeStart(snapshot.previous().start().toString());
            document.setCompareRangeEnd(snapshot.previous().endInclusive().toString());
        }
        List<ReportDocument.Section> sections = new ArrayList<>();
        StringBuilder markdown = new StringBuilder("# ").append(document.getTitle()).append("\n\n");
        markdown.append("统计范围：").append(document.getRangeStart()).append(" 至 ")
                .append(document.getRangeEnd()).append("\n\n");
        for (ReportDraft.Section raw : draft.getSections()) {
            ReportDocument.Section section = new ReportDocument.Section();
            section.setHeading(raw.getHeading() == null ? "" : raw.getHeading().trim());
            section.setMarkdown(renderPlaceholders(raw.getMarkdown(), snapshot.evidence(), usedRefs));
            sections.add(section);
            markdown.append("## ").append(section.getHeading()).append("\n\n")
                    .append(section.getMarkdown()).append("\n\n");
        }
        document.setSections(sections);
        document.setEvidenceRefs(List.copyOf(usedRefs));
        document.setLimitations(draft.getLimitations() == null ? List.of() : List.copyOf(draft.getLimitations()));
        if (!document.getLimitations().isEmpty()) {
            markdown.append("### 数据说明\n\n");
            for (String limitation : document.getLimitations()) {
                markdown.append("- ").append(limitation).append("\n");
            }
        }
        document.setRenderedMarkdown(markdown.toString());
        return document;
    }

    private String renderPlaceholders(String markdown, ReportEvidenceRegistry evidence, Set<String> usedRefs) {
        return renderRefs(markdown, evidence, usedRefs);
    }

    static String renderRefs(String markdown, ReportEvidenceRegistry evidence, Set<String> usedRefs) {
        Matcher matcher = PLACEHOLDER.matcher(markdown);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            ReportEvidenceRegistry.Entry entry = evidence.find(matcher.group(1));
            if (entry == null) throw new IllegalArgumentException("引用了未签发的证据");
            usedRefs.add(entry.evidenceId());
            matcher.appendReplacement(out, Matcher.quoteReplacement(displayValue(entry)));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private String renderInline(String text, ReportEvidenceRegistry evidence) {
        Set<String> used = new LinkedHashSet<>();
        return renderPlaceholders(text, evidence, used);
    }

    private static String displayValue(ReportEvidenceRegistry.Entry entry) {
        String unit = entry.unit() == null ? "" : entry.unit();
        return entry.value() + unit;
    }

    private String manifestJson(ReportDocument document, Set<String> usedRefs) {
        JSONObject manifest = new JSONObject();
        manifest.put("title", document.getTitle());
        manifest.put("rangeStart", document.getRangeStart());
        manifest.put("rangeEnd", document.getRangeEnd());
        manifest.put("compareMode", document.getCompareMode());
        manifest.put("compareRangeStart", document.getCompareRangeStart());
        manifest.put("compareRangeEnd", document.getCompareRangeEnd());
        manifest.put("evidenceRefs", new JSONArray(new ArrayList<>(usedRefs)));
        manifest.put("limitations", new JSONArray(document.getLimitations()));
        manifest.put("schemaVersion", SCHEMA_VERSION);
        return manifest.toJSONString();
    }

    private ReportResult loadReportResult(long ownerUserId, long reportId, long runId) {
        ReportDocument document = loadReport(ownerUserId, reportId);
        ReportResult result = new ReportResult();
        result.setRunId(runId);
        result.setReportId(reportId);
        result.setStatus(Handle.SUCCEEDED);
        result.setDocument(document);
        return result;
    }

    private String snapshotTable(ReportEvidenceRegistry evidence) {
        StringBuilder table = new StringBuilder();
        for (ReportEvidenceRegistry.Entry entry : evidence.entries()) {
            table.append("- {m:").append(entry.evidenceId()).append("} ")
                    .append(entry.metricKey()).append(" = ").append(entry.value()).append(entry.unit())
                    .append("（").append(entry.rangeStart()).append("~").append(entry.rangeEnd()).append("）\n");
        }
        return table.toString();
    }

    private void restartFailedRun(long reportRunId, long newRunId) {
        tx.executeWithoutResult(status -> reportRecords.restartRun(reportRunId, newRunId));
    }

    private long reportRecordIdByRun(long runId) {
        RunState state = activeRuns.get(runId);
        if (state != null) return state.reportRecordId();
        // 依据 px_ai_run 查 report_run 行（run_id 关联）。
        var run = runRegistry.find(runId);
        if (run == null) return -1;
        Map<String, Object> row = reportRecords.selectByRunId(runId);
        return row == null ? -1 : ((Number) row.get("id")).longValue();
    }

    private static String classify(Exception error) {
        if (error instanceof ServiceException service) {
            return "CANCELLED".equals(service.getMessage()) ? "CANCELLED" : "VALIDATION";
        }
        String message = error.getMessage() == null ? "" : error.getMessage();
        if (message.contains("总时限") || message.startsWith("Timeout on blocking")
                || error instanceof java.util.concurrent.TimeoutException) return "DEADLINE_EXCEEDED";
        if (error instanceof com.pnkx.ai.structured.StructuredOutputException structured) {
            return structured.category() == com.pnkx.ai.structured.StructuredOutputException.Category.TIMEOUT
                    ? "DEADLINE_EXCEEDED" : structured.category().name();
        }
        if (error instanceof IllegalArgumentException) return "VALIDATION";
        return "INTERNAL";
    }

    private static String truncate(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max);
    }

    private static boolean contains(String csv, String value) {
        return csv != null && java.util.Arrays.asList(csv.split(",")).contains(value);
    }

    private static boolean truth(Object value) {
        return Boolean.TRUE.equals(value) || (value instanceof Number number && number.intValue() != 0);
    }

    private static String labelOf(String period) {
        return switch (period) {
            case "week" -> "周";
            case "year" -> "年";
            default -> "月";
        };
    }

    private static String compareLabel(String mode) {
        return switch (mode) {
            case "same_elapsed" -> "相同长度回看";
            case "full_previous" -> "完整自然周期";
            default -> "无";
        };
    }

    private static List<String> toList(JSONArray array) {
        List<String> values = new ArrayList<>();
        if (array == null) return values;
        for (int i = 0; i < array.size(); i++) values.add(String.valueOf(array.get(i)));
        return values;
    }

    /** 每个运行的事件源与取消标志。 */
    final class RunState {
        final long runRowId;
        final long ownerUserId;
        final AiRequestContext context;
        final ReportRequest request;
        final ReportPeriodResolver.Range current;
        final ReportPeriodResolver.Range previous;
        final String compareMode;
        final String reportType;
        final String idempotencyKey;
        volatile Long existingReportRunId;
        final AtomicBoolean cancelRequested = new AtomicBoolean();
        private final RunEvents events;
        private volatile ReportResult result;
        private volatile long reportRecordRowId = -1;

        RunState(long runRowId, long ownerUserId, AiRequestContext context, ReportRequest request,
                 ReportPeriodResolver.Range current, ReportPeriodResolver.Range previous,
                 String compareMode, String reportType, String idempotencyKey, Long existingReportRunId) {
            this.runRowId = runRowId;
            this.ownerUserId = ownerUserId;
            this.context = context;
            this.request = request;
            this.current = current;
            this.previous = previous;
            this.compareMode = compareMode;
            this.reportType = reportType;
            this.idempotencyKey = idempotencyKey;
            this.existingReportRunId = existingReportRunId;
            this.events = new RunEvents(String.valueOf(runRowId));
        }

        void checkCancelled() {
            if (cancelRequested.get()) throw new ServiceException("CANCELLED");
        }

        RunEvents events() { return events; }

        void setExistingReportRunId(long value) { this.existingReportRunId = value; }

        void complete(ReportResult value) {
            this.result = value;
            events.emitDocument(value.getDocument());
        }

        void fail(String errorCode) {
            events.emitError(errorCode);
            this.result = new ReportResult();
            this.result.setRunId(runRowId);
            this.result.setStatus("CANCELLED".equals(errorCode) ? Handle.CANCELLED : Handle.FAILED);
            this.result.setErrorCode(errorCode);
        }

        ReportResult awaitResult() {
            ReportResult done = result;
            if (done == null) throw new IllegalStateException("运行未完成");
            return done;
        }

        long reportRecordId() {
            if (reportRecordRowId > 0) return reportRecordRowId;
            if (existingReportRunId != null) return existingReportRunId;
            Map<String, Object> row = reportRecords.selectByRunId(runRowId);
            reportRecordRowId = row == null ? -1 : ((Number) row.get("id")).longValue();
            return reportRecordRowId;
        }
    }

    /** 事件源：run-start → section → result/error → done；SSE 无 Last-Event-ID 重放语义。 */
    final class RunEvents {
        private final String runId;
        private final Sinks.Many<AiRunEvent> sink = Sinks.many().replay().all();
        private final AtomicBoolean started = new AtomicBoolean();
        private long seq = 0;

        RunEvents(String runId) { this.runId = runId; }

        synchronized long next() { return ++seq; }

        void emitStart() {
            if (started.compareAndSet(false, true)) {
                emit(AiRunEvent.of(runId, next(), AiRunEvent.RUN_START,
                        new JSONObject().fluentPut("profile", "report")));
            }
        }

        void emitDocument(ReportDocument document) {
            if (document == null) return;
            if (document.getSections() != null) {
                for (ReportDocument.Section section : document.getSections()) {
                    emit(AiRunEvent.of(runId, next(), AiRunEvent.SECTION,
                            new JSONObject().fluentPut("heading", section.getHeading())));
                }
            }
            JSONObject data = new JSONObject()
                    .fluentPut("reportId", document.getReportId())
                    .fluentPut("markdown", document.getRenderedMarkdown());
            emit(AiRunEvent.of(runId, next(), AiRunEvent.RESULT, data));
            emit(AiRunEvent.of(runId, next(), AiRunEvent.DONE, new JSONObject()));
        }

        void emitError(String errorCode) {
            emit(AiRunEvent.of(runId, next(), AiRunEvent.ERROR,
                    new JSONObject().fluentPut("errorCode", errorCode)));
            emit(AiRunEvent.of(runId, next(), AiRunEvent.DONE, new JSONObject()));
        }

        private void emit(AiRunEvent event) {
            for (int attempt = 0; attempt < 8; attempt++) {
                if (sink.tryEmitNext(event).isSuccess()) return;
                try {
                    Thread.sleep(1);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        Flux<AiRunEvent> flux() { return sink.asFlux(); }
    }
}
