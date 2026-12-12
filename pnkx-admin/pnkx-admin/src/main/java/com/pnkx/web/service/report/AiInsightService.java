package com.pnkx.web.service.report;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiMessages;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.preference.UserAiPreferenceService;
import com.pnkx.ai.security.AiExecutionPrincipal;
import com.pnkx.ai.structured.StructuredAiService;
import com.pnkx.ai.structured.StructuredRequest;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.mapper.PxBookkeepingRecordMapper;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 定时洞察任务共用底座（第二轮清单 #二.1/#二.3）：
 * 财务异常检测与阅读目标追踪。结构化产出只做“提示与记录”，不自动写入业务数据；
 * 全部走 A0 运行层的结构化调用，身份来自显式任务 principal。
 * 定时入口由 sys_job 手动注册，默认不运行。
 */
@Service
public class AiInsightService {

    private static final Logger logger = LoggerFactory.getLogger(AiInsightService.class);
    private static final Set<String> ANOMALY_TYPES =
            Set.of("duplicate", "price_jump", "large_amount", "refund_missing", "other");

    private final StructuredAiService structuredAiService;
    private final JdbcTemplate db;
    private final PxBookkeepingRecordMapper bookkeepingMapper;
    private final UserAiPreferenceService userPreferences;

    public AiInsightService(StructuredAiService structuredAiService, JdbcTemplate db,
                            PxBookkeepingRecordMapper bookkeepingMapper,
                            UserAiPreferenceService userPreferences) {
        this.structuredAiService = structuredAiService;
        this.db = db;
        this.bookkeepingMapper = bookkeepingMapper;
        this.userPreferences = userPreferences;
    }

    // ==================== 财务异常检测 ====================

    /** 当月账单 → 异常检测 → 结果落表。返回分析的异常条数。 */
    @Transactional
    public int analyzeFinanceAnomalies(long ownerUserId, String period) {
        LocalDate today = LocalDate.now();
        String start = period.equals("year") ? today.withDayOfYear(1).toString() : today.withDayOfMonth(1).toString();
        String startTime = start + " 00:00:00";
        String endTime = today.plusDays(1).atStartOfDay().toString().replace('T', ' ');
        var records = bookkeepingMapper.selectPxBookkeepingRecordList(buildQuery(ownerUserId, startTime));
        if (records.isEmpty()) return 0;
        List<Map<String, Object>> lines = new ArrayList<>();
        for (var record : records) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("recordId", record.getId());
            line.put("money", record.getMoney() == null ? null : record.getMoney().toString());
            line.put("payTime", record.getPayTime() == null ? null
                    : new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(record.getPayTime()));
            line.put("remark", record.getRemark() == null ? "" : record.getRemark());
            line.put("type", record.getTypeObject() == null ? "" : record.getTypeObject().getTypeName());
            lines.add(line);
        }
        var context = AiRequestContext.create(String.valueOf(ownerUserId), null,
                "anomaly-" + period + "-" + today, null, Duration.ofSeconds(60));
        var principal = AiExecutionPrincipal.forScheduledTask(ownerUserId, "finance-anomaly", Set.of("structured"));
        String user = "以下是本人在 " + start + " 至 " + today + " 的账单记录（JSON 行）。"
                + "识别：同一收款方短时间重复扣款（duplicate）、金额明显高于同类历史水平（price_jump）、"
                + "单笔异常大额（large_amount）、疑似应退款未到账（refund_missing）。"
                + "无法确认的不要输出；anomalies 可以为空数组。summary 一句话总评。\n"
                + JSON.toJSONString(lines);
        List<Msg> messages = List.of(Msg.builder().role(MsgRole.USER).textContent(user).build());
        reactor.core.publisher.Mono<com.pnkx.web.service.intent.dto.FinanceAnomalyPayload> anomalyMono =
                structuredAiService.generate(
                        new StructuredRequest(context, "finance.anomaly.v1", messages), principal);
        var payload = anomalyMono.block(context.remaining());
        if (payload == null || payload.getAnomalies() == null) {
            throw new ServiceException("财务异常分析未返回结果");
        }
        int saved = 0;
        for (var anomaly : payload.getAnomalies()) {
            String type = anomaly.getType() == null ? "other" : anomaly.getType();
            if (!ANOMALY_TYPES.contains(type)) type = "other";
            db.update("insert into px_ai_finance_anomaly(owner_id, period, anomaly_type, description,"
                            + " record_id, amount, model) values(?,?,?,?,?,?,?)",
                    ownerUserId, period, type,
                    truncate(anomaly.getDescription(), 500),
                    anomaly.getRecordId(),
                    anomaly.getAmount() == null ? null : new java.math.BigDecimal(anomaly.getAmount()),
                    "structured");
            saved++;
        }
        logger.info("财务异常检测完成 owner={} period={} anomalies={}", ownerUserId, period, saved);
        return saved;
    }

    /** 本人最近一次异常检测结果。 */
    public List<Map<String, Object>> latestAnomalies(long ownerUserId) {
        return db.queryForList(
                "select period, anomaly_type anomalyType, description, record_id recordId, amount, "
                        + "analyzed_at analyzedAt from px_ai_finance_anomaly "
                        + "where owner_id=? and analyzed_at=(select max(analyzed_at) from px_ai_finance_anomaly"
                        + " where owner_id=?) order by id",
                ownerUserId, ownerUserId);
    }

    private PxBookkeepingRecord buildQuery(long ownerUserId, String startTime) {
        var query = new PxBookkeepingRecord();
        query.setCreateBy(String.valueOf(ownerUserId));
        query.setPayTime(java.sql.Timestamp.valueOf(startTime));
        query.setParams(new java.util.HashMap<>(Map.of("beginTime", startTime)));
        return query;
    }

    // ==================== 日记情绪趋势 ====================

    /** 单篇日记情绪分析并落趋势表（diary.mood.v1）。同一日记重分析会覆盖旧值。 */
    public Map<String, Object> analyzeDiaryMood(long ownerUserId, long diaryId,
                                                String title, String plainContent) {
        var context = AiRequestContext.create(String.valueOf(ownerUserId), null,
                "mood-" + diaryId, null, Duration.ofSeconds(30));
        var principal = AiExecutionPrincipal.forScheduledTask(ownerUserId, "diary-mood", Set.of("structured"));
        String user = "分析以下日记的情绪：moodScore 1-10（10 最愉悦），themes 2-4 条反复出现的主题，"
                + "summary 一句话概括，suggestions ≤2 条积极建议。\n标题：" + nullSafe(title)
                + "\n正文：" + truncate(plainContent, 3000);
        List<Msg> messages = List.of(Msg.builder().role(MsgRole.USER).textContent(user).build());
        reactor.core.publisher.Mono<com.pnkx.web.service.intent.dto.DiaryMoodPayload> moodMono =
                structuredAiService.generate(
                        new StructuredRequest(context, "diary.mood.v1", messages), principal);
        var payload = moodMono.block(context.remaining());
        if (payload == null || payload.getMoodScore() == null) {
            throw new ServiceException("情绪分析未返回结果");
        }
        int score = Math.max(1, Math.min(10, payload.getMoodScore()));
        db.update("insert into px_ai_diary_mood_trend(diary_id,owner_id,mood_score,themes,summary,model) "
                        + "values(?,?,?,?,?,?) on duplicate key update mood_score=VALUES(mood_score),"
                        + "themes=VALUES(themes),summary=VALUES(summary),analyzed_at=now(3)",
                diaryId, ownerUserId, score,
                truncate(String.join("、", payload.getThemes() == null ? List.of() : payload.getThemes()), 255),
                truncate(payload.getSummary(), 500), "structured");
        return Map.of("diaryId", diaryId, "moodScore", score,
                "themes", payload.getThemes() == null ? List.of() : payload.getThemes(),
                "summary", payload.getSummary() == null ? "" : payload.getSummary());
    }

    /** 本人情绪趋势（按时间正序，供趋势图/报告消费）。 */
    public List<Map<String, Object>> moodTrend(long ownerUserId, int limit) {
        return db.queryForList(
                "select t.diary_id diaryId, t.mood_score moodScore, t.themes, t.summary, "
                        + "t.analyzed_at analyzedAt from px_ai_diary_mood_trend t "
                        + "where t.owner_id=? order by t.analyzed_at desc limit ?",
                ownerUserId, Math.max(1, Math.min(limit, 60)));
    }

    // ==================== 阅读目标追踪 ====================

    /** reading.goal 偏好用户的追踪报告（站内通知）。返回通知数。 */
    public int trackReadingGoals() {
        int notified = 0;
        var rows = db.queryForList(
                "select owner_id ownerId, pref_value prefValue from px_ai_user_preference "
                        + "where namespace='reading' and pref_key='goal' and deleted_at is null "
                        + "and injection_enabled=1 and (expires_at is null or expires_at > now(3))");
        for (var row : rows) {
            long owner = ((Number) row.get("ownerId")).longValue();
            String goal = String.valueOf(row.get("prefValue"));
            try {
                var context = AiRequestContext.create(String.valueOf(owner), null,
                        "reading-track-" + LocalDate.now(), null, Duration.ofSeconds(60));
                var principal = AiExecutionPrincipal.forScheduledTask(owner, "reading-track",
                        Set.of("structured"));
                var bookRows = db.queryForList(
                        "select title,status from px_book where create_by=? and del_flag='0' "
                                + "order by update_time desc limit 10", String.valueOf(owner));
                String user = "用户的阅读目标：" + goal + "\n当前书单（最近更新的 10 本）：\n"
                        + com.alibaba.fastjson2.JSON.toJSONString(bookRows)
                        + "\n请生成一段 ≤200 字的阅读进度追踪提醒：目标对照、下一步建议，语气友好。不编造未提供的数字。";
                List<Msg> messages = List.of(Msg.builder().role(MsgRole.USER).textContent(user).build());
                reactor.core.publisher.Mono<com.pnkx.web.service.intent.dto.DiaryMoodPayload> trackMono =
                        structuredAiService.generate(
                                new StructuredRequest(context, "diary.mood.v1", messages), principal);
                var result = trackMono.block(context.remaining());
                String summary = result == null || result.getSummary() == null ? "" : result.getSummary();
                db.update("insert into sys_notice(notice_title,notice_type,notice_content,status,create_by,"
                                + "create_time) values(?,?,?,?,?,now())",
                        "阅读目标追踪", "1", summary + "\n\n你的阅读目标：" + goal, "0", String.valueOf(owner));
                notified++;
            } catch (Exception failure) {
                logger.warn("阅读目标追踪失败 owner={} : {}", owner, failure.getMessage());
            }
        }
        return notified;
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() > max ? value.substring(0, max) : value;
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }
}
