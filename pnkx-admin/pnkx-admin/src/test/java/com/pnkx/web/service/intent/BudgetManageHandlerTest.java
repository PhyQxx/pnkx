package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxBookkeepingBudget;
import com.pnkx.life.service.IPxBookkeepingBudgetService;
import com.pnkx.web.service.operation.BudgetMutationTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BudgetManageHandlerTest {
    private static final String OWNER = "1";

    private final AiClient ai = mock(AiClient.class);
    private final IPxBookkeepingBudgetService budgets = mock(IPxBookkeepingBudgetService.class);
    private final BudgetMutationTool tool = mock(BudgetMutationTool.class);
    private final LocalIntentPlanService plans = mock(LocalIntentPlanService.class);
    private final AiPendingActionService pending = mock(AiPendingActionService.class);
    private final BudgetManageHandler handler = new BudgetManageHandler();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(handler, "aiClient", ai);
        ReflectionTestUtils.setField(handler, "budgetService", budgets);
        ReflectionTestUtils.setField(handler, "budgets", tool);
        ReflectionTestUtils.setField(handler, "localPlans", plans);
        ReflectionTestUtils.setField(handler, "pendingActionService", pending);
        doAnswer(invocation -> {
            ((JSONObject) invocation.getArgument(0)).put("operationPlanId", "plan-1");
            return null;
        }).when(plans).prepare(any(), anyString(), anyString());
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

    private static PxBookkeepingBudget budget(long id, String name, String amount, String used, boolean exceeded) {
        PxBookkeepingBudget budget = new PxBookkeepingBudget();
        budget.setId(id);
        budget.setTypeId(id);
        budget.setTypeName(name);
        budget.setAmount(new BigDecimal(amount));
        budget.setUsed(new BigDecimal(used));
        budget.setRemaining(new BigDecimal(amount).subtract(new BigDecimal(used)));
        budget.setPercent(120);
        budget.setExceeded(exceeded);
        budget.setCreateBy(OWNER);
        return budget;
    }

    @Test
    void queryStreamsTheBudgetTableWithoutCreatingAPlan() throws IOException {
        when(budgets.getBudgetStatus("2026-12")).thenReturn(List.of(
                budget(3L, "餐饮", "1000.00", "1200.00", true),
                budget(0L, "总预算", "8000.00", "3000.00", false)));

        String output = handle("{\"action\":\"query\",\"month\":\"2026-12\"}");

        assertTrue(output.contains("2026-12 预算使用情况"));
        assertTrue(output.contains("| 餐饮 | 1000.00 | 1200.00 |"));
        assertTrue(output.contains("已超支：餐饮"));
        assertTrue(output.endsWith("data:[DONE]\n\n"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void queryDefaultsToTheCurrentMonth() throws IOException {
        when(budgets.getBudgetStatus(anyString())).thenReturn(List.of());

        String output = handle("{\"action\":\"query\"}");

        assertTrue(output.contains("还没有设置预算"));
        verify(budgets).getBudgetStatus(java.time.YearMonth.now().toString());
    }

    @Test
    void setAsksForTheCategoryWhenItCannotBeResolved() throws IOException {
        when(tool.expenseCategories(OWNER)).thenReturn(List.of(Map.of("id", 3L, "type_name", "餐饮")));

        String output = handle("{\"action\":\"set\",\"scope\":\"category\",\"category\":\"娱乐\",\"amount\":100}");

        assertTrue(output.contains("请说明要设置预算的分类"));
        assertTrue(output.contains("餐饮"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void setResolvesTheCategoryAndCreatesAPlan() throws IOException {
        when(tool.expenseCategories(OWNER)).thenReturn(List.of(Map.of("id", 3L, "type_name", "餐饮")));
        when(tool.currentAmount("2026-12", 3L, OWNER)).thenReturn("800.00");

        String output = handle("{\"action\":\"set\",\"scope\":\"category\",\"category\":\"餐饮\",\"amount\":\"1000\",\"month\":\"2026-12\"}");

        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("budget.set"), eq("设置预算"));
        assertEquals("2026-12", draft.getValue().getString("month"));
        assertEquals(3L, draft.getValue().getLong("typeId"));
        assertEquals("1000.00", draft.getValue().getString("amount"));
        verify(pending).save(eq("req-1"), eq("budget_manage"), any());
        assertTrue(output.contains("event: operation-plan"));
        assertTrue(output.contains("- 分类：餐饮"));
        assertTrue(output.contains("- 原金额：800.00 元"));
        assertTrue(output.contains("data:**预算草稿（确认后保存）"));
    }

    @Test
    void setWithoutACategoryMeansTheMonthlyTotal() throws IOException {
        when(tool.currentAmount(anyString(), eq(0L), eq(OWNER))).thenReturn(null);

        String output = handle("{\"action\":\"set\",\"scope\":\"total\",\"amount\":\"5000\"}");

        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("budget.set"), anyString());
        assertEquals(0L, draft.getValue().getLong("typeId"));
        assertEquals("总预算", draft.getValue().getString("typeName"));
        assertTrue(output.contains("未设置（将新建）"));
    }

    @Test
    void previewFailureIsReportedWithoutAPendingCard() throws IOException {
        doThrow(new ServiceException("预算金额已变化，请重新预览"))
                .when(plans).prepare(any(), anyString(), anyString());

        String output = handle("{\"action\":\"set\",\"scope\":\"total\",\"amount\":\"5000\"}");

        assertTrue(output.contains("预算金额已变化，请重新预览"));
        assertFalse(output.contains("PENDING_CONFIRM"));
        verifyNoInteractions(pending);
    }

    @Test
    void invalidAmountIsRejectedBeforeAnyPlan() throws IOException {
        String output = handle("{\"action\":\"set\",\"scope\":\"total\",\"amount\":\"0\"}");

        assertTrue(output.contains("预算金额必须大于 0"));
        verifyNoInteractions(plans, pending, tool);
    }

    @Test
    void deleteListsCandidatesInsteadOfGuessing() throws IOException {
        PxBookkeepingBudget total = budget(0L, "总预算", "8000.00", "0", false);
        PxBookkeepingBudget food = budget(3L, "餐饮", "1000.00", "0", false);
        when(budgets.listBudgets("2026-12")).thenReturn(List.of(total, food));

        String ambiguous = handle("{\"action\":\"delete\",\"month\":\"2026-12\"}");
        assertTrue(ambiguous.contains("有多条预算，请说明要删除哪一条"));
        verifyNoInteractions(plans);

        String totalOnly = handle("{\"action\":\"delete\",\"month\":\"2026-12\",\"scope\":\"total\"}");
        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("budget.delete"), eq("删除预算"));
        assertEquals(0L, draft.getValue().getLong("budgetId"));
        assertTrue(totalOnly.contains("确认后删除"));

        String none = handle("{\"action\":\"delete\",\"month\":\"2027-05\"}");
        assertTrue(none.contains("没有符合条件的预算"));
    }

    @Test
    void unexpectedFailureFallsBackToChat() throws IOException {
        when(ai.chat(anyString(), anyString())).thenThrow(new IllegalStateException("模型不可用"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(OWNER);
            assertFalse(handler.handle("问题", new JSONObject(), out));
        }
    }
}
