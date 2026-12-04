package com.pnkx.life.service.impl;

import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxLifeNotification;
import com.pnkx.life.domain.po.PxLifeReminder;
import com.pnkx.life.domain.po.PxReminderEvent;
import com.pnkx.life.domain.po.PxReminderPreference;
import com.pnkx.life.domain.po.PxToDo;
import com.pnkx.life.mapper.PxLifeNotificationMapper;
import com.pnkx.life.mapper.PxLifeReminderMapper;
import com.pnkx.life.mapper.PxReminderPreferenceMapper;
import com.pnkx.life.mapper.PxToDoMapper;
import com.pnkx.life.service.ReminderPushChannel;
import com.pnkx.system.mapper.SysUserMapper;
import com.pnkx.system.service.ISysConfigService;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PxLifeReminderServiceImplTest {

    @Test
    void dispatchSyncsTodoNodesBeforeDelivering() throws Exception {
        PxToDo todo = new PxToDo();
        todo.setId(1L);
        todo.setPerformer("7");
        todo.setPlanStartTime("2026-12-03 09:00:00");
        todo.setPlanEndTime("2026-12-03 18:00:00");
        PxLifeReminder finished = new PxLifeReminder();
        finished.setId(90L);
        List<String> calls = new ArrayList<>();

        int triggered = service(calls, todo, List.of(finished), List.of()).dispatchReminders();

        assertEquals(0, triggered);
        assertEquals(List.of("insert:start", "insert:due", "insert:overdue:60", "insert:overdue:720",
                        "insert:overdue:1440", "insert:overdue:4320", "insert:overdue:10080", "delete:90"),
                calls);
    }

    @Test
    void dispatchSkipsTodoNodesCoveredByALaterOne() throws Exception {
        List<String> calls = new ArrayList<>();

        int triggered = service(calls, null, List.of(),
                List.of(stageRow(11L, PxLifeReminder.STAGE_DUE), stageRow(12L, "overdue:60"))).dispatchReminders();

        // 到期与超时 1 小时在同一轮到期：只投递后者，到期节点直接记为已触发；投递后更早的待处理提醒随之结束
        assertEquals(1, triggered);
        assertEquals(List.of("triggered:11", "supersede", "triggered:12"), calls);
    }

    private static PxLifeReminder stageRow(Long id, String stage) {
        boolean overdue = stage.startsWith(PxLifeReminder.STAGE_OVERDUE_PREFIX);
        PxLifeReminder row = new PxLifeReminder();
        row.setId(id);
        row.setSourceType("todo");
        row.setSourceId(1L);
        row.setUserId("7");
        row.setStage(stage);
        row.setLeadMinutes(overdue ? -60 : 0);
        row.setRemindTime(new Date(System.currentTimeMillis() - (overdue ? 1 : 7) * 3600000L));
        return row;
    }

    /** 用记录调用的桩替换 Mapper：未完成待办为 unfinished，库里已有节点为 existing，本轮到期的为 due */
    private PxLifeReminderServiceImpl service(List<String> calls, PxToDo unfinished,
                                              List<PxLifeReminder> existing, List<PxLifeReminder> due) throws Exception {
        return service(calls, unfinished, existing, due, List.of(), null, null);
    }

    /** 同上；missed 为错过投递窗口的周期提醒，current 为按编号读回的提醒行，titles 记录投递使用的标题 */
    private PxLifeReminderServiceImpl service(List<String> calls, PxToDo unfinished,
                                              List<PxLifeReminder> existing, List<PxLifeReminder> due,
                                              List<PxLifeReminder> missed, PxLifeReminder current,
                                              List<String> titles) throws Exception {
        PxToDo source = todo();
        PxLifeReminderServiceImpl service = new PxLifeReminderServiceImpl();
        setField(service, "sysConfigService", stub(ISysConfigService.class, (method, args) -> null));
        setField(service, "sysUserMapper", stub(SysUserMapper.class, (method, args) -> null));
        setField(service, "pxToDoMapper", stub(PxToDoMapper.class, (method, args) -> {
            if ("selectUnfinishedForReminder".equals(method)) return unfinished == null ? List.of() : List.of(unfinished);
            return "selectPxToDoById".equals(method) ? source : null;
        }));
        setField(service, "pxLifeReminderMapper", stub(PxLifeReminderMapper.class, (method, args) -> {
            switch (method) {
                case "selectTodoStageReminders": return existing;
                case "selectDueReminders": return due;
                case "selectMissedRepeating": return missed;
                case "selectPxLifeReminderById": return current;
                case "rollForward":
                    calls.add("roll:" + args[0] + ":" + (Boolean.TRUE.equals(args[4]) ? "delivered" : "skipped")
                            + ":" + ((Date) args[2]).getTime());
                    return 1;
                case "insertPxLifeReminder": calls.add("insert:" + ((PxLifeReminder) args[0]).getStage()); return 1;
                case "updatePxLifeReminder": calls.add("update:" + ((PxLifeReminder) args[0]).getStage()); return 1;
                case "deletePxLifeReminderById": calls.add("delete:" + args[0]); return 1;
                case "updateLastTriggeredTime": calls.add("triggered:" + args[0]); return 1;
                default: return null;
            }
        }));
        // 所有渠道关闭、无免打扰：只验证分发决定，不真正投递
        PxReminderPreference preference = preference("08:00", "08:00");
        preference.setWebsocketEnabled(false);
        preference.setEmailEnabled(false);
        preference.setPushEnabled(false);
        setField(service, "pxReminderPreferenceMapper", stub(PxReminderPreferenceMapper.class, (method, args) -> preference));
        setField(service, "reminderEventService", new ReminderEventService(null, null, null) {
            @Override public List<PxLifeReminder> snoozed() { return List.of(); }
            @Override public PxReminderEvent ensure(PxLifeReminder r, String title) { if (titles != null) titles.add(title); var e = new PxReminderEvent(); e.setId(5L); return e; }
            @Override public boolean sendable(PxReminderEvent e) { return true; }
            @Override public boolean sendable(Long id, String user) { return true; }
            @Override public void delivered(PxReminderEvent e) { }
            @Override public void supersedeEarlier(PxReminderEvent e) { calls.add("supersede"); }
        });
        return service;
    }

    private static PxToDo todo() {
        PxToDo todo = new PxToDo();
        todo.setId(1L);
        todo.setPerformer("7");
        todo.setContent("写周报");
        todo.setPlanEndTime("2026-12-03 18:00:00");
        return todo;
    }

    private interface Answer {
        Object call(String method, Object[] args);
    }

    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type, Answer answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "toString": return "stub";
                case "hashCode": return System.identityHashCode(proxy);
                case "equals": return proxy == args[0];
                default: return answer.call(method.getName(), args);
            }
        });
    }

    @Test
    void repeatingReminderRollsForwardAfterDelivery() throws Exception {
        Date now = new Date();
        long first = now.getTime() - 60_000L;
        List<String> calls = new ArrayList<>();

        int triggered = service(calls, null, List.of(), List.of(custom(21L, "喝水", new Date(first), PxLifeReminder.REPEAT_DAILY)),
                List.of(), custom(21L, "喝水", new Date(first), PxLifeReminder.REPEAT_DAILY), null).dispatchReminders();

        // 投递后滚动到下一次并记触发时间：不单独调用 updateLastTriggeredTime，下一次是明天的同一时刻
        assertEquals(1, triggered);
        assertEquals(1, calls.size());
        assertTrue(calls.get(0).startsWith("roll:21:delivered:"));
        assertEquals(first + 86400_000L, Long.parseLong(calls.get(0).substring(calls.get(0).lastIndexOf(':') + 1)));
    }

    @Test
    void oneOffReminderOnlyRecordsTriggerTime() throws Exception {
        Date first = new Date(System.currentTimeMillis() - 60_000L);
        List<String> calls = new ArrayList<>();

        service(calls, null, List.of(), List.of(custom(22L, "取快递", first, PxLifeReminder.REPEAT_NONE)),
                List.of(), null, null).dispatchReminders();

        // 存量的一次性提醒行为不变
        assertEquals(List.of("triggered:22"), calls);
    }

    @Test
    void missedRepeatingReminderIsSkippedWithoutDelivery() throws Exception {
        Date now = new Date();
        long stale = now.getTime() - 10 * 86400_000L;
        PxLifeReminder missed = custom(23L, "喝水", new Date(stale), PxLifeReminder.REPEAT_DAILY);
        List<String> calls = new ArrayList<>();

        int triggered = service(calls, null, List.of(), List.of(), List.of(missed), missed, null).dispatchReminders();

        // 停机等原因错过投递窗口：不投递、不记触发时间，只顺延到未来的一次
        assertEquals(0, triggered);
        assertEquals(1, calls.size());
        assertTrue(calls.get(0).startsWith("roll:23:skipped:"));
        assertTrue(Long.parseLong(calls.get(0).substring(calls.get(0).lastIndexOf(':') + 1)) > now.getTime());
    }

    @Test
    void customReminderIsDeliveredWithItsTitle() throws Exception {
        Date first = new Date(System.currentTimeMillis() - 60_000L);
        List<String> titles = new ArrayList<>();

        service(new ArrayList<>(), null, List.of(), List.of(custom(24L, "给花浇水", first, PxLifeReminder.REPEAT_NONE)),
                List.of(), null, titles).dispatchReminders();

        assertEquals(List.of("⏰ 叮咚！定时提醒：给花浇水"), titles);
    }

    private static PxLifeReminder custom(Long id, String title, Date remindTime, String repeatType) {
        PxLifeReminder row = new PxLifeReminder();
        row.setId(id);
        row.setSourceType("custom");
        row.setSourceId(0L);
        row.setUserId("7");
        row.setTitle(title);
        row.setRemindTime(remindTime);
        row.setLeadMinutes(0);
        row.setStage(PxLifeReminder.STAGE_CUSTOM);
        row.setEnabled(true);
        row.setRepeatType(repeatType);
        row.setRepeatInterval(1);
        return row;
    }

    @Test
    void quietHoursSupportOvernightWindow() {
        PxReminderPreference preference = preference("23:00", "07:00");
        assertTrue(PxLifeReminderServiceImpl.isQuiet(preference, LocalTime.of(23, 30)));
        assertTrue(PxLifeReminderServiceImpl.isQuiet(preference, LocalTime.of(6, 59)));
        assertFalse(PxLifeReminderServiceImpl.isQuiet(preference, LocalTime.of(12, 0)));
    }

    @Test
    void equalQuietBoundsDisableQuietMode() {
        assertFalse(PxLifeReminderServiceImpl.isQuiet(preference("08:00", "08:00"), LocalTime.of(8, 0)));
    }

    @Test
    void retryKeepsFailureWhenPushChannelIsUnavailable() throws Exception {
        AtomicReference<String> persistedStatus = new AtomicReference<>();
        PxLifeReminderServiceImpl service = serviceWithNotification("websocket", persistedStatus);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.retryNotification("7", 11L));

        assertTrue(error.getMessage().contains("推送通道不可用"));
        assertEquals("1", persistedStatus.get());
    }

    @Test
    void retryRejectsUnknownChannelInsteadOfMarkingSuccess() throws Exception {
        AtomicReference<String> persistedStatus = new AtomicReference<>();
        PxLifeReminderServiceImpl service = serviceWithNotification("sms", persistedStatus);
        setField(service, "pushChannel", (ReminderPushChannel) (userName, payload) -> { });

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.retryNotification("7", 11L));

        assertTrue(error.getMessage().contains("不支持的通知渠道"));
        assertEquals("1", persistedStatus.get());
    }

    private PxLifeReminderServiceImpl serviceWithNotification(String channel,
                                                                AtomicReference<String> persistedStatus)
            throws Exception {
        PxLifeNotification notification = new PxLifeNotification();
        notification.setId(11L);
        notification.setStatus("1");
        notification.setChannel(channel);
        notification.setSourceType("todo");
        notification.setSourceId(23L);
        notification.setTitle("提醒");
        notification.setContent("内容");

        PxLifeNotificationMapper mapper = (PxLifeNotificationMapper) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{PxLifeNotificationMapper.class},
                (proxy, method, args) -> {
                    if ("selectByIdForUser".equals(method.getName())) return notification;
                    if ("updateStatus".equals(method.getName())) {
                        persistedStatus.set((String) args[2]);
                        return 1;
                    }
                    return null;
                });
        PxLifeReminderServiceImpl service = new PxLifeReminderServiceImpl();
        setField(service, "pxLifeNotificationMapper", mapper);
        setField(service, "reminderEventService", new ReminderEventService(null,null,null) {
            @Override public boolean sendable(Long id,String user) { return true; }
        });
        return service;
    }

    private void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private PxReminderPreference preference(String start, String end) {
        PxReminderPreference preference = new PxReminderPreference();
        preference.setQuietStart(start);
        preference.setQuietEnd(end);
        return preference;
    }
}
