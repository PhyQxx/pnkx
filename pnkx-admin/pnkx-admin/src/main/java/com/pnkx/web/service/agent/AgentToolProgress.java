package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.JSONObject;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import reactor.core.publisher.Mono;

/** Request-owned observer. Never emits arguments, results, or model reasoning. */
public final class AgentToolProgress {
  private static final Map<String, String> TITLES =
      Map.ofEntries(
          Map.entry("life_search", "搜索生活内容"),
          Map.entry("budget_query", "查询预算"),
          Map.entry("spending_query", "统计收支"),
          Map.entry("calendar_query", "查询日历"),
          Map.entry("prepare_operation_plan", "准备操作草稿"),
          Map.entry("revise_operation_plan", "修订操作草稿"),
          Map.entry("todo_query", "查询待办"),
          Map.entry("life_record_detail", "读取内容详情"),
          Map.entry("operation_plan_query", "查询计划状态"),
          Map.entry("shopping_query", "查询采购清单"),
          Map.entry("inventory_query", "查询库存"),
          Map.entry("recipe_query", "查询菜谱"),
          Map.entry("meal_query", "查询餐饮计划"),
          Map.entry("reminder_query", "查询自定义提醒"),
          Map.entry("commemoration_query", "查询纪念日"),
          Map.entry("gift_query", "查询礼物筹备"),
          Map.entry("reading_query", "查询书籍"),
          Map.entry("chapter_query", "查询章节"),
          Map.entry("excerpt_query", "查询摘录"),
          Map.entry("web_article_query", "查询收藏网页"),
          Map.entry("business_record_query", "核对业务来源"),
          Map.entry("medicine_inventory_query", "查询药箱库存与效期"),
          Map.entry("assignment_query", "查询分工与候选成员"),
          Map.entry("procurement_preview", "计算餐饮采购预览"),
          Map.entry("replenishment_preview", "计算低库存补货建议"),
          Map.entry("bookkeeping_query", "查询账单与收支"),
          Map.entry("bookkeeping_options", "查询分类和账户"),
          Map.entry("bookkeeping_duplicates", "排查疑似重复账单"));
  private final OutputStream out;
  private volatile boolean closed;

  public AgentToolProgress(OutputStream out) {
    this.out = out;
  }

  private synchronized void emit(String id, String title, String status) {
    if (closed) throw new UncheckedIOException(new IOException("Progress stream closed"));
    var data =
        new JSONObject().fluentPut("id", id).fluentPut("title", title).fluentPut("status", status);
    try {
      out.write(
          ("event: tool-progress\ndata:" + data.toJSONString() + "\n\n")
              .getBytes(StandardCharsets.UTF_8));
      out.flush();
    } catch (IOException error) {
      closed = true;
      throw new UncheckedIOException(error);
    }
  }

  public AgentTool wrap(AgentTool delegate) {
    String title = TITLES.get(delegate.getName());
    if (title == null) return delegate;
    return new AgentTool() {
      public String getName() {
        return delegate.getName();
      }

      public String getDescription() {
        return delegate.getDescription();
      }

      public Map<String, Object> getParameters() {
        return delegate.getParameters();
      }

      public boolean isReadOnly() {
        return delegate.isReadOnly();
      }

      public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
        return Mono.defer(
            () -> {
              String id = UUID.randomUUID().toString();
              emit(id, title, "loading");
              return Mono.defer(() -> delegate.callAsync(param))
                  .doOnSuccess(
                      result ->
                          emit(
                              id,
                              title,
                              result != null && result.getState() != ToolResultState.ERROR
                                  ? "success"
                                  : "error"))
                  .doOnError(
                      error -> {
                        if (!closed) emit(id, title, "error");
                      });
            });
      }
    };
  }
}
