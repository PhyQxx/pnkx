package com.pnkx.life.service.report;

import com.alibaba.fastjson2.JSONObject;

/**
 * 报告指标查询：全条件精确统计，金额用 BigDecimal/数据库 DECIMAL，绝不用明细前 N 条
 * 求全期总额，也不把转账算消费。生理期、药箱等敏感领域默认不进入报告输入。
 */
public interface ReportQueryService {

    /** 查询本期（及可选上期）统计并签发证据；返回快照供模板渲染与校验使用。 */
    ReportSnapshot query(ReportQueryService.Query query);

    record Query(String ownerUserId,
                 ReportPeriodResolver.Range current,
                 ReportPeriodResolver.Range previous,
                 boolean includeMonthly) {
        public Query {
            if (ownerUserId == null || ownerUserId.isBlank()) throw new IllegalArgumentException("报告缺少 owner");
            if (current == null) throw new IllegalArgumentException("报告缺少本期范围");
        }
    }

    /** 每期统计 + 同口径比较 + 证据注册表。 */
    final class ReportSnapshot {
        private final ReportPeriodResolver.Range current;
        private final ReportPeriodResolver.Range previous;
        private final JSONObject currentData;
        private final JSONObject previousData;
        private final ReportPeriodResolver.Growth expenseGrowth;
        private final ReportPeriodResolver.Growth todoDoneGrowth;
        private final ReportEvidenceRegistry evidence;

        public ReportSnapshot(ReportPeriodResolver.Range current, ReportPeriodResolver.Range previous,
                              JSONObject currentData, JSONObject previousData,
                              ReportPeriodResolver.Growth expenseGrowth,
                              ReportPeriodResolver.Growth todoDoneGrowth, ReportEvidenceRegistry evidence) {
            this.current = current;
            this.previous = previous;
            this.currentData = currentData;
            this.previousData = previousData;
            this.expenseGrowth = expenseGrowth;
            this.todoDoneGrowth = todoDoneGrowth;
            this.evidence = evidence;
        }

        public ReportPeriodResolver.Range current() { return current; }
        public ReportPeriodResolver.Range previous() { return previous; }
        public JSONObject currentData() { return currentData; }
        public JSONObject previousData() { return previousData; }
        public ReportPeriodResolver.Growth expenseGrowth() { return expenseGrowth; }
        public ReportPeriodResolver.Growth todoDoneGrowth() { return todoDoneGrowth; }
        public ReportEvidenceRegistry evidence() { return evidence; }

        /** 供模型引用的证据模板块；只含指标 ID、精确值与实际起止日期。 */
        public String evidenceTable() {
            StringBuilder table = new StringBuilder();
            for (ReportEvidenceRegistry.Entry entry : evidence.entries()) {
                table.append("- {m:").append(entry.evidenceId()).append("} ")
                        .append(entry.metricKey()).append(" = ").append(entry.value())
                        .append(entry.unit().isEmpty() ? "" : entry.unit())
                        .append("（来源：").append(entry.sourceType())
                        .append("，").append(entry.rangeStart()).append("~").append(entry.rangeEnd()).append("）\n");
            }
            return table.toString();
        }
    }
}
