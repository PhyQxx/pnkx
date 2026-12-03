package com.pnkx.life.service.impl;

import com.pnkx.common.utils.StringUtils;
import com.pnkx.life.domain.po.PxLifeReminder;
import com.pnkx.life.domain.po.PxToDo;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * 待办提醒节点：以待办自身的计划开始/结束时间为锚点，计算每个提醒的触发时刻。
 * <p>
 * 节点：开始（start）、到期（due）、到期后第 N 分钟（overdue:N，默认 1小时/12小时/24小时/3天/7天）。
 * 是否提醒只取决于「节点时刻是否到达」，与调度器何时扫描无关；调度到点后只负责投递。
 *
 * @author PHY
 * @date 2026/12/03
 */
final class TodoReminderSchedule {

    /** 默认超时提醒节点（结束后第 N 分钟）：1小时、12小时、24小时、3天、7天 */
    static final List<Long> DEFAULT_OVERDUE_STEPS = List.of(60L, 720L, 1440L, 4320L, 10080L);

    /** 节点已过去超过该时长则不补发，避免首次启用或停机恢复时集中轰炸 */
    static final Duration CATCH_UP = Duration.ofMinutes(60);

    /** 一个提醒节点：节点标识、触发时刻、距计划结束时间的分钟数（结束之后为负） */
    record Node(String stage, ZonedDateTime time, long leadMinutes) {
    }

    /** 节点同步计划：insert 新增；reschedule 计划时间变了需改期；obsolete 不再适用需删除 */
    record SyncPlan(List<PxLifeReminder> insert, List<PxLifeReminder> reschedule, List<PxLifeReminder> obsolete) {
    }

    /** 本轮到期节点的分发决定：deliver 投递；skip 被同一待办更晚的节点覆盖，直接记为已触发 */
    record Dispatch(List<PxLifeReminder> deliver, List<PxLifeReminder> skip) {
    }

    private static final Pattern WITH_OFFSET = Pattern.compile("([zZ]|[+-]\\d{2}:?\\d{2})$");
    private static final DateTimeFormatter LOCAL = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd HH:mm")
            .optionalStart().appendPattern(":ss").optionalEnd()
            .optionalStart().appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true).optionalEnd()
            .toFormatter();
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private TodoReminderSchedule() {
    }

    /**
     * 解析待办计划时间。px_to_do 的计划时间是字符串且格式不一（前端 toISOString 产出的 UTC 串、
     * yyyy-MM-dd HH:mm:ss、仅日期等）：带时区后缀的按绝对时刻换算，其余按 Asia/Shanghai 的墙上时间。
     * 无法识别时返回 null 由调用方跳过，不能抛异常中断整轮。
     */
    static ZonedDateTime parse(String raw) {
        if (raw == null) return null;
        String text = raw.trim().replace('/', '-');
        if (text.isEmpty()) return null;
        try {
            if (WITH_OFFSET.matcher(text).find()) {
                return OffsetDateTime.parse(text.replace(' ', 'T')).atZoneSameInstant(SubscriptionSchedule.ZONE);
            }
            text = text.replace('T', ' ');
            if (text.length() == 10) return LocalDate.parse(text).atStartOfDay(SubscriptionSchedule.ZONE);
            return LocalDateTime.parse(text, LOCAL).atZone(SubscriptionSchedule.ZONE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * 计算一个待办的全部提醒节点。
     * <p>
     * 开始不晚于结束才提醒开始（开始等于结束时只提醒到期）；没有结束时间就没有超时的基准，只提醒开始。
     */
    static List<Node> nodes(String planStart, String planEnd, List<Long> overdueSteps) {
        ZonedDateTime start = parse(planStart);
        ZonedDateTime end = parse(planEnd);
        List<Node> nodes = new ArrayList<>();
        if (end == null) {
            if (start != null) nodes.add(new Node(PxLifeReminder.STAGE_START, start, 0));
            return nodes;
        }
        if (start != null && start.isBefore(end)) {
            nodes.add(new Node(PxLifeReminder.STAGE_START, start, Duration.between(start, end).toMinutes()));
        }
        nodes.add(new Node(PxLifeReminder.STAGE_DUE, end, 0));
        for (Long step : overdueSteps) {
            nodes.add(new Node(PxLifeReminder.STAGE_OVERDUE_PREFIX + step, end.plusMinutes(step), -step));
        }
        return nodes;
    }

    /** 超时节点配置（距结束的分钟数，逗号分隔）；为空或全部非法时用默认阶梯 */
    static List<Long> overdueSteps(String config) {
        TreeSet<Long> steps = new TreeSet<>();
        if (StringUtils.isNotEmpty(config)) {
            for (String part : config.split("[,，\\s]+")) {
                try {
                    long minutes = Long.parseLong(part.trim());
                    if (minutes > 0) steps.add(minutes);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return steps.isEmpty() ? DEFAULT_OVERDUE_STEPS : new ArrayList<>(steps);
    }

    /**
     * 把未完成待办展开成节点，与库里已有的节点行对齐：缺的新增、计划时间变了的改期、不再适用的删除。
     * 待办完成/删除/改期/换执行人都会在下一次同步时体现，各写入点无需各自挂钩子。
     */
    static SyncPlan diff(List<PxToDo> todos, List<PxLifeReminder> existing, List<Long> overdueSteps, ZonedDateTime now) {
        Map<String, PxLifeReminder> byKey = new HashMap<>();
        for (PxLifeReminder row : existing) byKey.put(stageKey(row), row);
        List<PxLifeReminder> insert = new ArrayList<>();
        List<PxLifeReminder> reschedule = new ArrayList<>();
        Set<Long> live = new HashSet<>();
        for (PxToDo todo : todos) {
            ZonedDateTime created = todo.getCreateTime() == null ? null
                    : todo.getCreateTime().toInstant().atZone(SubscriptionSchedule.ZONE);
            List<Node> nodes = nodes(todo.getPlanStartTime(), todo.getPlanEndTime(), overdueSteps);
            for (String userId : recipients(todo)) {
                for (Node node : nodes) {
                    PxLifeReminder row = byKey.get(stageKey("todo", todo.getId(), userId, node.stage()));
                    if (row == null) {
                        row = new PxLifeReminder();
                        row.setSourceType("todo");
                        row.setSourceId(todo.getId());
                        row.setUserId(userId);
                        row.setCreateBy(userId);
                        row.setStage(node.stage());
                        row.setRemindTime(Date.from(node.time().toInstant()));
                        row.setLeadMinutes(lead(node));
                        row.setEnabled(true);
                        row.setRemark("待办提醒节点（按计划时间自动生成）");
                        if (suppressed(node, created, now)) suppress(row);
                        insert.add(row);
                    } else if (row.getRemindTime().getTime() != node.time().toInstant().toEpochMilli()) {
                        // 计划时间被修改：节点跟着改期，到新时刻再提醒一次
                        row.setRemindTime(Date.from(node.time().toInstant()));
                        row.setLeadMinutes(lead(node));
                        if (suppressed(node, created, now)) suppress(row);
                        reschedule.add(row);
                    }
                    live.add(row.getId());
                }
            }
        }
        List<PxLifeReminder> obsolete = new ArrayList<>();
        for (PxLifeReminder row : existing) {
            if (!live.contains(row.getId())) obsolete.add(row);
        }
        return new SyncPlan(insert, reschedule, obsolete);
    }

    /**
     * 同一待办、同一接收人的多个节点在同一轮到期（免打扰顺延、停机恢复、改期）时只投递最晚的那个，
     * 其余直接跳过，避免一次弹出「到期」「超时 1 小时」好几条。
     */
    static Dispatch collapseTodoStages(List<PxLifeReminder> due) {
        Map<String, PxLifeReminder> latest = new HashMap<>();
        for (PxLifeReminder row : due) {
            if (isStageNode(row)) {
                latest.merge(recipientKey(row), row, (a, b) -> a.getRemindTime().after(b.getRemindTime()) ? a : b);
            }
        }
        List<PxLifeReminder> deliver = new ArrayList<>();
        List<PxLifeReminder> skip = new ArrayList<>();
        for (PxLifeReminder row : due) {
            (isStageNode(row) && latest.get(recipientKey(row)) != row ? skip : deliver).add(row);
        }
        return new Dispatch(deliver, skip);
    }

    /** 是否为待办的自动节点（不含用户自定义提醒） */
    static boolean isStageNode(PxLifeReminder row) {
        return "todo".equals(row.getSourceType()) && row.getStage() != null
                && !PxLifeReminder.STAGE_CUSTOM.equals(row.getStage());
    }

    /** 节点对应的计划结束时间：触发时刻 + leadMinutes（超时节点为负值） */
    static ZonedDateTime dueTime(PxLifeReminder row) {
        return row.getRemindTime().toInstant().atZone(SubscriptionSchedule.ZONE)
                .plusMinutes(row.getLeadMinutes() == null ? 0 : row.getLeadMinutes());
    }

    /** 时长的中文表述：7小时、12小时、1天、3天7小时；不足一分钟记为 0分钟 */
    static String formatDuration(Duration duration) {
        long minutes = Math.max(duration.toMinutes(), 0);
        StringBuilder text = new StringBuilder();
        if (minutes >= 1440) text.append(minutes / 1440).append("天");
        if (minutes % 1440 >= 60) text.append(minutes % 1440 / 60).append("小时");
        if (minutes % 60 > 0 || text.length() == 0) text.append(minutes % 60).append("分钟");
        return text.toString();
    }

    static String formatTime(Date time) {
        return DISPLAY.format(time.toInstant().atZone(SubscriptionSchedule.ZONE));
    }

    /** 接收人：执行人（可能多个）；没有执行人时退回创建人 */
    private static List<String> recipients(PxToDo todo) {
        Set<String> ids = new LinkedHashSet<>();
        if (StringUtils.isNotEmpty(todo.getPerformer())) {
            for (String performer : todo.getPerformer().split(",")) addUserId(ids, performer);
        }
        if (ids.isEmpty()) addUserId(ids, todo.getCreateBy());
        return new ArrayList<>(ids);
    }

    /** 用户 ID 均为数字；脏数据直接跳过，避免投递时按数字解析失败而每轮重试 */
    private static void addUserId(Set<String> ids, String candidate) {
        String id = candidate == null ? "" : candidate.trim();
        if (id.matches("\\d{1,18}")) ids.add(id);
    }

    /** 节点早于待办创建时间（建待办时已经过去），或已过去超过补发窗口：不补发 */
    private static boolean suppressed(Node node, ZonedDateTime created, ZonedDateTime now) {
        return (created != null && !node.time().isAfter(created))
                || node.time().isBefore(now.minus(CATCH_UP));
    }

    /** 不补发的节点直接记为已触发，并在备注里说明，便于在提醒中心辨认 */
    private static void suppress(PxLifeReminder row) {
        row.setLastTriggeredTime(row.getRemindTime());
        row.setRemark("待办提醒节点（节点时间已过早，未补发）");
    }

    /** lead_minutes 是 INT，极端日期下做饱和处理即可（它只用于还原计划结束日期） */
    private static int lead(Node node) {
        return (int) Math.max(Math.min(node.leadMinutes(), Integer.MAX_VALUE), Integer.MIN_VALUE);
    }

    private static String stageKey(PxLifeReminder row) {
        return stageKey(row.getSourceType(), row.getSourceId(), row.getUserId(), row.getStage());
    }

    /** 一个来源实体在一个接收人名下的全部节点 */
    private static String recipientKey(PxLifeReminder row) {
        return row.getSourceType() + ":" + row.getSourceId() + ":" + row.getUserId();
    }

    private static String stageKey(String sourceType, Long sourceId, String userId, String stage) {
        return sourceType + ":" + sourceId + ":" + userId + ":" + stage;
    }
}
