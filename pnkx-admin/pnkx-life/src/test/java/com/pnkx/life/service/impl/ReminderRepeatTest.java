package com.pnkx.life.service.impl;

import com.pnkx.common.exception.ServiceException;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReminderRepeatTest {
    private static final ZoneId ZONE = SubscriptionSchedule.ZONE;

    private static ZonedDateTime at(String text) {
        return ZonedDateTime.parse("2026-" + text + "+08:00[Asia/Shanghai]");
    }

    private static ReminderRepeat.Rule rule(String type, Integer interval, String days) {
        return ReminderRepeat.normalize(type, interval, days);
    }

    private static ZonedDateTime next(String type, Integer interval, String days, ZonedDateTime anchor, ZonedDateTime after) {
        return ReminderRepeat.next(rule(type, interval, days), anchor, after);
    }

    @Test
    void dailyRepeatsAtTheSameClock() {
        var anchor = at("12-02T08:00");
        assertEquals(anchor.plusDays(1), next("daily", 1, null, anchor, anchor));
        assertEquals(anchor.plusDays(3), next("daily", 3, null, anchor, anchor));
        assertEquals(anchor, ReminderRepeat.first(rule("daily", 1, null), anchor));
    }

    @Test
    void lateDeliveryMovesToTomorrowInsteadOfRefiringToday() {
        // 06:00 的一次在 07:00 才投递（免打扰顺延或停机恢复）：下一次仍是明天 06:00
        var anchor = at("12-02T06:00");
        assertEquals(at("12-03T06:00"), next("daily", 1, null, anchor, anchor.withHour(7)));
    }

    @Test
    void weeklyPicksTheNextMatchingWeekday() {
        var wednesday = at("12-02T08:00");
        assertEquals(at("12-04T08:00"), next("weekly", 1, "1,3,5", wednesday, wednesday));
        assertEquals(at("12-07T08:00"), next("weekly", 1, "1,3,5", wednesday, at("12-04T08:00")));
        assertEquals(at("12-06T08:00"), next("weekly", 1, "7", wednesday, wednesday));
    }

    @Test
    void firstOccurrenceAlignsToTheSchedule() {
        // 周二说起“每周一三五”：首个触发是周三，而不是周二
        assertEquals(at("12-02T08:00"), ReminderRepeat.first(rule("weekly", 1, "1,3,5"), at("12-01T08:00")));
        // 周三说起：首个就是当天
        assertEquals(at("12-02T08:00"), ReminderRepeat.first(rule("weekly", 1, "1,3,5"), at("12-02T08:00")));
    }

    @Test
    void everySecondWeekStaysAlignedToTheAnchorWeek() {
        var wednesday = at("12-02T08:00");
        // 锚点所在周的周一是 11-30，每 2 周的周一依次是 12-14、12-28
        assertEquals(at("12-14T08:00"), next("weekly", 2, "1", wednesday, wednesday));
        assertEquals(at("12-28T08:00"), next("weekly", 2, "1", wednesday, at("12-14T08:00")));
    }

    @Test
    void monthlyClampsToMonthEndWithoutDrifting() {
        var january = ZonedDateTime.parse("2027-01-31T09:00+08:00[Asia/Shanghai]");
        var february = next("monthly", 1, "31", january, january);
        assertEquals(ZonedDateTime.parse("2027-02-28T09:00+08:00[Asia/Shanghai]"), february);
        // 经过 2 月后仍按规则里的 31 日推算，不会永久漂移到 28 日
        assertEquals(ZonedDateTime.parse("2027-03-31T09:00+08:00[Asia/Shanghai]"),
                next("monthly", 1, "31", february, february));
        assertEquals(ZonedDateTime.parse("2028-02-29T09:00+08:00[Asia/Shanghai]"),
                next("monthly", 1, "31", ZonedDateTime.parse("2028-01-31T09:00+08:00[Asia/Shanghai]"),
                        ZonedDateTime.parse("2028-01-31T09:00+08:00[Asia/Shanghai]")));
    }

    @Test
    void monthlyHonoursMultipleDaysAndInterval() {
        var january = ZonedDateTime.parse("2027-01-15T10:00+08:00[Asia/Shanghai]");
        assertEquals(ZonedDateTime.parse("2027-02-01T10:00+08:00[Asia/Shanghai]"),
                next("monthly", 1, "1,15", january, january));
        assertEquals(ZonedDateTime.parse("2027-03-01T10:00+08:00[Asia/Shanghai]"),
                next("monthly", 2, "1,15", january, january));
        // 日号在锚点日之前且当月已过：取下个月
        assertEquals(ZonedDateTime.parse("2027-02-01T10:00+08:00[Asia/Shanghai]"),
                next("monthly", 1, "1", january, january));
    }

    @Test
    void oneOffRuleHasNoNextOccurrence() {
        var anchor = at("12-02T08:00");
        assertNull(next("none", null, null, anchor, anchor));
        assertEquals(anchor, ReminderRepeat.first(rule(null, null, null), anchor));
        assertTrue(rule("", 5, null).none());
    }

    @Test
    void normalizeCanonicalisesDaysAndRejectsInvalidRules() {
        assertEquals("1,3,5", rule("weekly", 2, "5, 1，3").days());
        assertEquals(2, rule("weekly", 2, "5, 1，3").interval());
        assertEquals("1,15", rule("monthly", null, "15、1").days());

        assertThrows(ServiceException.class, () -> rule("weekly", 1, null));
        assertThrows(ServiceException.class, () -> rule("monthly", 1, " "));
        assertThrows(ServiceException.class, () -> rule("weekly", 1, "8"));
        assertThrows(ServiceException.class, () -> rule("monthly", 1, "32"));
        assertThrows(ServiceException.class, () -> rule("weekly", 1, "周一"));
        assertThrows(ServiceException.class, () -> rule("daily", 1, "1"));
        assertThrows(ServiceException.class, () -> rule("none", 1, "1"));
        assertThrows(ServiceException.class, () -> rule("daily", 0, null));
        assertThrows(ServiceException.class, () -> rule("daily", 366, null));
        assertThrows(ServiceException.class, () -> rule("hourly", 1, null));
    }

    @Test
    void describeSpeaksChinese() {
        assertEquals("不重复", ReminderRepeat.describe(null, null, null));
        assertEquals("每天", ReminderRepeat.describe("daily", 1, null));
        assertEquals("每 3 天", ReminderRepeat.describe("daily", 3, null));
        assertEquals("每周一、周三、周五", ReminderRepeat.describe("weekly", 1, "1,3,5"));
        assertEquals("每 2 周 周日", ReminderRepeat.describe("weekly", 2, "7"));
        assertEquals("每月1日、15日", ReminderRepeat.describe("monthly", 1, "15,1"));
    }
}
