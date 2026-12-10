package com.pnkx.common.event;

import java.util.Set;

/**
 * 领域来源变更事件（A2 知识索引）。领域模块发布，chat 的事务监听器在原事务内写索引 outbox。
 * sourceType：blog/note/book_excerpt/custom_reply/web_article；action：index/delete。
 * 携带 ownerId 与版本，chat 侧不得反查发布方内部状态。
 */
public record KnowledgeSourceChangedEvent(
        String sourceType, Long sourceId, Long ownerId, String action) {

    private static final Set<String> ACTIONS = Set.of("index", "delete");

    public KnowledgeSourceChangedEvent {
        if (sourceType == null || sourceType.isBlank()) throw new IllegalArgumentException("sourceType 无效");
        if (sourceId == null) throw new IllegalArgumentException("sourceId 无效");
        if (!ACTIONS.contains(action)) throw new IllegalArgumentException("action 无效");
    }
}
