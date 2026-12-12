package com.pnkx.ai.runtime;

import com.alibaba.fastjson2.JSONObject;

import java.util.Set;

/**
 * Versioned event contract for frontends. SDK class names never become the public contract;
 * adapters must translate SDK events into these stable types. Allowed types are exactly the
 * constants below; model chain-of-thought must never be emitted.
 */
public record AiRunEvent(int eventVersion, String runId, long seq, String type, JSONObject data) {

    public static final int CURRENT_VERSION = 1;

    public static final String RUN_START = "run-start";
    /** 流式增量文本，data 为 {"text": "<增量片段>"}；只含模型可见回复，绝不携带思维链。 */
    public static final String TEXT_DELTA = "text-delta";
    public static final String TOOL_START = "tool-start";
    public static final String TOOL_END = "tool-end";
    public static final String CITATION = "citation";
    public static final String SECTION = "section";
    public static final String PLAN = "plan";
    public static final String RESULT = "result";
    public static final String ERROR = "error";
    public static final String DONE = "done";

    private static final Set<String> ALLOWED = Set.of(
            RUN_START, TEXT_DELTA, TOOL_START, TOOL_END, CITATION, SECTION, PLAN, RESULT, ERROR, DONE);

    public AiRunEvent {
        if (!ALLOWED.contains(type)) throw new IllegalArgumentException("未允许的运行事件类型: " + type);
        data = data == null ? new JSONObject() : data;
    }

    public static AiRunEvent of(String runId, long seq, String type, JSONObject data) {
        return new AiRunEvent(CURRENT_VERSION, runId, seq, type, data);
    }
}
