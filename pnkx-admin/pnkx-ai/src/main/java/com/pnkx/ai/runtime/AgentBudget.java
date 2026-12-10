package com.pnkx.ai.runtime;

import java.time.Duration;

/**
 * Per-profile upper bounds. Initial design values (report 90s/4 rounds/6 reads, knowledge
 * 60s/3 rounds/5 reads, parse 15s/1 generation + at most 1 repair) are adjusted by evaluation;
 * every request is additionally bounded by its wall-clock deadline.
 */
public record AgentBudget(int maxIters, int maxToolCalls, int maxReadCalls, Duration totalBudget) {
    public AgentBudget {
        if (maxIters < 1 || maxIters > 16) throw new IllegalArgumentException("maxIters 必须在 1-16 之间");
        if (maxToolCalls < 0 || maxToolCalls > 64) throw new IllegalArgumentException("maxToolCalls 必须在 0-64 之间");
        if (maxReadCalls < 0 || maxReadCalls > 64) throw new IllegalArgumentException("maxReadCalls 必须在 0-64 之间");
        if (totalBudget == null || totalBudget.isZero() || totalBudget.isNegative() || totalBudget.toSeconds() > 600) {
            throw new IllegalArgumentException("单次运行预算必须在 1-600 秒之间");
        }
    }
}
