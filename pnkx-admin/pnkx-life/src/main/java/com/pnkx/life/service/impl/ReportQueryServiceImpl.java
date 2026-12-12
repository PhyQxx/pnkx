package com.pnkx.life.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.life.domain.po.PxCommemorationDay;
import com.pnkx.life.domain.po.PxDiary;
import com.pnkx.life.mapper.PxBookkeepingRecordMapper;
import com.pnkx.life.mapper.PxCommemorationDayMapper;
import com.pnkx.life.mapper.PxDiaryMapper;
import com.pnkx.life.mapper.PxToDoMapper;
import com.pnkx.life.service.report.ReportEvidenceRegistry;
import com.pnkx.life.service.report.ReportPeriodResolver;
import com.pnkx.life.service.report.ReportQueryService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import static com.pnkx.life.service.report.ReportPeriodResolver.Growth;

/** 精确十进制报告统计；汇总覆盖全部符合条件记录，SQL 侧 DECIMAL 累加直接保留。 */
@Service
public class ReportQueryServiceImpl implements ReportQueryService {

    private static final DateTimeFormatter SQL_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int DIARY_SAMPLE_LIMIT = 3;

    @Resource
    private PxBookkeepingRecordMapper bookkeepingMapper;

    @Resource
    private PxDiaryMapper diaryMapper;

    @Resource
    private PxToDoMapper todoMapper;

    @Resource
    private PxCommemorationDayMapper commemorationDayMapper;

    @Override
    public ReportSnapshot query(Query query) {
        ReportEvidenceRegistry evidence = new ReportEvidenceRegistry("ev");
        JSONObject currentData = rangeData(query.ownerUserId(), query.current(), query.includeMonthly(), evidence, "cur");
        JSONObject previousData = null;
        Growth expenseGrowth = new Growth(null, "未选择比较口径");
        Growth todoDoneGrowth = new Growth(null, "未选择比较口径");
        if (query.previous() != null) {
            previousData = rangeData(query.ownerUserId(), query.previous(), query.includeMonthly(), evidence, "prev");
            expenseGrowth = Growth.of(currentTotal(currentData), previousTotal(previousData));
            todoDoneGrowth = Growth.of(bd(currentData.getJSONObject("todo"), "done"),
                    bd(previousData.getJSONObject("todo"), "done"));
            issueGrowth(evidence, query.current(), "growth.expense", expenseGrowth);
            issueGrowth(evidence, query.current(), "growth.todo_done", todoDoneGrowth);
        }
        return new ReportSnapshot(query.current(), query.previous(), currentData, previousData,
                expenseGrowth, todoDoneGrowth, evidence);
    }

    /** 增长率由后端计算签发；分母为零时不签发，模型按限制说明处理。 */
    private static void issueGrowth(ReportEvidenceRegistry evidence, ReportPeriodResolver.Range range,
                                    String metricKey, Growth growth) {
        if (growth.rate() == null) return;
        BigDecimal percent = growth.rate().multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP);
        evidence.issue(metricKey, percent, "%", "computed",
                range.period() + ":" + range.start() + "~" + range.endInclusive(),
                range.start(), range.endInclusive());
    }

    private JSONObject rangeData(String ownerUserId, ReportPeriodResolver.Range range, boolean includeMonthly,
                                 ReportEvidenceRegistry evidence, String prefix) {
        JSONObject data = new JSONObject();
        data.put("period", range.period());
        JSONArray dateRange = new JSONArray();
        dateRange.add(range.start().toString());
        dateRange.add(range.endInclusive().toString());
        data.put("dateRange", dateRange);
        data.put("bookkeeping", bookkeepingData(ownerUserId, range, includeMonthly, evidence, prefix));
        data.put("diary", diaryData(ownerUserId, range, evidence, prefix));
        data.put("todo", todoData(ownerUserId, range, evidence, prefix));
        data.put("commemorationDay", commemorationData(ownerUserId));
        // 生理期、药箱等敏感领域默认不进入报告输入；如需纳入须独立允许规则。
        return data;
    }

    private JSONObject bookkeepingData(String ownerUserId, ReportPeriodResolver.Range range,
                                       boolean includeMonthly, ReportEvidenceRegistry evidence, String prefix) {
        String start = range.start().atStartOfDay().format(SQL_TIME);
        String end = range.startExclusiveEnd().atStartOfDay().format(SQL_TIME);
        Map<String, Object> counts = bookkeepingMapper.selectLifeReportCounts(ownerUserId, start, end);
        List<Map<String, Object>> groups = bookkeepingMapper.selectLifeReportExpenseGroups(ownerUserId, start, end);

        JSONObject obj = new JSONObject();
        BigDecimal totalExpense = bigDecimal(counts, "totalExpense");
        obj.put("totalExpense", totalExpense);
        obj.put("recordCount", number(counts, "recordCount").longValue());
        obj.put("expenseCount", number(counts, "expenseCount").longValue());

        // 分组精确累加：BigDecimal 贯穿始终，不再 double 求和。
        Map<String, BigDecimal> byType = new java.util.LinkedHashMap<>();
        Map<Integer, BigDecimal> monthly = new java.util.TreeMap<>();
        for (Map<String, Object> row : groups) {
            BigDecimal amount = bigDecimal(row, "expense");
            byType.merge(String.valueOf(mapValue(row, "typeName")), amount, BigDecimal::add);
            Object monthNo = mapValue(row, "monthNo");
            if (monthNo != null) {
                monthly.merge(Integer.parseInt(String.valueOf(monthNo)), amount, BigDecimal::add);
            }
        }

        String rangeRef = range.start() + "~" + range.endInclusive();
        String expenseId = evidence.issue(prefix + ".expense.total", totalExpense, "元",
                "bookkeeping", "px_bookkeeping_record:" + rangeRef, range.start(), range.endInclusive());
        obj.put("totalExpenseEvidence", expenseId);

        JSONArray topTypes = new JSONArray();
        byType.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .limit(5)
                .forEach(entry -> {
                    JSONObject item = new JSONObject();
                    item.put("typeName", entry.getKey());
                    item.put("expense", entry.getValue());
                    item.put("evidence", evidence.issue(prefix + ".expense.type." + entry.getKey(),
                            entry.getValue(), "元", "bookkeeping", "px_bookkeeping_record:" + rangeRef,
                            range.start(), range.endInclusive()));
                    topTypes.add(item);
                });
        obj.put("topTypes", topTypes);

        if (includeMonthly) {
            JSONArray monthlyExpense = new JSONArray();
            for (int month = 1; month <= 12; month++) {
                BigDecimal amount = monthly.getOrDefault(month, BigDecimal.ZERO);
                JSONObject item = new JSONObject();
                item.put("month", month);
                item.put("expense", amount);
                item.put("evidence", evidence.issue(prefix + ".expense.month." + month, amount, "元",
                        "bookkeeping", "px_bookkeeping_record:" + rangeRef, range.start(), range.endInclusive()));
                monthlyExpense.add(item);
            }
            obj.put("monthlyExpense", monthlyExpense);
        }
        return obj;
    }

    private JSONObject diaryData(String ownerUserId, ReportPeriodResolver.Range range,
                                 ReportEvidenceRegistry evidence, String prefix) {
        JSONObject obj = new JSONObject();
        String start = range.start().atStartOfDay().format(SQL_TIME);
        String end = range.startExclusiveEnd().atStartOfDay().format(SQL_TIME);
        long total = diaryMapper.countForLifeReport(ownerUserId, start, end);
        List<PxDiary> samples = diaryMapper.selectSamplesForLifeReport(ownerUserId, start, end, DIARY_SAMPLE_LIMIT);
        obj.put("count", total);
        obj.put("sampleCount", samples.size());
        obj.put("hasMore", total > samples.size());
        obj.put("samples", samples.stream().map(PxDiary::getContent).collect(java.util.stream.Collectors.toList()));
        evidence.issue(prefix + ".diary.count", BigDecimal.valueOf(total), "篇",
                "diary", "px_diary:" + range.start() + "~" + range.endInclusive(), range.start(), range.endInclusive());
        return obj;
    }

    private JSONObject todoData(String ownerUserId, ReportPeriodResolver.Range range,
                                ReportEvidenceRegistry evidence, String prefix) {
        JSONObject obj = new JSONObject();
        Map<String, Object> counts = todoMapper.selectStatusCountsForLifeReport(
                ownerUserId,
                range.start().atStartOfDay().format(SQL_TIME),
                range.startExclusiveEnd().atStartOfDay().format(SQL_TIME));
        BigDecimal done = bdMap(counts, "done");
        BigDecimal undone = bdMap(counts, "undone");
        obj.put("done", done);
        obj.put("undone", undone);
        obj.put("doneEvidence", evidence.issue(prefix + ".todo.done", done, "项",
                "todo", "px_todo:" + range.start() + "~" + range.endInclusive(), range.start(), range.endInclusive()));
        obj.put("undoneEvidence", evidence.issue(prefix + ".todo.undone", undone, "项",
                "todo", "px_todo:" + range.start() + "~" + range.endInclusive(), range.start(), range.endInclusive()));
        return obj;
    }

    private JSONObject commemorationData(String ownerUserId) {
        JSONObject obj = new JSONObject();
        PxCommemorationDay query = new PxCommemorationDay();
        query.setCreateBy(ownerUserId);
        List<PxCommemorationDay> records = commemorationDayMapper.selectPxCommemorationDayList(query);
        // 只输出名称级信息，不外发完整纪念日对象。
        obj.put("upcomingTitles", records.stream().limit(3)
                .map(PxCommemorationDay::getName).collect(java.util.stream.Collectors.toList()));
        return obj;
    }

    private static BigDecimal currentTotal(JSONObject data) {
        return bd(data.getJSONObject("bookkeeping"), "totalExpense");
    }

    private static BigDecimal previousTotal(JSONObject data) {
        return bd(data.getJSONObject("bookkeeping"), "totalExpense");
    }

    private static BigDecimal bd(JSONObject obj, String key) {
        if (obj == null) return BigDecimal.ZERO;
        Object value = obj.get(key);
        if (value instanceof BigDecimal decimal) return decimal;
        if (value instanceof Number number) return new BigDecimal(number.toString());
        return BigDecimal.ZERO;
    }

    private static BigDecimal bdMap(Map<String, Object> map, String key) {
        if (map == null) return BigDecimal.ZERO;
        Object value = mapValue(map, key);
        if (value instanceof BigDecimal decimal) return decimal;
        if (value instanceof Number number) return new BigDecimal(number.toString());
        try {
            return new BigDecimal(String.valueOf(value));
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private static BigDecimal bigDecimal(Map<String, Object> map, String key) {
        Object value = mapValue(map, key);
        if (value instanceof BigDecimal decimal) return decimal;
        if (value instanceof Number number) return new BigDecimal(number.toString());
        try {
            return new BigDecimal(String.valueOf(value));
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private static Number number(Map<String, Object> map, String key) {
        if (map == null) return 0;
        Object value = mapValue(map, key);
        if (value instanceof Number numberValue) return numberValue;
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (Exception e) {
            return 0;
        }
    }

    private static Object mapValue(Map<String, Object> map, String key) {
        if (map == null) return null;
        Object value = map.get(key);
        if (value == null) value = map.get(key.toLowerCase());
        if (value == null) {
            value = map.entrySet().stream()
                    .filter(entry -> key.equalsIgnoreCase(entry.getKey()))
                    .map(Map.Entry::getValue).findFirst().orElse(null);
        }
        return value;
    }
}
