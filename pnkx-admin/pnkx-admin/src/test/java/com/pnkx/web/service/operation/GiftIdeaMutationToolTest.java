package com.pnkx.web.service.operation;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxGiftIdea;
import com.pnkx.life.service.IPxGiftIdeaService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GiftIdeaMutationToolTest {
    private static final String OWNER = "1";
    private static final String IDEA_ROW = "from px_gift_idea where id=?";
    private static final String DAY_ROW = "from px_commemoration_day where id=?";
    private static final String RECORD_ROW = "from px_bookkeeping_record where id=?";

    JdbcTemplate db = mock(JdbcTemplate.class);
    IPxGiftIdeaService ideas = mock(IPxGiftIdeaService.class);
    DataPermissionService permissions = mock(DataPermissionService.class);
    GiftIdeaMutationTool tool = new GiftIdeaMutationTool(db, ideas, permissions);

    /** px_gift_idea 的一行 */
    private static Map<String, Object> row(long id, String owner, String status) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("name", "羊绒围巾");
        row.put("recipient", "妈妈");
        row.put("commemoration_id", 3L);
        row.put("occurrence_date", java.sql.Date.valueOf("2026-12-20"));
        row.put("budget_amount", new BigDecimal("300.00"));
        row.put("status", status);
        row.put("bookkeeping_record_id", null);
        row.put("remark", null);
        row.put("del_flag", "0");
        row.put("create_by", owner);
        row.put("create_time", Timestamp.valueOf("2026-12-01 09:00:00"));
        row.put("update_by", "1");
        row.put("update_time", Timestamp.valueOf("2026-12-01 09:00:00"));
        return row;
    }

    /** 每年重复的纪念日，日期落在 10 天后对应的月日 */
    private static Map<String, Object> annualDay(long id, String owner) {
        LocalDate anchor = LocalDate.now().plusDays(10);
        Map<String, Object> day = new LinkedHashMap<>();
        day.put("id", id);
        day.put("name", "妈妈生日");
        day.put("date", java.sql.Date.valueOf(LocalDate.of(2000, anchor.getMonth(), anchor.getDayOfMonth())));
        day.put("repeat", true);
        day.put("create_by", owner);
        return day;
    }

    private void storedIdea(Map<String, Object> row) {
        when(db.queryForList(contains(IDEA_ROW), any(Object[].class))).thenAnswer(invocation -> List.of(row));
    }

    private void storedDay(Map<String, Object> day) {
        when(db.queryForList(contains(DAY_ROW), any(Object[].class))).thenAnswer(invocation -> List.of(day));
    }

    private void storedRecord(String owner, boolean deleted) {
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("create_by", owner);
        record.put("del_flag", deleted);
        when(db.queryForList(contains(RECORD_ROW), any(Object[].class))).thenAnswer(invocation -> List.of(record));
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
    void createNormalizesFieldsAndInfersTheDateFromTheCommemoration() {
        storedDay(annualDay(3, OWNER));
        JSONObject input = new JSONObject().fluentPut("name", " 羊绒围巾 ").fluentPut("recipient", "妈妈")
                .fluentPut("commemorationId", 3).fluentPut("budgetAmount", "300").fluentPut("remark", " 冬天戴 ");

        tool.validate("gift.idea.create", input, OWNER, false);

        String occurrence = LocalDate.now().plusDays(10).toString();
        assertEquals("羊绒围巾", input.getString("name"));
        assertEquals(new BigDecimal("300.00"), input.getBigDecimal("budgetAmount"));
        assertEquals("冬天戴", input.getString("remark"));
        // 没说日期：按纪念日的下一次出现推算
        assertEquals(occurrence, input.getString("occurrenceDate"));

        when(ideas.insertPxGiftIdea(any())).thenAnswer(invocation -> {
            ((PxGiftIdea) invocation.getArgument(0)).setId(12L);
            return 1;
        });
        storedIdea(row(12, OWNER, "idea"));
        JSONObject result = tool.run("gift.idea.create", input, "key-1", OWNER);

        ArgumentCaptor<PxGiftIdea> saved = ArgumentCaptor.forClass(PxGiftIdea.class);
        verify(ideas).insertPxGiftIdea(saved.capture());
        assertEquals("羊绒围巾", saved.getValue().getName());
        assertEquals(3L, saved.getValue().getCommemorationId());
        assertEquals(occurrence, saved.getValue().getOccurrenceDate().toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString());
        assertEquals(new BigDecimal("300.00"), saved.getValue().getBudgetAmount());
        assertEquals("idea", saved.getValue().getStatus());
        assertEquals(OWNER, saved.getValue().getCreateBy());
        assertEquals("gift_idea", result.getString("sourceType"));
        assertEquals(12L, result.getLong("sourceId"));
        assertEquals("create", result.getString("action"));
        assertEquals(RowSnapshots.fingerprint(row(12, OWNER, "idea")), result.getString("afterHash"));
        assertFalse(input.containsKey("ideaHash"), "新建不绑定行指纹");
    }

    @Test
    void createRejectsBadNamesDatesBudgetsAndForeignCommemorations() {
        assertEquals("请说明想送什么", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("occurrenceDate", "2999-01-01"), OWNER, false)));
        assertEquals("礼物名称不能超过100字", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("name", "礼".repeat(101)).fluentPut("occurrenceDate", "2999-01-01"), OWNER, false)));
        assertEquals("送予对象不能超过50字", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("name", "围巾").fluentPut("recipient", "妈".repeat(51)).fluentPut("occurrenceDate", "2999-01-01"), OWNER, false)));
        assertEquals("请说明赠送日期", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("name", "围巾"), OWNER, false)));
        assertEquals("赠送日期 2020-01-01 已经过去了", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("name", "围巾").fluentPut("occurrenceDate", "2020-01-01"), OWNER, false)));
        assertEquals("赠送日期格式应为 yyyy-MM-dd", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("name", "围巾").fluentPut("occurrenceDate", "2026-13-01"), OWNER, false)));
        assertEquals("预算不能为负", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("name", "围巾").fluentPut("occurrenceDate", "2999-01-01").fluentPut("budgetAmount", -5), OWNER, false)));
        assertEquals("预算金额最多两位小数", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("name", "围巾").fluentPut("occurrenceDate", "2999-01-01").fluentPut("budgetAmount", "12.345"), OWNER, false)));

        // 纪念日必须是本人的；一次性纪念日日期已过时不再推算日期
        storedDay(annualDay(3, "2"));
        assertEquals("只能关联本人的纪念日", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("name", "围巾").fluentPut("commemorationId", 3), OWNER, false)));
        when(db.queryForList(contains(DAY_ROW), any(Object[].class))).thenReturn(List.of());
        assertEquals("纪念日不存在或无权访问", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("name", "围巾").fluentPut("commemorationId", 9), OWNER, false)));
        Map<String, Object> passed = annualDay(4, OWNER);
        passed.put("date", java.sql.Date.valueOf("2020-01-01"));
        passed.put("repeat", false);
        storedDay(passed);
        assertEquals("这个纪念日的日期已经过去了，请说明赠送日期", message(() -> tool.validate("gift.idea.create",
                new JSONObject().fluentPut("name", "围巾").fluentPut("commemorationId", 4), OWNER, false)));
        verifyNoInteractions(ideas);
    }

    @Test
    void statusOnlyMovesForwardAndChecksTheLinkedRecord() {
        storedIdea(row(12, OWNER, "idea"));
        assertEquals("礼物想法已经是「想法」状态", message(() -> tool.validate("gift.idea.status",
                new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "idea"), OWNER, false)));
        assertEquals("状态只能是已定、已购买或已送出", message(() -> tool.validate("gift.idea.status",
                new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "returned"), OWNER, false)));
        assertEquals("请指定要更新的礼物想法", message(() -> tool.validate("gift.idea.status",
                new JSONObject().fluentPut("status", "decided"), OWNER, false)));

        storedIdea(row(12, OWNER, "purchased"));
        assertEquals("礼物状态只能向后推进（想法 → 已定 → 已购买 → 已送出）", message(() -> tool.validate("gift.idea.status",
                new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "decided"), OWNER, false)));

        // 关联的账单必须存在、未删除且在可协作范围内
        when(db.queryForList(contains(RECORD_ROW), any(Object[].class))).thenReturn(List.of());
        assertEquals("账单不存在或无权访问", message(() -> tool.validate("gift.idea.status",
                new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "given").fluentPut("bookkeepingRecordId", 77), OWNER, false)));
        storedRecord(OWNER, true);
        assertEquals("账单不存在或无权访问", message(() -> tool.validate("gift.idea.status",
                new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "given").fluentPut("bookkeepingRecordId", 77), OWNER, false)));
        storedRecord("2", false);
        assertEquals("账单不存在或无权访问", message(() -> tool.validate("gift.idea.status",
                new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "given").fluentPut("bookkeepingRecordId", 77), OWNER, false)));
        when(permissions.canWrite("2", "bookkeeping")).thenReturn(true);

        JSONObject input = new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "given").fluentPut("bookkeepingRecordId", 77);
        tool.validate("gift.idea.status", input, OWNER, true);
        assertEquals(RowSnapshots.fingerprint(row(12, OWNER, "purchased")), input.getString("ideaHash"));

        // 已删除的、他人的想法都不能改
        Map<String, Object> removed = row(12, OWNER, "purchased");
        removed.put("del_flag", "2");
        storedIdea(removed);
        assertEquals("礼物想法已不存在，请重新生成草稿", message(() -> tool.validate("gift.idea.status",
                new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "given"), OWNER, false)));
        storedIdea(row(12, "2", "purchased"));
        assertEquals("只能操作本人的礼物想法", message(() -> tool.validate("gift.idea.status",
                new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "given"), OWNER, false)));
    }

    @Test
    void runUpdatesStatusAndCompensationRestoresThePreviousOne() {
        when(db.queryForList(contains(IDEA_ROW), any(Object[].class)))
                .thenReturn(List.of(row(12, OWNER, "idea")))
                .thenReturn(List.of(row(12, OWNER, "given")));
        when(ideas.updateStatus(12L, "given", 77L, OWNER)).thenReturn(1);

        JSONObject result = tool.run("gift.idea.status",
                new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "given").fluentPut("bookkeepingRecordId", 77),
                "key-1", OWNER);

        assertEquals("status", result.getString("action"));
        assertEquals("given", result.getString("status"));
        assertEquals("idea", result.getString("beforeStatus"));
        assertNull(result.getString("beforeRecordId"));
        assertEquals(RowSnapshots.fingerprint(row(12, OWNER, "given")), result.getString("afterHash"));
        assertTrue(tool.supportsCompensation("gift_idea"));
        assertFalse(tool.supportsCompensation("inventory"));

        // 想法此后又有变动：不能撤销
        Map<String, Object> edited = row(12, OWNER, "given");
        edited.put("budget_amount", new BigDecimal("500.00"));
        storedIdea(edited);
        assertEquals("礼物想法此后又有变动，不能自动撤销，请在礼物准备页面核对",
                message(() -> tool.checkCompensation("gift_idea", result, OWNER, true)));

        storedIdea(row(12, OWNER, "given"));
        tool.checkCompensation("gift_idea", result, OWNER, true);
        tool.compensate("gift_idea", result, OWNER);
        // 状态是单向流转的，恢复上一状态直接写回，不走 updateStatus
        verify(db).update(contains("update px_gift_idea"), eq("idea"), isNull(), eq(OWNER), eq(12L));
        verify(ideas, never()).deletePxGiftIdeaByIds(any());
    }

    @Test
    void createCompensationDeletesTheIdeaOnlyWhileItIsUnchanged() {
        when(db.queryForList(contains(IDEA_ROW), any(Object[].class))).thenReturn(List.of(row(12, OWNER, "idea")));
        when(ideas.insertPxGiftIdea(any())).thenAnswer(invocation -> {
            ((PxGiftIdea) invocation.getArgument(0)).setId(12L);
            return 1;
        });
        JSONObject result = tool.run("gift.idea.create",
                new JSONObject().fluentPut("name", "羊绒围巾").fluentPut("occurrenceDate", "2999-01-01"), "key-1", OWNER);
        assertEquals("create", result.getString("action"));

        tool.checkCompensation("gift_idea", result, OWNER, false);
        when(ideas.deletePxGiftIdeaByIds(any())).thenReturn(1);
        tool.compensate("gift_idea", result, OWNER);
        verify(ideas).deletePxGiftIdeaByIds(new Long[] {12L});

        Map<String, Object> moved = row(12, OWNER, "decided");
        storedIdea(moved);
        assertEquals("礼物想法此后又有变动，不能自动撤销，请在礼物准备页面核对",
                message(() -> tool.checkCompensation("gift_idea", result, OWNER, false)));
        when(db.queryForList(contains(IDEA_ROW), any(Object[].class))).thenReturn(List.of());
        assertEquals("礼物想法已不存在，无法撤销", message(() -> tool.checkCompensation("gift_idea", result, OWNER, false)));

        // 缺少撤销信息的状态结果不能撤销
        assertEquals("缺少撤销所需的信息，无法撤销", message(() -> tool.compensate("gift_idea",
                new JSONObject().fluentPut("sourceId", 12L).fluentPut("action", "status"), OWNER)));
    }

    @Test
    void runReportsSaveFailuresAndForeignIdeas() {
        JSONObject input = new JSONObject().fluentPut("ideaId", 12).fluentPut("status", "decided");
        when(ideas.insertPxGiftIdea(any())).thenReturn(0);
        assertEquals("礼物想法保存失败", message(() -> tool.run("gift.idea.create",
                new JSONObject().fluentPut("name", "围巾").fluentPut("occurrenceDate", "2999-01-01"), "key-1", OWNER)));

        when(db.queryForList(contains(IDEA_ROW), any(Object[].class))).thenReturn(List.of(row(12, OWNER, "idea")));
        when(ideas.updateStatus(12L, "decided", null, OWNER)).thenReturn(0);
        assertEquals("礼物状态更新失败", message(() -> tool.run("gift.idea.status", input, "key-1", OWNER)));

        Map<String, Object> foreign = row(12, "2", "idea");
        storedIdea(foreign);
        assertEquals("只能操作本人的礼物想法", message(() -> tool.run("gift.idea.status", input, "key-1", OWNER)));
        assertThrows(ServiceException.class, () -> tool.run("inventory.add", input, "key-1", OWNER));
    }
}
