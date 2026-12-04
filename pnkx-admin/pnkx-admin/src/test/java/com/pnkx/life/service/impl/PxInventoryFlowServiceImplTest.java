package com.pnkx.life.service.impl;

import com.pnkx.common.exception.ServiceException;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxInventoryFlow;
import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.domain.po.PxShoppingItem;
import com.pnkx.life.mapper.PxInventoryFlowMapper;
import com.pnkx.life.mapper.PxInventoryItemMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 库存由流水驱动：每条流水都在同一事务里把 current_stock 推到与流水合计一致。 */
class PxInventoryFlowServiceImplTest {
    private static final String OWNER = "1";

    PxInventoryItemMapper items = mock(PxInventoryItemMapper.class);
    PxInventoryFlowMapper flows = mock(PxInventoryFlowMapper.class);
    DataPermissionService permissions = mock(DataPermissionService.class);
    PxInventoryFlowServiceImpl service = new PxInventoryFlowServiceImpl();

    /** 内存里的库存项档案与流水合计，模拟数据库 */
    final Map<Long, PxInventoryItem> store = new LinkedHashMap<>();
    final Map<Long, BigDecimal> flowSums = new LinkedHashMap<>();
    final List<PxInventoryFlow> written = new ArrayList<>();
    long nextId = 100;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "pxInventoryFlowMapper", flows);
        ReflectionTestUtils.setField(service, "pxInventoryItemMapper", items);
        ReflectionTestUtils.setField(service, "dataPermissionService", permissions);
        when(permissions.canWrite(any(), eq("inventory"))).thenReturn(true);
        when(items.selectPxInventoryItemForUpdate(anyLong())).thenAnswer(invocation -> store.get(invocation.getArgument(0)));
        when(items.updateCurrentStock(anyLong(), any())).thenAnswer(invocation -> {
            PxInventoryItem item = store.get(invocation.<Long>getArgument(0));
            item.setCurrentStock(invocation.getArgument(1));
            return 1;
        });
        when(flows.sumQuantity(anyLong())).thenAnswer(invocation ->
                flowSums.getOrDefault(invocation.getArgument(0), BigDecimal.ZERO));
        when(flows.insertPxInventoryFlow(any())).thenAnswer(invocation -> {
            PxInventoryFlow flow = invocation.getArgument(0);
            written.add(flow);
            flowSums.merge(flow.getItemId(), flow.getQuantity(), BigDecimal::add);
            return 1;
        });
        when(items.insertPxInventoryItem(any())).thenAnswer(invocation -> {
            PxInventoryItem item = invocation.getArgument(0);
            item.setId(nextId++);
            store.put(item.getId(), item);
            flowSums.put(item.getId(), BigDecimal.ZERO);
            return 1;
        });
    }

    private static PxInventoryItem item(long id, String name, String unit, String stock) {
        PxInventoryItem item = new PxInventoryItem();
        item.setId(id);
        item.setName(name);
        item.setUnit(unit);
        item.setCurrentStock(new BigDecimal(stock));
        item.setLowStockThreshold(BigDecimal.ZERO);
        item.setStatus("0");
        item.setCreateBy(OWNER);
        return item;
    }

    private void given(PxInventoryItem item, String flowSum) {
        store.put(item.getId(), item);
        flowSums.put(item.getId(), new BigDecimal(flowSum));
    }

    private static PxInventoryFlow flow(long itemId, String type, String quantity) {
        PxInventoryFlow flow = new PxInventoryFlow();
        flow.setItemId(itemId);
        flow.setType(type);
        flow.setQuantity(quantity == null ? null : new BigDecimal(quantity));
        return flow;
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
    void purchaseAndUseKeepStockAndFlowSumConsistent() {
        given(item(5, "牛奶", "盒", "0"), "0");

        assertEquals(new BigDecimal("2.50"), service.insertPxInventoryFlow(flow(5, "purchase", "2.5")));
        assertEquals(new BigDecimal("2.50"), store.get(5L).getCurrentStock());
        assertEquals(new BigDecimal("2.50"), flowSums.get(5L));
        assertEquals("purchase", written.get(0).getType());
        assertEquals(new BigDecimal("2.50"), written.get(0).getQuantity());
        assertEquals("manual", written.get(0).getSourceType());
        assertNotNull(written.get(0).getFlowTime());

        // 用户手滑传了负数：取用恒为负、购入恒为正
        assertEquals(new BigDecimal("1.50"), service.insertPxInventoryFlow(flow(5, "use", "-1")));
        assertEquals(new BigDecimal("1.50"), store.get(5L).getCurrentStock());
        assertEquals(new BigDecimal("-1.00"), written.get(1).getQuantity());

        assertEquals("库存不足：当前 1.5，请求变动 -2", message(() -> service.insertPxInventoryFlow(flow(5, "use", "2"))));
        assertEquals(new BigDecimal("1.50"), store.get(5L).getCurrentStock());
        assertEquals(2, written.size());
    }

    @Test
    void adjustWritesTheDifferenceAgainstTheFlowSum() {
        given(item(5, "鸡蛋", "个", "3"), "3");

        assertEquals(new BigDecimal("5.00"), service.insertPxInventoryFlow(flow(5, "adjust", "5")));
        assertEquals(new BigDecimal("2.00"), written.get(0).getQuantity());
        assertEquals(new BigDecimal("5.00"), flowSums.get(5L));
        assertEquals("库存已经是 5，无需校正", message(() -> service.insertPxInventoryFlow(flow(5, "adjust", "5"))));

        assertEquals(new BigDecimal("0.00"), service.insertPxInventoryFlow(flow(5, "adjust", "0")));
        assertEquals(new BigDecimal("-5.00"), written.get(1).getQuantity());
        // 校正到比流水合计更少：不需要库存充足校验
        assertEquals("目标库存不能为负", message(() -> service.insertPxInventoryFlow(flow(5, "adjust", "-1"))));
    }

    @Test
    void invalidFlowsAreRejectedBeforeAnythingIsWritten() {
        given(item(5, "牛奶", "盒", "1"), "1");
        PxInventoryFlow noItem = flow(5, "purchase", "1");
        noItem.setItemId(null);
        assertEquals("缺少库存项ID", message(() -> service.insertPxInventoryFlow(noItem)));
        assertEquals("流水类型无效，仅支持 purchase/use/dispose/adjust", message(() -> service.insertPxInventoryFlow(flow(5, "steal", "1"))));
        assertEquals("变动数量不能为空", message(() -> service.insertPxInventoryFlow(flow(5, "purchase", null))));
        assertEquals("变动数量不能为0", message(() -> service.insertPxInventoryFlow(flow(5, "purchase", "0"))));
        assertEquals("数量过大，最多 8 位整数", message(() -> service.insertPxInventoryFlow(flow(5, "purchase", "123456789"))));
        assertEquals("库存项不存在或已被删除", message(() -> service.insertPxInventoryFlow(flow(9, "purchase", "1"))));
        when(permissions.canWrite(any(), eq("inventory"))).thenReturn(false);
        assertEquals("无权记录该物品的流水", message(() -> service.insertPxInventoryFlow(flow(5, "purchase", "1"))));
        assertTrue(written.isEmpty());
        assertEquals(new BigDecimal("1"), store.get(5L).getCurrentStock());
    }

    @Test
    void shoppingStockInMatchesByNameAndSkipsUnitMismatches() {
        given(item(5, "牛奶", "盒", "1"), "1");
        given(item(6, "鸡蛋", "个", "10"), "10");
        when(items.selectPxInventoryItemList(any())).thenReturn(List.of(store.get(5L), store.get(6L)));

        Map<String, Object> result = service.stockInFromShopping(OWNER, 77L, List.of(
                shopping(10, "牛奶", "2盒"),        // 命中：单位一致
                shopping(11, "鸡蛋", "500g"),       // 命中但单位对不上：不猜换算
                shopping(12, "面粉", "5袋"),        // 未命中：新建 + 首条流水
                shopping(13, "面包", "一袋"),       // 数量写不出数字：按 1 计
                shopping(14, "全角牛奶", "０盒")));  // 数量为 0：跳过

        assertEquals(3, result.get("stockedIn"));
        assertEquals(List.of("鸡蛋", "全角牛奶"), result.get("skipped"));
        assertEquals(new BigDecimal("3.00"), store.get(5L).getCurrentStock());
        PxInventoryItem flour = store.values().stream().filter(item -> "面粉".equals(item.getName())).findFirst().orElseThrow();
        assertEquals("袋", flour.getUnit());
        assertEquals(new BigDecimal("5.00"), flour.getCurrentStock());
        assertEquals(OWNER, flour.getCreateBy());
        assertEquals(new BigDecimal("1.00"), store.values().stream().filter(item -> "面包".equals(item.getName()))
                .findFirst().orElseThrow().getCurrentStock());
        for (PxInventoryFlow flow : written) {
            assertEquals("purchase", flow.getType());
            assertEquals("shopping_batch", flow.getSourceType());
            assertEquals(77L, flow.getSourceId());
        }
        assertEquals(3, written.size());
        // 重复名称按归一化名称匹配：全角、空格、大小写不敏感
        assertEquals(PxInventoryFlowServiceImpl.nameKey("牛 奶"), PxInventoryFlowServiceImpl.nameKey("牛奶"));
        assertEquals("milk", PxInventoryFlowServiceImpl.nameKey("Ｍilk "));
    }

    @Test
    void quantitiesAreParsedFromFreeText() {
        assertEquals(new BigDecimal("2.00"), PxInventoryFlowServiceImpl.parseQuantity("2盒").value());
        assertEquals("盒", PxInventoryFlowServiceImpl.parseQuantity("2盒").unit());
        assertEquals(new BigDecimal("500.00"), PxInventoryFlowServiceImpl.parseQuantity("500g").value());
        assertEquals("g", PxInventoryFlowServiceImpl.parseQuantity("500g").unit());
        assertEquals(new BigDecimal("1.50"), PxInventoryFlowServiceImpl.parseQuantity(" 1.5 袋 ").value());
        assertEquals("袋", PxInventoryFlowServiceImpl.parseQuantity(" 1.5 袋 ").unit());
        assertNull(PxInventoryFlowServiceImpl.parseQuantity("一袋").value());
        assertNull(PxInventoryFlowServiceImpl.parseQuantity("").value());
        assertNull(PxInventoryFlowServiceImpl.parseQuantity(null).value());
        // “1-2个”只认开头的数字，单位不乱猜
        assertEquals(new BigDecimal("1.00"), PxInventoryFlowServiceImpl.parseQuantity("1-2个").value());
        assertNull(PxInventoryFlowServiceImpl.parseQuantity("1-2个").unit());
        assertEquals("2", PxInventoryFlowServiceImpl.plain(new BigDecimal("2.00")));
        assertEquals("0.5", PxInventoryFlowServiceImpl.plain(new BigDecimal("0.50")));
    }

    @Test
    void itemArchiveValidatesNamesAndNeverCarriesStock() {
        PxInventoryServiceImpl archive = new PxInventoryServiceImpl();
        PxInventoryItemMapper mapper = mock(PxInventoryItemMapper.class);
        DataPermissionService permission = mock(DataPermissionService.class);
        ReflectionTestUtils.setField(archive, "pxInventoryItemMapper", mapper);
        ReflectionTestUtils.setField(archive, "dataPermissionService", permission);
        com.pnkx.life.service.IPxInventoryFlowService flowService = mock(com.pnkx.life.service.IPxInventoryFlowService.class);
        ReflectionTestUtils.setField(archive, "pxInventoryFlowService", flowService);
        ArgumentCaptor<PxInventoryItem> saved = ArgumentCaptor.forClass(PxInventoryItem.class);

        PxInventoryItem input = item(0, "  牛奶 ", " 盒 ", "999");
        input.setLowStockThreshold(new BigDecimal("-1"));
        when(mapper.insertPxInventoryItem(any())).thenAnswer(invocation -> {
            ((PxInventoryItem) invocation.getArgument(0)).setId(21L);
            return 1;
        });
        archive.insertPxInventoryItem(input);
        verify(mapper).insertPxInventoryItem(saved.capture());
        assertEquals("牛奶", saved.getValue().getName());
        assertEquals("盒", saved.getValue().getUnit());
        // 档案行先按 0 入库；填了初始库存就补一条盘点流水，库存始终由流水驱动
        assertEquals(0, BigDecimal.ZERO.compareTo(saved.getValue().getCurrentStock()));
        assertEquals(0, BigDecimal.ZERO.compareTo(saved.getValue().getLowStockThreshold()));
        assertEquals("0", saved.getValue().getStatus());
        ArgumentCaptor<PxInventoryFlow> initial = ArgumentCaptor.forClass(PxInventoryFlow.class);
        verify(flowService).insertPxInventoryFlow(initial.capture());
        assertEquals(21L, initial.getValue().getItemId());
        assertEquals("adjust", initial.getValue().getType());
        assertEquals(new BigDecimal("999"), initial.getValue().getQuantity());
        assertEquals("初始库存", initial.getValue().getRemark());

        // 没填初始库存：不写流水
        archive.insertPxInventoryItem(item(0, "面包", "袋", "0"));
        verify(flowService, times(1)).insertPxInventoryFlow(any());

        assertThrows(ServiceException.class, () -> archive.insertPxInventoryItem(item(0, " ", "盒", "0")));
        assertThrows(ServiceException.class, () -> archive.insertPxInventoryItem(item(0, "字".repeat(101), "盒", "0")));
        assertThrows(ServiceException.class, () -> archive.insertPxInventoryItem(item(0, "牛奶", "字".repeat(21), "0")));

        PxInventoryItem before = item(5, "牛奶", "盒", "3");
        when(mapper.selectPxInventoryItemById(5L)).thenReturn(before);
        when(permission.canWrite(OWNER, "inventory")).thenReturn(false);
        assertThrows(ServiceException.class, () -> archive.updatePxInventoryItem(item(5, "牛奶", "盒", "3")));
        assertThrows(ServiceException.class, () -> archive.deletePxInventoryItemByIds(new Long[]{5L}));
        when(permission.canWrite(OWNER, "inventory")).thenReturn(true);
        // 效期被改：提醒级别重置，按新效期重新分级
        PxInventoryItem changed = item(5, "牛奶", null, "3");
        changed.setExpiryDate(java.sql.Date.valueOf("2027-01-01"));
        when(mapper.updatePxInventoryItem(any())).thenReturn(1);
        archive.updatePxInventoryItem(changed);
        verify(mapper).updateRemindStage(5L, null);
    }

    private static PxShoppingItem shopping(long id, String name, String quantity) {
        PxShoppingItem item = new PxShoppingItem();
        item.setId(id);
        item.setName(name);
        item.setQuantity(quantity);
        return item;
    }
}
