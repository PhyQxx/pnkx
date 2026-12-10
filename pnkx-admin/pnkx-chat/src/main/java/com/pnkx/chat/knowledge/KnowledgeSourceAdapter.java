package com.pnkx.chat.knowledge;

import com.pnkx.common.event.KnowledgeSourceChangedEvent;

/**
 * 来源适配器：把一个领域来源导出为知识索引规范文档。实现必须在此刻重新读取并鉴权，
 * 不信任事件携带的内容；来源已删除/转私有/未公开时返回 null（索引层删除或跳过）。
 */
public interface KnowledgeSourceAdapter {

    /** 对应 KnowledgeSourceChangedEvent.sourceType。 */
    String sourceType();

    /** 当前是否可索引（公开来源校验公开与发布状态；私人来源校验归属与软删标志）。 */
    boolean indexable(long sourceId, Long ownerId);

    /**
     * 导出规范文档正文（已清洗 HTML 的纯文本）。不可索引时返回 null。
     * version 用于 outbox 去重：内容或状态变化必须产生不同 version。
     */
    KnowledgeDocument export(long sourceId, Long ownerId);

    /** 文档标题（用于引用展示）。不可索引时返回 null。 */
    String title(long sourceId, Long ownerId);

    /** 索引动作路由：根据事件判定 index/delete。 */
    default boolean isDelete(KnowledgeSourceChangedEvent event) {
        return "delete".equals(event.action());
    }
}
