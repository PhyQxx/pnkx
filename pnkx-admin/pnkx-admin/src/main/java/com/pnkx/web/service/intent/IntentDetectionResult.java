package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Builder
public class IntentDetectionResult {
    private String intent;
    private BigDecimal confidence;
    private JSONObject slots;
    private String source; // ai, keyword, fallback
    private String rawContent;
    private String reason;
    private boolean lowConfidence;

    public boolean isLowConfidence() {
        if ("chat".equals(intent)) {
            return false;
        }
        // 写库类意图置信度低于 0.72
        if (isWriteIntent() && confidence != null && confidence.compareTo(new BigDecimal("0.72")) < 0) {
            return true;
        }
        // 读分析类意图置信度低于 0.60
        if (!isWriteIntent() && confidence != null && confidence.compareTo(new BigDecimal("0.60")) < 0) {
            return true;
        }
        return false;
    }

    private boolean isWriteIntent() {
        return com.pnkx.life.service.AiIntentRules.isWrite(intent,
                slots == null ? null : slots.getString("action"));
    }
}
