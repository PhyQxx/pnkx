package com.pnkx.web.service.operation;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxBookkeepingBudget;
import com.pnkx.life.service.IPxBookkeepingBudgetService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BudgetMutationToolTest {
    private static final String BY_KEY = "month=? and type_id=?";
    private static final String BY_ID = "from px_bookkeeping_budget where id=?";
    private static final String OWNER = "1";

    JdbcTemplate db = mock(JdbcTemplate.class);
    IPxBookkeepingBudgetService budgets = mock(IPxBookkeepingBudgetService.class);
    DataPermissionService permissions = mock(DataPermissionService.class);
    BudgetMutationTool tool = new BudgetMutationTool(db, budgets, permissions);

    private static Map<String, Object> budget(long id, String month, long typeId, String amount, String owner) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("month", month);
        row.put("type_id", typeId);
        row.put("amount", new BigDecimal(amount));
        row.put("create_by", owner);
        row.put("del_flag", 0);
        row.put("update_by", "9");
        row.put("update_time", Timestamp.valueOf("2026-12-01 10:00:00"));
        return row;
    }

    private void stubRows(String fragment, List<Map<String, Object>> rows) {
        when(db.queryForList(contains(fragment), any(Object[].class))).thenReturn(rows);
    }

    private static JSONObject set(String month, long typeId, String amount) {
        JSONObject input = new JSONObject();
        input.put("month", month);
        input.put("typeId", typeId);
        input.put("amount", amount);
        return input;
    }

    private static JSONObject delete() {
        JSONObject input = new JSONObject();
        input.put("month", "2026-12");
        input.put("typeId", 0L);
        input.put("budgetId", 7L);
        return input;
    }

    @Test
    void amountMustBePositiveWithAtMostTwoDecimals() {
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", set("2026-12", 0L, "0"), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", set("2026-12", 0L, "-5"), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", set("2026-12", 0L, "100.005"), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", set("2026-12", 0L, "abc"), OWNER, false));
        // 超出 DECIMAL(12,2)
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", set("2026-12", 0L, "10000000000"), OWNER, false));

        JSONObject valid = set("2026-12", 0L, "5000.5");
        stubRows(BY_KEY, List.of());
        tool.validate("budget.set", valid, OWNER, false);
        assertEquals("5000.50", valid.getString("amount"));
    }

    @Test
    void monthMustBeACalendarMonth() {
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", set("2026-13", 0L, "100"), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", set("2026/12", 0L, "100"), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("budget.delete", delete().fluentPut("month", "202612"), OWNER, false));
    }

    @Test
    void categoryBudgetRequiresAnOwnedExpenseCategory() {
        stubRows("px_bookkeeping_classification", List.of());
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", set("2026-12", 3L, "100"), OWNER, false));
        stubRows("px_bookkeeping_classification", List.of(Map.of("id", 3L)));
        assertDoesNotThrow(() -> tool.validate("budget.set", set("2026-12", 3L, "100"), OWNER, false));
        // 负数分类编号无效
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", set("2026-12", -1L, "100"), OWNER, false));
    }

    @Test
    void existingAmountIsBoundAtPreviewAndChangeRejectsExecution() {
        stubRows(BY_KEY, List.of(budget(7L, "2026-12", 0L, "1000.00", OWNER)));
        JSONObject input = set("2026-12", 0L, "2000");
        tool.validate("budget.set", input, OWNER, false);
        assertEquals("1000.00", input.getString("expectedAmount"));

        stubRows(BY_KEY, List.of(budget(7L, "2026-12", 0L, "1500.00", OWNER)));
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", input, OWNER, true));

        // 预览时还没有这行预算，执行前被别人建出来了：同样拒绝
        JSONObject fresh = set("2027-01", 0L, "200");
        stubRows(BY_KEY, List.of());
        tool.validate("budget.set", fresh, OWNER, false);
        stubRows(BY_KEY, List.of(budget(9L, "2026-12", 5L, "1.00", OWNER)));
        assertThrows(ServiceException.class, () -> tool.validate("budget.set", fresh, OWNER, true));
    }

    @Test
    void deleteRequiresWritePermissionAndALiveBudget() {
        when(permissions.canWrite("2", "budget")).thenReturn(false);
        stubRows(BY_ID, List.of(budget(7L, "2026-12", 0L, "1000.00", "2")));
        assertThrows(ServiceException.class, () -> tool.validate("budget.delete", delete(), OWNER, false));

        Map<String, Object> gone = budget(7L, "2026-12", 0L, "1000.00", OWNER);
        gone.put("del_flag", 1);
        stubRows(BY_ID, List.of(gone));
        assertThrows(ServiceException.class, () -> tool.validate("budget.delete", delete(), OWNER, false));

        // 指定的月份 / 分类与这行预算不一致也不执行
        stubRows(BY_ID, List.of(budget(7L, "2026-12", 3L, "1000.00", OWNER)));
        assertThrows(ServiceException.class, () -> tool.validate("budget.delete", delete(), OWNER, false));
        verify(budgets, never()).deleteBudget(anyLong());
    }

    @Test
    void newBudgetIsSavedForTheOwnerWithoutPreviousAmount() {
        stubRows(BY_KEY, List.of());
        when(budgets.saveBudget(any())).thenAnswer(invocation -> {
            ((PxBookkeepingBudget) invocation.getArgument(0)).setId(5L);
            return 1;
        });
        stubRows(BY_ID, List.of(budget(5L, "2026-12", 0L, "2000.00", OWNER)));

        JSONObject result = tool.run("budget.set", set("2026-12", 0L, "2000"), "plan:1", OWNER);

        ArgumentCaptor<PxBookkeepingBudget> saved = ArgumentCaptor.forClass(PxBookkeepingBudget.class);
        verify(budgets).saveBudget(saved.capture());
        assertEquals(OWNER, saved.getValue().getCreateBy());
        assertEquals("2026-12", saved.getValue().getMonth());
        assertEquals(0L, saved.getValue().getTypeId());
        assertEquals(new BigDecimal("2000.00"), saved.getValue().getAmount());
        assertEquals("budget", result.getString("sourceType"));
        assertEquals(5L, result.getLong("sourceId"));
        assertNull(result.get("beforeAmount"));
    }

    @Test
    void compensationOfCreatedBudgetRemovesIt() {
        when(permissions.canWrite(OWNER, "budget")).thenReturn(true);
        stubRows(BY_KEY, List.of());
        when(budgets.saveBudget(any())).thenAnswer(invocation -> {
            ((PxBookkeepingBudget) invocation.getArgument(0)).setId(5L);
            return 1;
        });
        stubRows(BY_ID, List.of(budget(5L, "2026-12", 0L, "2000.00", OWNER)));
        when(budgets.deleteBudget(5L)).thenReturn(1);
        JSONObject result = tool.run("budget.set", set("2026-12", 0L, "2000"), "plan:1", OWNER);

        tool.checkCompensation("budget", result, OWNER, false);
        tool.compensate("budget", result, OWNER);

        verify(budgets).deleteBudget(5L);
        assertFalse(tool.supportsCompensation("note"));
    }

    @Test
    void compensationOfUpdatedBudgetRestoresThePreviousAmount() {
        when(permissions.canWrite(OWNER, "budget")).thenReturn(true);
        when(budgets.saveBudget(any())).thenAnswer(invocation -> {
            ((PxBookkeepingBudget) invocation.getArgument(0)).setId(7L);
            return 1;
        });
        stubRows(BY_KEY, List.of(budget(7L, "2026-12", 0L, "1000.00", OWNER)));
        stubRows(BY_ID, List.of(budget(7L, "2026-12", 0L, "2000.00", OWNER)));
        JSONObject result = tool.run("budget.set", set("2026-12", 0L, "2000"), "plan:1", OWNER);
        assertEquals("1000.00", result.getString("beforeAmount"));

        tool.checkCompensation("budget", result, OWNER, true);
        tool.compensate("budget", result, OWNER);

        ArgumentCaptor<PxBookkeepingBudget> saved = ArgumentCaptor.forClass(PxBookkeepingBudget.class);
        verify(budgets, times(2)).saveBudget(saved.capture());
        assertEquals(new BigDecimal("1000.00"), saved.getAllValues().get(1).getAmount());
        assertEquals(OWNER, saved.getAllValues().get(1).getCreateBy());
    }

    @Test
    void compensationRefusesToOverwriteLaterEdits() {
        when(permissions.canWrite(OWNER, "budget")).thenReturn(true);
        when(budgets.saveBudget(any())).thenAnswer(invocation -> {
            ((PxBookkeepingBudget) invocation.getArgument(0)).setId(7L);
            return 1;
        });
        stubRows(BY_KEY, List.of(budget(7L, "2026-12", 0L, "1000.00", OWNER)));
        stubRows(BY_ID, List.of(budget(7L, "2026-12", 0L, "2000.00", OWNER)));
        JSONObject result = tool.run("budget.set", set("2026-12", 0L, "2000"), "plan:1", OWNER);

        // 执行后又在页面上改成了 3000
        stubRows(BY_ID, List.of(budget(7L, "2026-12", 0L, "3000.00", OWNER)));
        assertThrows(ServiceException.class, () -> tool.checkCompensation("budget", result, OWNER, false));
        // 更新人 / 更新时间不算业务变化
        Map<String, Object> touched = budget(7L, "2026-12", 0L, "2000.00", OWNER);
        touched.put("update_by", "someone");
        touched.put("update_time", Timestamp.valueOf("2027-01-01 00:00:00"));
        stubRows(BY_ID, List.of(touched));
        assertDoesNotThrow(() -> tool.checkCompensation("budget", result, OWNER, false));
    }

    @Test
    void deleteIsLogicalAndCompensationRestoresTheRow() {
        when(permissions.canWrite(OWNER, "budget")).thenReturn(true);
        when(budgets.deleteBudget(7L)).thenReturn(1);
        stubRows(BY_ID, List.of(budget(7L, "2026-12", 0L, "1000.00", OWNER)));
        JSONObject result = tool.run("budget.delete", delete(), "plan:1", OWNER);
        assertEquals("delete", result.getString("action"));
        assertEquals("1000.00", result.getJSONObject("before").getString("amount"));

        // 删除只是置 del_flag：其余内容不变时允许撤销
        Map<String, Object> deleted = budget(7L, "2026-12", 0L, "1000.00", OWNER);
        deleted.put("del_flag", 1);
        deleted.put("update_time", Timestamp.valueOf("2026-12-04 12:00:00"));
        stubRows(BY_ID, List.of(deleted));
        assertDoesNotThrow(() -> tool.checkCompensation("budget", result, OWNER, false));
        when(db.update(contains("del_flag=0"), eq(7L))).thenReturn(1);
        tool.compensate("budget", result, OWNER);
        verify(db).update(contains("del_flag=0"), eq(7L));
    }
}
