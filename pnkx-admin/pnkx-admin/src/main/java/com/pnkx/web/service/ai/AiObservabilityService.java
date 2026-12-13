package com.pnkx.web.service.ai;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 运行观测聚合（TD-02）：基于 px_ai_run / px_ai_run_span 的只读统计。
 * 表只承担追踪语义（状态 running/succeeded/failed/cancelled），不读 payload/结果正文。
 * MySQL 无 PERCENTILE_CONT，P50/P95 由分位辅助方法在 Java 侧计算。
 */
@Service
public class AiObservabilityService {

    private final JdbcTemplate db;

    public AiObservabilityService(JdbcTemplate db) {
        this.db = db;
    }

    /** 按天统计：调用量、成功/失败/取消数、输入/输出 Token、P50/P95 耗时（毫秒，end_time-create_time）。 */
    public List<Map<String, Object>> dailySummary(LocalDate from, LocalDate to) {
        Timestamp start = Timestamp.valueOf(from.atStartOfDay());
        Timestamp end = Timestamp.valueOf(to.plusDays(1).atStartOfDay());
        List<Map<String, Object>> rows = db.queryForList(
                "select date(create_time) as day, count(*) as calls,"
                        + " coalesce(sum(status = 'succeeded'), 0) as succeeded,"
                        + " coalesce(sum(status = 'failed'), 0) as failed,"
                        + " coalesce(sum(status = 'cancelled'), 0) as cancelled,"
                        + " coalesce(sum(input_tokens), 0) as input_tokens,"
                        + " coalesce(sum(output_tokens), 0) as output_tokens"
                        + " from px_ai_run where create_time >= ? and create_time < ?"
                        + " group by date(create_time) order by day",
                start, end);
        Map<LocalDate, List<Long>> durations = durationsByDay(from, to);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> day = new LinkedHashMap<>();
            day.put("day", String.valueOf(row.get("day")));
            day.put("calls", asLong(row.get("calls")));
            day.put("succeeded", asLong(row.get("succeeded")));
            day.put("failed", asLong(row.get("failed")));
            day.put("cancelled", asLong(row.get("cancelled")));
            day.put("inputTokens", asLong(row.get("input_tokens")));
            day.put("outputTokens", asLong(row.get("output_tokens")));
            List<Long> samples = durations.get(LocalDate.parse(day.get("day").toString()));
            day.put("p50Ms", percentile(samples, 50));
            day.put("p95Ms", percentile(samples, 95));
            result.add(day);
        }
        return result;
    }

    /** 按 Profile 聚合：调用分布、成功率、平均耗时与 Token（窗口内）。 */
    public List<Map<String, Object>> byProfile(LocalDate from, LocalDate to) {
        Timestamp start = Timestamp.valueOf(from.atStartOfDay());
        Timestamp end = Timestamp.valueOf(to.plusDays(1).atStartOfDay());
        List<Map<String, Object>> rows = db.queryForList(
                "select profile, count(*) as calls,"
                        + " coalesce(sum(status = 'succeeded'), 0) as succeeded,"
                        + " round(coalesce(avg(timestampdiff(microsecond, create_time, end_time)) / 1000.0, 0), 1) as avg_ms,"
                        + " coalesce(sum(input_tokens), 0) as input_tokens,"
                        + " coalesce(sum(output_tokens), 0) as output_tokens"
                        + " from px_ai_run where create_time >= ? and create_time < ?"
                        + " group by profile order by calls desc",
                start, end);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("profile", String.valueOf(row.get("profile")));
            item.put("calls", asLong(row.get("calls")));
            item.put("succeeded", asLong(row.get("succeeded")));
            item.put("avgMs", row.get("avg_ms") == null ? 0 : row.get("avg_ms"));
            item.put("inputTokens", asLong(row.get("input_tokens")));
            item.put("outputTokens", asLong(row.get("output_tokens")));
            result.add(item);
        }
        return result;
    }

    /** 按模型配置 ID 聚合：调用量、成功率、平均耗时与 Token（支撑模型白名单准入/淘汰）。 */
    public List<Map<String, Object>> byModel(LocalDate from, LocalDate to) {
        Timestamp start = Timestamp.valueOf(from.atStartOfDay());
        Timestamp end = Timestamp.valueOf(to.plusDays(1).atStartOfDay());
        List<Map<String, Object>> rows = db.queryForList(
                "select coalesce(model_id, 0) as model_id, count(*) as calls,"
                        + " coalesce(sum(status = 'succeeded'), 0) as succeeded,"
                        + " round(coalesce(avg(timestampdiff(microsecond, create_time, end_time)) / 1000.0, 0), 1) as avg_ms,"
                        + " coalesce(sum(input_tokens), 0) as input_tokens,"
                        + " coalesce(sum(output_tokens), 0) as output_tokens"
                        + " from px_ai_run where create_time >= ? and create_time < ?"
                        + " group by model_id order by calls desc",
                start, end);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            long modelId = asLong(row.get("model_id"));
            item.put("modelId", modelId == 0 ? null : modelId);
            item.put("calls", asLong(row.get("calls")));
            item.put("succeeded", asLong(row.get("succeeded")));
            item.put("avgMs", row.get("avg_ms") == null ? 0 : row.get("avg_ms"));
            item.put("inputTokens", asLong(row.get("input_tokens")));
            item.put("outputTokens", asLong(row.get("output_tokens")));
            result.add(item);
        }
        return result;
    }

    /** 近期失败/取消明细（分页）：run 概要 + 最近一个未成功 Span 名称。 */
    public Map<String, Object> recentErrors(int pageNum, int pageSize) {
        int page = Math.max(1, pageNum);
        int size = Math.min(Math.max(1, pageSize), 100);
        long total = db.queryForObject(
                "select count(*) from px_ai_run where status in ('failed', 'cancelled')", Long.class);
        List<Map<String, Object>> rows = db.queryForList(
                "select r.id as run_id, r.profile, r.channel, r.actor_key, r.status, r.error_code,"
                        + " r.create_time, r.end_time,"
                        + " (select s.safe_name from px_ai_run_span s where s.run_id = r.id"
                        + "   and s.status <> 'succeeded' order by s.id desc limit 1) as failed_span"
                        + " from px_ai_run r where r.status in ('failed', 'cancelled')"
                        + " order by r.create_time desc limit ? offset ?",
                size, (long) (page - 1) * size);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("runId", asLong(row.get("run_id")));
            item.put("profile", row.get("profile"));
            item.put("channel", row.get("channel"));
            item.put("actorKey", row.get("actor_key"));
            item.put("status", row.get("status"));
            item.put("errorCode", row.get("error_code"));
            item.put("failedSpan", row.get("failed_span"));
            item.put("createTime", String.valueOf(row.get("create_time")));
            item.put("endTime", row.get("end_time") == null ? null : String.valueOf(row.get("end_time")));
            items.add(item);
        }
        Map<String, Object> page_ = new LinkedHashMap<>();
        page_.put("total", total);
        page_.put("rows", items);
        return page_;
    }

    /** 各天耗时样本（毫秒）；end_time 为空的运行不计入分位。 */
    private Map<LocalDate, List<Long>> durationsByDay(LocalDate from, LocalDate to) {
        Timestamp start = Timestamp.valueOf(from.atStartOfDay());
        Timestamp end = Timestamp.valueOf(to.plusDays(1).atStartOfDay());
        Map<LocalDate, List<Long>> durations = new LinkedHashMap<>();
        db.query(
                "select date(create_time) as day,"
                        + " timestampdiff(microsecond, create_time, end_time) as us"
                        + " from px_ai_run where create_time >= ? and create_time < ?"
                        + " and end_time is not null",
                rs -> {
                    LocalDate day = rs.getDate("day").toLocalDate();
                    long micros = rs.getLong("us");
                    durations.computeIfAbsent(day, k -> new ArrayList<>()).add(micros / 1000);
                },
                start, end);
        durations.values().forEach(samples -> samples.sort(Comparator.naturalOrder()));
        return durations;
    }

    /** 线性插值分位；样本为空返回 null（前端显示「—」）。 */
    private static Long percentile(List<Long> sorted, int p) {
        if (sorted == null || sorted.isEmpty()) return null;
        if (sorted.size() == 1) return sorted.get(0);
        double rank = (p / 100.0) * (sorted.size() - 1);
        int low = (int) Math.floor(rank);
        int high = Math.min(low + 1, sorted.size() - 1);
        double frac = rank - low;
        return Math.round(sorted.get(low) + (sorted.get(high) - sorted.get(low)) * frac);
    }

    private static long asLong(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }
}
