package com.pnkx.ai.observability;

import com.pnkx.ai.runtime.AgentRunResult;
import com.pnkx.ai.runtime.AgentRunResult.AgentRunUsage;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ChatUsage;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Aggregates per-run token usage. Model-reported values win; missing usage is recorded as
 * UNKNOWN, never as zero billed tokens. Retries, structural repairs and compaction calls are
 * separate spans that roll up into the parent run.
 */
public final class UsageCollector {
    private final AtomicLong inputTokens = new AtomicLong();
    private final AtomicLong outputTokens = new AtomicLong();
    private volatile boolean modelReported = false;
    private volatile boolean seenAny = false;

    public void accept(ChatResponse response) {
        if (response == null || response.getUsage() == null) return;
        ChatUsage usage = response.getUsage();
        seenAny = true;
        inputTokens.addAndGet(Math.max(0, usage.getInputTokens()));
        outputTokens.addAndGet(Math.max(0, usage.getOutputTokens()));
        modelReported = true;
    }

    public boolean isEmpty() { return !seenAny; }

    public AgentRunUsage snapshot() {
        if (!seenAny) return AgentRunUsage.unknown();
        return new AgentRunUsage(inputTokens.get(), outputTokens.get(),
                modelReported ? AgentRunResult.UsageSource.MODEL_REPORTED : AgentRunResult.UsageSource.ESTIMATED);
    }
}
