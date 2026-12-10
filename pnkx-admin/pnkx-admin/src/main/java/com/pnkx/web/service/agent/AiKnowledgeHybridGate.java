package com.pnkx.web.service.agent;

import com.pnkx.chat.knowledge.KnowledgeHybridGate;
import org.springframework.stereotype.Component;

/** 混合检索门控实现：capabilities.hybridRetrievalEnabled（默认关闭）。 */
@Component
public class AiKnowledgeHybridGate implements KnowledgeHybridGate {
    private final AiCapabilitiesService capabilities;

    public AiKnowledgeHybridGate(AiCapabilitiesService capabilities) {
        this.capabilities = capabilities;
    }

    @Override
    public boolean hybridEnabled() {
        return capabilities.current().hybridRetrievalEnabled();
    }
}
