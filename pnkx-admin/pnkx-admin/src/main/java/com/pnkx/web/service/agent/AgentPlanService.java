package com.pnkx.web.service.agent;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.web.service.operation.OperationPlanService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Supplier;

/** Durable confirmation scope. The Agent may prepare a draft; only a human HTTP action can execute it. */
@Service
public class AgentPlanService {
    static final Map<String, Set<String>> FIELDS = Map.of(
            "todo.create", Set.of("content", "dueDate", "planStartTime", "planEndTime", "label"),
            "todo.update", Set.of("todoId", "expectedSnapshot", "newContent", "planStartTime", "planEndTime", "label"),
            "todo.complete", Set.of("todoId", "expectedSnapshot"),
            "todo.delete", Set.of("todoId", "expectedSnapshot"),
            "note.create", Set.of("title", "content"),
            "diary.create", Set.of("content", "date", "mood"),
            "shopping.add", Set.of("listId", "expectedListSnapshot", "items"),
            "meal.create", Set.of("title", "date", "mealType", "servings", "recipeId", "expectedRecipeSnapshot", "notes"));
    private final JdbcTemplate db;
    private final OperationPlanService plans;
    private final TransactionTemplate tx;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.pnkx.life.service.IPxAiOperationLogService operationLogs;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AgentConversationService conversations;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.pnkx.life.service.IPxToDoService todos;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.pnkx.web.service.operation.TodoMutationTool todoMutations;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.pnkx.life.service.SupplyDraftSnapshots supplySnapshots;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private AiFeatureConfigService features;

    public AgentPlanService(JdbcTemplate db, OperationPlanService plans, PlatformTransactionManager manager) {
        this.db = db; this.plans = plans; this.tx = new TransactionTemplate(manager);
    }

    public JSONObject prepare(JSONObject input, AiRequestContext context) {
        requireContext(context);
        JSONObject safe = normalize(input);
        requireSupplyEnabled(safe,context);
        return persist(context, "prepare", safe, () -> plans.preview(prepareTargets(safe,context.userId()), context.userId()));
    }

    public JSONObject revise(String id, Long revision, JSONObject input, AiRequestContext context) {
        requireContext(context);
        requireBinding(id, context.userId(), context.sessionId());
        if (revision == null || revision < 0) throw new ServiceException("请提供预览版本");
        JSONObject safe = normalize(input);
        requireSupplyEnabled(safe,context);
        safe.put("expectedRevision", revision);
        return persist(context, "revise:" + id, safe, () -> plans.replace(id, prepareTargets(safe,context.userId()), context.userId()));
    }

    /** Single-step UI editor uses the same binding and replacement mechanism. */
    public JSONObject reviseFields(String id, JSONObject input, String owner) {
        String session = session(input);
        requireBinding(id, owner, session);
        JSONObject safe = JSON.parseObject(input.toJSONString());
        safe.remove("sessionId");
        AiRequestContext context = AiRequestContext.create(owner, session, UUID.randomUUID().toString(), null,
                java.time.Duration.ofSeconds(30));
        return persist(context, "fields:" + id, safe, () -> plans.revise(id, safe, owner));
    }

    public JSONObject getForSession(String id, AiRequestContext context) {
        requireContext(context);
        requireBinding(id, context.userId(), context.sessionId());
        return decorate(plans.get(id, context.userId()), context.userId());
    }

    public boolean isAgentPlan(String id, String owner) {
        return !db.queryForList("select plan_id from px_ai_plan_context where plan_id=? and owner_id=?", id, owner).isEmpty();
    }

    public JSONObject decorate(JSONObject plan, String owner) {
        var rows = db.queryForList("select session_id from px_ai_plan_context where plan_id=? and owner_id=?",
                plan.getString("id"), owner);
        if (!rows.isEmpty()) plan.put("agentSessionId", rows.get(0).get("session_id"));
        return plan;
    }

    public JSONObject confirm(String id, JSONObject input, String owner) {
        String session = session(input);
        requireBinding(id, owner, session);
        JSONObject result = plans.execute(id, owner, revision(input));
        recordOutcome(result, owner);
        result.put("agentSessionId", session);
        return result;
    }

    public JSONObject cancel(String id, JSONObject input, String owner) {
        String session = session(input);
        requireBinding(id, owner, session);
        JSONObject result = plans.cancel(id, owner, revision(input));
        recordOutcome(result, owner);
        result.put("agentSessionId", session);
        return result;
    }

    private void recordOutcome(JSONObject result, String owner) {
        if (operationLogs == null) return;
        try {
            var rows = db.queryForList("select request_id from px_ai_plan_context where plan_id=? and owner_id=?",
                    result.getString("id"), owner);
            if (rows.isEmpty()) return;
            String status = result.getString("status");
            String writeStatus = "succeeded".equals(status) ? "confirmed" : "cancelled".equals(status) ? "cancelled"
                    : Set.of("failed", "partially_succeeded").contains(status) ? "failed" : "draft";
            operationLogs.finishWriteDetail((String) rows.get(0).get("request_id"), writeStatus,
                    new JSONObject().fluentPut("operationPlanId", result.getString("id")).toJSONString(),
                    result.toJSONString(), null, null);
        } catch (Exception failure) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("Agent plan audit reconciliation failed id={}", result.getString("id"));
        }
    }

    private void requireBinding(String id, String owner, String session) {
        if (owner == null || owner.isBlank() || session == null || !session.matches("[A-Za-z0-9_-]{1,64}"))
            throw new ServiceException("请在原会话打开预览后操作");
        var rows = db.queryForList("select revision from px_ai_plan_context where plan_id=? and owner_id=? and session_id=?",
                id, owner, session);
        if (rows.isEmpty()) throw new ServiceException("草稿不属于当前会话或已不可用");
    }

    private static String session(JSONObject input) {
        if (input == null || !(input.get("sessionId") instanceof String value)) throw new ServiceException("请在原会话打开预览后操作");
        return value;
    }

    private static Long revision(JSONObject input) {
        if (input == null || !(input.get("expectedRevision") instanceof Number number)
                || number.longValue() < 0 || number.doubleValue() != number.longValue())
            throw new ServiceException("请刷新预览后确认版本");
        return number.longValue();
    }

    private static void requireContext(AiRequestContext context) {
        context.remaining();
        if (!context.identified() || context.sessionId() == null || !context.sessionId().matches("[A-Za-z0-9_-]{1,64}")
                || context.requestId() == null || context.requestId().length() > 64)
            throw new ServiceException("生成操作草稿需要有效用户与会话");
    }

    private JSONObject persist(AiRequestContext context, String operation, JSONObject input, Supplier<JSONObject> create) {
        String key = hash(context.requestId() + ":" + operation);
        String payload = hash(canonical(input));
        JSONObject existing = existing(context, key, payload);
        if (existing != null) return existing;
        try {
            return tx.execute(status -> {
                context.remaining();
                if (conversations != null && !operation.startsWith("fields:")) conversations.guardDraftWrite(context);
                JSONObject plan = create.get();
                if (isAgentPlan(plan.getString("id"), context.userId())) {
                    requireBinding(plan.getString("id"), context.userId(), context.sessionId());
                    return decorate(plan, context.userId());
                }
                db.update("insert into px_ai_plan_context(plan_id,owner_id,session_id,request_id,request_key,payload_hash,revision) values(?,?,?,?,?,?,?)",
                        plan.getString("id"), context.userId(), context.sessionId(), context.requestId(), key, payload, plan.getLongValue("revision"));
                plan.put("agentSessionId", context.sessionId());
                return plan;
            });
        } catch (DuplicateKeyException concurrent) {
            JSONObject winner = existing(context, key, payload);
            if (winner == null) throw concurrent;
            return winner;
        }
    }

    private JSONObject existing(AiRequestContext context, String key, String payload) {
        var rows = db.queryForList("select plan_id,payload_hash from px_ai_plan_context where owner_id=? and session_id=? and request_key=?",
                context.userId(), context.sessionId(), key);
        if (rows.isEmpty()) return null;
        if (!payload.equals(rows.get(0).get("payload_hash"))) throw new ServiceException("本轮已有不同草稿，请修订已有预览");
        return decorate(plans.get((String) rows.get(0).get("plan_id"), context.userId()), context.userId());
    }

    /** Resolve model-selected IDs to server-owned snapshots; never accept prepared target hashes/views. */
    private JSONObject prepareTargets(JSONObject safe,String owner) {
        JSONObject result=JSON.parseObject(safe.toJSONString());
        for (JSONObject step:result.getJSONArray("steps").toJavaList(JSONObject.class)) {
            String code=step.getString("toolCode");
            if(supply(code)) {
                if(supplySnapshots==null)throw new ServiceException("采购餐饮草稿工具尚未配置");
                JSONObject args=step.getJSONObject("input");
                if("shopping.add".equals(code)) {
                    long id=Long.parseLong(args.getString("listId"));
                    var target=supplySnapshots.list(id,owner,false);
                    if(!target.snapshot().equals(args.getString("expectedListSnapshot")))throw new ServiceException("购物清单或商品已变化，请重新查询");
                    supplySnapshots.checkItems(id,args.getJSONArray("items").toJavaList(JSONObject.class).stream().map(item->item.getString("name")).toList());
                    args.put("listId",id);args.put("listName",target.name());args.put("createList",false);
                    args.put("supplyListSnapshot",args.remove("expectedListSnapshot"));
                } else if(args.containsKey("recipeId")) {
                    long id=Long.parseLong(args.getString("recipeId"));
                    var target=supplySnapshots.recipe(id,owner,false);
                    if(!target.snapshot().equals(args.getString("expectedRecipeSnapshot")))throw new ServiceException("菜谱或配料已变化，请重新查询");
                    args.put("recipeId",id);args.put("recipeTitle",target.name());
                    args.put("supplyRecipeSnapshot",args.remove("expectedRecipeSnapshot"));
                }
                continue;
            }
            if (!mutation(code)) continue;
            if(todos==null||todoMutations==null)throw new ServiceException("待办变更工具尚未配置");
            JSONObject args=step.getJSONObject("input");
            var todo=todos.selectPxToDoById(Long.parseLong(args.getString("todoId")));
            if(todo==null||!owner.equals(todo.getCreateBy()))throw new ServiceException("待办不存在或不属于本人");
            if(!AgentBusinessQueries.snapshot(todo).equals(args.getString("expectedSnapshot")))
                throw new ServiceException("待办已发生变化，请重新查询后生成草稿");
            todoMutations.prepare(code,args,List.of(todo));
        }
        return result;
    }

    static boolean mutation(String code) {return Set.of("todo.update","todo.complete","todo.delete").contains(code);}
    static boolean supply(String code) {return Set.of("shopping.add","meal.create").contains(code);}
    private void requireSupplyEnabled(JSONObject plan,AiRequestContext context) {
        if(plan.getJSONArray("steps").toJavaList(JSONObject.class).stream().noneMatch(step->supply(step.getString("toolCode"))))return;
        if(features==null)throw new ServiceException("采购与餐饮草稿配置尚不可用");
        var settings=features.forRequest(context);
        if(!settings.readOnlyEnabled()||!settings.planningEnabled()||!settings.supplyQueriesEnabled()||!settings.supplyPlanningEnabled())
            throw new ServiceException("采购与餐饮草稿未开放，请检查AI功能配置");
    }

    static List<String> requiredFields(String code) {
        return switch(code) {
            case "todo.update","todo.complete","todo.delete" -> List.of("todoId","expectedSnapshot");
            case "note.create" -> List.of("title","content");
            case "diary.create" -> List.of("date","content");
            case "shopping.add" -> List.of("listId","expectedListSnapshot","items");
            case "meal.create" -> List.of("title","date","mealType","servings");
            default -> List.of("content");
        };
    }

    /** Whitelist model input before resolving targets and reaching the generic plan service. */
    static JSONObject normalize(JSONObject input) {
        if (input == null || !Set.of("title", "steps").containsAll(input.keySet())) throw new ServiceException("计划字段无效");
        String title = text(input, "title", 255, true);
        Object raw = input.get("steps");
        if (!(raw instanceof JSONArray rows) || rows.isEmpty() || rows.size() > 10) throw new ServiceException("Agent计划须包含1至10个步骤");
        JSONArray steps = new JSONArray();
        Set<String> targets = new HashSet<>();
        for (Object item : rows) {
            if (!(item instanceof JSONObject step) || !Set.of("toolCode", "input").containsAll(step.keySet()))
                throw new ServiceException("步骤字段无效");
            if (!(step.get("toolCode") instanceof String code)) throw new ServiceException("步骤工具无效");
            Set<String> allowed = FIELDS.get(code);
            if (allowed == null || !(step.get("input") instanceof JSONObject args) || !allowed.containsAll(args.keySet()))
                throw new ServiceException("不支持的草稿步骤或额外字段，请使用当前工具定义");
            JSONObject safe = new JSONObject(true);
            if(supply(code)) {
                normalizeSupply(code,args,safe,targets);
                JSONObject out=new JSONObject(true);out.put("toolCode",code);out.put("input",safe);steps.add(out);continue;
            }
            for (String field : allowed) if (args.get(field) != null) safe.put(field, text(args, field,
                    "title".equals(field) ? 255 : Set.of("label", "mood").contains(field) ? 100 : 2000, false));
            if (mutation(code)) {
                String id=text(safe,"todoId",19,true),snapshot=text(safe,"expectedSnapshot",64,true);
                if(!id.matches("[1-9][0-9]{0,18}")||Long.parseLong(id)<=0||!snapshot.matches("[a-f0-9]{64}"))
                    throw new ServiceException("请先查询待办，使用真实编号与快照");
                if(!targets.add(id))throw new ServiceException("同一待办只能在计划中变更一次，请合并修改");
                if("todo.delete".equals(code)&&rows.size()!=1)throw new ServiceException("删除待办须单独生成一份草稿确认");
                if("todo.update".equals(code)&&safe.keySet().stream().noneMatch(Set.of("newContent","planStartTime","planEndTime","label")::contains))
                    throw new ServiceException("请提供修改后的内容、时间或标签");
            } else text(safe, "content", 2000, true);
            if ("note.create".equals(code)) text(safe, "title", 255, true);
            if ("diary.create".equals(code)) LocalDate.parse(text(safe, "date", 10, true));
            for (String field : List.of("dueDate")) if (safe.containsKey(field)) LocalDate.parse(safe.getString(field));
            JSONObject out = new JSONObject(true);out.put("toolCode", code);out.put("input", safe);steps.add(out);
        }
        JSONObject safe = new JSONObject(true);safe.put("title", title);safe.put("steps", steps);return safe;
    }

    private static void normalizeSupply(String code,JSONObject args,JSONObject safe,Set<String> targets) {
        if("shopping.add".equals(code)) {
            safe.put("listId",positiveId(args,"listId"));safe.put("expectedListSnapshot",snapshot(args,"expectedListSnapshot"));
            if(!targets.add("list:"+safe.getString("listId")))throw new ServiceException("同一清单请合并为一个添加步骤");
            if(!(args.get("items") instanceof JSONArray items)||items.isEmpty()||items.size()>20)throw new ServiceException("采购草稿须包含1至20个商品");
            JSONArray rows=new JSONArray();Set<String> names=new HashSet<>();
            for(Object value:items) {
                if(!(value instanceof JSONObject item)||!Set.of("name","quantity").containsAll(item.keySet()))throw new ServiceException("商品字段无效");
                String name=text(item,"name",128,true).strip();
                if(!names.add(com.pnkx.life.service.SupplyDraftSnapshots.name(name)))throw new ServiceException("同名商品请合并数量");
                JSONObject row=new JSONObject();row.put("name",name);
                if(item.containsKey("quantity"))row.put("quantity",text(item,"quantity",32,true));rows.add(row);
            }
            safe.put("items",rows);return;
        }
        safe.put("title",text(args,"title",128,true));
        safe.put("date",LocalDate.parse(text(args,"date",10,true)).toString());
        if(!(args.get("mealType") instanceof Number type)||type.doubleValue()!=type.intValue()||type.intValue()<1||type.intValue()>4)throw new ServiceException("请选择1至4的整数餐次");
        safe.put("mealType",type.intValue());
        if(!(args.get("servings") instanceof Number number))throw new ServiceException("请填写用餐人数");
        var servings=new java.math.BigDecimal(number.toString());
        if(servings.signum()<=0||servings.compareTo(new java.math.BigDecimal("9999.99"))>0||servings.stripTrailingZeros().scale()>2)throw new ServiceException("用餐人数须大于0、最多两位小数且不超过9999.99");
        safe.put("servings",servings);
        if(args.containsKey("recipeId")) {
            safe.put("recipeId",positiveId(args,"recipeId"));safe.put("expectedRecipeSnapshot",snapshot(args,"expectedRecipeSnapshot"));
        } else if(args.containsKey("expectedRecipeSnapshot"))throw new ServiceException("菜谱快照必须与菜谱编号同时提供");
        if(args.containsKey("notes"))safe.put("notes",text(args,"notes",2000,true));
        if(!targets.add("meal:"+safe.getString("date")+":"+safe.getString("mealType")+":"+com.pnkx.life.service.SupplyDraftSnapshots.name(safe.getString("title"))))
            throw new ServiceException("同日同餐次的同名安排请合并为一步");
    }
    private static String positiveId(JSONObject args,String key) {
        String id=text(args,key,19,true);
        if(!id.matches("[1-9][0-9]{0,18}")||Long.parseLong(id)<=0)throw new ServiceException("请查询并选择真实编号");return id;
    }
    private static String snapshot(JSONObject args,String key) {
        String value=text(args,key,64,true);if(!value.matches("[a-f0-9]{64}"))throw new ServiceException("请使用查询返回的快照");return value;
    }

    private static String text(JSONObject input, String key, int max, boolean required) {
        Object raw = input.get(key);
        if (raw == null && !required) return null;
        if (!(raw instanceof String value) || value.isBlank() || value.length() > max) throw new ServiceException("请提供有效的" + key);
        return value;
    }

    private static String canonical(Object value) {
        if (value instanceof Map<?, ?> map) {
            var sorted = new TreeMap<String,Object>();map.forEach((key, item) -> sorted.put(key.toString(), canonical(item)));
            return JSON.toJSONString(sorted);
        }
        if (value instanceof List<?> list) return JSON.toJSONString(list.stream().map(AgentPlanService::canonical).toList());
        return JSON.toJSONString(value);
    }

    private static String hash(String value) {
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch (java.security.NoSuchAlgorithmException e) {throw new IllegalStateException(e);}
    }
}
