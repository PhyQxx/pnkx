package com.pnkx.chat.knowledge;

import java.util.Set;

/** 知识来源导出的规范文档：已清洗文本 + 版本 + 归属与可见性。 */
public record KnowledgeDocument(
        long sourceId,
        Long ownerId,
        String scope,
        String title,
        String content,
        String sourceVersion) {

    private static final Set<String> SCOPES = Set.of("public", "user");

    public KnowledgeDocument {
        if (!SCOPES.contains(scope)) {
            throw new IllegalArgumentException("scope 只能是 public 或 user");
        }
        if (content == null) content = "";
    }
}
