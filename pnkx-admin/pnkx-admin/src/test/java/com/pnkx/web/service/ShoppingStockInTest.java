package com.pnkx.web.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxShoppingItem;
import com.pnkx.life.domain.po.PxShoppingList;
import com.pnkx.life.mapper.PxShoppingItemMapper;
import com.pnkx.life.mapper.PxShoppingListMapper;
import com.pnkx.life.service.IPxInventoryFlowService;
import com.pnkx.life.service.impl.ShoppingActionService;
import com.pnkx.life.service.impl.ShoppingWorkflowService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 购物结算入库：请求体带 stockIn 时，在同一事务里把采购条目登记进家庭库存。 */
class ShoppingStockInTest {
    private static final String USER = "1";
    private static final String KEY = "abcdefghijklmnop";

    JdbcTemplate db = mock(JdbcTemplate.class);
    PxShoppingItemMapper items = mock(PxShoppingItemMapper.class);
    PxShoppingListMapper lists = mock(PxShoppingListMapper.class);
    DataPermissionService permissions = mock(DataPermissionService.class);
    IPxInventoryFlowService inventory = mock(IPxInventoryFlowService.class);
    ShoppingActionService service = new ShoppingActionService(db, items, lists, permissions, null, null, null);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "inventoryFlows", inventory);
        PxShoppingList list = new PxShoppingList();
        list.setId(1L);
        list.setCreateBy(USER);
        list.setDelFlag("0");
        when(lists.selectPxShoppingListById(1L)).thenReturn(list);
        when(permissions.canWrite(USER, "shopping")).thenReturn(true);
        when(items.selectPxShoppingItemById(10L)).thenReturn(purchased(10, "牛奶", "2盒"));
        when(items.selectPxShoppingItemById(11L)).thenReturn(purchased(11, "鸡蛋", "500g"));
        when(db.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(77L);
        when(inventory.stockInFromShopping(eq(USER), eq(77L), any())).thenReturn(Map.of("stockedIn", 1, "skipped", List.of()));
    }

    private static PxShoppingItem purchased(long id, String name, String quantity) {
        PxShoppingItem item = new PxShoppingItem();
        item.setId(id);
        item.setListId(1L);
        item.setName(name);
        item.setQuantity(quantity);
        item.setFulfillmentState("purchased");
        item.setDelFlag("0");
        return item;
    }

    private static JSONObject input(Object stockIn) {
        JSONObject input = new JSONObject();
        input.put("requestId", KEY);
        input.put("purchasedItemIds", List.of(10, 11));
        input.put("recordExpense", false);
        if (stockIn != null) input.put("stockIn", stockIn);
        return input;
    }

    private String message(Runnable action) {
        try {
            action.run();
        } catch (ServiceException e) {
            return e.getMessage();
        }
        return null;
    }

    @Test
    void checkedItemsAreStockedInUnderTheNewBatch() {
        JSONObject result = service.checkout(1L, input(List.of(10)), USER);

        assertEquals(77L, result.getLong("batchId"));
        assertNull(result.get("recordId"));
        assertEquals(1, result.getIntValue("stockedIn"));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PxShoppingItem>> selected = ArgumentCaptor.forClass(List.class);
        verify(inventory).stockInFromShopping(eq(USER), eq(77L), selected.capture());
        // 只入库勾选的条目（牛奶），不是全部采购条目
        assertEquals(1, selected.getValue().size());
        assertEquals("牛奶", selected.getValue().get(0).getName());
    }

    @Test
    void checkoutWithoutStockInNeverTouchesInventory() {
        JSONObject result = service.checkout(1L, input(null), USER);
        assertEquals(77L, result.getLong("batchId"));
        assertFalse(result.containsKey("stockedIn"));
        verifyNoInteractions(inventory);
    }

    @Test
    void onlyPurchasedItemsOfThisCheckoutCanBeStockedIn() {
        assertEquals("入库条目必须是本次结算的采购条目", message(() -> service.checkout(1L, input(List.of(99)), USER)));
        assertEquals("入库条目必须是本次结算的采购条目", message(() -> service.checkout(1L, input(List.of(10, 99)), USER)));
        assertEquals("入库条目无效", message(() -> service.checkout(1L, input(List.of("abc")), USER)));
        verifyNoInteractions(inventory);
    }

    @Test
    void stockInFailuresAbortTheWholeCheckout() {
        when(inventory.stockInFromShopping(eq(USER), eq(77L), any())).thenThrow(new ServiceException("库存项写入失败"));
        // 异常从事务方法抛出：批次与条目状态随之回滚（同记账联动的语义）
        assertEquals("库存项写入失败", message(() -> service.checkout(1L, input(List.of(10)), USER)));
        ReflectionTestUtils.setField(service, "inventoryFlows", null);
        assertEquals("库存服务不可用，无法入库", message(() -> service.checkout(1L, input(List.of(10)), USER)));
    }

    @Test
    void replayingTheSameRequestDoesNotStockInTwice() {
        JSONObject input = input(List.of(10));
        String hash = ShoppingWorkflowService.hash(1 + ":" + JSON.toJSONString(new TreeMap<>(input)));
        Map<String, Object> existing = new HashMap<>();
        existing.put("id", 77L);
        existing.put("record_id", null);
        existing.put("request_hash", hash);
        when(db.queryForList(contains("from px_shopping_batch"), any(Object[].class))).thenReturn(List.of(existing));

        JSONObject result = service.checkout(1L, input, USER);

        assertEquals(77L, result.getLong("batchId"));
        verifyNoInteractions(inventory);
    }
}
