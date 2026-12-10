package com.pnkx.ai.runtime;

import com.pnkx.ai.security.AiExecutionPrincipal;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.model.Model;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * One SDK invocation lifecycle: budget, cancellation and event adaptation. Implementations
 * never run business SQL and never execute a run twice: SSE and the final result derive from
 * the same execution source, so {@code stream} and {@code call} cannot each trigger a
 * generation. Idempotent reuse of a previous reply belongs to the caller's domain layer.
 */
public interface AgentRuntime {

    /** Starts the run immediately; exactly one execution per call of this method. */
    RunExecution execute(AgentRunRequest request, AiExecutionPrincipal principal);

    /**
     * Prepared variant for callers that already own session/model/toolkit assembly (the
     * existing life assistant keeps its confirmation and session mechanics). The runtime still
     * owns the single execution, observation and run recording.
     */
    RunExecution executePrepared(AgentRuntime.PreparedRun prepared);

    default Mono<AgentRunResult> call(AgentRunRequest request, AiExecutionPrincipal principal) {
        return execute(request, principal).result();
    }

    default Flux<AiRunEvent> stream(AgentRunRequest request, AiExecutionPrincipal principal) {
        return execute(request, principal).events();
    }

    /** Only the owner (or the derived actor for channel subjects) may cancel; idempotent. */
    boolean cancel(String runId, AiExecutionPrincipal principal);

    /**
     * A run whose model and tools are assembled by the caller. {@code inputHash} feeds the
     * run registry dedup; {@code maxToolCalls <= 0} means the caller already applied its own
     * tool budget during assembly.
     */
    record PreparedRun(
            AgentRunRequest request,
            AiExecutionPrincipal principal,
            String sysPrompt,
            Model model,
            List<io.agentscope.core.tool.AgentTool> tools,
            io.agentscope.core.state.AgentStateStore stateStore,
            int maxIters,
            int maxToolCalls,
            String inputHash,
            String promptVersion,
            Long modelId) {
        public PreparedRun {
            if (request == null || principal == null || model == null) {
                throw new IllegalArgumentException("预组装运行缺少请求、身份或模型");
            }
            if (maxIters < 1 || maxIters > 16) throw new IllegalArgumentException("maxIters 必须在 1-16 之间");
            tools = tools == null ? List.of() : List.copyOf(tools);
        }
    }
}
