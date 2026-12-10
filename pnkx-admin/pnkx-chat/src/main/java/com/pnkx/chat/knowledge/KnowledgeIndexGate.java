package com.pnkx.chat.knowledge;

/** 知识索引门控（chat 持有，admin 实现）：capabilities.knowledgeEnabled 决定是否索引。 */
public interface KnowledgeIndexGate {
    boolean indexingEnabled();
}
