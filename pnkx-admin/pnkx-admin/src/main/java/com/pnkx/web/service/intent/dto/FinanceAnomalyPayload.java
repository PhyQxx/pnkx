package com.pnkx.web.service.intent.dto;

import lombok.Data;

import java.util.List;

/** 财务异常检测结构化输出（finance.anomaly.v1）。anomalies 可为空数组（无异常）。 */
@Data
public class FinanceAnomalyPayload {
    private List<Anomaly> anomalies;
    /** 一句话总评 */
    private String summary;

    @Data
    public static class Anomaly {
        /** duplicate/price_jump/large_amount/refund_missing 等，领域层校验白名单 */
        private String type;
        private String description;
        /** 关联的账单记录 ID；无法定位到单条时为 null */
        private Long recordId;
        private String amount;
    }
}
