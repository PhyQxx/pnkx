package com.pnkx.life.domain.po;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.util.Date;

@Data
public class PxLifeReportHistory {
    private Long id;
    private String userId;
    private String period;
    private String reportType;
    private String source;
    private String content;
    /** 新路径关联的通用运行 ID；旧行为 null */
    private Long runId;
    /** 生成时的输出 Schema 版本（如 report.v1）；旧行为 null */
    private String schemaVersion;
    /** 证据清单 JSON；旧行为 null，旧报告明确标记无证据 */
    private String evidenceManifest;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date createTime;
}
