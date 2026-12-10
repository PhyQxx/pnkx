package com.pnkx.life.service.report;

import lombok.Data;

import java.util.List;

/**
 * 报告文档约定：每个关键统计结论引用服务端签发的 evidenceId；正文中的金额/日期/百分比
 * 由后端按指标模板填入，模型不得自行重写数值造成误差。证据不完整时降级为明确有限范围。
 */
@Data
public class ReportDocument {

    private String title;
    /** 当前范围实际起止 yyyy-MM-dd */
    private String rangeStart;
    private String rangeEnd;
    /** 比较口径与上期实际起止（未比较时为 null） */
    private String compareMode;
    private String compareRangeStart;
    private String compareRangeEnd;
    private List<Section> sections;
    /** 本次引用的全部证据 ID */
    private List<String> evidenceRefs;
    /** 数据范围限制说明（样本情绪不能描述成完整结论等） */
    private List<String> limitations;
    /** 指标填入后的最终 Markdown */
    private String renderedMarkdown;
    /** 关联的运行与历史 */
    private Long reportId;
    private Long runId;

    @Data
    public static class Section {
        private String heading;
        private String markdown;
    }
}
