package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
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

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private AiCapabilitiesService capabilities;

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
      var tools = new java.util.ArrayList<AgentTool>();
      tools.add(tool(false));
      tools.add(tool(true));
      if (dependentPlansEnabled()) {
        tools.add(dependentTool(false));
        tools.add(dependentTool(true));
      }
      return List.copyOf(tools);
    }

    private boolean dependentPlansEnabled() {
      if (features == null || capabilities == null) return false;
      if (!capabilities.forRequest(context).dependentPlansEnabled()) return false;
      var value = features.forRequest(context);
      return value.readOnlyEnabled()
          && value.planningEnabled()
          && features.planEnabled(context, "reading");
    }

    /** V2 dependent-plan tool: same draft-only semantics, dedicated schemaVersion=2 input. */
    private AgentTool dependentTool(boolean revise) {
      return new AgentTool() {
        public String getName() {
          return revise ? "revise_dependent_plan" : "prepare_dependent_plan";
        }

        public String getDescription() {
          return (revise ? "修订当前会话的依赖草稿，须提供旧计划ID与版本。" : "")
              + "为用户准备「先创建对象、再在该新对象上保存内容」的依赖草稿，schemaVersion 必须为 2。"
              + "当前仅支持 book.create（添加书籍）→ book.excerpt.create（给本计划新建的这本书保存摘录），"
              + "子步骤用 refs 引用前面步骤的 sourceId，不能自己编造 bookId 或快照。1至10步，依赖链最多3层。"
              + "不会执行业务写入，不能确认或执行。没有这类依赖需求时请使用普通草稿工具。";
        }

        public Map<String, Object> getParameters() {
          Map<String, Object> fields = new LinkedHashMap<>();
          fields.put("schemaVersion", Map.of("type", "integer", "enum", List.of(2)));
          fields.put("title", Map.of("type", "string", "maxLength", 255));
          fields.put("steps", dependentStepSchema());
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
          return Mono.fromCallable(() -> invokeDependent(revise, param.getInput()))
              .subscribeOn(Schedulers.boundedElastic());
        }
      };
    }

    private synchronized ToolResultBlock invokeDependent(boolean revise, Map<String, Object> args) {
      context.remaining();
      if (++calls > 3) return ToolResultBlock.error("本轮草稿调用次数已达到上限，请向用户展示当前结果");
      Set<String> required =
          revise
              ? Set.of("schemaVersion", "title", "steps", "planId", "expectedRevision")
              : Set.of("schemaVersion", "title", "steps");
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
        if (!Integer.valueOf(2).equals(body.getInteger("schemaVersion")))
          return ToolResultBlock.error("依赖草稿 schemaVersion 必须为 2");
        if (!revise && prepared != null && !prepared.equals(body))
          return ToolResultBlock.error("本轮已生成一个草稿，请使用修订工具修改它");
        attempted = true;
        JSONObject result =
            revise
                ? plans.revise(id, ((Number) rawRevision).longValue(), body, context)
                : plans.prepare(body, context);
        latest = result;
        if (!revise) prepared = body;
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
        return ToolResultBlock.error("依赖草稿生成失败：" + invalid.getMessage());
      } catch (Exception error) {
        return ToolResultBlock.error("依赖草稿准备未完成，请检查操作计划后重试，不能声称已执行");
      } finally {
        SecurityContextHolder.setContext(previous);
      }
    }

    private AgentTool tool(boolean revise) {
      return new AgentTool() {
        public String getName() {
          return revise ? "revise_operation_plan" : "prepare_operation_plan";
        }

        public String getDescription() {
          return (revise ? "修订当前会话草稿，须提供旧计划ID与版本，生成新预览。" : "为用户准备待确认的多步骤草稿。")
              + "按步骤Schema支持已开放的待办、采购餐饮、财务、提醒纪念日、阅读内容、库存、分工和个人导出草稿，1至10步。已有对象先查询，携带真实编号和快照。删除须单独一份单步草稿。不会执行业务写入，不能确认或执行。"
              + "如需「先创建对象、再在该新对象上保存内容」（例如添加书籍并保存摘录），请改用 prepare_dependent_plan。";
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

  /**
   * V2 step schema: registry tools only, reference fields excluded from input and expressed as
   * refs. Declaration order defines execution order, so the model may only reference earlier
   * steps; the protocol rejects everything else server-side.
   */
  @SuppressWarnings("unchecked")
  private static Map<String, Object> dependentStepSchema() {
    List<Map<String, Object>> variants = new ArrayList<>();
    List<String> tools = AgentPlanV2Protocol.V2_TOOLS.stream().sorted().toList();
    for (String tool : tools) {
      var full = AgentExtendedActions.schema(tool);
      var properties = new LinkedHashMap<>((Map<String, Object>) full.get("properties"));
      var required = new ArrayList<>((List<String>) full.get("required"));
      // Executor-injected fields (reference fields + parent receipt snapshot) stay out of input.
      properties.keySet().removeAll(AgentPlanV2Protocol.INPUTS.getOrDefault(tool, Map.of()).keySet());
      properties.remove("expectedSnapshot");
      required.removeAll(AgentPlanV2Protocol.INPUTS.getOrDefault(tool, Map.of()).keySet());
      required.remove("expectedSnapshot");
      Map<String, Object> step = new LinkedHashMap<>();
      step.put(
          "toolCode", Map.of("type", "string", "enum", List.of(tool)));
      step.put("input", Map.of(
          "type", "object", "properties", properties, "required", required,
          "additionalProperties", false));
      Map<String, Object> variant;
      if (AgentPlanV2Protocol.INPUTS.containsKey(tool)) {
        step.put("refs", Map.of(
            "type", "object",
            "description", "依赖引用。当前仅支持把之前 book.create 步骤的 sourceId 绑定到本步骤的 bookId；"
                + "同一字段不能同时出现在 input。",
            "properties", Map.of(
                "bookId", Map.of(
                    "type", "object",
                    "properties", Map.of(
                        "stepKey", Map.of("type", "string", "minLength", 1, "maxLength", 64,
                            "description", "之前声明的 book.create 步骤的 stepKey"),
                        "output", Map.of("type", "string", "enum", List.of("sourceId"))),
                    "required", List.of("stepKey", "output"),
                    "additionalProperties", false)),
            "required", List.of("bookId"),
            "additionalProperties", false));
        variant = Map.of(
            "type", "object",
            "properties", Map.of(
                "stepKey", Map.of("type", "string", "minLength", 1, "maxLength", 64,
                    "pattern", "^[A-Za-z0-9_-]+$", "description", "计划内稳定步骤键"),
                "toolCode", Map.of("type", "string", "enum", List.of(tool)),
                "input", step.get("input"),
                "refs", step.get("refs")),
            "required", List.of("stepKey", "toolCode", "input", "refs"),
            "additionalProperties", false);
      } else {
        // Creation steps without declared reference inputs accept no refs at all.
        variant = Map.of(
            "type", "object",
            "properties", Map.of(
                "stepKey", Map.of("type", "string", "minLength", 1, "maxLength", 64,
                    "pattern", "^[A-Za-z0-9_-]+$", "description", "计划内稳定步骤键"),
                "toolCode", Map.of("type", "string", "enum", List.of(tool)),
                "input", step.get("input")),
            "required", List.of("stepKey", "toolCode", "input"),
            "additionalProperties", false);
      }
      variants.add(variant);
    }
    return Map.of("type", "array", "minItems", 1, "maxItems", 10, "items", Map.of("oneOf", variants));
  }
}
