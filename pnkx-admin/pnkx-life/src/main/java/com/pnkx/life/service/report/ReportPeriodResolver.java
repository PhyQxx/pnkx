package com.pnkx.life.service.report;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

/**
 * 报告周期解析。兼容旧语义：week=本周一至今天、month=本月一日至今天、year=本年一日至今天；
 * 比较周期显式区分「相同长度回看」与「完整自然周期」，日历月/闰年按自然日期解析，
 * 不用固定 30/365 天替代。数据库时间条件一律使用 [start 00:00, end+1 00:00)。
 */
public final class ReportPeriodResolver {

    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private ReportPeriodResolver() {}

    /** 旧入口兼容语义不变；未知 period 视为 month（与旧实现一致）。 */
    public static LocalDate calculateStartDate(String period, LocalDate now) {
        if ("week".equals(period)) {
            return now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        }
        if ("year".equals(period)) {
            return now.withDayOfYear(1);
        }
        return now.withDayOfMonth(1);
    }

    public enum CompareMode { NONE, SAME_ELAPSED, FULL_PREVIOUS }

    /** 已绑定的报告范围；end 为含当天。 */
    public record Range(String period, LocalDate start, LocalDate endInclusive) {
        public Range {
            if (start == null || endInclusive == null || endInclusive.isBefore(start)) {
                throw new IllegalArgumentException("报告范围起止无效");
            }
        }

        public LocalDate startExclusiveEnd() { return endInclusive.plusDays(1); }

        public long lengthDays() {
            return java.time.temporal.ChronoUnit.DAYS.between(start, endInclusive) + 1;
        }

        public boolean includesLeapDay() {
            for (int year = start.getYear(); year <= endInclusive.getYear(); year++) {
                if (!Year.isLeap(year)) continue;
                LocalDate leapDay = LocalDate.of(year, 2, 29);
                if (!leapDay.isBefore(start) && !leapDay.isAfter(endInclusive)) return true;
            }
            return false;
        }
    }

    /** 本期范围；旧 period 语义保持不变。 */
    public static Range resolveCurrent(String period, LocalDate today) {
        return new Range(period, calculateStartDate(period, today), today);
    }

    /** 自定义范围（新参数）：显式起止，不改变旧 period 含义。 */
    public static Range resolveCustom(LocalDate start, LocalDate endInclusive) {
        return new Range("custom", start, endInclusive);
    }

    /** 上期范围；报告展示两个实际起止日期，不静默改变旧 period 含义。 */
    public static Range resolvePrevious(Range current, CompareMode mode) {
        return switch (mode) {
            case NONE -> null;
            case SAME_ELAPSED -> {
                long length = current.lengthDays();
                yield new Range(current.period(), current.start().minusDays(length), current.start().minusDays(1));
            }
            case FULL_PREVIOUS -> new Range(current.period(), previousNaturalStart(current), previousNaturalEnd(current));
        };
    }

    private static LocalDate previousNaturalStart(Range current) {
        return switch (current.period()) {
            case "week" -> current.start().minusDays(7);
            case "year" -> current.start().minusYears(1);
            // month/custom：完整自然月回看
            default -> current.start().minusMonths(1).withDayOfMonth(1);
        };
    }

    private static LocalDate previousNaturalEnd(Range current) {
        return switch (current.period()) {
            case "week" -> current.start().minusDays(1);
            case "year" -> {
                LocalDate start = current.start().minusYears(1);
                yield start.withDayOfYear(Year.of(start.getYear()).length());
            }
            default -> {
                LocalDate first = current.start().minusMonths(1).withDayOfMonth(1);
                yield first.withDayOfMonth(first.lengthOfMonth());
            }
        };
    }

    /** 增长率：分母为零返回 null 与原因，不输出无穷大。 */
    public record Growth(java.math.BigDecimal rate, String reason) {
        public static Growth of(java.math.BigDecimal current, java.math.BigDecimal previous) {
            if (previous == null || previous.compareTo(java.math.BigDecimal.ZERO) == 0) {
                if (current == null || current.compareTo(java.math.BigDecimal.ZERO) == 0) {
                    return new Growth(null, "上期与本期均为零，无增长率");
                }
                return new Growth(null, "上期为零，无法计算增长率");
            }
            if (current == null) return new Growth(null, "本期无数据");
            return new Growth(current.subtract(previous)
                    .divide(previous, 4, java.math.RoundingMode.HALF_UP), null);
        }
    }
}
