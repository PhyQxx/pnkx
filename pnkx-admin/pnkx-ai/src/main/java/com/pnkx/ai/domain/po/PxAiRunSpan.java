package com.pnkx.ai.domain.po;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 运行子步骤记录 px_ai_run_span。只记录安全名称、状态、耗时与 token 用量，
 * 不保存原始参数正文、问题原文、密钥或内部推理。
 */
@Data
public class PxAiRunSpan {
    private Long id;
    private Long runId;
    private String spanId;
    private String parentSpanId;
    /** model/tool/compaction */
    private String kind;
    private String safeName;
    /** running/succeeded/failed */
    private String status;
    private Long durationMs;
    private Long inputTokens;
    private Long outputTokens;
    private String usageSource;
    private BigDecimal costEstimate;
    private String priceVersion;
    private LocalDateTime createTime;
}
