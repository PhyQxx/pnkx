package com.pnkx.life.service;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * AI 意图的写库判定：置信度阈值（写库 0.72 / 只读 0.60）与审计 isWrite 共用同一份名单，
 * 避免两处各维护一份而漏登记新意图。
 *
 * @author PHY
 */
public final class AiIntentRules {

    /** 任何动作都会写库的意图 */
    private static final Set<String> ALWAYS_WRITE = Set.of(
            "bookkeeping", "todo", "diary_write", "commemoration_day",
            "operation_plan", "shopping_list", "meal_plan", "content_publish", "web_to_content");

    /** 读写混合的意图及其只读动作；未列出的动作一律按写库处理 */
    private static final Map<String, Set<String>> READ_ACTIONS = Map.ofEntries(
            Map.entry("note", Set.of("search", "summarize")),
            Map.entry("budget_manage", Set.of("query")),
            Map.entry("bookkeeping_manage", Set.of("duplicates")),
            Map.entry("reminder_manage", Set.of("list")),
            Map.entry("reading_manage", Set.of("query", "list_excerpts")),
            Map.entry("family_inventory", Set.of("query", "list_expiry")),
            Map.entry("gift_plan", Set.of("suggest", "list")));

    private AiIntentRules() {
    }

    /**
     * 判定意图是否写库。
     *
     * @param intent 意图名称
     * @param action 意图动作（slots.action），可为 null
     * @return true 表示写库意图
     */
    public static boolean isWrite(String intent, String action) {
        if (intent == null) return false;
        if (ALWAYS_WRITE.contains(intent)) return true;
        // 笔记只有创建写库，搜索与总结只读
        if ("note".equals(intent)) return "create".equals(normalize(action));
        Set<String> reads = READ_ACTIONS.get(intent);
        return reads != null && !reads.contains(normalize(action));
    }

    private static String normalize(String action) {
        return action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
    }
}
