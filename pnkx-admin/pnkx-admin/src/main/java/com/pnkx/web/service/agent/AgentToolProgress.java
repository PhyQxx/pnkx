package com.pnkx.web.service.agent;

import com.alibaba.fastjson.JSONObject;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import reactor.core.publisher.Mono;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Request-owned observer. Never emits arguments, results, or model reasoning. */
public final class AgentToolProgress {
    private static final Map<String,String> TITLES = Map.of(
        "life_search", "搜索生活内容", "budget_query", "查询预算", "spending_query", "统计收支",
        "calendar_query", "查询日历", "prepare_operation_plan", "准备操作草稿", "revise_operation_plan", "修订操作草稿",
        "todo_query", "查询待办", "life_record_detail", "读取内容详情", "operation_plan_query", "查询计划状态");
    private final OutputStream out;
    private volatile boolean closed;
    public AgentToolProgress(OutputStream out) { this.out = out; }
    private synchronized void emit(String id, String title, String status) {
        if (closed) throw new UncheckedIOException(new IOException("Progress stream closed"));
        var data = new JSONObject().fluentPut("id", id).fluentPut("title", title).fluentPut("status", status);
        try {
            out.write(("event: tool-progress\ndata:" + data.toJSONString() + "\n\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException error) { closed = true; throw new UncheckedIOException(error); }
    }
    public AgentTool wrap(AgentTool delegate) {
        String title = TITLES.get(delegate.getName());
        if (title == null) return delegate;
        return new AgentTool() {
            public String getName() { return delegate.getName(); }
            public String getDescription() { return delegate.getDescription(); }
            public Map<String,Object> getParameters() { return delegate.getParameters(); }
            public boolean isReadOnly() { return delegate.isReadOnly(); }
            public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
                return Mono.defer(() -> {
                    String id = UUID.randomUUID().toString();
                    emit(id, title, "loading");
                    return Mono.defer(() -> delegate.callAsync(param))
                        .doOnSuccess(result -> emit(id, title, result != null && result.getState() != ToolResultState.ERROR ? "success" : "error"))
                        .doOnError(error -> { if (!closed) emit(id, title, "error"); });
                });
            }
        };
    }
}
