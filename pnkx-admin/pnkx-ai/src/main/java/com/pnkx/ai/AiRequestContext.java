package com.pnkx.ai;

import java.time.Duration;
import java.util.UUID;

/** Immutable request metadata; capture before crossing a reactive/thread boundary. */
public record AiRequestContext(String userId, String sessionId, String requestId,
                               Boolean thinking, long deadlineNanos, String turnId) {
    public AiRequestContext(String userId, String sessionId, String requestId, Boolean thinking, long deadlineNanos) {
        this(userId, sessionId, requestId, thinking, deadlineNanos, requestId);
    }
    public static AiRequestContext create(String userId, String sessionId, String requestId,
                                          Boolean thinking, Duration budget) {
        if (budget == null || budget.isNegative() || budget.isZero()) {
            throw new IllegalArgumentException("AI请求预算必须大于0");
        }
        return new AiRequestContext(userId, sessionId, requestId == null ? UUID.randomUUID().toString() : requestId,
                thinking, System.nanoTime() + budget.toNanos());
    }

    public Duration remaining() {
        long nanos = deadlineNanos - System.nanoTime();
        if (nanos <= 0) throw new IllegalStateException("AI请求总时限已到");
        return Duration.ofNanos(nanos);
    }

    public boolean identified() { return userId != null && !userId.isBlank(); }
}
