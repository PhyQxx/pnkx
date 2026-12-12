package com.pnkx.web.service.agent;

import static org.junit.jupiter.api.Assertions.*;

import com.alibaba.fastjson2.JSON;
import org.junit.jupiter.api.Test;

class AgentToolScopeTest {
  @Test
  void greetingsAndCoreTodoRequestsDoNotLoadEveryDomain() {
    var ctx = LifeAssistantAgentTest.context("7");
    AgentToolScope.capture(ctx, "你好", null, false);
    assertFalse(AgentToolScope.allows(ctx, "reading"));
    assertFalse(AgentToolScope.allows(ctx, "finance"));
    AgentToolScope.capture(ctx, "创建两个待办", null, true);
    assertFalse(AgentToolScope.allows(ctx, "reading"));
    assertFalse(AgentToolScope.allows(ctx, "inventory"));
  }

  @Test
  void explicitCrossDomainTasksAndActivePlanFollowupsKeepRequiredActions() {
    var ctx = LifeAssistantAgentTest.context("7");
    AgentToolScope.capture(ctx, "读完这本书并提醒我", null, true);
    assertTrue(AgentToolScope.allows(ctx, "reading"));
    assertTrue(AgentToolScope.allows(ctx, "reminder"));
    assertFalse(AgentToolScope.allows(ctx, "finance"));
    AgentToolScope.capture(
        ctx,
        "改成周日",
        JSON.parseObject(
            "{\"steps\":[{\"tool_code\":\"book.update\",\"input_json\":\"{\\\"content\\\":\\\"财务\\\"}\"}]}"),
        true);
    assertTrue(AgentToolScope.allows(ctx, "reading"));
    assertFalse(AgentToolScope.allows(ctx, "finance"));
  }

  @Test
  void scopeIsPerRequestAndComprehensiveRequestsMayUseAllDomains() {
    var one = LifeAssistantAgentTest.context("7");
    var two = LifeAssistantAgentTest.context("8");
    AgentToolScope.capture(one, "综合查看全部生活数据", null, false);
    AgentToolScope.capture(two, "你好", null, false);
    assertTrue(AgentToolScope.allows(one, "finance"));
    assertTrue(AgentToolScope.allows(one, "assignment"));
    assertFalse(AgentToolScope.allows(two, "finance"));
  }
}
