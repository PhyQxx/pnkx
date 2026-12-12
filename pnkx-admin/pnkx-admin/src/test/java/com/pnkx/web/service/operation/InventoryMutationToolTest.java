package com.pnkx.web.service.operation;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxInventoryFlow;
import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.service.IPxInventoryFlowService;
import com.pnkx.life.service.IPxInventoryService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InventoryMutationToolTest {
    private static final String OWNER = "1";
    private static final String ROW = "from px_inventory_item where id=?";

    JdbcTemplate db = mock(JdbcTemplate.class);
    IPxInventoryService items = mock(IPxInventoryService.class);
    IPxInventoryFlowService flows = mock(IPxInventoryFlowService.class);
    DataPermissionService permissions = mock(DataPermissionService.class);
    InventoryMutationTool tool = new InventoryMutationTool(db, items, flows, permissions);

    /** px_inventory_item 的一行 */
    private static Map<String, Object> row(long id, String owner, String stock) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("name", "牛奶");
        row.put("unit", "盒");
        row.put("category", "3");
        row.put("location", "1");
        row.put("expiry_date", java.sql.Date.valueOf("2026-12-20"));
        row.put("low_stock_threshold", new BigDecimal("1.00"));
        row.put("current_stock", new BigDecimal(stock));
        row.put("status", "0");
        row.put("remind_stage", null);
        row.put("low_stock_last_time", null);
        row.put("remark", null);
        row.put("del_flag", "0");
        row.put("create_by", owner);
        row.put("create_time", Timestamp.valueOf("2026-12-01 09:00:00"));
        row.put("update_by", "1");
        row.put("update_time", Timestamp.valueOf("2026-12-01 09:00:00"));
        return row;
    }

    private void stored(Map<String, Object> row) {
        when(db.queryForList(contains(ROW), any(Object[].class))).thenAnswer(invocation -> List.of(row));
    }

    private static PxInventoryItem item(long id, String name, String unit) {
        PxInventoryItem item = new PxInventoryItem();
        item.setId(id);
        item.setName(name);
        item.setUnit(unit);
        item.setStatus("0");
        return item;
    }

    private String message(Runnable action) {
        try {
            action.run();
        } catch (ServiceException e) {
            return e.getMessage();
        }
        return null;
    }

    private void allowWrite() {
        when(permissions.canWrite(eq(OWNER), eq("inventory"))).thenReturn(true);
    }

    @Test
    void addFindsAnExistingItemByNormalizedNameOrCreateANewOne() {
        when(items.selectOwnedItems(OWNER)).thenReturn(List.of(item(5, " 牛奶 ", "盒")));

        JSONObject input = new JSONObject().fluentPut("name", " 牛奶 ").fluentPut("quantity", 2);
        stored(row(5, OWNER, "3.00"));
        allowWrite();
        tool.validate("inventory.add", input, OWNER, false);
        // 归一化名称（去空格）命中有：入库到该条目，不重复建档
        assertEquals(5L, input.getLong("itemId"));
        assertEquals("牛奶", input.getString("name"));
        assertEquals(new BigDecimal("2.00"), input.getBigDecimal("quantity"));

        when(flows.insertPxInventoryFlow(any())).thenReturn(new BigDecimal("5.00"));
        JSONObject result = tool.run("inventory.add", input, "key-1", OWNER);
        ArgumentCaptor<PxInventoryFlow> flow = ArgumentCaptor.forClass(PxInventoryFlow.class);
        verify(flows).insertPxInventoryFlow(flow.capture());
        assertEquals(5L, flow.getValue().getItemId());
        assertEquals("purchase", flow.getValue().getType());
        assertEquals(new BigDecimal("2.00"), flow.getValue().getQuantity());
        assertEquals("ai", flow.getValue().getSourceType());
        assertEquals(OWNER, flow.getValue().getCreateBy());
        assertEquals("inventory", result.getString("sourceType"));
        assertEquals("add", result.getString("action"));
        assertEquals(false, result.getBoolean("created"));
        assertEquals(new BigDecimal("3.00"), result.getBigDecimal("beforeStock"));
        assertEquals(new BigDecimal("5.00"), result.getBigDecimal("afterStock"));
        assertNotNull(result.getString("afterHash"));

        // 没有同名库存项：新建档案再入库
        when(items.selectOwnedItems(OWNER)).thenReturn(List.of());
        JSONObject fresh = new JSONObject().fluentPut("name", "面粉").fluentPut("quantity", "5")
                .fluentPut("unit", "袋").fluentPut("category", "1").fluentPut("location", "3")
                .fluentPut("expiryDate", "2027-06-30").fluentPut("lowStockThreshold", 1);
        tool.validate("inventory.add", fresh, OWNER, false);
        assertFalse(fresh.containsKey("itemId"));
        doAnswer(invocation -> {
            ((PxInventoryItem) invocation.getArgument(0)).setId(9L);
            return 1;
        }).when(items).insertPxInventoryItem(any(PxInventoryItem.class));
        stored(row(9, OWNER, "0.00"));
        JSONObject created = tool.run("inventory.add", fresh, "key-2", OWNER);
        ArgumentCaptor<PxInventoryItem> saved = ArgumentCaptor.forClass(PxInventoryItem.class);
        verify(items).insertPxInventoryItem(saved.capture());
        assertEquals("面粉", saved.getValue().getName());
        assertEquals("袋", saved.getValue().getUnit());
        assertEquals("2027-06-30", saved.getValue().getExpiryDate().toString());
        assertEquals(OWNER, saved.getValue().getCreateBy());
        assertEquals(true, created.getBoolean("created"));
        assertEquals(9L, created.getLong("sourceId"));
        verify(flows, times(2)).insertPxInventoryFlow(any());
    }

    @Test
    void quantitiesAndNewItemFieldsAreValidated() {
        when(items.selectOwnedItems(OWNER)).thenReturn(List.of(item(5, "牛奶", "盒")));
        stored(row(5, OWNER, "3.00"));
        allowWrite();

        assertEquals("请说明物品名称", message(() -> tool.validate("inventory.add", new JSONObject(), OWNER, false)));
        assertEquals("数量请用数字表示", message(() -> tool.validate("inventory.add", new JSONObject().fluentPut("name", "牛奶").fluentPut("quantity", "两盒"), OWNER, false)));
        assertEquals("请说明数量", message(() -> tool.validate("inventory.add", new JSONObject().fluentPut("name", "牛奶"), OWNER, false)));
        assertEquals("数量必须大于0", message(() -> tool.validate("inventory.add", new JSONObject().fluentPut("name", "牛奶").fluentPut("quantity", 0), OWNER, false)));
        assertEquals("数量最多两位小数", message(() -> tool.validate("inventory.add", new JSONObject().fluentPut("name", "牛奶").fluentPut("quantity", "1.234"), OWNER, false)));
        assertEquals("数量过大", message(() -> tool.validate("inventory.add", new JSONObject().fluentPut("name", "牛奶").fluentPut("quantity", "123456789"), OWNER, false)));
        assertEquals("物品名称不能超过100字", message(() -> tool.validate("inventory.add", new JSONObject().fluentPut("name", "字".repeat(101)).fluentPut("quantity", 1), OWNER, false)));

        // 新建档案才校验档案字段
        when(items.selectOwnedItems(OWNER)).thenReturn(List.of());
        assertEquals("单位不能超过20字", message(() -> tool.validate("inventory.add", new JSONObject().fluentPut("name", "面粉").fluentPut("quantity", 1).fluentPut("unit", "字".repeat(21)), OWNER, false)));
        assertEquals("保质期格式应为 yyyy-MM-dd", message(() -> tool.validate("inventory.add", new JSONObject().fluentPut("name", "面粉").fluentPut("quantity", 1).fluentPut("expiryDate", "明年六月"), OWNER, false)));
        assertEquals("低库存阈值不能为负，最多两位小数", message(() -> tool.validate("inventory.add", new JSONObject().fluentPut("name", "面粉").fluentPut("quantity", 1).fluentPut("lowStockThreshold", -1), OWNER, false)));
        // 同名的不止一个：让用户说明
        when(items.selectOwnedItems(OWNER)).thenReturn(List.of(item(5, "牛奶", "盒"), item(6, "牛奶", "瓶")));
        assertEquals("有多个同名的库存项，请说明是哪一个", message(() -> tool.validate("inventory.add", new JSONObject().fluentPut("name", "牛奶").fluentPut("quantity", 1), OWNER, false)));
    }

    @Test
    void useNeedsEnoughStockAndAdjustTargetsTheNewStock() {
        stored(row(5, OWNER, "1.50"));
        allowWrite();
        assertEquals("请指定要操作的库存项", message(() -> tool.validate("inventory.use", new JSONObject().fluentPut("name", "牛奶").fluentPut("quantity", 1), OWNER, false)));
        JSONObject tooMuch = new JSONObject().fluentPut("itemId", 5).fluentPut("quantity", 2);
        assertEquals("库存不足：当前 1.5，取用 2", message(() -> tool.validate("inventory.use", tooMuch, OWNER, false)));
        JSONObject one = new JSONObject().fluentPut("itemId", 5).fluentPut("quantity", 1);
        tool.validate("inventory.use", one, OWNER, false);

        JSONObject same = new JSONObject().fluentPut("itemId", 5).fluentPut("targetQuantity", 1.5);
        assertEquals("库存已经是 1.5，无需校正", message(() -> tool.validate("inventory.adjust", same, OWNER, false)));
        assertEquals("请说明清点后的数量", message(() -> tool.validate("inventory.adjust", new JSONObject().fluentPut("itemId", 5), OWNER, false)));
        assertEquals("目标库存不能为负", message(() -> tool.validate("inventory.adjust", new JSONObject().fluentPut("itemId", 5).fluentPut("targetQuantity", -1), OWNER, false)));
        // 用完了：校正到 0 是合法的
        JSONObject empty = new JSONObject().fluentPut("itemId", 5).fluentPut("targetQuantity", 0);
        tool.validate("inventory.adjust", empty, OWNER, false);

        // use 记负数流水；adjust 记的是目标库存，差值由流水服务按合计计算
        when(flows.insertPxInventoryFlow(any())).thenReturn(new BigDecimal("0.50"), new BigDecimal("0.00"));
        JSONObject used = tool.run("inventory.use", one, "key-3", OWNER);
        JSONObject adjusted = tool.run("inventory.adjust", empty, "key-4", OWNER);
        ArgumentCaptor<PxInventoryFlow> all = ArgumentCaptor.forClass(PxInventoryFlow.class);
        verify(flows, times(2)).insertPxInventoryFlow(all.capture());
        assertEquals(new BigDecimal("-1.00"), all.getAllValues().get(0).getQuantity());
        assertEquals("use", all.getAllValues().get(0).getType());
        assertEquals(new BigDecimal("0.00"), all.getAllValues().get(1).getQuantity());
        assertEquals("adjust", all.getAllValues().get(1).getType());
        assertEquals(new BigDecimal("-1.00"), used.getBigDecimal("quantity"));
        assertEquals(new BigDecimal("1.50"), adjusted.getBigDecimal("beforeStock"));
    }

    @Test
    void ownershipAndItemStateAreChecked() {
        stored(row(5, OWNER, "3.00"));
        allowWrite();
        tool.validate("inventory.use", new JSONObject().fluentPut("itemId", 5).fluentPut("quantity", 1), OWNER, false);

        when(permissions.canWrite(eq(OWNER), eq("inventory"))).thenReturn(false);
        assertEquals("库存项不存在或无权访问", message(() -> tool.validate("inventory.use", new JSONObject().fluentPut("itemId", 5).fluentPut("quantity", 1), OWNER, true)));

        allowWrite();
        Map<String, Object> deleted = row(5, OWNER, "3.00");
        deleted.put("del_flag", "2");
        stored(deleted);
        assertEquals("库存项已不存在，请重新生成草稿", message(() -> tool.validate("inventory.use", new JSONObject().fluentPut("itemId", 5).fluentPut("quantity", 1), OWNER, true)));

        Map<String, Object> disabled = row(5, OWNER, "3.00");
        disabled.put("status", "1");
        stored(disabled);
        assertEquals("该库存项已停用", message(() -> tool.validate("inventory.use", new JSONObject().fluentPut("itemId", 5).fluentPut("quantity", 1), OWNER, true)));

        stored(row(5, "2", "3.00"));
        when(permissions.canWrite(eq("2"), eq("inventory"))).thenReturn(true);
        assertEquals("只能操作本人登记的库存", message(() -> tool.validate("inventory.use", new JSONObject().fluentPut("itemId", 5).fluentPut("quantity", 1), OWNER, true)));

        // 库存项不存在
        when(db.queryForList(contains(ROW), any(Object[].class))).thenReturn(List.of());
        assertEquals("库存项不存在或无权访问", message(() -> tool.validate("inventory.adjust", new JSONObject().fluentPut("itemId", 5).fluentPut("targetQuantity", 1), OWNER, false)));
    }

    @Test
    void compensationWritesReverseFlowsOrRemovesTheNewItem() {
        allowWrite();
        when(items.selectOwnedItems(OWNER)).thenReturn(List.of());
        doAnswer(invocation -> {
            ((PxInventoryItem) invocation.getArgument(0)).setId(9L);
            return 1;
        }).when(items).insertPxInventoryItem(any(PxInventoryItem.class));
        Map<String, Object> fresh = row(9, OWNER, "5.00");
        stored(fresh);
        when(flows.insertPxInventoryFlow(any())).thenReturn(new BigDecimal("5.00"));
        JSONObject created = new JSONObject().fluentPut("name", "面粉").fluentPut("quantity", 5);
        tool.validate("inventory.add", created, OWNER, false);
        JSONObject createdResult = tool.run("inventory.add", created, "key-5", OWNER);

        // 新建的库存项：撤销时连档案一起删（流水保留）
        when(items.deletePxInventoryItemByIds(any())).thenReturn(1);
        tool.checkCompensation("inventory", createdResult, OWNER, true);
        tool.compensate("inventory", createdResult, OWNER);
        verify(items).deletePxInventoryItemByIds(new Long[]{9L});

        // 入库到已有库存项：撤销写一条等量取用流水
        stored(row(5, OWNER, "5.00"));
        JSONObject added = new JSONObject().fluentPut("itemId", 5).fluentPut("quantity", 2);
        tool.validate("inventory.add", added, OWNER, false);
        JSONObject addedResult = tool.run("inventory.add", added, "key-6", OWNER);
        // 之后又有别的流水：不能覆盖
        stored(row(5, OWNER, "4.00"));
        assertEquals("库存此后又有变动，不能自动撤销，请在库存流水核对",
                message(() -> tool.checkCompensation("inventory", addedResult, OWNER, false)));
        // 提醒级别被每日扫描改写不算库存变动
        Map<String, Object> reminded = row(5, OWNER, "5.00");
        reminded.put("remind_stage", "d30");
        reminded.put("low_stock_last_time", new Date());
        reminded.put("update_time", new Date());
        stored(reminded);
        tool.checkCompensation("inventory", addedResult, OWNER, true);
        tool.compensate("inventory", addedResult, OWNER);

        // 取用：撤销写等量入库流水；校正：撤销回到校正前的库存
        JSONObject usedResult = new JSONObject().fluentPut("sourceType", "inventory").fluentPut("sourceId", 5L)
                .fluentPut("action", "use").fluentPut("quantity", new BigDecimal("-1.50"));
        JSONObject adjustedResult = new JSONObject().fluentPut("sourceType", "inventory").fluentPut("sourceId", 5L)
                .fluentPut("action", "adjust").fluentPut("beforeStock", new BigDecimal("3.00"));
        tool.compensate("inventory", usedResult, OWNER);
        tool.compensate("inventory", adjustedResult, OWNER);

        // 依次是：新建入库、已有入库、撤销入库、撤销取用、撤销校正
        ArgumentCaptor<PxInventoryFlow> all = ArgumentCaptor.forClass(PxInventoryFlow.class);
        verify(flows, times(5)).insertPxInventoryFlow(all.capture());
        List<PxInventoryFlow> reverse = all.getAllValues().subList(2, 4);
        assertEquals("use", reverse.get(0).getType());
        assertEquals(new BigDecimal("-2.00"), reverse.get(0).getQuantity());
        assertEquals("撤销入库", reverse.get(0).getRemark());
        assertEquals("purchase", reverse.get(1).getType());
        assertEquals(new BigDecimal("1.50"), reverse.get(1).getQuantity());
        assertEquals("撤销取用", reverse.get(1).getRemark());
        assertEquals("adjust", all.getAllValues().get(4).getType());
        assertEquals(new BigDecimal("3.00"), all.getAllValues().get(4).getQuantity());

        // 库存项已删除
        when(db.queryForList(contains(ROW), any(Object[].class))).thenReturn(List.of());
        assertEquals("库存项已不存在，无法撤销", message(() -> tool.checkCompensation("inventory", usedResult, OWNER, false)));
    }

    @Test
    void nameKeysIgnoreWidthSpacingAndCase() {
        assertEquals(InventoryMutationTool.nameKey("牛 奶"), InventoryMutationTool.nameKey("牛奶"));
        assertEquals("milk", InventoryMutationTool.nameKey("ＭILK"));
        assertEquals("", InventoryMutationTool.nameKey(null));
        assertEquals("2", InventoryMutationTool.plain(new BigDecimal("2.00")));
        assertFalse(tool.supports("book.create"));
        assertEquals("inventory", InventoryMutationTool.KIND);
    }
}
