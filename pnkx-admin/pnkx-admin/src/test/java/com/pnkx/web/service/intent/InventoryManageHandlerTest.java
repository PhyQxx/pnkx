package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.core.domain.entity.SysDictData;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.service.IPxInventoryService;
import com.pnkx.system.service.ISysDictTypeService;
import com.pnkx.web.service.operation.InventoryMutationTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InventoryManageHandlerTest {
    private static final String OWNER = "1";

    private final AiClient ai = mock(AiClient.class);
    private final IPxInventoryService service = mock(IPxInventoryService.class);
    private final InventoryMutationTool tool = mock(InventoryMutationTool.class);
    private final ISysDictTypeService dicts = mock(ISysDictTypeService.class);
    private final LocalIntentPlanService plans = mock(LocalIntentPlanService.class);
    private final AiPendingActionService pending = mock(AiPendingActionService.class);
    private final InventoryManageHandler handler = new InventoryManageHandler();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(handler, "aiClient", ai);
        ReflectionTestUtils.setField(handler, "inventoryService", service);
        ReflectionTestUtils.setField(handler, "inventories", tool);
        ReflectionTestUtils.setField(handler, "dictTypeService", dicts);
        ReflectionTestUtils.setField(handler, "localPlans", plans);
        ReflectionTestUtils.setField(handler, "pendingActionService", pending);
        doAnswer(invocation -> {
            ((JSONObject) invocation.getArgument(0)).put("operationPlanId", "plan-1");
            return null;
        }).when(plans).prepare(any(), anyString(), anyString());
        when(dicts.selectDictDataByType("px_inventory_category"))
                .thenReturn(List.of(dict("食材", "1"), dict("饮品", "3"), dict("日用品", "5")));
        when(dicts.selectDictDataByType("px_inventory_location"))
                .thenReturn(List.of(dict("冰箱", "1"), dict("橱柜", "3")));
    }

    private static SysDictData dict(String label, String value) {
        SysDictData data = new SysDictData();
        data.setDictLabel(label);
        data.setDictValue(value);
        return data;
    }

    private String handle(String json) throws IOException {
        when(ai.chat(anyString(), anyString())).thenReturn(new JSONObject().fluentPut("content", json));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(OWNER);
            assertTrue(handler.handle("问题", new JSONObject().fluentPut("requestId", "req-1"), out));
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static PxInventoryItem item(long id, String name, String unit, String stock, String threshold) {
        PxInventoryItem item = new PxInventoryItem();
        item.setId(id);
        item.setName(name);
        item.setUnit(unit);
        item.setCurrentStock(new BigDecimal(stock));
        item.setLowStockThreshold(new BigDecimal(threshold));
        item.setStatus("0");
        item.setCreateBy(OWNER);
        return item;
    }

    /** 最近一次为该工具生成的草稿 */
    private JSONObject lastDraft(String code, String title) {
        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans, atLeastOnce()).prepare(draft.capture(), eq(code), eq(title));
        verify(pending, atLeastOnce()).save(eq("req-1"), eq("family_inventory"), any());
        List<JSONObject> drafts = draft.getAllValues();
        return drafts.get(drafts.size() - 1);
    }

    @Test
    void queryListsMatchesWithStockLocationAndExpiry() throws IOException {
        PxInventoryItem milk = item(12, "牛奶", "盒", "1", "2");
        milk.setLocation("1");
        milk.setCategory("3");
        milk.setExpiryDate(java.sql.Date.valueOf(LocalDate.now().plusDays(16)));
        PxInventoryItem yogurt = item(13, "酸奶", "盒", "5", "0");
        when(service.selectPxInventoryItemList(any(PxInventoryItem.class))).thenReturn(List.of(milk, yogurt));

        String output = handle("{\"action\":\"query\",\"name\":\"牛奶\"}");

        assertTrue(output.contains("**库存查询**（2 项）"));
        assertTrue(output.contains("- #12 牛奶 · 1 盒 · 冰箱 · 饮品 · " + LocalDate.now().plusDays(16) + " 到期（剩 16 天） · 低库存"));
        assertTrue(output.contains("- #13 酸奶 · 5 盒"));
        ArgumentCaptor<PxInventoryItem> query = ArgumentCaptor.forClass(PxInventoryItem.class);
        verify(service).selectPxInventoryItemList(query.capture());
        assertEquals("牛奶", query.getValue().getKeyword());
        assertEquals(false, query.getValue().getParams().get("scopeAll"));
        verifyNoInteractions(plans);

        when(service.selectPxInventoryItemList(any(PxInventoryItem.class))).thenReturn(List.of());
        assertTrue(handle("{\"action\":\"query\",\"name\":\"啤酒\"}").contains("库存里没有找到「啤酒」"));
    }

    @Test
    void queryWithoutANameGivesTheOverviewAndLowStockList() throws IOException {
        Map<String, Object> overview = new HashMap<>();
        overview.put("totalCount", 12);
        overview.put("expiring30Count", 2);
        overview.put("expiredCount", 1);
        overview.put("lowStockCount", 1);
        when(service.selectOverview(any(PxInventoryItem.class))).thenReturn(overview);
        when(service.selectPxInventoryItemList(any(PxInventoryItem.class))).thenReturn(List.of(item(12, "牛奶", "盒", "1", "2")));

        String output = handle("{\"action\":\"query\"}");

        assertTrue(output.contains("**家庭库存概览**"));
        assertTrue(output.contains("- 共 12 项，30 天内到期 2 项，已过期 1 项，低库存 1 项"));
        assertTrue(output.contains("**低库存**"));
        assertTrue(output.contains("- #12 牛奶 · 1 盒 · 低库存"));
        ArgumentCaptor<PxInventoryItem> low = ArgumentCaptor.forClass(PxInventoryItem.class);
        verify(service).selectPxInventoryItemList(low.capture());
        assertEquals("low", low.getValue().getExpiryFlag());
    }

    @Test
    void listExpiryShowsExpiredFirstThenTheNextThirtyDays() throws IOException {
        when(service.selectPxInventoryItemList(any(PxInventoryItem.class)))
                .thenReturn(List.of(item(1, "过期酸奶", "盒", "1", "0")))
                .thenReturn(List.of(item(2, "牛奶", "盒", "3", "0"), item(3, "面包", "袋", "1", "0")));

        String output = handle("{\"action\":\"list_expiry\"}");

        assertTrue(output.contains("已过期（1）："));
        assertTrue(output.contains("- #1 过期酸奶 · 1 盒"));
        assertTrue(output.contains("30 天内到期（2）："));
        assertTrue(output.indexOf("已过期") < output.indexOf("30 天内到期"));
        ArgumentCaptor<PxInventoryItem> flags = ArgumentCaptor.forClass(PxInventoryItem.class);
        verify(service, times(2)).selectPxInventoryItemList(flags.capture());
        assertEquals(List.of("expired", "soon"),
                flags.getAllValues().stream().map(PxInventoryItem::getExpiryFlag).toList());

        when(service.selectPxInventoryItemList(any(PxInventoryItem.class))).thenReturn(List.of());
        assertTrue(handle("{\"action\":\"list_expiry\"}").contains("30 天内没有临期的库存"));
    }

    @Test
    void addStocksAnExistingItemOrCreatesOneWithDictionaryFields() throws IOException {
        when(tool.ownedItems(OWNER)).thenReturn(List.of(item(5, "牛奶", "盒", "3", "0")));

        String existing = handle("{\"action\":\"add\",\"name\":\"牛奶\",\"quantity\":\"2\"}");

        JSONObject draft = lastDraft("inventory.add", "登记入库");
        assertEquals(5L, draft.getLong("itemId"));
        assertEquals(new BigDecimal("2"), draft.getBigDecimal("quantity"));
        assertFalse(draft.containsKey("unit"));
        assertTrue(existing.contains("**库存草稿（确认后入库）**"));
        assertTrue(existing.contains("- 物品：牛奶\ndata:- 入库：2 盒\ndata:- 库存：3 盒 → 5 盒"));

        // 库存里没有：新建档案，品类 / 存放位置按字典标签换成字典值
        when(tool.ownedItems(OWNER)).thenReturn(List.of());
        String fresh = handle("{\"action\":\"add\",\"name\":\"面粉\",\"quantity\":\"5\",\"unit\":\"袋\","
                + "\"category\":\"食材\",\"location\":\"冰箱\",\"expiryDate\":\"2027-06-30\"}");

        JSONObject created = lastDraft("inventory.add", "登记入库");
        assertFalse(created.containsKey("itemId"));
        assertEquals("面粉", created.getString("name"));
        assertEquals("袋", created.getString("unit"));
        assertEquals("1", created.getString("category"));
        assertEquals("1", created.getString("location"));
        // 显示名随草稿保存，计划卡片不直接展示字典值
        assertEquals("食材", created.getString("categoryLabel"));
        assertEquals("冰箱", created.getString("locationLabel"));
        assertEquals("2027-06-30", created.getString("expiryDate"));
        assertTrue(fresh.contains("- 物品：面粉（新建）"));
        assertTrue(fresh.contains("- 入库：5 袋"));
        assertTrue(fresh.contains("- 存放：冰箱"));
        assertTrue(fresh.contains("- 保质期至：2027-06-30"));

        // 对不上字典的品类不猜：不写
        handle("{\"action\":\"add\",\"name\":\"酱油\",\"category\":\"神秘类别\"}");
        assertFalse(lastDraft("inventory.add", "登记入库").containsKey("category"));
        assertFalse(lastDraft("inventory.add", "登记入库").containsKey("categoryLabel"));
        // 没说数量按 1 计
        assertEquals(new BigDecimal("1"), lastDraft("inventory.add", "登记入库").getBigDecimal("quantity"));
        assertTrue(handle("{\"action\":\"add\"}").contains("请说明买了什么"));
    }

    @Test
    void useAsksToCorrectTheRecordWhenStockIsShort() throws IOException {
        when(tool.ownedItems(OWNER)).thenReturn(List.of(item(5, "牛奶", "盒", "1", "0")));

        String shortStock = handle("{\"action\":\"use\",\"name\":\"牛奶\",\"quantity\":2}");
        assertTrue(shortStock.contains("「牛奶」库存不足：当前 1 盒，取用 2 盒"));
        assertTrue(shortStock.contains("校正库存"));
        verifyNoInteractions(plans);

        String output = handle("{\"action\":\"use\",\"name\":\"牛奶\"}");
        JSONObject draft = lastDraft("inventory.use", "记录取用");
        assertEquals(5L, draft.getLong("itemId"));
        assertEquals(new BigDecimal("1"), draft.getBigDecimal("quantity"));
        assertTrue(output.contains("**库存草稿（确认后记录取用）**"));
        assertTrue(output.contains("- 取用：1 盒\ndata:- 库存：1 盒 → 0 盒"));

        when(tool.ownedItems(OWNER)).thenReturn(List.of());
        assertTrue(handle("{\"action\":\"use\",\"name\":\"啤酒\"}").contains("库存里还没有「啤酒」"));
        assertTrue(handle("{\"action\":\"use\",\"itemId\":99}").contains("库存项不存在或无权访问"));
    }

    @Test
    void adjustTargetsTheCountedQuantity() throws IOException {
        when(tool.ownedItems(OWNER)).thenReturn(List.of(item(5, "牛奶", "盒", "1", "0")));

        assertTrue(handle("{\"action\":\"adjust\",\"name\":\"牛奶\"}").contains("请说明清点后「牛奶」还剩多少"));
        assertTrue(handle("{\"action\":\"adjust\",\"name\":\"牛奶\",\"targetQuantity\":1}").contains("库存记录已经是 1 盒"));
        assertTrue(handle("{\"action\":\"adjust\",\"name\":\"牛奶\",\"targetQuantity\":-2}").contains("目标库存不能为负"));
        assertTrue(handle("{\"action\":\"adjust\",\"name\":\"牛奶\",\"targetQuantity\":\"几盒\"}").contains("数量请用数字表示"));
        verifyNoInteractions(plans);

        String output = handle("{\"action\":\"adjust\",\"name\":\"牛奶\",\"targetQuantity\":0}");
        JSONObject draft = lastDraft("inventory.adjust", "盘点校正");
        assertEquals(5L, draft.getLong("itemId"));
        assertEquals(new BigDecimal("0"), draft.getBigDecimal("targetQuantity"));
        assertTrue(output.contains("**库存草稿（确认后校正）**"));
        assertTrue(output.contains("- 库存：1 盒 → 0 盒"));
    }

    @Test
    void ambiguousNamesAreListedAndExactNamesWinOverPartialOnes() throws IOException {
        when(tool.ownedItems(OWNER)).thenReturn(List.of(item(5, "牛奶", "盒", "3", "0"), item(6, "牛奶", "瓶", "1", "0")));
        String several = handle("{\"action\":\"use\",\"name\":\"牛奶\",\"quantity\":1}");
        assertTrue(several.contains("库存里有多个同名的物品，请说明是哪一个："));
        assertTrue(several.contains("- #5 牛奶 · 3 盒"));
        assertTrue(several.contains("- #6 牛奶 · 1 瓶"));

        // “牛奶”能唯一匹配“纯牛奶”
        when(tool.ownedItems(OWNER)).thenReturn(List.of(item(7, "纯牛奶", "盒", "3", "0")));
        handle("{\"action\":\"use\",\"name\":\"牛奶\",\"quantity\":1}");
        assertEquals(7L, lastDraft("inventory.use", "记录取用").getLong("itemId"));
    }

    @Test
    void actionsOutsideTheToolAreAnsweredAndSlotsAreUsedAsFallback() throws IOException {
        assertTrue(handle("{\"action\":\"unsupported\"}").contains("往购物清单里加东西"));
        assertTrue(handle("{\"action\":\"steal\"}").contains("请说明具体要做什么"));
        assertTrue(handle("不是 JSON").contains("未能解析库存操作"));

        when(ai.chat(anyString(), anyString())).thenReturn(new JSONObject().fluentPut("content", "不是 JSON"));
        when(tool.ownedItems(OWNER)).thenReturn(List.of());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(OWNER);
            assertTrue(handler.handle("问题", new JSONObject().fluentPut("requestId", "req-1")
                    .fluentPut("action", "add").fluentPut("name", "鸡蛋").fluentPut("quantity", 6), out));
        }
        JSONObject draft = lastDraft("inventory.add", "登记入库");
        assertEquals("鸡蛋", draft.getString("name"));
        assertEquals(new BigDecimal("6"), draft.getBigDecimal("quantity"));
        verify(plans, times(1)).prepare(any(), anyString(), anyString());
    }

    @Test
    void promptDescriptionDeclaresSlotsAndBoundaries() {
        String description = new InventoryManageHandler().promptDescription();
        for (String action : List.of("add", "use", "adjust", "query", "list_expiry")) {
            assertTrue(description.contains(action), action);
        }
        assertTrue(description.contains("shopping_manage"));
        assertEquals("family_inventory", new InventoryManageHandler().intentName());
    }
}
