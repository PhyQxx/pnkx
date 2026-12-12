package com.pnkx.ai.runtime;

import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.security.AiExecutionPrincipal;
import io.agentscope.core.tool.AgentTool;

import java.util.List;
import java.util.Set;

/**
 * Immutable profile contract. The key and capability set are fixed; implementations carry the
 * domain tool collection, system prompt and scope limits. Tool instances, budgets, observers
 * and SDK state are created per request — never shared and never accepted from clients.
 */
public interface AgentProfile {
    /** Server-registered key; {@link AgentRunRequest} may only reference registered keys. */
    String key();

    /** Capability names this profile operates under, e.g. report/knowledge/structured. */
    Set<String> capabilities();

    String systemPrompt();

    /** Fresh tool instances bound to this request's context and principal. */
    List<AgentTool> createTools(AiRequestContext context, AiExecutionPrincipal principal);

    AgentBudget budget();

    /** Which model config the profile prefers; null falls back to the DB-enabled model chain. */
    default Long preferredModelId() { return null; }

    /**
     * Whether a tool-less run streams the model's visible reply as {@link AiRunEvent#TEXT_DELTA}.
     * Only text blocks are exposed — reasoning never is — and runs with tools keep emitting the
     * final text only.
     */
    default boolean streamTextDelta() { return false; }

    /**
     * Whether the run keeps the plain-chat fallback chain: while no visible text was produced,
     * a failing or empty model hands over to the next enabled one.
     */
    default boolean modelFallback() { return false; }
}
