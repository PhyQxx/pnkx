package com.pnkx.life.service.report;

import lombok.Data;

/**
 * 意图识别结构化输出（intent.v1）。intent 必须落在现有 Handler 枚举内（领域层校验）；
 * slots 为意图专属槽位；confidence ∈ [0,1]。结构化成功不跳过原有写操作确认。
 */
@Data
public class IntentDecision {
    private String intent;
    /** 0~1；越界由适配层归一化 */
    private String confidence;
    private String reason;
    private java.util.Map<String, Object> slots;
}
