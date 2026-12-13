package com.pnkx.ai.structured;

import com.pnkx.ai.AiClient;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.observability.AgentRunObserver;
import com.pnkx.ai.observability.UsageCollector;
import com.pnkx.ai.runtime.AiRunRegistry;
import com.pnkx.ai.runtime.AgentRunResult;
import com.pnkx.ai.security.AiExecutionPrincipal;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ExecutionConfig;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.tool.Toolkit;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;

/**
 * Minimal structured-output adapter over the locked SDK. The SDK routes between native
 * {@code response_format} and the synthetic {@code generate_response} tool path; neither is a
 * business write tool. At most one structural repair round is attempted, resending only the
 * original input plus the parse error — never business rejections.
 */
@Component
public class AgentScopeStructuredService implements StructuredAiService {
    private static final org.slf4j.Logger logger = LoggerFactory.getLogger(AgentScopeStructuredService.class);

    private final AiClient client;
    private final OutputSchemaRegistry schemas;
    private final AiRunRegistry runs;
    private final AgentRunObserver observer;

    public AgentScopeStructuredService(AiClient client, OutputSchemaRegistry schemas, AiRunRegistry runs,
                                       List<AgentRunObserver> observers) {
        this.client = client;
        this.schemas = schemas;
        this.runs = runs;
        this.observer = observers == null || observers.isEmpty()
                ? new AgentRunObserver() {}
                : new Composite(observers);
    }

    @Override
    public <T> Mono<T> generate(StructuredRequest request, AiExecutionPrincipal principal) {
        // Identity always comes from the verified principal; the model or payload cannot grant it.
        if (!principal.can("structured")) {
            return Mono.error(new StructuredOutputException(
                    StructuredOutputException.Category.IDENTITY, "执行主体不具备结构化输出能力"));
        }
        OutputSchemaRegistry.SchemaDefinition definition = schemas.require(request.schemaKey());
        return Mono.<T>defer(() -> doGenerate(request, principal, definition))
                .subscribeOn(Schedulers.boundedElastic());
    }

    @SuppressWarnings("unchecked")
    private <T> T doGenerate(StructuredRequest request, AiExecutionPrincipal principal,
                             OutputSchemaRegistry.SchemaDefinition definition) {
        Long ownRunId = beginOwnRun(request, principal);
        Long trackedRunId = request.parentRunId() != null ? request.parentRunId() : ownRunId;
        UsageCollector totalUsage = new UsageCollector();
        try {
            List<Msg> messages = request.messages();
            T value = attempt(request, definition, messages, 1, trackedRunId, totalUsage);
            if (value != null) {
                completeOwnRun(ownRunId, AgentRunResult.Status.SUCCEEDED, null, totalUsage);
                return value;
            }
            if (definition.maxRepairs() < 1) {
                throw new StructuredOutputException(StructuredOutputException.Category.FORMAT,
                        "结构化输出缺失或无法解析，且该 Schema 不允许修复重试");
            }
            // One bounded repair: original input + the format error only.
            List<Msg> repair = new java.util.ArrayList<>(messages);
            repair.add(repair.size(), Msg.builder().role(MsgRole.USER)
                    .textContent("上一次输出未能解析为要求的结构。请基于相同的原始输入重新输出，"
                            + "严格符合既定 JSON Schema，不要添加解释文字。")
                    .build());
            T repaired = attempt(request, definition, repair, 2, trackedRunId, totalUsage);
            if (repaired == null) {
                throw new StructuredOutputException(StructuredOutputException.Category.FORMAT,
                        "结构化输出在修复重试后仍未通过");
            }
            completeOwnRun(ownRunId, AgentRunResult.Status.SUCCEEDED, null, totalUsage);
            return repaired;
        } catch (RuntimeException error) {
            completeOwnRun(ownRunId, statusOf(error), errorCodeOf(error), totalUsage);
            throw error;
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T attempt(StructuredRequest request, OutputSchemaRegistry.SchemaDefinition definition,
                          List<Msg> messages, int round, Long trackedRunId, UsageCollector totalUsage) {
        AiRequestContext context = request.context();
        UsageCollector usage = new UsageCollector();
        Model model = observeModel(request, client.agentModelChain(null, context), usage, totalUsage);
        long startedAt = System.currentTimeMillis();
        try (ReActAgent agent = ReActAgent.builder()
                .name("structured_" + request.schemaKey().replace('.', '_'))
                .model(model)
                .toolkit(new Toolkit())
                .maxIters(1)
                .modelExecutionConfig(ExecutionConfig.builder().maxAttempts(1).timeout(context.remaining()).build())
                .build()) {
            RuntimeContext runtime = RuntimeContext.builder()
                    .userId(context.userId())
                    .sessionId(context.sessionId() == null ? context.requestId() : context.sessionId())
                    .build();
            Msg result = agent.call(messages, definition.type(), runtime).block(context.remaining());
            if (result == null || !result.hasStructuredData()) {
                span(request, definition, "failed", startedAt, usage, trackedRunId);
                return null;
            }
            T value;
            try {
                value = (T) result.getStructuredData(definition.type());
            } catch (IllegalArgumentException conversion) {
                span(request, definition, "failed", startedAt, usage, trackedRunId);
                return null;
            }
            span(request, definition, "succeeded", startedAt, usage, trackedRunId);
            return value;
        } catch (Exception error) {
            span(request, definition, "failed", startedAt, usage, trackedRunId);
            throw mapFailure(request, round, error);
        }
    }

    private Long beginOwnRun(StructuredRequest request, AiExecutionPrincipal principal) {
        if (request.parentRunId() != null || runs == null) return null;
        var registration = runs.begin(
                new com.pnkx.ai.runtime.AgentRunRequest(
                        request.context(),
                        "structured:" + request.schemaKey(),
                        request.channel(),
                        request.messages(),
                        request.schemaKey()),
                principal,
                inputHashOf(request),
                null,
                "structured-v1",
                request.schemaKey(),
                null);
        if (registration.reused()) {
            throw new StructuredOutputException(StructuredOutputException.Category.MODEL,
                    "DUPLICATE_REQUEST: 相同请求编号的结构化运行已存在");
        }
        return registration.runId();
    }

    private void completeOwnRun(Long ownRunId, AgentRunResult.Status status, String errorCode,
                                UsageCollector totalUsage) {
        if (ownRunId == null || runs == null) return;
        runs.complete(ownRunId,
                new AgentRunResult(String.valueOf(ownRunId), status, null, errorCode, totalUsage.snapshot()),
                null);
    }

    private static AgentRunResult.Status statusOf(RuntimeException error) {
        if (error instanceof StructuredOutputException structured) {
            return switch (structured.category()) {
                case TIMEOUT -> AgentRunResult.Status.TIMEOUT;
                case CANCELLED -> AgentRunResult.Status.CANCELLED;
                default -> AgentRunResult.Status.FAILED;
            };
        }
        return AgentRunResult.Status.FAILED;
    }

    private static String errorCodeOf(RuntimeException error) {
        return error instanceof StructuredOutputException structured
                ? structured.category().name()
                : "INTERNAL";
    }

    private static String inputHashOf(StructuredRequest request) {
        StringBuilder digest = new StringBuilder(request.schemaKey()).append('|').append(request.channel());
        for (Msg msg : request.messages()) {
            digest.append('|').append(msg.getTextContent() == null ? "" : msg.getTextContent());
        }
        return AiRunRegistry.sha256(digest.toString());
    }

    private RuntimeException mapFailure(StructuredRequest request, int round, Throwable error) {
        if (error instanceof StructuredOutputException structured) return structured;
        String message = error.getMessage() == null ? "" : error.getMessage();
        if (error instanceof TimeoutException || message.contains("总时限")
                || message.startsWith("Timeout on blocking")) {
            return new StructuredOutputException(StructuredOutputException.Category.TIMEOUT,
                    "结构化生成总时限已到", error);
        }
        if (error instanceof InterruptedException) {
            Thread.currentThread().interrupt();
            return new StructuredOutputException(StructuredOutputException.Category.CANCELLED,
                    "结构化生成已取消", error);
        }
        logger.warn("结构化生成失败 schemaKey={} round={} message={}", request.schemaKey(), round,
                error.getClass().getSimpleName());
        return new StructuredOutputException(StructuredOutputException.Category.MODEL,
                "结构化生成调用失败", error);
    }

    private void span(StructuredRequest request, OutputSchemaRegistry.SchemaDefinition definition,
                      String status, long startedAt, UsageCollector usage, Long trackedRunId) {
        observer.onRunEnd("structured:" + request.schemaKey(), status,
                System.currentTimeMillis() - startedAt, null, usage.snapshot());
        if (trackedRunId != null && runs != null) {
            runs.span(trackedRunId, "model", "structured:" + definition.key(), status,
                    System.currentTimeMillis() - startedAt, usage.snapshot());
        }
    }

    private Model observeModel(StructuredRequest request, Model delegate, UsageCollector attemptUsage,
                               UsageCollector totalUsage) {
        return new Model() {
            @Override public String getModelName() { return delegate.getModelName(); }

            @Override
            public reactor.core.publisher.Flux<ChatResponse> stream(List<Msg> messages,
                                                                     List<io.agentscope.core.model.ToolSchema> tools,
                                                                     GenerateOptions requested) {
                long startedAt = System.currentTimeMillis();
                UsageCollector callUsage = new UsageCollector();
                return reactor.core.publisher.Flux.defer(() -> delegate.stream(messages, tools, requested))
                        .doOnNext(response -> {
                            callUsage.accept(response);
                            attemptUsage.accept(response);
                            totalUsage.accept(response);
                        })
                        .doFinally(signal -> {
                            boolean success = signal == reactor.core.publisher.SignalType.ON_COMPLETE;
                            observer.onModelEnd("structured:" + request.schemaKey(), "model",
                                    System.currentTimeMillis() - startedAt, success, callUsage.snapshot());
                        });
            }
        };
    }

    private record Composite(List<AgentRunObserver> observers) implements AgentRunObserver {
        @Override public void onModelEnd(String runId, String spanId, long durationMs, boolean success,
                                         AgentRunResult.AgentRunUsage usage) {
            observers.forEach(o -> o.onModelEnd(runId, spanId, durationMs, success, usage));
        }

        @Override public void onRunEnd(String runId, String status, long durationMs, String errorCategory,
                                       AgentRunResult.AgentRunUsage usage) {
            observers.forEach(o -> o.onRunEnd(runId, status, durationMs, errorCategory, usage));
        }
    }
}
