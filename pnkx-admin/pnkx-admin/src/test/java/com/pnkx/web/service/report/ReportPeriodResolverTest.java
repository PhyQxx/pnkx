package com.pnkx.web.service.report;

import com.pnkx.life.service.report.ReportPeriodResolver;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** C03：周/月/年、跨月、闰年及零分母口径。 */
class ReportPeriodResolverTest {

    @Test
    void 旧period语义保持不变() {
        LocalDate now = LocalDate.of(2026, 9, 24);
        assertEquals(LocalDate.of(2026, 9, 21), ReportPeriodResolver.calculateStartDate("week", now));
        assertEquals(LocalDate.of(2026, 9, 1), ReportPeriodResolver.calculateStartDate("month", now));
        assertEquals(LocalDate.of(2026, 1, 1), ReportPeriodResolver.calculateStartDate("year", now));
        // 未知 period 与旧实现一致回退月度
        assertEquals(LocalDate.of(2026, 9, 1), ReportPeriodResolver.calculateStartDate("quarter", now));
    }

    @Test
    void 相同长度回看与完整自然周期区分() {
        // 10月15日：month 从 10-01 起，已过 15 天
        LocalDate today = LocalDate.of(2026, 10, 15);
        ReportPeriodResolver.Range current = ReportPeriodResolver.resolveCurrent("month", today);
        assertEquals(LocalDate.of(2026, 10, 1), current.start());
        assertEquals(today, current.endInclusive());

        ReportPeriodResolver.Range sameElapsed = ReportPeriodResolver.resolvePrevious(
                current, ReportPeriodResolver.CompareMode.SAME_ELAPSED);
        // 相同已过天数：紧邻的等长窗口 9-16 ~ 9-30（15 天）
        assertEquals(LocalDate.of(2026, 9, 16), sameElapsed.start());
        assertEquals(LocalDate.of(2026, 9, 30), sameElapsed.endInclusive());
        assertEquals(current.lengthDays(), sameElapsed.lengthDays());

        ReportPeriodResolver.Range fullPrevious = ReportPeriodResolver.resolvePrevious(
                current, ReportPeriodResolver.CompareMode.FULL_PREVIOUS);
        // 完整自然周期：9 月整月
        assertEquals(LocalDate.of(2026, 9, 1), fullPrevious.start());
        assertEquals(LocalDate.of(2026, 9, 30), fullPrevious.endInclusive());
    }

    @Test
    void 闰年二月按自然日期解析() {
        LocalDate today = LocalDate.of(2024, 3, 5);
        ReportPeriodResolver.Range month = ReportPeriodResolver.resolveCurrent("month", today);
        assertEquals(LocalDate.of(2024, 3, 1), month.start());

        ReportPeriodResolver.Range fullPrevious = ReportPeriodResolver.resolvePrevious(
                month, ReportPeriodResolver.CompareMode.FULL_PREVIOUS);
        assertEquals(LocalDate.of(2024, 2, 1), fullPrevious.start());
        assertEquals(LocalDate.of(2024, 2, 29), fullPrevious.endInclusive()); // 闰年自然月末
        assertTrue(fullPrevious.includesLeapDay());

        ReportPeriodResolver.Range nonLeap = ReportPeriodResolver.resolvePrevious(
                ReportPeriodResolver.resolveCurrent("month", LocalDate.of(2026, 3, 5)),
                ReportPeriodResolver.CompareMode.FULL_PREVIOUS);
        assertEquals(LocalDate.of(2026, 2, 28), nonLeap.endInclusive());
        assertFalse(nonLeap.includesLeapDay());
    }

    @Test
    void 年度比较回看完整自然年() {
        ReportPeriodResolver.Range year = ReportPeriodResolver.resolveCurrent("year", LocalDate.of(2026, 3, 5));
        ReportPeriodResolver.Range previous = ReportPeriodResolver.resolvePrevious(
                year, ReportPeriodResolver.CompareMode.FULL_PREVIOUS);
        assertEquals(LocalDate.of(2025, 1, 1), previous.start());
        assertEquals(LocalDate.of(2025, 12, 31), previous.endInclusive());
    }

    @Test
    void 零分母增长率返回原因不输出无穷大() {
        ReportPeriodResolver.Growth zeroBoth = ReportPeriodResolver.Growth.of(BigDecimal.ZERO, BigDecimal.ZERO);
        assertNull(zeroBoth.rate());
        assertNotNull(zeroBoth.reason());

        ReportPeriodResolver.Growth zeroPrevious = ReportPeriodResolver.Growth.of(
                new BigDecimal("123.45"), BigDecimal.ZERO);
        assertNull(zeroPrevious.rate());
        assertNotNull(zeroPrevious.reason());

        ReportPeriodResolver.Growth normal = ReportPeriodResolver.Growth.of(
                new BigDecimal("120"), new BigDecimal("100"));
        assertEquals(new BigDecimal("0.2000"), normal.rate());
        assertNull(normal.reason());
    }

    @Test
    void 无效范围拒绝() {
        assertThrows(IllegalArgumentException.class, () -> new ReportPeriodResolver.Range(
                "custom", LocalDate.of(2026, 2, 10), LocalDate.of(2026, 2, 1)));
    }
}
