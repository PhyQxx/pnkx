package com.pnkx.ai.observability;

import com.pnkx.ai.runtime.AgentRunResult;

/**
 * Unified run/model/tool lifecycle observation. Implementations record only tool names, safe
 * field digests, status and duration; raw question text, document bodies, credentials and
 * internal reasoning must never be recorded.
 */
public interface AgentRunObserver {

    default void onRunStart(String runId, String profileKey, String channel, String actorKey) {}

    default void onModelStart(String runId, String spanId) {}

    default void onModelEnd(String runId, String spanId, long durationMs, boolean success,
                            AgentRunResult.AgentRunUsage usage) {}

    default void onToolStart(String runId, String spanId, String toolName) {}

    default void onToolEnd(String runId, String spanId, String toolName, long durationMs, boolean success) {}

    default void onRunEnd(String runId, String status, long durationMs, String errorCategory,
                          AgentRunResult.AgentRunUsage usage) {}
}
