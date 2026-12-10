package com.pnkx.life.service.report;

import lombok.Data;

import java.util.List;

/**
 * 模型输出的报告草稿（report.v1）。模型在 markdown 中只允许用 {m:evN} 占位符引用证据；
 * 后端校验占位符全部命中本次签发集合后，用精确值替换并渲染最终文档。
 */
@Data
public class ReportDraft {
    private String title;
    private List<Section> sections;
    private List<String> limitations;

    @Data
    public static class Section {
        private String heading;
        private String markdown;
    }
}
