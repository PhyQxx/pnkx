package com.pnkx.ai.runtime;

import com.pnkx.ai.security.AiExecutionPrincipal;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * One started run. The internal replay sink is the single execution source: SSE subscribers
 * and {@link #result()} observe the same stream, so a run can never generate twice. Events are
 * small lifecycle records (tool names, sections, text deltas, final text) — replay to late
 * subscribers is bounded by the run lifetime and does not imply Last-Event-ID resume support.
 */
public final class RunExecution {
    private final long rowId;
    private final String runId;
    private final AiExecutionPrincipal owner;
    private final AtomicBoolean cancelRequested = new AtomicBoolean();
    private final AtomicBoolean finishing = new AtomicBoolean();
    private final AtomicReference<Disposable> inFlight = new AtomicReference<>();
    private final AtomicLong seq = new AtomicLong();
    private final AtomicReference<AgentRunResult> terminal = new AtomicReference<>();
    private final AtomicBoolean completed = new AtomicBoolean();
    private volatile Disposable pipeline;
    final Sinks.Many<AiRunEvent> sink = Sinks.many().replay().all();

    RunExecution(long rowId) {
        this(rowId, null);
    }

    RunExecution(long rowId, AiExecutionPrincipal owner) {
        this.rowId = rowId;
        this.runId = String.valueOf(rowId);
        this.owner = owner;
    }

    public String runId() { return runId; }

    public long rowId() { return rowId; }

    /** Whether {@code other} is the same actor as the one this run was started for. */
    boolean ownedBy(AiExecutionPrincipal other) {
        return owner != null && other != null && owner.actorKey().equals(other.actorKey());
    }

    /** Live + replayed event stream; already-terminated runs replay to completion. */
    public reactor.core.publisher.Flux<AiRunEvent> events() { return sink.asFlux(); }

    public Mono<AgentRunResult> result() {
        return Mono.defer(() -> {
            AgentRunResult done = terminal.get();
            if (done != null) return Mono.just(done);
            return events()
                    .filter(event -> AiRunEvent.RESULT.equals(event.type()) || AiRunEvent.ERROR.equals(event.type()))
                    .next()
                    .flatMap(event -> done != null ? Mono.just(done) : Mono.just(toResult(event)))
                    .switchIfEmpty(Mono.error(new IllegalStateException("运行未产生结果")));
        });
    }

    public boolean isDone() { return completed.get(); }

    public AgentRunResult terminalResult() { return terminal.get(); }

    void bind(Disposable pipeline) { this.pipeline = pipeline; }

    /** 注册正在进行的模型调用：取消时直接停止它，不依赖运行线程被中断。 */
    void track(Disposable call) {
        Disposable previous = inFlight.getAndSet(call);
        if (previous != null && previous != call && !previous.isDisposed()) previous.dispose();
        // 取消可能先于登记到达（调用在订阅瞬间就已开始输出）
        if (cancelRequested.get() && !call.isDisposed()) call.dispose();
    }

    /** 第一个到达的收尾请求胜出：取消与失败竞态时只落库一次，保留取消态。 */
    boolean claimFinish() { return finishing.compareAndSet(false, true); }

    void dispose() {
        cancelRequested.set(true);
        Disposable call = inFlight.getAndSet(null);
        if (call != null && !call.isDisposed()) call.dispose();
        Disposable d = pipeline;
        if (d != null && !d.isDisposed()) d.dispose();
    }

    void complete(AgentRunResult result) {
        if (!completed.compareAndSet(false, true)) return;
        terminal.set(result);
        com.alibaba.fastjson2.JSONObject data = new com.alibaba.fastjson2.JSONObject();
        if (result.text() != null) data.put("text", result.text());
        if (result.errorCode() != null) data.put("errorCode", result.errorCode());
        data.put("status", result.status().name());
        if (result.usage() != null && result.usage().usageSource() != AgentRunResult.UsageSource.UNKNOWN) {
            data.put("usage", new com.alibaba.fastjson2.JSONObject()
                    .fluentPut("inputTokens", result.usage().inputTokens())
                    .fluentPut("outputTokens", result.usage().outputTokens())
                    .fluentPut("usageSource", result.usage().usageSource().name()));
        } else {
            data.put("usage", new com.alibaba.fastjson2.JSONObject().fluentPut("usageSource", "UNKNOWN"));
        }
        AiRunEvent event = AiRunEvent.of(runId, seq.incrementAndGet(),
                result.status() == AgentRunResult.Status.SUCCEEDED ? AiRunEvent.RESULT : AiRunEvent.ERROR, data);
        tryEmit(event);
        // done 事件是 SSE 收尾契约：前端以此判定运行终态到达
        tryEmit(AiRunEvent.of(runId, seq.incrementAndGet(), AiRunEvent.DONE, new com.alibaba.fastjson2.JSONObject()));
        try {
            sink.tryEmitComplete();
        } catch (Exception ignored) {
        }
    }

    long nextSeq() { return seq.incrementAndGet(); }

    void emit(AiRunEvent event) { tryEmit(event); }

    private void tryEmit(AiRunEvent event) {
        for (int attempt = 0; attempt < 16; attempt++) {
            Sinks.EmitResult result = sink.tryEmitNext(event);
            if (result.isSuccess()) return;
            if (result == Sinks.EmitResult.FAIL_OVERFLOW) {
                java.util.concurrent.locks.LockSupport.parkNanos(500_000L);
                continue;
            }
            return; // sink terminated (cancelled/completed): drop further events
        }
    }

    private AgentRunResult toResult(AiRunEvent event) {
        String errorCode = event.data() == null ? null : event.data().getString("errorCode");
        if (AiRunEvent.RESULT.equals(event.type())) {
            return new AgentRunResult(runId, AgentRunResult.Status.SUCCEEDED,
                    event.data() == null ? null : event.data().getString("text"), null,
                    AgentRunResult.AgentRunUsage.unknown());
        }
        return new AgentRunResult(runId, AgentRunResult.Status.FAILED, null,
                errorCode == null ? "RUN_ERROR" : errorCode, AgentRunResult.AgentRunUsage.unknown());
    }
}
