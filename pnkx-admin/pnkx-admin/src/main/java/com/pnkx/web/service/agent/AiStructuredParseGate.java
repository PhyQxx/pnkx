package com.pnkx.web.service.agent;

import com.pnkx.life.service.report.StructuredParseGate;
import org.springframework.stereotype.Component;

/**
 * 结构化解析门控实现：新开关只能收窄既有查询 Agent 门控与名单，不能扩大。
 * 任一未满足即回退原解析器。
 */
@Component
public class AiStructuredParseGate implements StructuredParseGate {

    private final AiCapabilitiesService capabilities;
    private final AiFeatureConfigService features;

    public AiStructuredParseGate(AiCapabilitiesService capabilities, AiFeatureConfigService features) {
        this.capabilities = capabilities;
        this.features = features;
    }

    @Override
    public boolean structuredParseAllowed(String userId) {
        if (userId == null || userId.isBlank()) return false;
        var caps = capabilities.current();
        var feature = features.current();
        if (!caps.structuredEnabled() || !feature.readOnlyEnabled()) return false;
        if (!caps.userAllowed(userId)) return false;
        return contains(feature.userIds(), "*") || contains(feature.userIds(), userId);
    }

    private static boolean contains(String csv, String value) {
        return csv != null && java.util.Arrays.asList(csv.split(",")).contains(value);
    }
}
