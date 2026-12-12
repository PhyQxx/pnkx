package com.pnkx.web.service.operation;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.service.IPxBookkeepingRecordService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BookkeepingMutationToolTest {
    private static final String BY_ID = "from px_bookkeeping_record where id=?";
    private static final String OWNER = "1";

    JdbcTemplate db = mock(JdbcTemplate.class);
    IPxBookkeepingRecordService records = mock(IPxBookkeepingRecordService.class);
    BookkeepingMutationTool tool = new BookkeepingMutationTool(db, records);

    private static Map<String, Object> record(String owner, long type, String money, String remark, int delFlag) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 12L);
        row.put("account", 2L);
        row.put("other_account", null);
        row.put("type", type);
        row.put("pay_time", Timestamp.valueOf("2026-12-03 12:30:00"));
        row.put("money", new BigDecimal(money));
        row.put("remark", remark);
        row.put("images", null);
        row.put("del_flag", delFlag);
        row.put("client_uuid", "device-1");
        row.put("commemoration_day_id", null);
        row.put("create_by", owner);
        row.put("create_time", Timestamp.valueOf("2026-12-03 12:31:00"));
        row.put("update_by", "9");
        row.put("update_time", Timestamp.valueOf("2026-12-03 12:31:00"));
        return row;
    }

    private void stubRow(Map<String, Object> row) {
        when(db.queryForList(contains(BY_ID), any(Object[].class))).thenReturn(List.of(row));
    }

    private static JSONObject update(JSONObject changes) {
        JSONObject input = new JSONObject();
        input.put("recordId", 12L);
        input.put("changes", changes);
        return input;
    }

    private static JSONObject delete() {
        JSONObject input = new JSONObject();
        input.put("recordId", 12L);
        return input;
    }

    @Test
    void onlyTheOwnerMayTouchALiveRecord() {
        stubRow(record("2", 3L, "28.00", "午饭", 0));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.delete", delete(), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("money", "35")), OWNER, false));

        Map<String, Object> deleted = record(OWNER, 3L, "28.00", "午饭", 1);
        stubRow(deleted);
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.delete", delete(), OWNER, false));
        verifyNoInteractions(records);
    }

    @Test
    void recordChangedAfterPreviewIsRejected() {
        stubRow(record(OWNER, 3L, "28.00", "午饭", 0));
        JSONObject input = delete();
        tool.validate("bookkeeping.delete", input, OWNER, false);
        assertNotNull(input.getString("recordHash"));

        // 预览后备注被改了：执行时指纹不一致
        stubRow(record(OWNER, 3L, "28.00", "午饭 加蛋", 0));
        // 执行计划会先做这一步校验，不通过就不会调用删除
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.delete", input, OWNER, true));
        verify(records, never()).deletePxBookkeepingRecordById(anyLong());
    }

    @Test
    void updateOnlyAcceptsWhitelistedFields() {
        stubRow(record(OWNER, 3L, "28.00", "午饭", 0));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject()), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("images", "x")), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("createBy", "2")), OWNER, false));
    }

    @Test
    void updateValidatesEveryField() {
        stubRow(record(OWNER, 3L, "28.00", "午饭", 0));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("money", "0")), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("money", "28.005")), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("payTime", "2099-01-01 00:00:00")), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("payTime", "2026-13-01")), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("remark", "字".repeat(256))), OWNER, false));
        // 改成转账类型需要转入账户，AI 修改不支持
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("typeId", 0)), OWNER, false));

        // 只给日期的消费时间按当天零点接受
        assertDoesNotThrow(() -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("payTime", "2026-12-01")), OWNER, false));
    }

    @Test
    void categoryAndAccountMustBelongToTheOwner() {
        stubRow(record(OWNER, 3L, "28.00", "午饭", 0));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("typeId", 4L)), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("accountId", 8L)), OWNER, false));

        when(db.queryForList(contains("px_bookkeeping_classification"), any(Object[].class))).thenReturn(List.of(Map.of("id", 4L)));
        when(db.queryForList(contains("px_bookkeeping_account"), any(Object[].class))).thenReturn(List.of(Map.of("id", 8L)));
        assertDoesNotThrow(() -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("typeId", 4L).fluentPut("accountId", 8L)), OWNER, false));
    }

    @Test
    void transferRecordsCannotChangeCategory() {
        stubRow(record(OWNER, 0L, "100.00", "转账", 0));
        assertThrows(ServiceException.class, () -> tool.validate("bookkeeping.update", update(new JSONObject().fluentPut("typeId", 3L)), OWNER, false));
    }

    @Test
    void updateAppliesChangesAndCompensationRestoresOldValues() {
        when(db.queryForList(contains("px_bookkeeping_classification"), any(Object[].class))).thenReturn(List.of(Map.of("id", 4L)));
        // 库里的行在服务层修改成功后才变成新值
        AtomicReference<Map<String, Object>> currentRow = new AtomicReference<>(record(OWNER, 3L, "28.00", "午饭", 0));
        when(db.queryForList(contains(BY_ID), any(Object[].class))).thenAnswer(invocation -> List.of(currentRow.get()));
        Map<String, Object> after = record(OWNER, 4L, "35.00", "午饭", 0);
        when(records.updatePxBookkeepingRecord(any())).thenAnswer(invocation -> {
            currentRow.set(after);
            return 1;
        });
        JSONObject changes = new JSONObject().fluentPut("money", "35").fluentPut("typeId", 4L);
        JSONObject input = update(changes);
        tool.validate("bookkeeping.update", input, OWNER, false);
        JSONObject result = tool.run("bookkeeping.update", input, "plan:1", OWNER);

        ArgumentCaptor<PxBookkeepingRecord> saved = ArgumentCaptor.forClass(PxBookkeepingRecord.class);
        verify(records).updatePxBookkeepingRecord(saved.capture());
        assertEquals(12L, saved.getValue().getId());
        assertEquals(new BigDecimal("35.00"), saved.getValue().getMoney());
        assertEquals(4L, saved.getValue().getType());
        assertEquals("bookkeeping_mutation", result.getString("sourceType"));
        assertEquals("28.00", result.getJSONObject("before").getString("money"));
        assertEquals(3L, result.getJSONObject("before").getLong("typeId"));
        // 没改的字段不进快照，撤销时也不会被碰
        assertFalse(result.getJSONObject("before").containsKey("remark"));

        // 模拟结果落库后再读回
        JSONObject persisted = JSONObject.parseObject(result.toJSONString());
        tool.checkCompensation("bookkeeping_mutation", persisted, OWNER, true);
        tool.compensate("bookkeeping_mutation", persisted, OWNER);
        verify(records, times(2)).updatePxBookkeepingRecord(saved.capture());
        assertEquals(new BigDecimal("28.00"), saved.getValue().getMoney());
        assertEquals(3L, saved.getValue().getType());
        assertNull(saved.getValue().getRemark());
    }

    @Test
    void compensationRefusesToOverwriteLaterEdits() {
        stubRow(record(OWNER, 3L, "28.00", "午饭", 0));
        when(records.updatePxBookkeepingRecord(any())).thenReturn(1);
        JSONObject input = update(new JSONObject().fluentPut("remark", "午饭 加蛋"));
        tool.validate("bookkeeping.update", input, OWNER, false);
        JSONObject result = tool.run("bookkeeping.update", input, "plan:1", OWNER);

        Map<String, Object> edited = record(OWNER, 3L, "30.00", "午饭 加蛋", 0);
        stubRow(edited);
        assertThrows(ServiceException.class, () -> tool.checkCompensation("bookkeeping_mutation", result, OWNER, false));
    }

    @Test
    void deleteIsLogicalAndCompensationRestoresTheRow() {
        stubRow(record(OWNER, 3L, "28.00", "午饭", 0));
        when(records.deletePxBookkeepingRecordById(12L)).thenReturn(1);
        JSONObject result = tool.run("bookkeeping.delete", delete(), "plan:1", OWNER);
        assertEquals("delete", result.getString("action"));

        // 逻辑删除后原行仍在：内容未变才允许恢复
        Map<String, Object> deleted = record(OWNER, 3L, "28.00", "午饭", 1);
        stubRow(deleted);
        assertDoesNotThrow(() -> tool.checkCompensation("bookkeeping_mutation", result, OWNER, true));
        when(db.update(contains("del_flag=0"), eq(12L))).thenReturn(1);
        tool.compensate("bookkeeping_mutation", result, OWNER);
        verify(db).update(contains("del_flag=0"), eq(12L));
        verify(records, never()).updatePxBookkeepingRecord(any());
    }
}
