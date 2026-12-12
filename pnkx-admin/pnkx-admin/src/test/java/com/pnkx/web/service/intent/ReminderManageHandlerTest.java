package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxLifeReminder;
import com.pnkx.web.service.operation.ReminderMutationTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReminderManageHandlerTest {
    private static final String OWNER = "1";
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AiClient ai = mock(AiClient.class);
    private final ReminderMutationTool tool = mock(ReminderMutationTool.class);
    private final LocalIntentPlanService plans = mock(LocalIntentPlanService.class);
    private final AiPendingActionService pending = mock(AiPendingActionService.class);
    private final ReminderManageHandler handler = new ReminderManageHandler();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(handler, "aiClient", ai);
        ReflectionTestUtils.setField(handler, "reminders", tool);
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

    private static String time(LocalDate day, String clock) {
        return day + " " + clock;
    }

    private static PxLifeReminder reminder(long id, String title, boolean enabled) {
        PxLifeReminder reminder = new PxLifeReminder();
        reminder.setId(id);
        reminder.setTitle(title);
        reminder.setEnabled(enabled);
        reminder.setSourceType("custom");
        reminder.setUserId(OWNER);
        reminder.setRemindTime(Timestamp.from(LocalDate.now(ZONE).plusDays(1).atTime(8, 0).atZone(ZONE).toInstant()));
        reminder.setRepeatType(PxLifeReminder.REPEAT_DAILY);
        reminder.setRepeatInterval(1);
        return reminder;
    }

    @Test
    void createBuildsADailyDraftWithTheFirstOccurrence() throws IOException {
        String tomorrow = time(LocalDate.now(ZONE).plusDays(1), "08:00:00");

        String output = handle("{\"action\":\"create\",\"title\":\"喝水\",\"remindTime\":\"" + tomorrow + "\",\"repeatType\":\"daily\"}");

        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("reminder.create"), eq("新建提醒"));
        assertEquals("喝水", draft.getValue().getString("title"));
        assertEquals(tomorrow, draft.getValue().getString("remindTime"));
        assertEquals("daily", draft.getValue().getString("repeatType"));
        assertEquals(1, draft.getValue().getIntValue("repeatInterval"));
        assertFalse(draft.getValue().containsKey("repeatDays"));
        verify(pending).save(eq("req-1"), eq("reminder_manage"), any());
        assertTrue(output.contains("event: operation-plan"));
        assertTrue(output.contains("- 重复：每天"));
        assertTrue(output.contains("（明天）"));
        assertTrue(output.contains("PENDING_CONFIRM"));
    }

    @Test
    void weeklyWithoutDaysDefaultsToTheStartWeekday() throws IOException {
        LocalDate tuesday = LocalDate.now(ZONE).with(TemporalAdjusters.next(java.time.DayOfWeek.TUESDAY));
        String input = "{\"action\":\"create\",\"title\":\"跑步\",\"remindTime\":\"" + time(tuesday, "07:00:00") + "\",\"repeatType\":\"weekly\"}";

        String output = handle(input);

        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("reminder.create"), anyString());
        // 没说具体星期：按首个时刻所在的星期，首个触发就是这个时刻
        assertEquals("2", draft.getValue().getString("repeatDays"));
        assertEquals(time(tuesday, "07:00:00"), draft.getValue().getString("remindTime"));
        assertTrue(output.contains("重复：每周二"));
    }

    @Test
    void explicitWeekdaysAreNormalised() throws IOException {
        LocalDate wednesday = LocalDate.now(ZONE).with(TemporalAdjusters.next(java.time.DayOfWeek.TUESDAY)).plusDays(1);
        String input = "{\"action\":\"create\",\"title\":\"跑步\",\"remindTime\":\"" + time(wednesday, "07:00:00")
                + "\",\"repeatType\":\"weekly\",\"repeatDays\":\"5,1\"}";

        handle(input);

        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("reminder.create"), anyString());
        assertEquals("1,5", draft.getValue().getString("repeatDays"));
        // 周三说起“每周一五”：首个是周五
        assertEquals(time(wednesday.plusDays(2), "07:00:00"), draft.getValue().getString("remindTime"));
    }

    @Test
    void missingTimeOrUnreadableTimeIsAskedNotGuessed() throws IOException {
        assertTrue(handle("{\"action\":\"create\",\"title\":\"喝水\"}").contains("请说明“喝水”的提醒时间"));
        assertTrue(handle("{\"action\":\"create\",\"title\":\"喝水\",\"remindTime\":\"每天早上\"}").contains("没能识别提醒时间"));
        assertTrue(handle("{\"action\":\"create\",\"remindTime\":\"" + time(LocalDate.now(ZONE).plusDays(1), "08:00:00") + "\"}")
                .contains("请说明提醒事项和时间"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void oneOffTimeAlreadyPassedAsksForTheDay() throws IOException {
        String earlyToday = time(LocalDate.now(ZONE), "00:00:01");

        String output = handle("{\"action\":\"create\",\"title\":\"取快递\",\"remindTime\":\"" + earlyToday + "\",\"repeatType\":\"none\"}");

        assertTrue(output.contains("已经过去了，请说明是哪一天"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void invalidRuleIsExplained() throws IOException {
        LocalDate day = LocalDate.now(ZONE).plusDays(3);
        String output = handle("{\"action\":\"create\",\"title\":\"交周报\",\"remindTime\":\"" + time(day, "09:00:00")
                + "\",\"repeatType\":\"monthly\",\"repeatDays\":\"32\"}");

        assertTrue(output.contains("日号应为 1 到 31 的数字"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void listIsReadOnly() throws IOException {
        when(tool.customReminders(OWNER)).thenReturn(List.of(reminder(31, "喝水", true), reminder(32, "取快递", false)));

        String output = handle("{\"action\":\"list\"}");

        assertTrue(output.contains("**我的提醒**"));
        assertTrue(output.contains("#31 喝水 · 08:00 每天 · 下次"));
        assertTrue(output.contains("#32 取快递 · 08:00 每天 · 下次"));
        assertTrue(output.contains("已暂停"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void pauseBuildsAToggleDraftForAUniqueMatch() throws IOException {
        when(tool.customReminders(OWNER)).thenReturn(List.of(reminder(31, "喝水", true), reminder(32, "取快递", true)));

        String output = handle("{\"action\":\"pause\",\"keyword\":\"喝水\"}");

        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("reminder.toggle"), eq("暂停提醒"));
        assertEquals(31L, draft.getValue().getLong("reminderId"));
        assertEquals(Boolean.FALSE, draft.getValue().getBoolean("enabled"));
        assertTrue(output.contains("确认后暂停"));
    }

    @Test
    void resumeBuildsAToggleDraftAndAlreadyPausedIsReported() throws IOException {
        when(tool.customReminders(OWNER)).thenReturn(List.of(reminder(31, "喝水", false)));

        String resumed = handle("{\"action\":\"resume\",\"reminderId\":31}");
        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("reminder.toggle"), eq("恢复提醒"));
        assertEquals(Boolean.TRUE, draft.getValue().getBoolean("enabled"));
        assertTrue(resumed.contains("确认后恢复"));

        String again = handle("{\"action\":\"pause\",\"reminderId\":31}");
        assertTrue(again.contains("“喝水”已经是暂停状态"));
        verify(plans, times(1)).prepare(any(), anyString(), anyString());
    }

    @Test
    void ambiguousOrMissingMatchesAreListedNotGuessed() throws IOException {
        when(tool.customReminders(OWNER)).thenReturn(List.of(reminder(31, "喝水", true), reminder(32, "喝水（下午）", true)));

        assertTrue(handle("{\"action\":\"pause\",\"keyword\":\"喝水\"}").contains("找到多条匹配的提醒"));
        assertTrue(handle("{\"action\":\"pause\",\"keyword\":\"浇花\"}").contains("没有找到匹配的提醒"));
        assertTrue(handle("{\"action\":\"delete\",\"reminderId\":99}").contains("提醒不存在或无权访问"));
        verifyNoInteractions(plans, pending);
    }

    @Test
    void deleteBuildsADeleteDraft() throws IOException {
        when(tool.customReminders(OWNER)).thenReturn(List.of(reminder(31, "喝水", true)));

        String output = handle("{\"action\":\"delete\",\"keyword\":\"喝水\"}");

        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans).prepare(draft.capture(), eq("reminder.delete"), eq("删除提醒"));
        assertEquals(31L, draft.getValue().getLong("reminderId"));
        assertTrue(output.contains("确认后删除"));
    }

    @Test
    void todoStyleRequestsAreRoutedAway() throws IOException {
        assertTrue(handle("{\"action\":\"unsupported\"}").contains("待办"));
        verifyNoInteractions(plans, pending, tool);
    }
}
