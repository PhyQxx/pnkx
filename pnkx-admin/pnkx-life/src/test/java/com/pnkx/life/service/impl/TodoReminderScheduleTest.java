package com.pnkx.life.service.impl;

import com.pnkx.life.domain.po.PxLifeReminder;
import com.pnkx.life.domain.po.PxToDo;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TodoReminderScheduleTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final ZonedDateTime NOW = ZonedDateTime.parse("2026-12-03T10:00:00+08:00[Asia/Shanghai]");
    private static final List<Long> STEPS = TodoReminderSchedule.DEFAULT_OVERDUE_STEPS;

    @Test
    void parsesEveryPlanTimeFormatStoredInToDoTable() {
        assertEquals(NOW, TodoReminderSchedule.parse("2026-12-03 10:00:00"));
        assertEquals(NOW, TodoReminderSchedule.parse("2026-12-03T10:00"));
        assertEquals(NOW, TodoReminderSchedule.parse("2026/12/03 10:00:00.000"));
        // 前端 toISOString 产出的是 UTC 绝对时刻
        assertEquals(NOW, TodoReminderSchedule.parse("2026-12-03T02:00:00.000Z"));
        assertEquals(NOW, TodoReminderSchedule.parse("2026-12-03T10:00:00+08:00"));
        assertEquals(NOW.toLocalDate().atStartOfDay(ZONE), TodoReminderSchedule.parse("2026-12-03"));
    }

    @Test
    void unparseablePlanTimeIsSkippedInsteadOfFailingTheRound() {
        assertNull(TodoReminderSchedule.parse(null));
        assertNull(TodoReminderSchedule.parse("  "));
        assertNull(TodoReminderSchedule.parse("null"));
        assertNull(TodoReminderSchedule.parse("尽快"));
        assertNull(TodoReminderSchedule.parse("2026-13-40 10:00:00"));
    }

    @Test
    void nodesFollowThePlanStartAndEnd() {
        List<TodoReminderSchedule.Node> nodes = TodoReminderSchedule.nodes("2026-12-03 09:00:00", "2026-12-03 18:00:00", STEPS);

        assertEquals(List.of("start", "due", "overdue:60", "overdue:720", "overdue:1440", "overdue:4320", "overdue:10080"),
                nodes.stream().map(TodoReminderSchedule.Node::stage).toList());
        assertEquals(NOW.withHour(9), nodes.get(0).time());
        assertEquals(NOW.withHour(18), nodes.get(1).time());
        assertEquals(NOW.withHour(19), nodes.get(2).time());
        assertEquals(NOW.withHour(18).plusDays(7), nodes.get(6).time());
        // leadMinutes 指向计划结束时间，用于还原来源的到期日期
        assertEquals(540, nodes.get(0).leadMinutes());
        assertEquals(0, nodes.get(1).leadMinutes());
        assertEquals(-60, nodes.get(2).leadMinutes());
        assertEquals(-10080, nodes.get(6).leadMinutes());
    }

    @Test
    void nodesWithoutPlanStartOrEnd() {
        assertEquals("due", TodoReminderSchedule.nodes(null, "2026-12-03 18:00:00", STEPS).get(0).stage());
        assertEquals(6, TodoReminderSchedule.nodes("", "2026-12-03 18:00:00", STEPS).size());

        // 没有结束时间就没有超时的基准
        assertEquals(List.of("start"), TodoReminderSchedule.nodes("2026-12-03 09:00:00", null, STEPS)
                .stream().map(TodoReminderSchedule.Node::stage).toList());
        assertEquals(List.of("start"), TodoReminderSchedule.nodes("2026-12-03 09:00:00", "尽快", STEPS)
                .stream().map(TodoReminderSchedule.Node::stage).toList());
        assertTrue(TodoReminderSchedule.nodes(null, null, STEPS).isEmpty());
    }

    @Test
    void startIsNotRemindedWhenItIsNotBeforeEnd() {
        assertEquals("due", TodoReminderSchedule.nodes("2026-12-03 18:00:00", "2026-12-03 18:00:00", STEPS).get(0).stage());
        assertEquals("due", TodoReminderSchedule.nodes("2026-12-04 18:00:00", "2026-12-03 18:00:00", STEPS).get(0).stage());
    }

    @Test
    void overdueStepsComeFromConfigWithDefaultFallback() {
        assertEquals(STEPS, TodoReminderSchedule.overdueSteps(null));
        assertEquals(STEPS, TodoReminderSchedule.overdueSteps("abc,-5,0"));
        assertEquals(List.of(30L, 90L, 10080L, 20160L), TodoReminderSchedule.overdueSteps("90，30 10080,20160"));
    }

    @Test
    void diffCreatesOneRowPerNodeAndRecipient() {
        PxToDo todo = todo(1L, "2026-12-03 09:00:00", "2026-12-03 18:00:00");
        todo.setPerformer("7, 8");

        TodoReminderSchedule.SyncPlan plan = TodoReminderSchedule.diff(List.of(todo), List.of(), STEPS, NOW);

        assertEquals(14, plan.insert().size());
        assertTrue(plan.reschedule().isEmpty());
        assertTrue(plan.obsolete().isEmpty());
        PxLifeReminder start = plan.insert().get(0);
        assertEquals("todo", start.getSourceType());
        assertEquals(1L, start.getSourceId());
        assertEquals("7", start.getUserId());
        assertEquals("start", start.getStage());
        assertEquals(Date.from(NOW.withHour(9).toInstant()), start.getRemindTime());
        assertEquals(540, start.getLeadMinutes());
        assertTrue(start.getEnabled());
        assertNull(start.getLastTriggeredTime());
    }

    @Test
    void diffIsStableWhenNothingChanged() {
        List<PxToDo> todos = List.of(todo(1L, "2026-12-03 09:00:00", "2026-12-03 18:00:00"));
        List<PxLifeReminder> existing = withIds(TodoReminderSchedule.diff(todos, List.of(), STEPS, NOW).insert());

        TodoReminderSchedule.SyncPlan plan = TodoReminderSchedule.diff(todos, existing, STEPS, NOW.plusMinutes(1));

        assertTrue(plan.insert().isEmpty());
        assertTrue(plan.reschedule().isEmpty());
        assertTrue(plan.obsolete().isEmpty());
    }

    @Test
    void diffReschedulesNodesWhosePlanTimeChanged() {
        List<PxToDo> todos = List.of(todo(1L, "2026-12-03 09:00:00", "2026-12-03 18:00:00"));
        List<PxLifeReminder> existing = withIds(TodoReminderSchedule.diff(todos, List.of(), STEPS, NOW).insert());
        PxToDo moved = todo(1L, "2026-12-03 09:00:00", "2026-12-04 18:00:00");

        TodoReminderSchedule.SyncPlan plan = TodoReminderSchedule.diff(List.of(moved), existing, STEPS, NOW);

        assertTrue(plan.insert().isEmpty());
        assertTrue(plan.obsolete().isEmpty());
        assertEquals(List.of("due", "overdue:60", "overdue:720", "overdue:1440", "overdue:4320", "overdue:10080"),
                plan.reschedule().stream().map(PxLifeReminder::getStage).toList());
        assertEquals(Date.from(NOW.plusDays(1).withHour(18).toInstant()), plan.reschedule().get(0).getRemindTime());
        assertNull(plan.reschedule().get(0).getLastTriggeredTime());
    }

    @Test
    void diffDropsNodesPastCatchUpWindowWhenRescheduled() {
        List<PxToDo> todos = List.of(todo(1L, "2026-12-03 09:00:00", "2026-12-03 18:00:00"));
        List<PxLifeReminder> existing = withIds(TodoReminderSchedule.diff(todos, List.of(), STEPS, NOW).insert());
        // 结束时间被改到两天前：到期和前三个超时节点早已过去，不补发；3 天、7 天节点仍要提醒
        PxToDo moved = todo(1L, "2026-12-03 09:00:00", "2026-12-01 18:00:00");

        TodoReminderSchedule.SyncPlan plan = TodoReminderSchedule.diff(List.of(moved), existing, STEPS, NOW);

        for (PxLifeReminder row : plan.reschedule()) {
            boolean expectSuppressed = !row.getStage().equals("overdue:4320") && !row.getStage().equals("overdue:10080");
            assertEquals(expectSuppressed, row.getLastTriggeredTime() != null, row.getStage());
            if (expectSuppressed) assertEquals(row.getRemindTime(), row.getLastTriggeredTime());
        }
    }

    @Test
    void diffRemovesNodesOfFinishedTodoAndFormerPerformer() {
        PxToDo before = todo(1L, "2026-12-03 09:00:00", "2026-12-03 18:00:00");
        before.setPerformer("7,8");
        List<PxLifeReminder> existing = withIds(TodoReminderSchedule.diff(List.of(before), List.of(), STEPS, NOW).insert());
        PxToDo after = todo(1L, "2026-12-03 09:00:00", "2026-12-03 18:00:00");
        after.setPerformer("7,9");

        TodoReminderSchedule.SyncPlan plan = TodoReminderSchedule.diff(List.of(after), existing, STEPS, NOW);

        assertEquals(7, plan.obsolete().size());
        assertTrue(plan.obsolete().stream().allMatch(row -> "8".equals(row.getUserId())));
        assertEquals(7, plan.insert().size());
        assertTrue(plan.insert().stream().allMatch(row -> "9".equals(row.getUserId())));

        // 待办完成或删除后不再出现在未完成列表里，节点全部清理
        assertTrue(TodoReminderSchedule.diff(List.of(), existing, STEPS, NOW).obsolete().containsAll(existing));
    }

    @Test
    void diffDoesNotCatchUpNodesThatPassedBeforeTheTodoExisted() {
        // 09:30 建的待办，开始时间填的是 09:00：虽在补发窗口内，但建待办时已经过去，不补发「开始」
        PxToDo todo = todo(1L, "2026-12-03 09:00:00", "2026-12-03 18:00:00");
        todo.setCreateTime(Date.from(NOW.withMinute(30).withHour(9).toInstant()));

        List<PxLifeReminder> rows = TodoReminderSchedule.diff(List.of(todo), List.of(), STEPS, NOW).insert();

        assertEquals("start", rows.get(0).getStage());
        assertEquals(rows.get(0).getRemindTime(), rows.get(0).getLastTriggeredTime());
        assertNull(rows.get(1).getLastTriggeredTime());
    }

    @Test
    void diffCatchesUpNodeThatPassedAfterTheTodoExisted() {
        // 08:00 建的待办，开始时间 09:30，调度在 10:00 才跑到：补发「开始」
        PxToDo todo = todo(1L, "2026-12-03 09:30:00", "2026-12-03 18:00:00");
        todo.setCreateTime(Date.from(NOW.withHour(8).toInstant()));

        List<PxLifeReminder> rows = TodoReminderSchedule.diff(List.of(todo), List.of(), STEPS, NOW).insert();

        assertEquals("start", rows.get(0).getStage());
        assertNull(rows.get(0).getLastTriggeredTime());
    }

    @Test
    void diffSuppressesLongOverdueNodesOfExistingTodosButKeepsRecentOnes() {
        // 已超时两天的存量待办：1小时/12小时/24小时节点不补发，3天/7天节点照常
        PxToDo todo = todo(1L, null, "2026-12-01 10:00:00");
        todo.setCreateTime(Date.from(NOW.minusDays(3).toInstant()));

        List<PxLifeReminder> rows = TodoReminderSchedule.diff(List.of(todo), List.of(), STEPS, NOW).insert();

        assertEquals(List.of("due", "overdue:60", "overdue:720", "overdue:1440"),
                rows.stream().filter(row -> row.getLastTriggeredTime() != null).map(PxLifeReminder::getStage).toList());
        assertEquals(List.of("overdue:4320", "overdue:10080"),
                rows.stream().filter(row -> row.getLastTriggeredTime() == null).map(PxLifeReminder::getStage).toList());
    }

    @Test
    void recipientsFallBackToCreatorAndSkipGarbage() {
        PxToDo todo = todo(1L, null, "2026-12-03 18:00:00");
        todo.setPerformer(" ,abc");
        assertEquals(List.of("1"), rows(TodoReminderSchedule.diff(List.of(todo), List.of(), STEPS, NOW)).stream()
                .map(PxLifeReminder::getUserId).distinct().toList());

        todo.setPerformer(null);
        todo.setCreateBy("1");
        assertEquals(List.of("1"), rows(TodoReminderSchedule.diff(List.of(todo), List.of(), STEPS, NOW)).stream()
                .map(PxLifeReminder::getUserId).distinct().toList());
    }

    @Test
    void collapseKeepsOnlyTheLatestNodeOfTheSameTodoAndRecipient() {
        PxLifeReminder due = row(11L, 1L, "7", "due", NOW.minusHours(7));
        PxLifeReminder overdue = row(12L, 1L, "7", "overdue:60", NOW.minusHours(6));
        PxLifeReminder otherTodo = row(21L, 2L, "7", "due", NOW.minusHours(7));
        PxLifeReminder otherUser = row(31L, 1L, "8", "due", NOW.minusHours(7));
        PxLifeReminder custom = row(41L, 1L, "7", PxLifeReminder.STAGE_CUSTOM, NOW.minusHours(8));
        PxLifeReminder commemoration = row(51L, 1L, "7", null, NOW.minusHours(8));
        commemoration.setSourceType("commemoration");

        TodoReminderSchedule.Dispatch dispatch = TodoReminderSchedule.collapseTodoStages(
                new ArrayList<>(List.of(due, overdue, otherTodo, otherUser, custom, commemoration)));

        assertEquals(List.of(overdue, otherTodo, otherUser, custom, commemoration), dispatch.deliver());
        assertEquals(List.of(due), dispatch.skip());
    }

    @Test
    void dueTimeAndDurationsAreReadable() {
        PxLifeReminder overdue = row(1L, 1L, "7", "overdue:60", NOW.withHour(19));
        overdue.setLeadMinutes(-60);
        PxLifeReminder start = row(1L, 1L, "7", "start", NOW.withHour(9));
        start.setLeadMinutes(540);
        assertEquals(NOW.withHour(18), TodoReminderSchedule.dueTime(overdue));
        assertEquals(NOW.withHour(18), TodoReminderSchedule.dueTime(start));

        assertEquals("7小时", TodoReminderSchedule.formatDuration(Duration.ofHours(7)));
        assertEquals("1天", TodoReminderSchedule.formatDuration(Duration.ofDays(1)));
        assertEquals("3天7小时", TodoReminderSchedule.formatDuration(Duration.ofHours(79)));
        assertEquals("1小时5分钟", TodoReminderSchedule.formatDuration(Duration.ofMinutes(65)));
        assertEquals("0分钟", TodoReminderSchedule.formatDuration(Duration.ofSeconds(30)));
        assertEquals("0分钟", TodoReminderSchedule.formatDuration(Duration.ofMinutes(-5)));
    }

    @Test
    void stageLabelsMatchTheReminderWordings() {
        assertEquals("自定义", row(1L, 1L, "7", PxLifeReminder.STAGE_CUSTOM, NOW).getStageLabel());
        assertEquals("开始时", row(1L, 1L, "7", "start", NOW).getStageLabel());
        assertEquals("到期时", row(1L, 1L, "7", "due", NOW).getStageLabel());
        assertEquals("超时1小时", row(1L, 1L, "7", "overdue:60", NOW).getStageLabel());
        assertEquals("超时24小时", row(1L, 1L, "7", "overdue:1440", NOW).getStageLabel());
        assertEquals("超时3天", row(1L, 1L, "7", "overdue:4320", NOW).getStageLabel());
        assertEquals("超时30分钟", row(1L, 1L, "7", "overdue:30", NOW).getStageLabel());
    }

    private static PxToDo todo(Long id, String start, String end) {
        PxToDo todo = new PxToDo();
        todo.setId(id);
        todo.setPerformer("7");
        todo.setCreateBy("1");
        todo.setPlanStartTime(start);
        todo.setPlanEndTime(end);
        return todo;
    }

    private static PxLifeReminder row(Long id, Long todoId, String userId, String stage, ZonedDateTime time) {
        PxLifeReminder row = new PxLifeReminder();
        row.setId(id);
        row.setSourceType("todo");
        row.setSourceId(todoId);
        row.setUserId(userId);
        row.setStage(stage);
        row.setRemindTime(Date.from(time.toInstant()));
        return row;
    }

    private static List<PxLifeReminder> rows(TodoReminderSchedule.SyncPlan plan) {
        return plan.insert();
    }

    private static List<PxLifeReminder> withIds(List<PxLifeReminder> rows) {
        for (int i = 0; i < rows.size(); i++) rows.get(i).setId((long) (i + 1));
        return rows;
    }
}
