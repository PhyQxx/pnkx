package com.pnkx.web.service.report;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.ai.AiMessages;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.runtime.AgentRunRequest;
import com.pnkx.ai.runtime.AgentRunResult;
import com.pnkx.ai.runtime.AgentRuntime;
import com.pnkx.ai.runtime.AiRunEvent;
import com.pnkx.ai.runtime.RunExecution;
import com.pnkx.ai.security.AiExecutionPrincipal;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxDiary;
import com.pnkx.life.mapper.PxDiaryMapper;
import com.pnkx.life.service.report.ReportPeriodResolver;
import com.pnkx.life.service.report.ReportQueryService;
import com.pnkx.web.service.agent.AiCapabilitiesService;
import com.pnkx.web.service.agent.AiFeatureConfigService;
import com.pnkx.web.service.agent.profile.AnalysisProfile;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 统一专题分析：记账/日记分析在 analysisEnabled 且名单匹配时改走统一查询服务
 * （BigDecimal 精确统计 + 证据表为唯一数值来源）；关闭或失败回原分析入口，协议不变。
 * 样本数据显式标注总数与样本数，样本情绪不得描述为完整结论。
 */
@Service
public class AgentAnalysisApplicationService {

    private static final Logger logger = LoggerFactory.getLogger(AgentAnalysisApplicationService.class);
    private static final int DIARY_SAMPLE_LIMIT = 10;

    private static final String BOOKKEEPING_SYSTEM = "你是一个专业的生活账单分析师。你只能使用给定的证据表中的数值进行叙述，"
            + "不得自行改写或编造金额、日期与百分比；证据表没有的数据如实说明。";

    private static final String DIARY_SYSTEM = "你是一个善于倾听和分析的AI日记助手，请用温暖、共情的语气分析用户的日记内容，"
            + "用中文回复。样本情绪不能描述成完整统计或医学结论。";

    @Resource
    private ReportQueryService reportQueryService;

    @Resource
    private AiClient aiClient;

    @Autowired(required = false)
    private AgentRuntime agentRuntime;

    @Resource
    private PxDiaryMapper diaryMapper;

    @Resource
    private AiCapabilitiesService capabilitiesService;

    @Resource
    private AiFeatureConfigService featureConfigService;

    /** 统一分析门控：新开关收窄既有查询 Agent 门控与名单。 */
    public boolean allowed(String userId) {
        if (userId == null || userId.isBlank()) return false;
        var caps = capabilitiesService.current();
        var feature = featureConfigService.current();
        if (!caps.analysisEnabled() || !feature.readOnlyEnabled()) return false;
        if (!caps.userAllowed(userId)) return false;
        return contains(feature.userIds(), "*") || contains(feature.userIds(), userId);
    }

    /** 统一记账分析：返回 {content: markdown}，与原 aiClient.chat 协议一致。 */
    public JSONObject bookkeepingAnalysis(Boolean isAll) {
        String userId = SecurityUtils.getUserId();
        ReportPeriodResolver.Range range = rangeOf(isAll);
        ReportQueryService.ReportSnapshot snapshot = reportQueryService.query(new ReportQueryService.Query(
                userId, range, null, "year".equals(range.period())));
        String prompt = "请基于以下本人账单统计撰写一份消费分析（Markdown）。\n\n"
                + "【统计范围】" + range.start() + " 至 " + range.endInclusive() + "\n"
                + "【统计数据】\n" + snapshot.currentData().toJSONString() + "\n"
                + "【证据表（唯一数值来源）】\n" + snapshot.evidenceTable() + "\n"
                + "分析维度：支出结构与重点分类、与预算/常见模式的对比、可执行的节省建议。"
                + "叙述中的金额、百分比必须与证据表一致。";
        JSONObject result;
        if (agentRuntime != null) {
            AiRequestContext context = AiRequestContext.create(userId, null,
                    "analysis-" + UUID.randomUUID(), null, Duration.ofSeconds(120));
            AgentRunRequest request = new AgentRunRequest(context, AnalysisProfile.KEY,
                    AgentRunRequest.CHANNEL_LIFE,
                    AiMessages.request(BOOKKEEPING_SYSTEM, List.of(), prompt),
                    null, BOOKKEEPING_SYSTEM, null);
            AgentRunResult runResult = agentRuntime.call(request,
                            AiExecutionPrincipal.forUser(Long.parseLong(userId), Set.of(AnalysisProfile.KEY)))
                    .block(context.remaining());
            result = runResult != null && runResult.status() == AgentRunResult.Status.SUCCEEDED
                    && runResult.text() != null
                    ? new JSONObject().fluentPut("content", runResult.text())
                    : null;
        } else {
            result = aiClient.chat(BOOKKEEPING_SYSTEM, prompt);
        }
        logger.info("统一账单分析完成，范围 {}~{}", range.start(), range.endInclusive());
        return result;
    }

    /** 统一记账流式分析：SSE 分块协议与原实现一致（含 [DONE]）。 */
    public void bookkeepingAnalysisStream(Boolean isAll, Consumer<String> onChunk, Runnable onError) {
        String userId = SecurityUtils.getUserId();
        try {
            ReportPeriodResolver.Range range = rangeOf(isAll);
            ReportQueryService.ReportSnapshot snapshot = reportQueryService.query(new ReportQueryService.Query(
                    userId, range, null, "year".equals(range.period())));
            String prompt = "请基于以下本人账单统计撰写一份消费分析（Markdown）。\n\n"
                    + "【统计范围】" + range.start() + " 至 " + range.endInclusive() + "\n"
                    + "【统计数据】\n" + snapshot.currentData().toJSONString() + "\n"
                    + "【证据表（唯一数值来源）】\n" + snapshot.evidenceTable() + "\n"
                    + "分析维度：支出结构与重点分类、与预算/常见模式的对比、可执行的节省建议。"
                    + "叙述中的金额、百分比必须与证据表一致。";
            stream(BOOKKEEPING_SYSTEM, prompt, onChunk, onError);
        } catch (Exception e) {
            logger.warn("统一账单分析失败: {}", e.getMessage());
            onError.run();
        }
    }

    /** 统一日记流式分析：样本显式标注，总数/样本数/截断如实说明。 */
    public void diaryAnalysisStream(Boolean isAll, Consumer<String> onChunk, Runnable onError) {
        String userId = SecurityUtils.getUserId();
        try {
            String start = rangeOf(isAll).start().atStartOfDay().toString().replace('T', ' ');
            String end = rangeOf(isAll).startExclusiveEnd().atStartOfDay().toString().replace('T', ' ');
            long total = diaryMapper.countForLifeReport(userId, start, end);
            List<PxDiary> samples = diaryMapper.selectSamplesForLifeReport(userId, start, end, DIARY_SAMPLE_LIMIT);
            StringBuilder question = new StringBuilder();
            question.append("请分析以下日记样本，总结情感趋势、生活主题和提供生活建议。\n");
            question.append("【样本说明】范围内共 ").append(total).append(" 篇日记，以下为最近 ")
                    .append(samples.size()).append(" 篇样本")
                    .append(total > samples.size() ? "（未覆盖全部，结论仅基于样本）" : "（已覆盖全部）").append("。\n\n");
            for (PxDiary diary : samples) {
                question.append("日期：")
                        .append(diary.getDate() != null ? DateUtils.parseDateToStr("yyyy-MM-dd", diary.getDate()) : "未知")
                        .append(" | 心情：").append(diary.getMood() != null ? diary.getMood() : "未记录")
                        .append(" | 天气：").append(diary.getWeather() != null ? diary.getWeather() : "未记录")
                        .append("\n");
                if (diary.getContent() != null) {
                    String plainText = diary.getContent().replaceAll("<[^>]*>", "").trim();
                    if (!plainText.isEmpty()) {
                        question.append(plainText.length() > 500 ? plainText.substring(0, 500) + "..." : plainText);
                    }
                }
                question.append("\n\n");
            }
            question.append("分析维度：\n1. 情感趋势：样本内情绪走向，是否有明显变化\n")
                    .append("2. 生活主题：日记中反复出现的关键话题\n")
                    .append("3. 建议：基于日记内容给出积极的生活建议");
            logger.info("统一日记分析，总数 {} 样本 {}", total, samples.size());
            stream(DIARY_SYSTEM, question.toString(), onChunk, onError);
        } catch (Exception e) {
            logger.warn("统一日记分析失败: {}", e.getMessage());
            onError.run();
        }
    }

    private void stream(String system, String prompt, Consumer<String> onChunk, Runnable onError) {
        if (agentRuntime != null) {
            String userId = SecurityUtils.getUserId();
            AiRequestContext context = AiRequestContext.create(userId, null,
                    "analysis-" + UUID.randomUUID(), null, Duration.ofSeconds(120));
            AgentRunRequest request = new AgentRunRequest(context, AnalysisProfile.KEY,
                    AgentRunRequest.CHANNEL_LIFE,
                    AiMessages.request(system, List.of(), prompt),
                    null, system, null);
            RunExecution execution = agentRuntime.execute(request,
                    AiExecutionPrincipal.forUser(Long.parseLong(userId), Set.of(AnalysisProfile.KEY)));
            AtomicBoolean failed = new AtomicBoolean();
            execution.events().subscribe(
                    event -> {
                        switch (event.type()) {
                            case AiRunEvent.TEXT_DELTA -> {
                                String text = event.data().getString("text");
                                if (text != null && !text.isEmpty()) onChunk.accept(text);
                            }
                            case AiRunEvent.ERROR -> {
                                failed.set(true);
                                logger.error("统一分析流式调用失败 runId={} errorCode={}",
                                        event.runId(), event.data().getString("errorCode"));
                                onError.run();
                            }
                            case AiRunEvent.DONE -> {
                                if (!failed.get()) {
                                    try { onChunk.accept("[DONE]"); } catch (Exception ignored) {}
                                }
                            }
                            default -> {}
                        }
                    },
                    error -> {
                        logger.error("统一分析流式订阅失败: {}", error.getMessage());
                        onError.run();
                    }
            );
            return;
        }
        Flux<ChatResponse> stream = aiClient.chatStream(system, prompt);
        stream.subscribe(
                resp -> {
                    if (resp.getContent() == null) return;
                    for (ContentBlock block : resp.getContent()) {
                        if (block instanceof TextBlock textBlock && textBlock.getText() != null
                                && !textBlock.getText().isEmpty()) {
                            onChunk.accept(textBlock.getText());
                        }
                    }
                },
                error -> {
                    logger.error("统一分析流式调用失败: {}", error.getMessage());
                    onError.run();
                },
                () -> {
                    try {
                        onChunk.accept("[DONE]");
                    } catch (Exception ignored) {
                    }
                }
        );
    }

    /** isAll=true 走当年范围；false 走当月。范围在输出中明示，不静默改变旧语义。 */
    private ReportPeriodResolver.Range rangeOf(Boolean isAll) {
        LocalDate today = LocalDate.now(ReportPeriodResolver.ZONE);
        if (isAll != null && isAll) {
            return ReportPeriodResolver.resolveCurrent("year", today);
        }
        return ReportPeriodResolver.resolveCurrent("month", today);
    }

    private static boolean contains(String csv, String value) {
        return csv != null && java.util.Arrays.asList(csv.split(",")).contains(value);
    }
}
