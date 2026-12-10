package com.pnkx.life.service.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 服务端签发并保管的报告证据。模型只能引用这里签发的 evidenceId，不能自行书写金额、
 * 日期或百分比数值；每条证据记录指标键、精确值、单位、来源类型与实际起止日期。
 */
public final class ReportEvidenceRegistry {

    public record Entry(
            String evidenceId,
            String metricKey,
            String value,
            String unit,
            String sourceType,
            String sourceRef,
            LocalDate rangeStart,
            LocalDate rangeEnd) {}

    private final List<Entry> entries = new ArrayList<>();
    private final String prefix;

    public ReportEvidenceRegistry(String prefix) {
        this.prefix = prefix == null || prefix.isBlank() ? "ev" : prefix;
    }

    public String issue(String metricKey, BigDecimal value, String unit, String sourceType,
                        String sourceRef, LocalDate rangeStart, LocalDate rangeEnd) {
        if (metricKey == null || metricKey.isBlank()) throw new IllegalArgumentException("指标键无效");
        if (entries.size() >= 200) throw new IllegalStateException("单份报告证据数超限");
        String evidenceId = prefix + "-" + (entries.size() + 1);
        // 金额与百分比保留调用方给定的刻度（DECIMAL(18,2) 与 setScale(2)），不静默去掉尾零。
        entries.add(new Entry(evidenceId, metricKey,
                value == null ? "0" : value.toPlainString(),
                unit == null ? "" : unit,
                sourceType == null ? "computed" : sourceType,
                sourceRef,
                rangeStart, rangeEnd));
        return evidenceId;
    }

    public boolean issued(String evidenceId) { return find(evidenceId) != null; }

    public Entry find(String evidenceId) {
        if (evidenceId == null) return null;
        return entries.stream().filter(entry -> entry.evidenceId().equals(evidenceId)).findFirst().orElse(null);
    }

    public List<Entry> entries() { return List.copyOf(entries); }
}
