package com.pnkx.ai.runtime;

import com.pnkx.ai.AiClient;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.observability.AgentRunObserver;
import com.pnkx.ai.observability.UsageCollector;
import com.pnkx.ai.security.AiExecutionPrincipal;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ExecutionConfig;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.Toolkit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * AgentScope-backed runtime. One execution per run: the pipeline subscribes exactly once and
 * SSE/final result only observe it. The runtime owns lifecycle, budget, observation and run
 * recording — never business SQL. Identity always comes from the verified principal; the
 * model cannot grant itself a user, profile or tool.
 */
@Component
public class AgentScopeRuntime implements AgentRuntime {
    private static final Logger logger = LoggerFactory.getLogger(AgentScopeRuntime.class);

    private final AiClient client;
    private final AgentProfileRegistry profiles;
    private final AiRunRegistry registry;
    private final AgentRunObserver observer;
    private final Map<String, RunExecution> active = new ConcurrentHashMap<>();

    public AgentScopeRuntime(AiClient client, AgentProfileRegistry profiles, AiRunRegistry registry,
                             List<AgentRunObserver> observers) {
        this.client = client;
        this.profiles = profiles;
        this.registry = registry;
        this.observer = observers == null || observers.isEmpty()
                ? new AgentRunObserver() {}
                : new CompositeObserver(observers);
    }

    @Override
    public RunExecution execute(AgentRunRequest request, AiExecutionPrincipal principal) {
        AgentProfile profile = profiles.require(request.profileKey());
        // Capability names are server-registered; an unverified principal never enters a profile.
        if (!principal.can(request.profileKey())) {
            throw new SecurityException("执行主体不具备 Profile 能力: " + request.profileKey());
        }
        AgentBudget budget = profile.budget();
        request.context().remaining(); // fail fast on an expired budget before touching the registry
        Long modelId = request.modelId() != null ? request.modelId() : profile.preferredModelId();
        return start(new AgentRuntime.PreparedRun(request, principal,
                request.systemPrompt() == null ? profile.systemPrompt() : request.systemPrompt(),
                profile.modelFallback()
                        ? client.agentModelChain(modelId, request.context())
                        : client.agentModel(modelId, request.context()),
                profile.createTools(request.context(), principal),
                null, budget.maxIters(), budget.maxToolCalls(),
                inputHashOf(request), null, modelId));
    }

    @Override
    public RunExecution executePrepared(AgentRuntime.PreparedRun prepared) {
        prepared.request().context().remaining();
        return start(prepared);
    }

    /** Only a registered profile that opts in and runs without tools exposes model text deltas. */
    private boolean streamsTextDelta(AgentRuntime.PreparedRun prepared) {
        return prepared.tools().isEmpty() && profiles.find(prepared.request().profileKey())
                .map(AgentProfile::streamTextDelta).orElse(false);
    }

    private RunExecution start(AgentRuntime.PreparedRun prepared) {
        AgentRunRequest request = prepared.request();
        boolean textDelta = streamsTextDelta(prepared);
        AiRunRegistry.Registration registration = registry.begin(request, prepared.principal(),
                prepared.inputHash(), null, prepared.promptVersion(), request.outputSchemaKey(),
                prepared.modelId());
        if (registration.reused()) {
            // The caller layer owns idempotent reuse; the runtime refuses to execute twice.
            throw new IllegalStateException("DUPLICATE_REQUEST: 相同请求编号的运行已存在，请查询运行状态或更换请求编号");
        }
        RunExecution execution = new RunExecution(registration.runId(), prepared.principal());
        active.put(execution.runId(), execution);
        observer.onRunStart(execution.runId(), request.profileKey(), request.channel(), prepared.principal().actorKey());
        execution.emit(AiRunEvent.of(execution.runId(), execution.nextSeq(), AiRunEvent.RUN_START,
                new com.alibaba.fastjson2.JSONObject()
                        .fluentPut("profile", request.profileKey())
                        .fluentPut("channel", request.channel())));
        UsageCollector usage = new UsageCollector();
        AtomicInteger toolCalls = new AtomicInteger();
        long startedAt = System.currentTimeMillis();

        Disposable pipeline = Mono.<AgentRunResult>fromCallable(() ->
                        runOnce(execution, prepared, usage, toolCalls, textDelta))
                .subscribeOn(Schedulers.boundedElastic())
                .doOnCancel(() -> finish(execution, new AgentRunResult(execution.runId(),
                        AgentRunResult.Status.CANCELLED, null, "CANCELLED", usage.snapshot()), startedAt))
                .subscribe(
                        result -> finish(execution, result, startedAt),
                        error -> finish(execution, toFailure(execution.runId(), error, usage), startedAt));
        execution.bind(pipeline);
        return execution;
    }

    private AgentRunResult runOnce(RunExecution execution, AgentRuntime.PreparedRun prepared,
                                   UsageCollector usage, AtomicInteger toolCalls, boolean textDelta)
            throws TimeoutException {
        AgentRunRequest request = prepared.request();
        AiRequestContext context = request.context();
        Toolkit toolkit = new Toolkit();
        for (AgentTool tool : prepared.tools()) {
            toolkit.registerAgentTool(observeTool(execution, tool, prepared.maxToolCalls(), toolCalls));
        }
        Model model = observeModel(execution, prepared.model(), usage, textDelta);
        try (ReActAgent agent = ReActAgent.builder()
                .name(agentName(request.profileKey()))
                .sysPrompt(prepared.sysPrompt() == null ? "" : prepared.sysPrompt())
                .model(model)
                .stateStore(prepared.stateStore())
                .toolkit(toolkit)
                .maxIters(Math.max(1, prepared.maxIters()))
                .modelExecutionConfig(ExecutionConfig.builder().maxAttempts(1).timeout(context.remaining()).build())
                .toolExecutionConfig(ExecutionConfig.builder().maxAttempts(1).timeout(Duration.ofSeconds(20)).build())
                .build()) {
            RuntimeContext runtime = RuntimeContext.builder()
                    .userId(context.userId())
                    .sessionId(context.sessionId() == null ? context.requestId() : context.sessionId())
                    .build();
            Msg result = await(agent.call(request.messages(), runtime), execution, context);
            if (result == null || result.getTextContent() == null || result.getTextContent().isBlank()) {
                throw new IllegalStateException("Agent未返回文本");
            }
            return new AgentRunResult(execution.runId(), AgentRunResult.Status.SUCCEEDED,
                    result.getTextContent(), null, usage.snapshot());
        }
    }

    /**
     * Blocks the worker for the agent reply while keeping a handle on the in-flight call, so a
     * cancel stops the model stream itself (and releases this thread) instead of relying on an
     * interrupt of the worker.
     */
    private static Msg await(Mono<Msg> call, RunExecution execution, AiRequestContext context) throws TimeoutException {
        CompletableFuture<Msg> reply = new CompletableFuture<>();
        Disposable subscription = call
                .doFinally(signal -> {
                    if (signal == SignalType.CANCEL && !reply.isDone()) reply.cancel(false);
                })
                .subscribe(reply::complete, reply::completeExceptionally, () -> reply.complete(null));
        execution.track(subscription);
        try {
            return reply.get(Math.max(1L, context.remaining().toMillis()), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CancellationException("运行线程被中断");
        } catch (TimeoutException timeout) {
            throw timeout;
        } catch (ExecutionException error) {
            Throwable cause = error.getCause() == null ? error : error.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error fatal) throw fatal;
            throw new IllegalStateException(cause);
        } finally {
            if (!subscription.isDisposed()) subscription.dispose();
        }
    }

    private void finish(RunExecution execution, AgentRunResult result, long startedAt) {
        active.remove(execution.runId());
        // 取消与运行自身收尾可能同时到达：只保留先到的终态，避免把已取消的运行覆盖成失败
        if (!execution.claimFinish()) return;
        registry.complete(execution.rowId(), result, null);
        observer.onRunEnd(execution.runId(), result.status().name(),
                System.currentTimeMillis() - startedAt, result.errorCode(), result.usage());
        execution.complete(result);
    }

    private static AgentRunResult toFailure(String runId, Throwable error, UsageCollector usage) {
        if (error instanceof CancellationException) {
            // 与 doOnCancel 的取消态一致，先到者生效
            logger.info("Agent运行已取消 runId={}", runId);
            return new AgentRunResult(runId, AgentRunResult.Status.CANCELLED, null, "CANCELLED", usage.snapshot());
        }
        String category = classify(error);
        AgentRunResult.Status status =
                "DEADLINE_EXCEEDED".equals(category) ? AgentRunResult.Status.TIMEOUT : AgentRunResult.Status.FAILED;
        if (!"MODEL_NETWORK".equals(category) && !"DEADLINE_EXCEEDED".equals(category)) {
            logger.warn("Agent运行失败 runId={} category={}", runId, category, error);
        } else {
            logger.warn("Agent运行失败 runId={} category={} message={}", runId, category,
                    error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
        }
        return new AgentRunResult(runId, status, null, category, usage.snapshot());
    }

    private static String classify(Throwable error) {
        if (error instanceof TimeoutException) return "DEADLINE_EXCEEDED";
        String message = error.getMessage() == null ? "" : error.getMessage();
        if (message.contains("总时限") || message.startsWith("Timeout on blocking")) return "DEADLINE_EXCEEDED";
        if (message.startsWith("DUPLICATE_REQUEST")) return "DUPLICATE_REQUEST";
        if (message.contains("已存在")) return "DUPLICATE_REQUEST";
        if (error instanceof AiRunRegistry.DedupConflictException) return "REQUEST_CONFLICT";
        if (error instanceof SecurityException) return "IDENTITY";
        if (error instanceof IllegalArgumentException) return "VALIDATION";
        if (error instanceof java.io.UncheckedIOException) return "MODEL_NETWORK";
        return "INTERNAL";
    }

    @Override
    public boolean cancel(String runId, AiExecutionPrincipal principal) {
        long rowId;
        try {
            rowId = Long.parseLong(runId);
        } catch (NumberFormatException e) {
            return false;
        }
        RunExecution execution = active.get(runId);
        boolean marked = registry.requestCancel(rowId, principal);
        if (execution == null) return marked;
        // 跨实例取消依赖登记行的状态标记；本实例持有的运行由同一身份请求时直接停止，
        // 即使登记行无法标记（数据库不可用，或本次是不落库的运行）也不再继续消耗模型额度。
        if (marked || execution.ownedBy(principal)) {
            // Disposing propagates cancellation into the SDK run; the pipeline records the terminal state.
            execution.dispose();
            return true;
        }
        return marked;
    }

    private AgentTool observeTool(RunExecution execution, AgentTool delegate, int maxToolCalls,
                                  AtomicInteger toolCalls) {
        return new AgentTool() {
            @Override public String getName() { return delegate.getName(); }
            @Override public String getDescription() { return delegate.getDescription(); }
            @Override public Map<String, Object> getParameters() { return delegate.getParameters(); }
            @Override public Boolean getStrict() { return delegate.getStrict(); }
            @Override public Map<String, Object> getOutputSchema() { return delegate.getOutputSchema(); }
            @Override public boolean isReadOnly() { return delegate.isReadOnly(); }
            @Override public boolean isTimeoutManaged() { return delegate.isTimeoutManaged(); }
            @Override public boolean isReturnDirect() { return delegate.isReturnDirect(); }

            @Override public Mono<io.agentscope.core.message.ToolResultBlock> callAsync(
                    io.agentscope.core.tool.ToolCallParam param) {
                if (maxToolCalls > 0 && toolCalls.incrementAndGet() > maxToolCalls) {
                    return Mono.error(new IllegalStateException("超过单次运行工具调用上限"));
                }
                String spanId = "tool-" + execution.nextSeq();
                long startedAt = System.currentTimeMillis();
                observer.onToolStart(execution.runId(), spanId, delegate.getName());
                execution.emit(AiRunEvent.of(execution.runId(), execution.nextSeq(), AiRunEvent.TOOL_START,
                        new com.alibaba.fastjson2.JSONObject().fluentPut("tool", delegate.getName())));
                return delegate.callAsync(param)
                        .doOnNext(ignored -> endTool(execution, spanId, delegate.getName(), startedAt, true))
                        .doOnError(error -> endTool(execution, spanId, delegate.getName(), startedAt, false))
                        .doOnCancel(() -> endTool(execution, spanId, delegate.getName(), startedAt, false));
            }
        };
    }

    private void endTool(RunExecution execution, String spanId, String toolName, long startedAt, boolean success) {
        long duration = System.currentTimeMillis() - startedAt;
        observer.onToolEnd(execution.runId(), spanId, toolName, duration, success);
        registry.span(execution.rowId(), "tool", toolName, success ? "succeeded" : "failed", duration, null);
        execution.emit(AiRunEvent.of(execution.runId(), execution.nextSeq(), AiRunEvent.TOOL_END,
                new com.alibaba.fastjson2.JSONObject()
                        .fluentPut("tool", toolName)
                        .fluentPut("success", success)
                        .fluentPut("durationMs", duration)));
    }

    private Model observeModel(RunExecution execution, Model delegate, UsageCollector runUsage,
                               boolean textDelta) {
        return new Model() {
            @Override public String getModelName() { return delegate.getModelName(); }

            @Override public Flux<ChatResponse> stream(List<Msg> messages,
                                                       List<io.agentscope.core.model.ToolSchema> tools,
                                                       GenerateOptions requested) {
                String spanId = "model-" + execution.nextSeq();
                long startedAt = System.currentTimeMillis();
                UsageCollector callUsage = new UsageCollector();
                observer.onModelStart(execution.runId(), spanId);
                return Flux.defer(() -> delegate.stream(messages, tools, requested))
                        .doOnNext(response -> {
                            callUsage.accept(response);
                            runUsage.accept(response);
                            if (textDelta) emitText(execution, response);
                        })
                        .doFinally(signal -> {
                            boolean success = signal == reactor.core.publisher.SignalType.ON_COMPLETE;
                            long duration = System.currentTimeMillis() - startedAt;
                            observer.onModelEnd(execution.runId(), spanId, duration, success, callUsage.snapshot());
                            registry.span(execution.rowId(), "model", delegate.getModelName(),
                                    success ? "succeeded" : "failed", duration, callUsage.snapshot());
                        });
            }
        };
    }

    /** Streams the visible reply of a tool-less run; reasoning blocks are never exposed. */
    private static void emitText(RunExecution execution, ChatResponse response) {
        if (response.getContent() == null) return;
        StringBuilder text = new StringBuilder();
        for (ContentBlock block : response.getContent()) {
            if (block instanceof TextBlock textBlock && textBlock.getText() != null) {
                text.append(textBlock.getText());
            }
        }
        if (text.isEmpty()) return;
        execution.emit(AiRunEvent.of(execution.runId(), execution.nextSeq(), AiRunEvent.TEXT_DELTA,
                new com.alibaba.fastjson2.JSONObject().fluentPut("text", text.toString())));
    }

    private static String agentName(String profileKey) {
        String name = profileKey == null ? "pnkx_agent" : profileKey.replaceAll("[^a-zA-Z0-9_]", "_");
        return name.length() > 48 ? name.substring(0, 48) : name;
    }

    private static String inputHashOf(AgentRunRequest request) {
        StringBuilder digest = new StringBuilder(request.profileKey()).append('|').append(request.channel());
        // A per-run prompt is part of the input: the same turn with another prompt is a conflict, not a replay.
        if (request.systemPrompt() != null) digest.append('|').append(request.systemPrompt());
        for (Msg message : request.messages()) {
            digest.append('|').append(message.getTextContent() == null ? "" : message.getTextContent());
        }
        return AiRunRegistry.sha256(digest.toString());
    }

    private record CompositeObserver(List<AgentRunObserver> observers) implements AgentRunObserver {
        @Override public void onRunStart(String runId, String profileKey, String channel, String actorKey) {
            observers.forEach(o -> o.onRunStart(runId, profileKey, channel, actorKey));
        }

        @Override public void onModelStart(String runId, String spanId) {
            observers.forEach(o -> o.onModelStart(runId, spanId));
        }

        @Override public void onModelEnd(String runId, String spanId, long durationMs, boolean success,
                                         AgentRunResult.AgentRunUsage usage) {
            observers.forEach(o -> o.onModelEnd(runId, spanId, durationMs, success, usage));
        }

        @Override public void onToolStart(String runId, String spanId, String toolName) {
            observers.forEach(o -> o.onToolStart(runId, spanId, toolName));
        }

        @Override public void onToolEnd(String runId, String spanId, String toolName, long durationMs, boolean success) {
            observers.forEach(o -> o.onToolEnd(runId, spanId, toolName, durationMs, success));
        }

        @Override public void onRunEnd(String runId, String status, long durationMs, String errorCategory,
                                       AgentRunResult.AgentRunUsage usage) {
            observers.forEach(o -> o.onRunEnd(runId, status, durationMs, errorCategory, usage));
        }
    }
}
