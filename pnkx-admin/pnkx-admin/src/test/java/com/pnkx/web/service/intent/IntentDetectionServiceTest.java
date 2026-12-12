package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class IntentDetectionServiceTest {

    private AiClient aiClient;
    private IntentDetectionService intentDetectionService;
    private JSONObject aiResponse;

    private List<IntentHandler> handlers;

    @BeforeEach
    public void setUp() {
        intentDetectionService = new IntentDetectionService();
        aiClient = new AiClient() {
            @Override
            public JSONObject chat(String userInfo, String question) {
                return aiResponse;
            }
        };
        handlers = new ArrayList<>();
        handlers.add(new BookkeepingHandler());
        handlers.add(new TodoHandler());
        handlers.add(new NoteHandler());
    }

    @Test
    public void testDetectWithValidJson() {
        String json = "{\n" +
                "  \"intent\": \"bookkeeping\",\n" +
                "  \"confidence\": 0.95,\n" +
                "  \"reason\": \"Contains amount and category\",\n" +
                "  \"slots\": { \"money\": 21.0 }\n" +
                "}";
        aiResponse = new JSONObject().fluentPut("content", json);

        IntentDetectionResult result = intentDetectionService.detect(aiClient, handlers, "中午吃包子21元");

        assertEquals("bookkeeping", result.getIntent());
        assertEquals("ai", result.getSource());
        assertEquals(0, new BigDecimal("0.95").compareTo(result.getConfidence()));
        assertEquals(21.0, result.getSlots().getDouble("money"), 0.001);
        assertFalse(result.isLowConfidence());
    }

    @Test
    public void testDetectWithInvalidJsonKeywordFallback() {
        aiResponse = new JSONObject().fluentPut("content", "invalid json");

        IntentDetectionResult result = intentDetectionService.detect(aiClient, handlers, "提醒我明天开会");

        assertEquals("todo", result.getIntent());
        assertEquals("keyword", result.getSource());
        assertEquals(0, new BigDecimal("0.65").compareTo(result.getConfidence()));
        assertTrue(result.isLowConfidence()); // 写库类 0.65 < 0.72
    }

    @Test
    public void testDetectLowConfidence() {
        String json = "{\n" +
                "  \"intent\": \"bookkeeping\",\n" +
                "  \"confidence\": 0.5,\n" +
                "  \"reason\": \"Maybe bookkeeping\",\n" +
                "  \"slots\": {}\n" +
                "}";
        aiResponse = new JSONObject().fluentPut("content", json);

        IntentDetectionResult result = intentDetectionService.detect(aiClient, handlers, "帮我记一下");

        assertEquals("bookkeeping", result.getIntent());
        assertTrue(result.isLowConfidence());
    }

    @Test
    public void testNoteCreateIsWriteIntentForConfidenceGate() {
        String json = "{\n" +
                "  \"intent\": \"note\",\n" +
                "  \"confidence\": 0.65,\n" +
                "  \"reason\": \"Create note\",\n" +
                "  \"slots\": { \"action\": \"create\" }\n" +
                "}";
        aiResponse = new JSONObject().fluentPut("content", json);

        IntentDetectionResult result = intentDetectionService.detect(aiClient, handlers, "帮我记一条笔记");

        assertEquals("note", result.getIntent());
        assertTrue(result.isLowConfidence());
    }

    @Test
    public void testConfidenceIsClampedAndSlotsDefaultToObject() {
        String json = "{\n" +
                "  \"intent\": \"bookkeeping\",\n" +
                "  \"confidence\": 1.5,\n" +
                "  \"reason\": \"Too high\"\n" +
                "}";
        aiResponse = new JSONObject().fluentPut("content", json);

        IntentDetectionResult result = intentDetectionService.detect(aiClient, handlers, "午饭花了21元");

        assertEquals(BigDecimal.ONE, result.getConfidence());
        assertNotNull(result.getSlots());
    }

    @Test
    public void testDetectKeywordConflictFallbackToChat() {
        // "支出" (bookkeeping) and "记得" (todo) - both match once
        IntentDetectionResult result = intentDetectionService.detect(aiClient, handlers, "记得支出");
        
        assertEquals("chat", result.getIntent());
    }

    @Test
    public void testCommemorationKeywordFallback() {
        IntentDetectionResult result = intentDetectionService.detect(aiClient, handlers, "记录恋爱纪念日");
        assertEquals("commemoration_day", result.getIntent());
    }

    @Test
    public void testShoppingListKeywordFallback() {
        IntentDetectionResult result = intentDetectionService.detect(aiClient, handlers, "把鸡蛋加入购物清单");
        assertEquals("shopping_list", result.getIntent());
    }

    @Test
    public void testMealPlanKeywordFallback() {
        IntentDetectionResult result = intentDetectionService.detect(aiClient, handlers, "这周吃什么，安排膳食计划");
        assertEquals("meal_plan", result.getIntent());
    }

    @Test
    public void testMoreSpecificKeywordWinsATie() {
        // 「预算多少」同时命中 budget_manage 的「预算」与 life_catalog 的「预算多少」：更具体的胜出，原有路由不变
        IntentDetectionResult catalog = intentDetectionService.detect(aiClient, handlers, "预算多少");
        assertEquals("life_catalog", catalog.getIntent());
        assertEquals("keyword", catalog.getSource());

        IntentDetectionResult budget = intentDetectionService.detect(aiClient, handlers, "这个月预算还剩多少");
        assertEquals("budget_manage", budget.getIntent());
    }

    @Test
    public void testNewIntentsReachKeywordFallback() {
        assertEquals("reminder_manage", intentDetectionService.detect(aiClient, handlers, "每周提醒我倒垃圾").getIntent());
        assertEquals("family_inventory", intentDetectionService.detect(aiClient, handlers, "冰箱里还有几盒牛奶").getIntent());
        assertEquals("web_to_content", intentDetectionService.detect(aiClient, handlers, "把昨天收藏的那篇网页转笔记").getIntent());
        assertEquals("life_search", intentDetectionService.detect(aiClient, handlers, "帮我找一下写过丽江的日记").getIntent());
    }

    @Test
    public void testClippedPagesAreConvertedInsteadOfHittingTheRecipeShortcut() {
        for (String name : List.of("recipe", "web_to_content")) {
            handlers.add(new IntentHandler() {
                public String intentName() { return name; }
                public String promptDescription() { return name; }
                public boolean handle(String question, JSONObject intentData, java.io.OutputStream out) { return true; }
            });
        }
        // 给文字现场生成菜谱：仍直接判定，不调用模型
        aiResponse = null;
        IntentDetectionResult created = intentDetectionService.detect(aiClient, handlers, "帮我生成一道红烧肉菜谱");
        assertEquals("recipe", created.getIntent());
        assertEquals("keyword", created.getSource());

        // “收藏的网页整理成菜谱”：跳过捷径，由模型在 recipe 与 web_to_content 之间判断
        aiResponse = new JSONObject().fluentPut("content",
                "{\"intent\":\"web_to_content\",\"confidence\":0.9,\"reason\":\"r\",\"slots\":{\"action\":\"to_recipe\"}}");
        IntentDetectionResult converted = intentDetectionService.detect(aiClient, handlers, "把收藏的网页整理成菜谱");
        assertEquals("web_to_content", converted.getIntent());
        assertEquals("ai", converted.getSource());

        // 模型不可用时关键词兜底也能落到网页转换
        aiResponse = new JSONObject().fluentPut("content", "invalid json");
        assertEquals("web_to_content", intentDetectionService
                .detect(aiClient, handlers, "把昨天收藏的那篇下厨房菜谱转成菜谱库条目").getIntent());
    }

    @Test
    public void testReadingKeywordsDoNotStealBookkeepingOrSearch() {
        assertEquals("reading_manage", intentDetectionService.detect(aiClient, handlers, "记一句摘录到三体").getIntent());
        assertEquals("reading_manage", intentDetectionService.detect(aiClient, handlers, "看看我的书单").getIntent());
        assertEquals("bookkeeping", intentDetectionService.detect(aiClient, handlers, "买书花了45元").getIntent());
    }

    @Test
    public void testMixedIntentUsesWriteThresholdOnlyForWriteActions() {
        handlers.add(new BudgetManageHandler());
        String template = "{\n  \"intent\": \"budget_manage\",\n  \"confidence\": 0.65,\n  \"reason\": \"r\",\n  \"slots\": {\"action\": \"%s\"}\n}";
        aiResponse = new JSONObject().fluentPut("content", String.format(template, "query"));
        assertFalse(intentDetectionService.detect(aiClient, handlers, "预算还剩多少").isLowConfidence());
        // 同样的置信度，写库动作低于 0.72 需要用户确认意图
        aiResponse = new JSONObject().fluentPut("content", String.format(template, "set"));
        assertTrue(intentDetectionService.detect(aiClient, handlers, "把预算设为5000").isLowConfidence());
    }
}
