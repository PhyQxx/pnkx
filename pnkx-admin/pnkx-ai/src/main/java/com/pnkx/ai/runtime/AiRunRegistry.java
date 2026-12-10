package com.pnkx.ai.runtime;

import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.domain.po.PxAiRun;
import com.pnkx.ai.domain.po.PxAiRunSpan;
import com.pnkx.ai.mapper.PxAiRunMapper;
import com.pnkx.ai.mapper.PxAiRunSpanMapper;
import com.pnkx.ai.security.AiExecutionPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Dedup, persistence and span recording for runs. The same (actorKey, channel, requestId)
 * dedups to the existing run; the same key with a different input digest is a conflict.
 * Persistence failures here degrade observability only — they never fabricate a successful run.
 */
@Component
public class AiRunRegistry {
    public static class DedupConflictException extends IllegalStateException {
        public DedupConflictException() { super("请求编号已用于其他内容，请重新发送"); }
    }

    private static final Logger logger = LoggerFactory.getLogger(AiRunRegistry.class);
    private final PxAiRunMapper runs;
    private final PxAiRunSpanMapper spans;
    private final AtomicLong spanSeq = new AtomicLong();

    public AiRunRegistry(PxAiRunMapper runs, PxAiRunSpanMapper spans) {
        this.runs = runs;
        this.spans = spans;
    }

    public record Registration(long runId, boolean reused) {}

    /** Insert a running row; an identical in-flight/finished dedup key reuses that run. */
    public Registration begin(AgentRunRequest request, AiExecutionPrincipal principal, String inputHash,
                              String configVersion, String promptVersion, String schemaVersion, Long modelId) {
        AiRequestContext context = request.context();
        String requestKey = sha256(context.requestId() == null ? context.turnId() : context.requestId());
        try {
            PxAiRun existing = runs.selectByDedupKey(principal.actorKey(), request.channel(), requestKey);
            if (existing != null) return reuseOrConflict(existing, inputHash);
        } catch (Exception unavailable) {
            logger.warn("运行去重查询不可用，按无追踪运行继续");
            return new Registration(syntheticId(), false);
        }
        PxAiRun run = new PxAiRun();
        run.setActorKey(principal.actorKey());
        run.setOwnerId(principal.userId());
        run.setChannel(request.channel());
        run.setRequestKey(requestKey);
        run.setInputHash(inputHash);
        run.setProfile(request.profileKey());
        run.setSessionId(context.sessionId());
        run.setTurnId(context.turnId());
        run.setStatus("running");
        run.setConfigVersion(configVersion);
        run.setPromptVersion(promptVersion);
        run.setSchemaVersion(schemaVersion);
        run.setModelId(modelId);
        run.setDeadlineAt(LocalDateTime.ofInstant(
                Instant.ofEpochMilli(System.currentTimeMillis() + context.remaining().toMillis()),
                ZoneOffset.UTC));
        try {
            runs.insert(run);
        } catch (Exception duplicate) {
            try {
                PxAiRun raced = runs.selectByDedupKey(principal.actorKey(), request.channel(), requestKey);
                if (raced != null) return reuseOrConflict(raced, inputHash);
            } catch (Exception ignored) {
                // fall through to degraded tracking below
            }
            logger.warn("运行登记不可用，本次按无追踪运行继续");
            return new Registration(syntheticId(), false);
        }
        if (run.getId() == null) return new Registration(syntheticId(), false);
        return new Registration(run.getId(), false);
    }

    private Registration reuseOrConflict(PxAiRun existing, String inputHash) {
        if (!existing.getInputHash().equals(inputHash)) throw new DedupConflictException();
        return new Registration(existing.getId(), true);
    }

    /** 观测降级不是业务失败：负数 ID 只在本进程内用于日志关联，不落库。 */
    private static long syntheticId() { return -System.nanoTime(); }

    public void complete(long runId, AgentRunResult result, String resultRef) {
        PxAiRun row = new PxAiRun();
        row.setId(runId);
        row.setStatus(switch (result.status()) {
            case SUCCEEDED -> "succeeded";
            case FAILED -> "failed";
            case CANCELLED -> "cancelled";
            case TIMEOUT -> "failed";
        });
        row.setErrorCode(result.errorCode());
        if (result.usage() != null && result.usage().usageSource() != AgentRunResult.UsageSource.UNKNOWN) {
            row.setInputTokens(result.usage().inputTokens());
            row.setOutputTokens(result.usage().outputTokens());
            row.setUsageSource(result.usage().usageSource().name().toLowerCase());
        } else {
            row.setUsageSource("unknown");
        }
        row.setResultRef(resultRef);
        try {
            if (row.getStatus().equals("cancelled")) runs.markCancelled(runId, result.errorCode());
            else runs.complete(row);
        } catch (Exception e) {
            logger.warn("运行状态落库失败 runId={}", runId, e);
        }
    }

    public void span(long runId, String kind, String safeName, String status, long durationMs,
                     AgentRunResult.AgentRunUsage usage) {
        PxAiRunSpan span = new PxAiRunSpan();
        span.setRunId(runId);
        span.setSpanId(kind + "-" + spanSeq.incrementAndGet());
        span.setKind(kind);
        span.setSafeName(safeName == null ? "unknown" : safeName.substring(0, Math.min(safeName.length(), 128)));
        span.setStatus(status);
        span.setDurationMs(durationMs);
        if (usage != null && usage.usageSource() != AgentRunResult.UsageSource.UNKNOWN) {
            span.setInputTokens(usage.inputTokens());
            span.setOutputTokens(usage.outputTokens());
            span.setUsageSource(usage.usageSource().name().toLowerCase());
        } else {
            span.setUsageSource("unknown");
        }
        try {
            spans.insert(span);
        } catch (Exception e) {
            logger.warn("运行子步骤落库失败 runId={} kind={}", runId, kind, e);
        }
    }

    public PxAiRun find(long runId) {
        try {
            return runs.selectById(runId);
        } catch (Exception e) {
            return null;
        }
    }

    /** 跨实例取消只改状态；持有租约的实例由自身流水线感知并停止后续步骤。 */
    public boolean requestCancel(long runId, AiExecutionPrincipal principal) {
        PxAiRun run = find(runId);
        if (run == null) return false;
        if (principal.identified()) {
            if (run.getOwnerId() == null || !run.getOwnerId().equals(principal.userId())) return false;
        } else if (!run.getActorKey().equals(principal.actorKey())) {
            return false;
        }
        try {
            return runs.markCancelled(runId, "CANCELLED_BY_REQUEST") > 0;
        } catch (Exception e) {
            return false;
        }
    }

    public static String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
