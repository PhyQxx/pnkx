package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.service.IPxAiOperationLogService;
import com.pnkx.web.service.agent.LifeAssistantAgent;
import io.agentscope.core.message.Msg;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class AgentPlanHandler implements IntentHandler {
  private final LifeAssistantAgent agent;
  private final AiClient client;
  private final IPxAiOperationLogService logs;

  public AgentPlanHandler(
      LifeAssistantAgent agent, AiClient client, IPxAiOperationLogService logs) {
    this.agent = agent;
    this.client = client;
    this.logs = logs;
  }

  public String intentName() {
    return "operation_plan";
  }

  public boolean available() {
    return agent.planningAvailable(client.context());
  }

  public String promptDescription() {
    return "operation_plan：用户要求准备包含多个创建或待办变更动作的操作计划、同时创建多条待办/笔记/日记，或修改刚才的多步骤草稿。"
               + "可查询后修改或完成本人待办，并与创建动作组合；已开放时支持向本人已有采购清单添加商品、创建餐饮安排，可与待办组合。待办删除仅生成单独的单步确认草稿。只准备预览，不执行。单一普通动作仍用原工具；可按已开放Schema编排提醒、纪念日、礼物、阅读整理、财务、库存、分工及个人导出申请；不支持转账，任何业务写入仍需用户确认。slots:{}";
  }

  public boolean handle(String question, JSONObject data, OutputStream out) throws IOException {
    AiRequestContext context =
        data.get("aiRequestContext") instanceof AiRequestContext value ? value : client.context();
    Long modelId = agent.selectModel(context, data.getLong("modelId"));
    if (!agent.planningEligible(context, modelId)) {
      IntentHandler.writeSse(out, "当前模型尚未开放多步骤草稿，请选择已验证的模型后重试。");
      IntentHandler.writeSse(out, "[DONE]");
      return true;
    }
    @SuppressWarnings("unchecked")
    List<Msg> history =
        data.get("historyMessages") instanceof List<?> value ? (List<Msg>) value : List.of();
    LifeAssistantAgent.PlanReply reply;
    try {
      reply =
          agent.plan(
              data.getString("systemPrompt"),
              history,
              question,
              modelId,
              context,
              SecurityUtils.getAuthentication(),
              data.getString("activePlanId"),
              new com.pnkx.web.service.agent.AgentToolProgress(out));
    } catch (java.io.UncheckedIOException disconnected) {
      throw disconnected.getCause();
    } catch (Exception failure) {
      logs.finishWriteDetail(
          context.requestId(), "failed", null, null, null, "Agent plan preparation failed");
      IntentHandler.writeSse(
          out,
          failure instanceof com.pnkx.web.service.agent.AgentConversationService.Failure
              ? failure.getMessage()
              : "草稿准备失败，请确认会话和模型配置后重试。尚未执行任何业务操作。");
      IntentHandler.writeSse(out, "[DONE]");
      return true;
    }
    // A committed draft must remain reviewable even if model synthesis or audit logging fails.
    if (reply.plan() != null) {
      JSONObject draft =
          new JSONObject().fluentPut("operationPlanId", reply.plan().getString("id"));
      IntentHandler.writePlanEvent(out, draft);
      try {
        logs.finishWriteDetail(
            context.requestId(),
            "draft",
            draft.toJSONString(),
            reply.plan().toJSONString(),
            null,
            null);
      } catch (Exception ignored) {
        /* the durable plan remains the source of truth */
      }
    }
    IntentHandler.writeSse(out, reply.text());
    if (reply.plan() == null) IntentHandler.writeSse(out, "\n\n本次没有返回可确认的操作计划，未执行业务操作。");
    IntentHandler.writeSse(out, "[DONE]");
    return true;
  }
}
