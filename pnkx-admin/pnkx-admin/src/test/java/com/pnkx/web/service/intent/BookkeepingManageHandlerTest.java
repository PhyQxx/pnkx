package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxBookkeepingClassification;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.service.IPxBookkeepingRecordService;
import com.pnkx.life.service.impl.BookkeepingDuplicates;
import com.pnkx.web.service.operation.BookkeepingMutationTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BookkeepingManageHandlerTest {
    private static final String OWNER = "1";

    private final AiClient ai = mock(AiClient.class);
    private final IPxBookkeepingRecordService records = mock(IPxBookkeepingRecordService.class);
    private final BookkeepingMutationTool tool = mock(BookkeepingMutationTool.class);
    private final LocalIntentPlanService plans = mock(LocalIntentPlanService.class);
    private final AiPendingActionService pending = mock(AiPendingActionService.class);
    private final BookkeepingManageHandler handler = new BookkeepingManageHandler();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(handler, "aiClient", ai);
        ReflectionTestUtils.setField(handler, "recordService", records);
        ReflectionTestUtils.setField(handler, "bookkeepings", tool);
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

    private static PxBookkeepingRecord record(long id, String owner, String time, String money, String category, String remark) {
        PxBookkeepingRecord record = new PxBookkeepingRecord();
        record.setId(id);
        record.setCreateBy(owner);
        record.setPayTime(Timestamp.valueOf(LocalDateTime.parse(time)));
        record.setMoney(new BigDecimal(money));
        PxBookkeepingClassification classification = new PxBookkeepingClassification();
        classification.setId(3L);
        classification.setTypeName(category);
        record.setTypeObject(classification);
        record.setType(3L);
        record.setRemark(remark);
        return record;
    }

    @Test
    void duplicatesListsGroupsAndNeverPlansADelete() throws IOException {
        when(records.findDuplicateRecords(any())).thenReturn(List.of(new BookkeepingDuplicates.Group("同日同金额", List.of(
                record(12, OWNER, "2026-11-03T12:30:00", "28.00", "餐饮", "午饭"),
                record(15, OWNER, "2026-11-03T12:31:00", "28.00", "餐饮", "午饭")))));

        String output = handle("{\"action\":\"duplicates\",\"beginDate\":\"2026-11-01\",\"endDate\":\"2026-11-30\"}");

        assertTrue(output.contains("共发现 1 组疑点"));
        assertTrue(output.contains("**第 1 组**（同日同金额）"));
        assertTrue(output.contains("#12 2026-11-03 12:30:00 · 28.00 元 · 餐饮 · 午饭"));
        assertTrue(output.contains("#15 2026-11-03 12:31:00"));
        assertTrue(output.contains("确认前不会删除任何账单"));
        verifyNoInteractions(plans, pending);
        ArgumentCaptor<PxBookkeepingRecord> scope = ArgumentCaptor.forClass(PxBookkeepingRecord.class);
        verify(records).findDuplicateRecords(scope.capture());
        assertEquals(OWNER, scope.getValue().getCreateBy());
        assertEquals("2026-11-01", scope.getValue().getParams().get("beginTime"));
        assertEquals("2026-11-30", scope.getValue().getParams().get("endTime"));
    }

    @Test
    void noDuplicatesIsReportedPlainly() throws IOException {
        when(records.findDuplicateRecords(any())).thenReturn(List.of());

        assertTrue(handle("{\"action\":\"duplicates\"}").contains("没有发现疑似重复的账单"));
    }

    @Test
    void updateWithoutFieldsShowsTheCurrentRecord() throws IOException {
        when(records.selectPxBookkeepingRecordById(12L))
                .thenReturn(record(12, OWNER, "2026-12-03T12:30:00", "28.00", "餐饮", "午饭"));

        String output = handle("{\"action\":\"update\",\"recordId\":12}");

        assertTrue(output.contains("**账单当前内容**"));
        assertTrue(output.contains("请说明要修改哪一项"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void updateBuildsADraftWithOnlyTheChangedFields() throws IOException {
        when(records.selectPxBookkeepingRecordById(12L))
                .thenReturn(record(12, OWNER, "2026-12-03T12:30:00", "28.00", "餐饮", "午饭"));
        when(tool.classificationOptions(OWNER)).thenReturn(List.of(Map.of("id", 5L, "type_name", "交通")));

        String output = handle("{\"action\":\"update\",\"recordId\":12,\"money\":28,\"newMoney\":\"35\",\"newCategory\":\"交通\"}");

        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("bookkeeping.update"), eq("修改账单"));
        assertEquals(12L, draft.getValue().getLong("recordId"));
        JSONObject changes = draft.getValue().getJSONObject("changes");
        assertEquals("35.00", changes.getString("money"));
        assertEquals(5L, changes.getLong("typeId"));
        // 定位用的旧金额、旧分类不能被当成要改的字段
        assertEquals(2, changes.size());
        assertTrue(output.contains("金额：28.00 元 → 35.00 元"));
        assertTrue(output.contains("分类：餐饮 → 交通"));
        assertTrue(output.contains("PENDING_CONFIRM"));
    }

    @Test
    void updateOfSomeoneElsesRecordIsRefused() throws IOException {
        when(records.selectPxBookkeepingRecordById(12L))
                .thenReturn(record(12, "2", "2026-12-03T12:30:00", "28.00", "餐饮", "午饭"));

        String output = handle("{\"action\":\"update\",\"recordId\":12,\"newMoney\":\"35\"}");

        assertTrue(output.contains("账单不存在或无权访问"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void unresolvableNewCategoryIsAskedNotGuessed() throws IOException {
        when(records.selectPxBookkeepingRecordById(12L))
                .thenReturn(record(12, OWNER, "2026-12-03T12:30:00", "28.00", "餐饮", "午饭"));
        when(tool.classificationOptions(OWNER)).thenReturn(List.of(Map.of("id", 5L, "type_name", "交通")));

        String output = handle("{\"action\":\"update\",\"recordId\":12,\"newCategory\":\"娱乐\"}");

        assertTrue(output.contains("没有找到唯一匹配的分类“娱乐”"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void deleteLocatesASingleCandidateByDateAndAmount() throws IOException {
        String yesterday = LocalDate.now().minusDays(1).toString();
        when(records.selectOwnedPxBookkeepingRecords(any()))
                .thenReturn(List.of(record(12, OWNER, yesterday + "T12:30:00", "28.00", "餐饮", "午饭")));

        String output = handle("{\"action\":\"delete\",\"beginDate\":\"" + yesterday + "\",\"endDate\":\"" + yesterday + "\",\"money\":28}");

        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("bookkeeping.delete"), eq("删除账单"));
        assertEquals(12L, draft.getValue().getLong("recordId"));
        assertTrue(output.contains("确认后删除"));
    }

    @Test
    void severalCandidatesAreListedInsteadOfPickingOne() throws IOException {
        when(records.selectOwnedPxBookkeepingRecords(any())).thenReturn(List.of(
                record(12, OWNER, "2026-12-03T12:30:00", "28.00", "餐饮", "午饭"),
                record(15, OWNER, "2026-12-03T18:30:00", "28.00", "餐饮", "晚饭")));

        String output = handle("{\"action\":\"delete\",\"money\":28}");
        String moneyChanged = handle("{\"action\":\"update\",\"money\":30,\"newMoney\":\"35\"}");

        assertTrue(output.contains("找到 2 笔符合条件的账单"));
        assertTrue(output.contains("#12 ") && output.contains("#15 "));
        assertFalse(output.contains("PENDING_CONFIRM"));
        // 金额对不上的账单不再匹配
        assertTrue(moneyChanged.contains("没有找到符合条件的账单"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void creatingANewRecordIsRoutedBackToBookkeeping() throws IOException {
        assertTrue(handle("{\"action\":\"unsupported\"}").contains("新增记账"));
        verifyNoInteractions(plans, pending, records);
    }

    @Test
    void datesAreValidatedBeforeQuerying() throws IOException {
        String output = handle("{\"action\":\"duplicates\",\"beginDate\":\"11月\"}");
        assertTrue(output.contains("日期格式应为 yyyy-MM-dd"));
        verify(records, never()).findDuplicateRecords(any());
    }

    @Test
    void descriptionSurvivesRecordsWithoutJoinedNames() throws IOException {
        PxBookkeepingRecord bare = new PxBookkeepingRecord();
        bare.setId(9L);
        bare.setCreateBy(OWNER);
        bare.setPayTime(new Date(0));
        bare.setMoney(new BigDecimal("5.00"));
        when(records.selectOwnedPxBookkeepingRecords(any())).thenReturn(List.of(bare));

        String output = handle("{\"action\":\"delete\"}");

        assertTrue(output.contains("#9 "));
        assertTrue(output.contains("未分类"));
    }
}
