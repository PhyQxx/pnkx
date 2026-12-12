package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class IntentDetectionService {
    private static final Logger logger = LoggerFactory.getLogger(IntentDetectionService.class);

    /** 结构化意图路径与门控由 admin 装配；缺失或关闭时走原解析路径。 */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.pnkx.ai.structured.StructuredAiService structuredAiService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.pnkx.life.service.report.StructuredParseGate structuredParseGate;

    private static final Map<String, List<String>> KEYWORDS = Map.ofEntries(
            Map.entry("bookkeeping", List.of("花了", "消费", "支出", "收入", "微信", "支付宝", "元")),
            Map.entry("todo", List.of("提醒我", "待办", "明天", "后天", "记得")),
            Map.entry("diary_write", List.of("今天", "心情", "日记", "记录一下")),
            Map.entry("diary_analysis", List.of("日记分析", "心情趋势", "回顾日记")),
            Map.entry("analysis", List.of("消费分析", "本月花了", "账单", "花销")),
            Map.entry("commemoration_day", List.of("纪念日", "周年", "生日", "恋爱", "结婚", "在一起")),
            Map.entry("shopping_list", List.of("购物清单", "买东西", "超市", "买菜", "加入清单", "要买的")),
            Map.entry("assignment", List.of("转派", "分工记录", "谁负责", "负责人", "可转派成员")),
            Map.entry("calendar_query", List.of("日历安排", "日历查询", "查看日历", "时间冲突")),
            Map.entry("shopping_manage", List.of("认领", "释放认领", "家里已有", "已买到", "改为待购", "我来买", "查看购物清单")),
            Map.entry("meal_plan", List.of("膳食计划", "吃什么", "明天吃", "这周吃")),
            Map.entry("life_catalog", List.of("查订阅", "预算多少", "阅读计划", "查菜谱")),
            Map.entry("content_publish", List.of("转成博客", "博客草稿", "读书笔记", "发布日记", "发布笔记")),
            Map.entry("web_clip", List.of("http://", "https://", "www.", "收藏链接", "收藏网址", "剪藏")),
            Map.entry("budget_manage", List.of("预算", "额度", "超支")),
            Map.entry("bookkeeping_manage", List.of("改账", "删掉那笔账", "重复账单")),
            Map.entry("reminder_manage", List.of("每天提醒", "每周提醒", "周期提醒")),
            Map.entry("web_to_content", List.of("整理网页", "网页转笔记", "收藏的那篇", "已收藏的网页", "网页转菜谱", "转成菜谱库")),
            Map.entry("reading_manage", List.of("书单", "摘录", "读书进度")),
            Map.entry("family_inventory", List.of("库存", "冰箱里", "临期")),
            Map.entry("gift_plan", List.of("礼物", "送什么")),
            Map.entry("life_search", List.of("搜索", "找一下")),
            Map.entry("preference_save", List.of("帮我记住", "记住我喜欢", "记住我想", "记住我平时", "帮我记下"))
    );

    public String buildPrompt(List<IntentHandler> handlers) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一个意图分类器。根据用户输入，判断意图类型，并且提取关键信息（slots）。\n");
        sb.append("你必须严格只返回一个 JSON 对象，结构如下：\n");
        sb.append("{\n");
        sb.append("  \"intent\": \"意图名称\",\n");
        sb.append("  \"confidence\": 0.95,\n");
        sb.append("  \"reason\": \"判断理由\",\n");
        sb.append("  \"slots\": { \"key\": \"value\" }\n");
        sb.append("}\n\n");
        sb.append("可选意图列表：\n");
        for (IntentHandler handler : handlers) {
            sb.append("- ").append(handler.intentName()).append(": ").append(handler.promptDescription()).append("\n");
        }
        sb.append("- chat: 用户只是在进行普通聊天，没有明确的工具操作意图。\n\n");
        sb.append("约束：\n");
        sb.append("1. confidence 必须在 0 到 1 之间。\n");
        sb.append("2. slots 必须是对象，包含意图相关的参数。\n");
        sb.append("3. 如果不确定意图，请返回 chat，并将 confidence 设低。\n");
        sb.append("4. 查询已有购物商品、认领或改变采购状态使用 shopping_manage；新增要买的商品才使用 shopping_list。\n");
        sb.append("5. 查询分工、负责人、候选成员或转派使用assignment；按日期查看安排或检查冲突使用calendar_query。\n");
        sb.append("6. 新记一笔账使用bookkeeping；修改或删除已有账单、排查重复记账使用bookkeeping_manage；消费统计分析使用analysis；设置、查询、删除预算使用budget_manage。\n");
        sb.append("7. 收藏网页使用web_clip；把已收藏的网页整理成笔记、菜谱或书单条目使用web_to_content；把已有笔记、日记、阅读记录整理成博客使用content_publish；跨模块查找内容使用life_search。\n");
        sb.append("10. 给链接或一段文字现场生成菜谱使用recipe；把已经收藏的网页转成菜谱使用web_to_content。\n");
        sb.append("11. 添加书、改阅读状态、记录读到第几章、记读书摘录、查书单使用reading_manage；管理书单、读书摘录和阅读进度不要用life_search。\n");
        sb.append("8. 新建一次性待办使用todo；按每天、每周、每月重复的独立提醒使用reminder_manage。\n");
        sb.append("9. 查询订阅、阅读计划、菜谱或日历的汇总视图使用life_catalog；在全部模块里按关键词找内容使用life_search。\n");
        sb.append("只返回 JSON，不要任何解释文字。");
        return sb.toString();
    }

    /** 结构化意图识别：Schema 锁定 intent/slots；意图不在枚举内视为失败回退，不修复重试。 */
    private IntentDetectionResult detectStructured(List<IntentHandler> handlers, String question) {        if (structuredAiService == null || structuredParseGate == null) {
            return null;
        }
        String userId;
        try {
            userId = com.pnkx.common.utils.SecurityUtils.getUserId();
        } catch (Exception noAuth) {
            return null;
        }
        if (!structuredParseGate.structuredParseAllowed(userId)) {
            return null;
        }
        long start = System.currentTimeMillis();
        try {
            com.pnkx.ai.AiRequestContext context = com.pnkx.ai.AiRequestContext.create(
                    userId, null, "intent-" + java.util.UUID.randomUUID(), null,
                    java.time.Duration.ofSeconds(15));
            java.util.List<io.agentscope.core.message.Msg> messages = com.pnkx.ai.AiMessages.request(
                    buildPrompt(handlers), java.util.List.of(), "[意图识别]" + question);
            reactor.core.publisher.Mono<com.pnkx.life.service.report.IntentDecision> decisionMono =
                    structuredAiService.generate(
                            new com.pnkx.ai.structured.StructuredRequest(context, "intent.v1", messages),
                            com.pnkx.ai.security.AiExecutionPrincipal.forUser(
                                    Long.parseLong(userId), java.util.Set.of("structured")));
            com.pnkx.life.service.report.IntentDecision decision = decisionMono.block(context.remaining());
            logger.info("结构化意图识别完成 耗时: {}ms", System.currentTimeMillis() - start);
            if (decision == null || decision.getIntent() == null) {
                return null;
            }
            String intent = decision.getIntent();
            boolean validIntent = handlers.stream().anyMatch(h -> h.intentName().equals(intent))
                    || "chat".equals(intent);
            if (!validIntent) {
                return null;
            }
            // AI 返回 chat 时保留关键词二次校验，避免漏识别
            if ("chat".equals(intent)) {
                IntentDetectionResult keywordResult = detectByKeywords(question, null);
                if (!"chat".equals(keywordResult.getIntent()) && !"fallback".equals(keywordResult.getSource())) {
                    logger.info("关键词覆盖AI结果: ai=chat, keyword={}", keywordResult.getIntent());
                    return keywordResult;
                }
            }
            BigDecimal confidence;
            try {
                confidence = normalizeConfidence(new BigDecimal(decision.getConfidence()));
            } catch (Exception e) {
                confidence = BigDecimal.ZERO;
            }
            return IntentDetectionResult.builder()
                    .intent(intent)
                    .confidence(confidence)
                    .slots(decision.getSlots() != null ? new JSONObject(decision.getSlots()) : new JSONObject())
                    .reason(decision.getReason())
                    .source("ai")
                    .build();
        } catch (Exception e) {
            logger.warn("结构化意图识别未完成，回退原解析路径: {}", e.getMessage());
            return null;
        }
    }

    public IntentDetectionResult detect(AiClient aiClient, List<IntentHandler> handlers, String question) {
        if (handlers.stream().anyMatch(h -> "recipe".equals(h.intentName())) && isRecipeCreation(question)) {
            return IntentDetectionResult.builder().intent("recipe").confidence(BigDecimal.ONE)
                    .slots(new JSONObject()).reason("明确的菜谱生成请求").source("keyword").build();
        }
        // 结构化意图路径：受控 Schema 输出；失败或关闭回原解析路径，关键词兜底与低置信度回退保持不变。
        IntentDetectionResult structured = detectStructured(handlers, question);
        if (structured != null) {
            return structured;
        }
        long start = System.currentTimeMillis();
        String prompt = buildPrompt(handlers);
        String rawContent = null;
        try {
            JSONObject result = aiClient.chat(prompt, "[意图识别]" + question);
            logger.info("意图识别LLM调用完成 耗时: {}ms 问题: {}", System.currentTimeMillis() - start, question);
            if (result != null) {
                rawContent = result.getString("content");
                if (rawContent != null) {
                    JSONObject json = parseJson(rawContent);
                    if (json != null) {
                        String intent = json.getString("intent");
                        // 校验 intent 是否合法
                        boolean isValidIntent = handlers.stream().anyMatch(h -> h.intentName().equals(intent)) || "chat".equals(intent);
                        if (isValidIntent) {
                            // AI 返回 chat 时，用关键词二次校验，避免漏识别
                            if ("chat".equals(intent)) {
                                IntentDetectionResult keywordResult = detectByKeywords(question, rawContent);
                                if (!"chat".equals(keywordResult.getIntent()) && !"fallback".equals(keywordResult.getSource())) {
                                    logger.info("关键词覆盖AI结果: ai=chat, keyword={}, question={}", keywordResult.getIntent(), question);
                                    return keywordResult;
                                }
                            }
                            JSONObject slots = json.getJSONObject("slots");
                            return IntentDetectionResult.builder()
                                    .intent(intent)
                                    .confidence(normalizeConfidence(json.getBigDecimal("confidence")))
                                    .slots(slots != null ? slots : new JSONObject())
                                    .reason(json.getString("reason"))
                                    .source("ai")
                                    .rawContent(rawContent)
                                    .build();
                        }
                    }
                }
            }
        } catch (Exception e) {
            logger.error("AI意图识别异常: {}", e.getMessage());
        }

        // 关键词兜底
        return detectByKeywords(question, rawContent);
    }

    /** “把收藏的那篇整理成菜谱”说的是已剪藏的网页，归 web_to_content，不在这里直接判定 */
    private static final java.util.regex.Pattern CLIPPED = java.util.regex.Pattern.compile("收藏|剪藏");
    private static final java.util.regex.Pattern CREATE_VERBS =
            java.util.regex.Pattern.compile("生成|导入|保存|加入|添加|录入|创建|整理|收录");

    static boolean isRecipeCreation(String question) {
        return question != null && question.matches("(?s).*(菜谱|食谱).*")
                && CREATE_VERBS.matcher(question).find()
                && !CLIPPED.matcher(question).find();
    }

    private JSONObject parseJson(String content) {
        try {
            int start = content.indexOf('{');
            int end = content.lastIndexOf('}');
            if (start >= 0 && end > start) {
                return JSON.parseObject(content.substring(start, end + 1));
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private BigDecimal normalizeConfidence(BigDecimal confidence) {
        if (confidence == null) {
            return BigDecimal.ZERO;
        }
        if (confidence.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }
        if (confidence.compareTo(BigDecimal.ONE) > 0) {
            return BigDecimal.ONE;
        }
        return confidence;
    }

    private IntentDetectionResult detectByKeywords(String question, String rawContent) {
        String bestIntent = "chat";
        int maxMatches = 0;
        // 同分时命中关键词总长更长的意图更具体（如「预算多少」胜过「预算」），总长也相同才视为歧义
        int bestLength = 0;
        int matchCount = 0;

        for (Map.Entry<String, List<String>> entry : KEYWORDS.entrySet()) {
            int currentMatches = 0;
            int currentLength = 0;
            for (String keyword : entry.getValue()) {
                if (question.contains(keyword)) {
                    currentMatches++;
                    currentLength += keyword.length();
                }
            }
            if (currentMatches > maxMatches || (currentMatches == maxMatches && currentLength > bestLength)) {
                maxMatches = currentMatches;
                bestLength = currentLength;
                bestIntent = entry.getKey();
                matchCount = 1;
            } else if (currentMatches > 0 && currentMatches == maxMatches && currentLength == bestLength) {
                matchCount++;
            }
        }

        // 如果命中多个意图且匹配数相同，降级为 chat 避免误操作
        if (matchCount > 1) {
            bestIntent = "chat";
        }

        return IntentDetectionResult.builder()
                .intent(bestIntent)
                .confidence(new BigDecimal("0.65"))
                .slots(new JSONObject())
                .reason("关键词匹配兜底")
                .source(maxMatches > 0 ? "keyword" : "fallback")
                .rawContent(rawContent)
                .build();
    }
}
