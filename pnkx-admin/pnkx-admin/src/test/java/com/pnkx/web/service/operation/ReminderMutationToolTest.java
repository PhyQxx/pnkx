package com.pnkx.web.service.operation;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxLifeReminder;
import com.pnkx.life.mapper.PxLifeReminderMapper;
import com.pnkx.life.service.IPxLifeReminderService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReminderMutationToolTest {
    private static final String BY_ID = "from px_life_reminder where id=?";
    private static final String OWNER = "1";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    JdbcTemplate db = mock(JdbcTemplate.class);
    IPxLifeReminderService reminders = mock(IPxLifeReminderService.class);
    PxLifeReminderMapper mapper = mock(PxLifeReminderMapper.class);
    ReminderMutationTool tool = new ReminderMutationTool(db, reminders, mapper);

    private static Map<String, Object> row(String owner, String source, boolean enabled, int delFlag, LocalDateTime remindTime) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 31L);
        row.put("source_type", source);
        row.put("source_id", 0L);
        row.put("user_id", owner);
        row.put("remind_time", Timestamp.valueOf(remindTime));
        row.put("lead_minutes", 0);
        row.put("stage", "custom");
        row.put("repeat_type", "daily");
        row.put("repeat_interval", 1);
        row.put("repeat_days", null);
        row.put("title", "喝水");
        row.put("enabled", enabled ? 1 : 0);
        row.put("last_triggered_time", null);
        row.put("del_flag", String.valueOf(delFlag));
        row.put("create_by", owner);
        row.put("create_time", Timestamp.valueOf("2026-12-01 09:00:00"));
        row.put("update_by", "1");
        row.put("update_time", Timestamp.valueOf("2026-12-01 09:00:00"));
        return row;
    }

    private static Map<String, Object> live() {
        return row(OWNER, "custom", true, 0, LocalDateTime.now().plusHours(1).withSecond(0).withNano(0));
    }

    private AtomicReference<Map<String, Object>> stored(Map<String, Object> initial) {
        AtomicReference<Map<String, Object>> ref = new AtomicReference<>(initial);
        when(db.queryForList(contains(BY_ID), any(Object[].class))).thenAnswer(invocation -> List.of(ref.get()));
        return ref;
    }

    private static JSONObject create(String title, String remindTime, String repeatType, String days) {
        JSONObject input = new JSONObject();
        input.put("title", title);
        input.put("remindTime", remindTime);
        input.put("repeatType", repeatType);
        input.put("repeatInterval", 1);
        input.put("repeatDays", days);
        return input;
    }

    private static String future(int days) {
        return LocalDate.now().plusDays(days) + " 08:00:00";
    }

    private static JSONObject toggle(boolean enabled) {
        return new JSONObject().fluentPut("reminderId", 31L).fluentPut("enabled", enabled);
    }

    @Test
    void createRequiresATitleAFutureTimeAndAValidRule() {
        assertThrows(ServiceException.class, () -> tool.validate("reminder.create", create(" ", future(2), "daily", null), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.create", create("字".repeat(101), future(2), "none", null), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.create", create("喝水", null, "daily", null), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.create", create("喝水", "明天早上八点", "daily", null), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.create", create("喝水", future(2), "weekly", null), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.create", create("喝水", future(2), "none", "1"), OWNER, false));
        // 一次性提醒的时间必须在未来
        assertThrows(ServiceException.class, () -> tool.validate("reminder.create", create("喝水", "2020-01-01 08:00:00", "none", null), OWNER, false));

        JSONObject valid = create(" 喝水 ", future(2), null, null);
        tool.validate("reminder.create", valid, OWNER, false);
        assertEquals("喝水", valid.getString("title"));
        assertEquals("none", valid.getString("repeatType"));
        assertFalse(valid.containsKey("repeatDays"));
    }

    @Test
    void firstOccurrenceAlignsToTheSchedule() {
        LocalDate tuesday = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(TemporalAdjusters.next(DayOfWeek.TUESDAY));
        JSONObject input = create("跑步", tuesday + " 08:00:00", "weekly", "5, 1，3");
        tool.validate("reminder.create", input, OWNER, false);
        // 周二说起“每周一三五”：首个触发是周三，星期规范化为升序
        assertEquals(tuesday.plusDays(1) + " 08:00:00", input.getString("remindTime"));
        assertEquals("1,3,5", input.getString("repeatDays"));
    }

    @Test
    void justPassedStartIsToleratedOnlyForRepeatingRemindersAtExecution() {
        String past = LocalDateTime.now().minusMinutes(1).withSecond(0).withNano(0).format(TIME);
        assertThrows(ServiceException.class, () -> tool.validate("reminder.create", create("喝水", past, "none", null), OWNER, true));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.create", create("喝水", past, "daily", null), OWNER, false));
        assertDoesNotThrow(() -> tool.validate("reminder.create", create("喝水", past, "daily", null), OWNER, true));
    }

    @Test
    void createWritesACustomReminderAndCompensationRemovesIt() {
        AtomicReference<PxLifeReminder> inserted = new AtomicReference<>();
        when(reminders.insertPxLifeReminder(any())).thenAnswer(invocation -> {
            PxLifeReminder reminder = invocation.getArgument(0);
            reminder.setId(31L);
            inserted.set(reminder);
            return 1;
        });
        when(db.queryForList(contains(BY_ID), any(Object[].class))).thenReturn(List.of(live()));
        when(reminders.deletePxLifeReminderById(31L)).thenReturn(1);
        String time = future(2);

        JSONObject result = tool.run("reminder.create", create("喝水", time, "daily", null), "plan:1", OWNER);

        assertEquals("custom", inserted.get().getSourceType());
        assertEquals(0L, inserted.get().getSourceId());
        assertEquals(OWNER, inserted.get().getUserId());
        assertEquals(OWNER, inserted.get().getCreateBy());
        assertEquals(PxLifeReminder.STAGE_CUSTOM, inserted.get().getStage());
        assertTrue(inserted.get().getEnabled());
        assertEquals("喝水", inserted.get().getTitle());
        assertEquals("daily", inserted.get().getRepeatType());
        assertEquals("plan:plan:1", inserted.get().getClientUuid());
        assertEquals("create", result.getString("action"));
        assertEquals(time, result.getString("remindTime"));

        tool.checkCompensation("reminder", result, OWNER, false);
        tool.compensate("reminder", result, OWNER);
        verify(reminders).deletePxLifeReminderById(31L);
    }

    @Test
    void runRollsAJustPassedRepeatingStartForward() {
        stored(null);
        when(reminders.insertPxLifeReminder(any())).thenAnswer(invocation -> {
            ((PxLifeReminder) invocation.getArgument(0)).setId(31L);
            return 1;
        });
        when(db.queryForList(contains(BY_ID), any(Object[].class))).thenReturn(List.of(live()));
        LocalDateTime past = LocalDateTime.now().minusMinutes(1).withSecond(0).withNano(0);

        JSONObject result = tool.run("reminder.create", create("喝水", past.format(TIME), "daily", null), "plan:1", OWNER);

        assertEquals(past.plusDays(1).format(TIME), result.getString("remindTime"));
    }

    @Test
    void toggleAndDeleteOnlyTouchOwnedCustomReminders() {
        stored(row("2", "custom", true, 0, LocalDateTime.now()));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.toggle", toggle(false), OWNER, false));
        stored(row(OWNER, "todo", true, 0, LocalDateTime.now()));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.delete", new JSONObject().fluentPut("reminderId", 31L), OWNER, false));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.toggle", new JSONObject().fluentPut("reminderId", 31L), OWNER, false));
        verifyNoInteractions(reminders);
    }

    @Test
    void reminderChangedAfterPreviewIsRejected() {
        AtomicReference<Map<String, Object>> ref = stored(live());
        JSONObject input = toggle(false);
        tool.validate("reminder.toggle", input, OWNER, false);

        // 预览后这条提醒触发过（remind_time 滚动了一次）
        ref.set(row(OWNER, "custom", true, 0, LocalDateTime.now().plusDays(1)));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.toggle", input, OWNER, true));
        ref.set(row(OWNER, "custom", true, 1, LocalDateTime.now().plusHours(1)));
        assertThrows(ServiceException.class, () -> tool.validate("reminder.toggle", input, OWNER, true));
    }

    @Test
    void toggleRecordsThePreviousStateAndCompensationRestoresIt() {
        LocalDateTime remindTime = LocalDateTime.now().plusHours(1).withSecond(0).withNano(0);
        AtomicReference<Map<String, Object>> ref = stored(row(OWNER, "custom", true, 0, remindTime));
        // 服务层更新成功后，库里的行变成已暂停
        when(reminders.updatePxLifeReminder(any())).thenAnswer(invocation -> {
            ref.set(row(OWNER, "custom", false, 0, remindTime));
            return 1;
        });
        JSONObject input = toggle(false);
        tool.validate("reminder.toggle", input, OWNER, false);
        JSONObject result = tool.run("reminder.toggle", input, "plan:1", OWNER);

        ArgumentCaptor<PxLifeReminder> update = ArgumentCaptor.forClass(PxLifeReminder.class);
        verify(reminders).updatePxLifeReminder(update.capture());
        assertEquals(31L, update.getValue().getId());
        assertEquals(Boolean.FALSE, update.getValue().getEnabled());
        assertEquals(OWNER, update.getValue().getUpdateBy());
        assertTrue(result.getJSONObject("before").getBooleanValue("enabled"));

        JSONObject persisted = JSONObject.parseObject(result.toJSONString());
        tool.checkCompensation("reminder", persisted, OWNER, true);
        tool.compensate("reminder", persisted, OWNER);
        verify(reminders, times(2)).updatePxLifeReminder(update.capture());
        assertEquals(Boolean.TRUE, update.getValue().getEnabled());
    }

    @Test
    void deleteCompensationRestoresTheRow() {
        AtomicReference<Map<String, Object>> ref = stored(live());
        when(reminders.deletePxLifeReminderById(31L)).thenAnswer(invocation -> {
            ref.set(row(OWNER, "custom", true, 1, LocalDateTime.now()));
            return 1;
        });
        JSONObject input = new JSONObject().fluentPut("reminderId", 31L);
        tool.validate("reminder.delete", input, OWNER, false);
        JSONObject result = tool.run("reminder.delete", input, "plan:1", OWNER);
        assertEquals("delete", result.getString("action"));

        tool.checkCompensation("reminder", result, OWNER, true);
        when(db.update(contains("del_flag='0'"), eq(31L))).thenReturn(1);
        tool.compensate("reminder", result, OWNER);
        verify(db).update(contains("del_flag='0'"), eq(31L));
    }

    @Test
    void customRemindersAreLookedUpByOwnerOnly() {
        tool.customReminders(OWNER);
        ArgumentCaptor<PxLifeReminder> query = ArgumentCaptor.forClass(PxLifeReminder.class);
        verify(mapper).selectPxLifeReminderList(query.capture());
        assertEquals(OWNER, query.getValue().getUserId());
        assertEquals("custom", query.getValue().getSourceType());
    }
}
