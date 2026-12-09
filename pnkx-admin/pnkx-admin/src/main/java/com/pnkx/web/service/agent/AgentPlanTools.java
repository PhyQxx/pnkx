package com.pnkx.web.service.agent;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.common.core.domain.model.LoginUser;
import com.pnkx.common.exception.ServiceException;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import java.util.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/** Only draft preparation/replacement is registered. No confirmation/execution tool exists. */
@Service
public class AgentPlanTools {
  private final AgentPlanService plans;

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private AiFeatureConfigService features;

  public AgentPlanTools(AgentPlanService plans) {
    this.plans = plans;
  }

  public Session forRequest(Authentication auth, AiRequestContext context, String activePlanId) {
    if (auth == null
        || !auth.isAuthenticated()
        || !(auth.getPrincipal() instanceof LoginUser login)
        || login.getUser() == null
        || !context.identified()
        || !context.userId().equals(String.valueOf(login.getUser().getUserId())))
      throw new ServiceException("生成草稿需要有效登录身份");
    JSONObject active =
        activePlanId == null || activePlanId.isBlank()
            ? null
            : plans.getForSession(activePlanId, context);
    return new Session(auth, context, active);
  }

  public final class Session {
    private final Authentication auth;
    private final AiRequestContext context;
    private final JSONObject active;
    private volatile JSONObject latest;
    private volatile boolean attempted;
    private int calls;
    private JSONObject prepared;

    Session(Authentication auth, AiRequestContext context, JSONObject active) {
      this.auth = auth;
      this.context = context;
      this.active = active;
    }

    public JSONObject latest() {
      return latest;
    }

    public JSONObject active() {
      return active;
    }

    public boolean attempted() {
      return attempted;
    }

    public List<AgentTool> tools() {
      return List.of(tool(false), tool(true));
    }

    private AgentTool tool(boolean revise) {
      return new AgentTool() {
        public String getName() {
          return revise ? "revise_operation_plan" : "prepare_operation_plan";
        }

        public String getDescription() {
          return (revise ? "修订当前会话草稿，须提供旧计划ID与版本，生成新预览。" : "为用户准备待确认的多步骤草稿。")
              + "按步骤Schema支持已开放的待办、采购餐饮、财务、提醒纪念日、阅读内容、库存、分工和个人导出草稿，1至10步。已有对象先查询，携带真实编号和快照。删除须单独一份单步草稿。不会执行业务写入，不能确认或执行。";
        }

        public Map<String, Object> getParameters() {
          Map<String, Object> fields = new LinkedHashMap<>();
          fields.put("title", Map.of("type", "string", "maxLength", 255));
          fields.put("steps", stepSchema(supplyEnabled(), extendedCodes()));
          if (revise) {
            fields.put("planId", Map.of("type", "string"));
            fields.put("expectedRevision", Map.of("type", "integer", "minimum", 0));
          }
          return Map.of(
              "type",
              "object",
              "properties",
              fields,
              "required",
              List.copyOf(fields.keySet()),
              "additionalProperties",
              false);
        }

        public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
          return Mono.fromCallable(() -> invoke(revise, param.getInput()))
              .subscribeOn(Schedulers.boundedElastic());
        }
      };
    }

    private synchronized ToolResultBlock invoke(boolean revise, Map<String, Object> args) {
      context.remaining();
      if (++calls > 3) return ToolResultBlock.error("本轮草稿调用次数已达到上限，请向用户展示当前结果");
      Set<String> required =
          revise
              ? Set.of("title", "steps", "planId", "expectedRevision")
              : Set.of("title", "steps");
      if (!args.keySet().equals(required)) return ToolResultBlock.error("草稿参数缺失或含有未声明字段");
      var previous = SecurityContextHolder.getContext();
      var scoped = SecurityContextHolder.createEmptyContext();
      scoped.setAuthentication(auth);
      try {
        SecurityContextHolder.setContext(scoped);
        JSONObject body = JSON.parseObject(JSON.toJSONString(args));
        String id = body.getString("planId");
        Object rawRevision = body.remove("expectedRevision");
        body.remove("planId");
        if (revise
            && (!(rawRevision instanceof Number number)
                || number.longValue() < 0
                || number.doubleValue() != number.longValue()))
          return ToolResultBlock.error("请提供当前预览的整数版本");
        JSONObject safe = AgentPlanService.normalize(body);
        if (!supplyEnabled()
            && safe.getJSONArray("steps").toJavaList(JSONObject.class).stream()
                .anyMatch(step -> AgentPlanService.supply(step.getString("toolCode"))))
          return ToolResultBlock.error("采购与餐饮草稿当前未开放");
        if (safe.getJSONArray("steps").toJavaList(JSONObject.class).stream()
            .anyMatch(
                step ->
                    AgentExtendedActions.supports(step.getString("toolCode"))
                        && !extendedCodes().contains(step.getString("toolCode"))))
          return ToolResultBlock.error("当前领域草稿未开放");
        if (!revise && prepared != null && !prepared.equals(safe))
          return ToolResultBlock.error("本轮已生成一个草稿，请使用修订工具修改它");
        attempted = true;
        JSONObject result =
            revise
                ? plans.revise(id, ((Number) rawRevision).longValue(), safe, context)
                : plans.prepare(safe, context);
        latest = result;
        if (!revise) prepared = safe;
        return ToolResultBlock.text(
            JSON.toJSONString(
                Map.of(
                    "planId",
                    result.getString("id"),
                    "revision",
                    result.getLongValue("revision"),
                    "status",
                    result.getString("status"),
                    "requiresConfirmation",
                    "awaiting_confirmation".equals(result.getString("status")),
                    "message",
                    "请根据计划实际状态回答；仅有待确认预览时请用户核对确认，不能声称已执行")));
      } catch (ServiceException | IllegalArgumentException | java.time.DateTimeException invalid) {
        return ToolResultBlock.error("草稿生成失败：" + invalid.getMessage());
      } catch (Exception error) {
        return ToolResultBlock.error("草稿准备未完成，请检查操作计划后重试，不能声称已执行");
      } finally {
        SecurityContextHolder.setContext(previous);
      }
    }

    private Set<String> extendedCodes() {
      if (features == null) return Set.of();
      var codes = new HashSet<String>();
      AgentExtendedActions.ACTIONS.forEach(
          (code, action) -> {
            if (features.planEnabled(context, action.domain())
                && AgentToolScope.allows(context, action.domain())) codes.add(code);
          });
      return codes;
    }

    private boolean supplyEnabled() {
      if (features == null) return false;
      var value = features.forRequest(context);
      return value.readOnlyEnabled()
          && value.planningEnabled()
          && value.supplyQueriesEnabled()
          && value.supplyPlanningEnabled();
    }
  }

  private static Map<String, Object> stepSchema(boolean supplyEnabled, Set<String> extendedCodes) {
    List<Map<String, Object>> variants = new ArrayList<>();
    AgentPlanService.FIELDS.forEach(
        (code, allowed) -> {
          if (AgentExtendedActions.supports(code)) {
            if (extendedCodes.contains(code))
              variants.add(
                  Map.of(
                      "type",
                      "object",
                      "properties",
                      Map.of(
                          "toolCode",
                          Map.of("type", "string", "enum", List.of(code)),
                          "input",
                          AgentExtendedActions.schema(code)),
                      "required",
                      List.of("toolCode", "input"),
                      "additionalProperties",
                      false));
            return;
          }
          if (AgentPlanService.supply(code) && !supplyEnabled) return;
          Map<String, Object> fields = new TreeMap<>();
          allowed.forEach(
              field ->
                  fields.put(
                      field,
                      switch (field) {
                        case "todoId" ->
                            Map.of(
                                "type",
                                "string",
                                "pattern",
                                "^[1-9][0-9]{0,18}$",
                                "description",
                                "从查询结果选择的待办ID，不可猜测");
                        case "expectedSnapshot" ->
                            Map.of(
                                "type",
                                "string",
                                "pattern",
                                "^[a-f0-9]{64}$",
                                "description",
                                "todo_query或life_record_detail返回的snapshot原值");
                        case "listId", "recipeId" ->
                            Map.of(
                                "type",
                                "string",
                                "pattern",
                                "^[1-9][0-9]{0,18}$",
                                "description",
                                "从对应查询选择的真实ID；不能引用尚未创建的步骤结果");
                        case "expectedListSnapshot" ->
                            Map.of(
                                "type",
                                "string",
                                "pattern",
                                "^[a-f0-9]{64}$",
                                "description",
                                "shopping_query指定listId后返回list.snapshot，必须原样使用");
                        case "expectedRecipeSnapshot" ->
                            Map.of(
                                "type",
                                "string",
                                "pattern",
                                "^[a-f0-9]{64}$",
                                "description",
                                "recipe_query指定recipeId后返回recipeSnapshot，提供recipeId时必填");
                        case "mealType" ->
                            Map.of(
                                "type",
                                "integer",
                                "minimum",
                                1,
                                "maximum",
                                4,
                                "description",
                                "1早餐、2午餐、3晚餐、4加餐");
                        case "servings" ->
                            Map.of(
                                "type",
                                "number",
                                "exclusiveMinimum",
                                0,
                                "maximum",
                                9999.99,
                                "multipleOf",
                                0.01);
                        case "items" ->
                            Map.of(
                                "type",
                                "array",
                                "minItems",
                                1,
                                "maxItems",
                                20,
                                "items",
                                Map.of(
                                    "type",
                                    "object",
                                    "properties",
                                    Map.of(
                                        "name",
                                        Map.of("type", "string", "minLength", 1, "maxLength", 128),
                                        "quantity",
                                        Map.of("type", "string", "minLength", 1, "maxLength", 32)),
                                    "required",
                                    List.of("name"),
                                    "additionalProperties",
                                    false));
                        default -> Map.of("type", "string");
                      }));
          List<String> required = AgentPlanService.requiredFields(code);
          variants.add(
              Map.of(
                  "type",
                  "object",
                  "properties",
                  Map.of(
                      "toolCode",
                      Map.of("type", "string", "enum", List.of(code)),
                      "input",
                      Map.of(
                          "type",
                          "object",
                          "properties",
                          fields,
                          "required",
                          required,
                          "additionalProperties",
                          false)),
                  "required",
                  List.of("toolCode", "input"),
                  "additionalProperties",
                  false));
        });
    return Map.of(
        "type", "array", "minItems", 1, "maxItems", 10, "items", Map.of("oneOf", variants));
  }
}
