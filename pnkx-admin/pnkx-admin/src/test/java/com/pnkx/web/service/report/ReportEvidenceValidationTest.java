package com.pnkx.web.service.report;

import com.pnkx.life.service.report.ReportDraft;
import com.pnkx.life.service.report.ReportEvidenceRegistry;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** C08/C02 部分：证据签发、占位符校验与后端数值填入。 */
class ReportEvidenceValidationTest {

    private ReportEvidenceRegistry registry() {
        ReportEvidenceRegistry evidence = new ReportEvidenceRegistry("ev");
        evidence.issue("cur.expense.total", new BigDecimal("1234.50"), "元", "bookkeeping",
                "px_bookkeeping_record:2026-12-01~2026-12-10", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10));
        evidence.issue("growth.expense", new BigDecimal("12.50"), "%", "computed", "week:2026-12-01~2026-12-10",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10));
        return evidence;
    }

    @Test
    void 只允许引用已签发证据() {
        ReportEvidenceRegistry evidence = registry();

        ReportDraft valid = draft("## 消费\n本期总支出 {m:ev-1}，环比 {m:ev-2}。");
        assertDoesNotThrow(() -> AgentReportApplicationService.validateDraft(valid, evidence));

        ReportDraft forged = draft("## 消费\n本期总支出 {m:ev-99}。");
        assertThrows(IllegalArgumentException.class,
                () -> AgentReportApplicationService.validateDraft(forged, evidence));
    }

    @Test
    void 渲染时后端填入精确数值() {
        ReportEvidenceRegistry evidence = registry();
        Set<String> usedRefs = new LinkedHashSet<>();
        String rendered = AgentReportApplicationService.renderRefs(
                "本期总支出 {m:ev-1}，环比增长 {m:ev-2}。", evidence, usedRefs);

        assertEquals("本期总支出 1234.50元，环比增长 12.50%。", rendered);
        assertEquals(Set.of("ev-1", "ev-2"), usedRefs);
    }

    @Test
    void 结构与边界校验() {
        ReportEvidenceRegistry evidence = registry();

        ReportDraft noTitle = draft(null, "## 内容 {m:ev-1}");
        noTitle.setTitle("");
        assertThrows(IllegalArgumentException.class,
                () -> AgentReportApplicationService.validateDraft(noTitle, evidence));

        ReportDraft emptySections = new ReportDraft();
        emptySections.setTitle("标题");
        emptySections.setSections(List.of());
        assertThrows(IllegalArgumentException.class,
                () -> AgentReportApplicationService.validateDraft(emptySections, evidence));

        ReportDraft tooLong = draft("## 内容 " + "长".repeat(20001));
        assertThrows(IllegalArgumentException.class,
                () -> AgentReportApplicationService.validateDraft(tooLong, evidence));
    }

    private static ReportDraft draft(String markdown) {
        return draft("测试标题", markdown);
    }

    private static ReportDraft draft(String title, String markdown) {
        ReportDraft.Section section = new ReportDraft.Section();
        section.setHeading("消费");
        section.setMarkdown(markdown);
        ReportDraft draft = new ReportDraft();
        draft.setTitle(title);
        draft.setSections(List.of(section));
        return draft;
    }
}
