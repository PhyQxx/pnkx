package com.pnkx.life.service.impl;

import com.pnkx.life.domain.po.PxBookkeepingRecord;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookkeepingDuplicatesTest {
    private static final String ORDER = "4200001234567890123456789012";

    private static PxBookkeepingRecord record(long id, String time, String money, String remark) {
        PxBookkeepingRecord record = new PxBookkeepingRecord();
        record.setId(id);
        record.setCreateBy("1");
        record.setPayTime(Timestamp.valueOf(LocalDateTime.parse(time)));
        record.setMoney(new BigDecimal(money));
        record.setRemark(remark);
        return record;
    }

    private static List<Long> ids(BookkeepingDuplicates.Group group) {
        return group.records().stream().map(PxBookkeepingRecord::getId).toList();
    }

    @Test
    void sameDayAndSameAmountIsSuspicious() {
        var lunch = record(1, "2026-11-03T12:00:00", "28.50", "午饭");
        assertTrue(BookkeepingDuplicates.sameBill(lunch, record(2, "2026-11-03T18:30:00", "28.50", "晚饭")));
    }

    @Test
    void amountIsComparedToTheCent() {
        var lunch = record(1, "2026-11-03T12:00:00", "28.50", "午饭");
        // 相差一分钱是两笔不同的账；不足一分的浮点噪声视为同金额
        assertFalse(BookkeepingDuplicates.sameBill(lunch, record(2, "2026-11-03T12:00:00", "28.51", "午饭")));
        assertTrue(BookkeepingDuplicates.sameBill(lunch, record(3, "2026-11-03T12:00:00", "28.504", "午饭")));
    }

    @Test
    void sameAmountOnAnotherDayIsNotDuplicate() {
        var lunch = record(1, "2026-11-03T12:00:00", "28.50", "午饭");
        assertFalse(BookkeepingDuplicates.sameBill(lunch, record(2, "2026-11-04T12:00:00", "28.50", "午饭")));
        assertFalse(BookkeepingDuplicates.sameBill(lunch, record(3, "2026-11-03T12:00:00", "30.00", "午饭")));
    }

    @Test
    void sameOrderNumberMatchesEvenOnAnotherDay() {
        var imported = record(1, "2026-11-03T12:00:00", "100.00", "微信转账 / 张三 / 微信单号:" + ORDER);
        assertTrue(BookkeepingDuplicates.sameBill(imported,
                record(2, "2026-11-05T09:00:00", "100.00", "微信转账 / 张三 / 微信单号:" + ORDER)));
        // 一条标注了单号，另一条只是备注里提到这个单号
        assertTrue(BookkeepingDuplicates.sameBill(imported, record(3, "2026-11-03T12:00:00", "77.00", "转账给张三 " + ORDER)));
        var otherOrder = record(4, "2026-11-03T12:00:00", "50.00", "微信转账 / 李四 / 微信单号:4200009876543210987654321098");
        assertFalse(BookkeepingDuplicates.sameBill(imported, otherOrder));
    }

    @Test
    void placeholderOrderNumbersAreIgnored() {
        // 微信账单里没有单号的行记为 “/”；过短的占位符不能当作单号，否则几乎全部命中
        var slash = record(1, "2026-11-03T12:00:00", "5.00", "红包 / 微信单号:/");
        var other = record(2, "2026-11-04T12:00:00", "60.00", "微信红包 / 微信单号:/");
        assertNull(BookkeepingDuplicates.orderNo(slash.getRemark()));
        assertNull(BookkeepingDuplicates.orderNo("微信单号:1"));
        assertEquals(ORDER, BookkeepingDuplicates.orderNo("微信转账 / 张三 / 微信单号:" + ORDER));
        assertFalse(BookkeepingDuplicates.sameBill(slash, other));
    }

    @Test
    void importPreviewOnlyComparesRecordsOfTheSameCreator() {
        var candidate = record(9, "2026-11-03T12:00:00", "28.50", "餐饮 / 麦当劳 / 微信单号:" + ORDER);
        var mine = record(1, "2026-11-03T12:00:00", "28.50", "午饭");
        var theirs = record(2, "2026-11-03T12:00:00", "28.50", "午饭");
        theirs.setCreateBy("2");

        assertFalse(BookkeepingDuplicates.matchesAny(candidate, List.of(theirs)));
        assertTrue(BookkeepingDuplicates.matchesAny(candidate, List.of(theirs, mine)));
    }

    @Test
    void importPreviewComparesByCalendarDay() {
        var candidate = record(9, "2026-11-03T23:30:00", "28.50", "夜宵 / 微信单号:" + ORDER);
        // 同一天的不同时刻算重复，跨到第二天不算
        assertTrue(BookkeepingDuplicates.matchesAny(candidate, List.of(record(1, "2026-11-03T00:10:00", "28.50", "夜宵"))));
        assertFalse(BookkeepingDuplicates.matchesAny(candidate, List.of(record(2, "2026-11-04T00:10:00", "28.50", "夜宵"))));
    }

    @Test
    void groupingChainsRecordsAndKeepsSinglesOut() {
        var first = record(1, "2026-11-03T12:00:00", "28.50", "午饭");
        // 第二条与第一条同日同金额，又与第三条同单号：三条归入同一组
        var second = record(2, "2026-11-03T12:00:00", "28.50", "午饭 订单号:100000233");
        var third = record(3, "2026-11-05T12:00:00", "10.00", "订单号:100000233");
        var alone = record(4, "2026-11-06T12:00:00", "66.00", "买书");

        List<BookkeepingDuplicates.Group> groups = BookkeepingDuplicates.group(List.of(alone, third, second, first));

        assertEquals(1, groups.size());
        assertEquals(List.of(1L, 2L, 3L), ids(groups.get(0)));
        assertEquals("同日同金额、同单号", groups.get(0).reason());
    }

    @Test
    void groupsAreOrderedByLatestFirst() {
        List<BookkeepingDuplicates.Group> groups = BookkeepingDuplicates.group(List.of(
                record(1, "2026-11-03T12:00:00", "28.50", "午饭"),
                record(3, "2026-11-03T12:00:00", "28.50", "午饭"),
                record(2, "2026-12-03T12:00:00", "15.00", "咖啡"),
                record(4, "2026-12-03T12:00:00", "15.00", "咖啡")));

        assertEquals(List.of(List.of(2L, 4L), List.of(1L, 3L)),
                groups.stream().map(BookkeepingDuplicatesTest::ids).toList());
        assertEquals("同日同金额", groups.get(0).reason());
        assertTrue(BookkeepingDuplicates.group(List.of(record(9, "2026-12-03T12:00:00", "15.00", "咖啡"))).isEmpty());
    }
}
