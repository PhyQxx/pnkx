package com.pnkx.life.service.impl;

import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxLifeReminder;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * 周期提醒的触发规则：以某个时刻为锚点，推算之后的每一次触发时刻。
 * <p>
 * 周期提醒只用一行表达：当前这一次的触发时刻就是 remind_time，投递完成后由提醒引擎
 * 滚动到下一次。纯函数，不依赖数据库。
 * <ul>
 *   <li>daily：每 N 天的同一时刻；</li>
 *   <li>weekly：每 N 周的指定星期（1-7，周一至周日）的同一时刻，按锚点所在周对齐；</li>
 *   <li>monthly：每 N 月的指定日号的同一时刻，日号大于当月天数时取月末（31 日在 2 月为 28/29 日）。</li>
 * </ul>
 *
 * @author PHY
 */
public final class ReminderRepeat {

    /** 单次最多向后推算的期数：覆盖最大间隔 365 天 / 周 / 月，异常数据也不会死循环 */
    private static final int MAX_PERIODS = 600;
    private static final int MAX_INTERVAL = 365;
    private static final String[] WEEKDAYS = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};

    /** 规范化后的重复规则；days 为逗号分隔的星期（weekly）或日号（monthly），升序。 */
    public record Rule(String type, int interval, String days) {
        public boolean none() {
            return PxLifeReminder.REPEAT_NONE.equals(type);
        }
    }

    private ReminderRepeat() {
    }

    /**
     * 校验并规范化重复规则。
     *
     * @param repeatType     none / daily / weekly / monthly，为空按不重复
     * @param repeatInterval 间隔数，为空按 1
     * @param repeatDays     weekly 的星期或 monthly 的日号，逗号分隔
     * @return 规范化后的规则
     * @throws ServiceException 规则不合法
     */
    public static Rule normalize(String repeatType, Integer repeatInterval, String repeatDays) {
        String type = repeatType == null || repeatType.isBlank() ? PxLifeReminder.REPEAT_NONE
                : repeatType.trim().toLowerCase(java.util.Locale.ROOT);
        if (!Set.of(PxLifeReminder.REPEAT_NONE, PxLifeReminder.REPEAT_DAILY, PxLifeReminder.REPEAT_WEEKLY,
                PxLifeReminder.REPEAT_MONTHLY).contains(type)) {
            throw new ServiceException("重复类型无效");
        }
        int interval = repeatInterval == null ? 1 : repeatInterval;
        if (interval < 1 || interval > MAX_INTERVAL) throw new ServiceException("重复间隔应在 1 到 " + MAX_INTERVAL + " 之间");
        if (PxLifeReminder.REPEAT_NONE.equals(type) || PxLifeReminder.REPEAT_DAILY.equals(type)) {
            if (repeatDays != null && !repeatDays.isBlank()) {
                throw new ServiceException(PxLifeReminder.REPEAT_NONE.equals(type) ? "不重复的提醒不能指定星期或日号" : "按天重复不需要指定星期或日号");
            }
            return new Rule(type, PxLifeReminder.REPEAT_NONE.equals(type) ? 1 : interval, null);
        }
        boolean weekly = PxLifeReminder.REPEAT_WEEKLY.equals(type);
        String raw = repeatDays == null || repeatDays.isBlank() ? null : repeatDays.trim();
        if (raw == null) throw new ServiceException(weekly ? "按周重复必须指定星期（1-7）" : "按月重复必须指定日号（1-31）");
        TreeSet<Integer> days = new TreeSet<>();
        for (String token : raw.split("[,，、;；\\s]+")) {
            if (token.isEmpty()) continue;
            int day;
            try {
                day = Integer.parseInt(token);
            } catch (NumberFormatException e) {
                throw new ServiceException(weekly ? "星期应为 1 到 7 的数字" : "日号应为 1 到 31 的数字");
            }
            if (day < 1 || day > (weekly ? 7 : 31)) {
                throw new ServiceException(weekly ? "星期应为 1 到 7 的数字" : "日号应为 1 到 31 的数字");
            }
            days.add(day);
        }
        if (days.isEmpty()) throw new ServiceException(weekly ? "按周重复必须指定星期（1-7）" : "按月重复必须指定日号（1-31）");
        return new Rule(type, interval, join(days));
    }

    /** 首个触发时刻：不早于 start，并落在规则的档期上（如“每周一三五”从周三说起就是周三）。 */
    public static ZonedDateTime first(Rule rule, ZonedDateTime start) {
        // 不重复或按天重复时，起点本身就在档期上
        if (rule.none() || PxLifeReminder.REPEAT_DAILY.equals(rule.type())) return start;
        return next(rule, start, start.minusNanos(1));
    }

    /**
     * 下一次触发时刻：严格晚于 after。
     *
     * @param rule   规则
     * @param anchor 锚点（当前这一次的触发时刻），档期与时刻都相对它推算
     * @param after  只取晚于该时刻的那一次
     * @return 下一次触发时刻；不重复的规则返回 null
     */
    public static ZonedDateTime next(Rule rule, ZonedDateTime anchor, ZonedDateTime after) {
        if (rule.none()) return null;
        return switch (rule.type()) {
            case PxLifeReminder.REPEAT_DAILY -> daily(rule, anchor, after);
            case PxLifeReminder.REPEAT_WEEKLY -> weekly(rule, anchor, after);
            default -> monthly(rule, anchor, after);
        };
    }

    private static ZonedDateTime daily(Rule rule, ZonedDateTime anchor, ZonedDateTime after) {
        for (int period = 1; period <= MAX_PERIODS; period++) {
            ZonedDateTime candidate = anchor.plusDays((long) period * rule.interval());
            if (candidate.isAfter(after)) return candidate;
        }
        return null;
    }

    private static ZonedDateTime weekly(Rule rule, ZonedDateTime anchor, ZonedDateTime after) {
        // 以锚点所在周的周一为起点，每 interval 周的指定星期触发
        LocalDate weekStart = anchor.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<Integer> days = split(rule.days());
        for (int period = 0; period <= MAX_PERIODS; period++) {
            LocalDate monday = weekStart.plusWeeks((long) period * rule.interval());
            for (int day : days) {
                ZonedDateTime candidate = monday.plusDays(day - 1).atTime(anchor.toLocalTime())
                        .atZone(SubscriptionSchedule.ZONE);
                if (candidate.isAfter(after)) return candidate;
            }
        }
        return null;
    }

    private static ZonedDateTime monthly(Rule rule, ZonedDateTime anchor, ZonedDateTime after) {
        // 日号始终取规则里的值再按当月天数截断，不会因为经过 2 月而永久漂移到 28 日
        List<Integer> days = split(rule.days());
        for (int period = 0; period <= MAX_PERIODS; period++) {
            var month = java.time.YearMonth.from(anchor).plusMonths((long) period * rule.interval());
            for (int day : days) {
                ZonedDateTime candidate = month.atDay(Math.min(day, month.lengthOfMonth()))
                        .atTime(anchor.toLocalTime()).atZone(SubscriptionSchedule.ZONE);
                if (candidate.isAfter(after)) return candidate;
            }
        }
        return null;
    }

    /** 规则的中文描述：不重复 / 每天 / 每 3 天 / 每周一、三、五 / 每 2 月 1 日、15日。 */
    public static String describe(String repeatType, Integer repeatInterval, String repeatDays) {
        Rule rule = normalize(repeatType, repeatInterval, repeatDays);
        if (rule.none()) return "不重复";
        boolean every = rule.interval() == 1;
        return switch (rule.type()) {
            case PxLifeReminder.REPEAT_DAILY -> every ? "每天" : "每 " + rule.interval() + " 天";
            case PxLifeReminder.REPEAT_WEEKLY -> (every ? "每" : "每 " + rule.interval() + " 周 ")
                    + String.join("、", split(rule.days()).stream().map(day -> WEEKDAYS[day - 1]).toList());
            default -> (every ? "每月" : "每 " + rule.interval() + " 月 ")
                    + String.join("、", split(rule.days()).stream().map(day -> day + "日").toList());
        };
    }

    private static List<Integer> split(String days) {
        List<Integer> values = new ArrayList<>();
        for (String token : days.split(",")) values.add(Integer.parseInt(token));
        return values;
    }

    private static String join(TreeSet<Integer> days) {
        return String.join(",", days.stream().map(String::valueOf).toList());
    }
}
