package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.life.service.webarticle.WebArticleUtils;
import com.pnkx.web.service.search.GlobalSearchService;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统一搜索意图处理器：跨模块按关键词查找生活内容，只读，不需要确认。
 * 复用全局搜索服务，结果先输出，再尽力追加一句 AI 小结（失败不影响结果）。
 */
@Component
public class LifeSearchHandler implements IntentHandler {

    private static final Logger logger = LoggerFactory.getLogger(LifeSearchHandler.class);
    /** 每个模块最多展示条数 */
    static final int PER_TYPE = 3;
    private static final int SUMMARY_CONTEXT_LIMIT = 12000;
    /** 模块类型的中文名，顺序即展示顺序 */
    static final Map<String, String> TYPE_LABELS = new LinkedHashMap<>();

    static {
        TYPE_LABELS.put("article", "博客文章");
        TYPE_LABELS.put("todo", "待办");
        TYPE_LABELS.put("diary", "日记");
        TYPE_LABELS.put("note", "笔记");
        TYPE_LABELS.put("bookkeeping", "账单");
        TYPE_LABELS.put("commemoration", "纪念日");
        TYPE_LABELS.put("recipe", "菜谱");
        TYPE_LABELS.put("shopping", "购物清单");
        TYPE_LABELS.put("book", "书");
        TYPE_LABELS.put("medicine", "药品");
        TYPE_LABELS.put("webArticle", "网页收藏");
        TYPE_LABELS.put("inventory", "库存");
    }

    @Resource
    private GlobalSearchService searchService;
    @Resource
    private AiClient aiClient;

    @Override
    public String intentName() {
        return "life_search";
    }

    @Override
    public String promptDescription() {
        return "跨模块搜索：笔记、日记、菜谱、账单、待办、书、药品、网页收藏等生活内容，只读。"
                + "slots: {\"keyword\":\"关键词\",\"type\":\"可选，限定某一类\",\"limit\":10}"
                + " 约束：查询预算、阅读计划、菜谱或日历的汇总视图用 life_catalog；收藏网页用 web_clip；"
                + "把收藏的网页整理成笔记用 web_to_content。";
    }

    @Override
    public boolean handle(String question, JSONObject intentData, OutputStream out) throws IOException {
        JSONObject parsed = parse(question, intentData);
        String keyword = text(parsed.getString("keyword"));
        if (keyword.isEmpty()) {
            // 关键词缺失时不拿整句话去搜，直接提示
            reply(out, "想找什么？告诉我关键词，例如“找写过丽江的日记”。");
            return true;
        }
        List<JSONObject> results;
        try {
            results = searchService.search(keyword, normalizeType(parsed.getString("type")), null, null, null);
        } catch (Exception e) {
            logger.error("AI统一搜索失败 keyword={}", keyword, e);
            reply(out, "搜索暂时不可用，请稍后再试。");
            return true;
        }
        // 按模块分组，保持固定的展示顺序
        Map<String, List<JSONObject>> grouped = new LinkedHashMap<>();
        for (String type : TYPE_LABELS.keySet()) grouped.put(type, new ArrayList<>());
        for (JSONObject item : results) {
            List<JSONObject> bucket = grouped.get(item.getString("type"));
            if (bucket != null) bucket.add(item);
        }

        StringBuilder msg = new StringBuilder("**搜索「").append(keyword).append("」的结果**");
        if (results.isEmpty()) {
            msg.append("\n\n没有找到匹配的内容，换个关键词试试。");
        } else {
            msg.append("（共 ").append(results.size()).append(" 条）\n");
            for (Map.Entry<String, List<JSONObject>> entry : grouped.entrySet()) {
                List<JSONObject> items = entry.getValue();
                if (items.isEmpty()) continue;
                msg.append("\n**").append(TYPE_LABELS.get(entry.getKey())).append("**（").append(items.size()).append("）\n");
                items.stream().limit(PER_TYPE).forEach(item -> msg.append("- ").append(describe(item)).append("\n"));
                if (items.size() > PER_TYPE) msg.append("仅显示前 ").append(PER_TYPE).append(" 条。\n");
            }
            msg.append("\n可在电脑端顶栏搜索框或移动端“搜索”页查看全部结果并跳转。");
        }
        // 先把结果给用户，再做小结
        IntentHandler.writeSse(out, msg.toString());
        summarize(results, out);
        IntentHandler.writeSse(out, "[DONE]");
        return true;
    }

    private JSONObject parse(String question, JSONObject intentData) {
        JSONObject parsed = new JSONObject();
        String keyword = text(intentData.getString("keyword"));
        String type = text(intentData.getString("type"));
        if (keyword.isEmpty()) {
            // 意图识别没有给出关键词时再解析一次
            var response = aiClient.chat("""
                    从用户输入提取要搜索的关键词，只返回 JSON：
                    {"keyword":"关键词","type":"article|todo|diary|note|bookkeeping|commemoration|recipe|shopping|book|medicine|webArticle|null"}
                    关键词只保留真正要查找的内容词，去掉“帮我找一下”“搜一下”这类说法。只返回 JSON，不要解释。
                    """, question);
            JSONObject extracted = response == null ? null : WebArticleUtils.extractJson(response.getString("content"));
            if (extracted != null) {
                keyword = text(extracted.getString("keyword"));
                if (type.isEmpty()) type = text(extracted.getString("type"));
            }
        }
        parsed.put("keyword", keyword);
        parsed.put("type", type);
        return parsed;
    }

    /** 限定类型为空、all 或未知时都搜全部模块 */
    static String normalizeType(String type) {
        String value = type == null ? "" : type.trim();
        return value.isEmpty() || "all".equalsIgnoreCase(value) || !GlobalSearchService.TYPES.contains(value)
                ? null : value;
    }

    private void summarize(List<JSONObject> results, OutputStream out) throws IOException {
        if (results.isEmpty()) return;
        try {
            String context = JSON.toJSONString(results);
            if (context.length() > SUMMARY_CONTEXT_LIMIT) context = context.substring(0, SUMMARY_CONTEXT_LIMIT);
            JSONObject answer = aiClient.chat(
                    "你是个人生活信息整理助手。只能依据给定搜索结果回答；不要推测缺失信息，不要泄露原始ID。用一句话概括。",
                    "用户问题：用一句话概括这些搜索结果\n搜索结果：" + context);
            String content = answer == null ? null : answer.getString("content");
            if (content != null && !content.isBlank()) {
                IntentHandler.writeSse(out, "\n**小结**\n" + content.trim() + "\n");
            }
        } catch (Exception e) {
            logger.warn("AI搜索小结失败，不影响结果输出: {}", e.getMessage());
        }
    }

    /** “标题 · 摘要 · 日期”，过长时截断 */
    static String describe(JSONObject item) {
        StringBuilder text = new StringBuilder(cut(item.getString("title"), 60, "无标题"));
        String subtitle = item.getString("subtitle");
        if (subtitle != null && !subtitle.isBlank() && !subtitle.equals(item.getString("title"))) {
            text.append(" · ").append(cut(subtitle, 40, null));
        }
        String createdAt = item.getString("createdAt");
        if (createdAt != null && createdAt.length() >= 10) text.append(" · ").append(createdAt, 0, 10);
        return text.toString();
    }

    private static String cut(String value, int max, String fallback) {
        if (value == null || value.isBlank()) return fallback;
        String text = value.trim();
        return text.length() > max ? text.substring(0, max) + "…" : text;
    }

    private void reply(OutputStream out, String text) throws IOException {
        IntentHandler.writeSse(out, text);
        IntentHandler.writeSse(out, "[DONE]");
    }

    private static String text(String value) {
        return value == null || value.isBlank() || "null".equalsIgnoreCase(value) ? "" : value.trim();
    }
}
