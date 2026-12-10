package com.pnkx.web.service.agent;

import com.pnkx.chat.knowledge.KnowledgeIndexGate;
import org.springframework.stereotype.Component;

/** 知识索引门控实现：capabilities.knowledgeEnabled（默认关闭，显式启用才索引）。 */
@Component
public class AiKnowledgeIndexGate implements KnowledgeIndexGate {
    private final AiCapabilitiesService capabilities;

    public AiKnowledgeIndexGate(AiCapabilitiesService capabilities) {
        this.capabilities = capabilities;
    }

    @Override
    public boolean indexingEnabled() {
        return capabilities.current().knowledgeEnabled();
    }
}
