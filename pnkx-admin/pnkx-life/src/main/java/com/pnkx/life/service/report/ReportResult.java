package com.pnkx.life.service.report;

import lombok.Data;

import java.util.List;

/** 报告生成结果；复用 {@link ReportGenerationPort.Handle} 作为运行状态。 */
@Data
public class ReportResult {
    private Long runId;
    private Long reportId;
    private String status;
    private String errorCode;
    private ReportDocument document;
    private List<ReportEvidenceRegistry.Entry> evidence;

    public ReportGenerationPort.Handle handle() {
        return new ReportGenerationPort.Handle(runId == null ? 0 : runId, status, reportId, errorCode);
    }
}
