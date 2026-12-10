package com.pnkx.web.service.agent;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.pnkx.common.exception.ServiceException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * V2 dependent-plan protocol (document §8.2). Deliberately separate from the V1 whitelist:
 * V2 must pass dedicated validation, not extend the old field whitelist with arbitrary refs.
 * First phase only allows the registry edge {@code book.create.sourceId →
 * book.excerpt.create.bookId}; model-provided ids, snapshots or parent receipts are rejected.
 * Declaration order defines execution order, so cycles are impossible without back
 * references — which are rejected — but chain depth is still bounded at 3.
 */
public final class AgentPlanV2Protocol {

    public static final int SCHEMA_VERSION = 2;
    public static final int MAX_STEPS = 10;
    public static final int MAX_DEPTH = 3;
    static final String STEP_KEY_PATTERN = "[A-Za-z0-9_-]{1,64}";

    /** Registry-declared reference outputs per tool: outputKey → expected target kind. */
    static final Map<String, Map<String, String>> OUTPUTS = Map.of(
            "book.create", Map.of("sourceId", "book"),
            "commemoration.create", Map.of("sourceId", "commemoration"));

    /** Registry-declared reference inputs per tool: fieldName → expected target kind. */
    static final Map<String, Map<String, String>> INPUTS = Map.of(
            "book.excerpt.create", Map.of("bookId", "book"),
            "gift.idea.create", Map.of("commemorationId", "commemoration"));

    /**
     * Fully declared edges. {@code snapshotOutputKey} names the parent receipt field holding
     * the post-creation fingerprint; {@code snapshotField} names the child input field it is
     * bound to, so the existing lock-time validation rejects external modifications between
     * the two steps. Each tool family names its fingerprint differently (todo: snapshot,
     * book: afterHash→bookHash), hence the explicit per-edge declaration.
     */
    public record Edge(String parentTool, String childTool, String fieldName,
                       String outputKey, String snapshotOutputKey, String snapshotField) {}

    public static final Set<Edge> ALLOWED_EDGES = Set.of(
            new Edge("book.create", "book.excerpt.create", "bookId", "sourceId", "afterHash", "bookHash"),
            // 纪念日 → 礼物想法：父回执 snapshot 为行指纹；gift 的执行校验按 commemorationSnapshot 比对
            new Edge("commemoration.create", "gift.idea.create", "commemorationId", "sourceId",
                    "snapshot", "commemorationSnapshot"));

    static final Set<String> V2_TOOLS =
            Set.copyOf(union(OUTPUTS.keySet(), INPUTS.keySet()));

    private AgentPlanV2Protocol() {}

    public record Dependency(String stepKey, String fieldName, String parentStepKey, String outputKey,
                             String snapshotOutputKey, String snapshotField) {}

    /** Parsed and validated plan: normalized steps (refs stripped) plus dependency edges. */
    public record ParsedPlan(String title, JSONArray steps, List<Dependency> dependencies) {}

    public static ParsedPlan parse(JSONObject input) {
        if (input == null
                || !Set.of("schemaVersion", "title", "steps").containsAll(input.keySet())
                || input.getIntValue("schemaVersion") != SCHEMA_VERSION) {
            throw new ServiceException("计划协议版本无效，请使用 schemaVersion=2");
        }
        String title = title(input);
        if (!(input.get("steps") instanceof JSONArray rawSteps)
                || rawSteps.isEmpty() || rawSteps.size() > MAX_STEPS) {
            throw new ServiceException("计划须包含1至" + MAX_STEPS + "个步骤");
        }
        Map<String, JSONObject> stepsByKey = new LinkedHashMap<>();
        Map<String, Map<String, Dependency>> refsByStep = new LinkedHashMap<>();
        JSONArray normalized = new JSONArray();

        for (Object item : rawSteps) {
            if (!(item instanceof JSONObject step)
                    || !step.keySet().containsAll(Set.of("stepKey", "toolCode", "input"))
                    || !Set.of("stepKey", "toolCode", "input", "refs").containsAll(step.keySet())) {
                throw new ServiceException("步骤字段无效");
            }
            if (!(step.get("stepKey") instanceof String stepKey)
                    || !stepKey.matches(STEP_KEY_PATTERN)) {
                throw new ServiceException("stepKey 只能为 1-64 位字母数字下划线中划线");
            }
            if (stepsByKey.containsKey(stepKey)) throw new ServiceException("stepKey 重复：" + stepKey);
            String tool = text(step, "toolCode", 64, "步骤工具");
            if (!V2_TOOLS.contains(tool) || !AgentExtendedActions.supports(tool)) {
                throw new ServiceException("依赖计划暂不支持该步骤工具：" + tool);
            }
            if (!(step.get("input") instanceof JSONObject rawInput)) throw new ServiceException("缺少步骤参数");
            rejectSubmittedReceipts(rawInput);

            Map<String, String> allowedInputs = INPUTS.getOrDefault(tool, Map.of());
            Map<String, Dependency> stepRefs = new LinkedHashMap<>();
            if (step.containsKey("refs")) {
                if (!(step.get("refs") instanceof JSONObject refs) || refs.isEmpty()) {
                    throw new ServiceException("refs 声明无效");
                }
                for (String fieldName : refs.keySet()) {
                    String expectedKind = allowedInputs.get(fieldName);
                    if (expectedKind == null) {
                        throw new ServiceException("步骤 " + stepKey + " 的字段 " + fieldName + " 不支持依赖引用");
                    }
                    if (rawInput.containsKey(fieldName)) {
                        throw new ServiceException("字段 " + fieldName + " 不能同时出现在 input 和 refs");
                    }
                    if (!(refs.get(fieldName) instanceof JSONObject ref)
                            || !Set.of("stepKey", "output").containsAll(ref.keySet())) {
                        throw new ServiceException("引用声明无效");
                    }
                    String parentKey = text(ref, "stepKey", 64, "引用步骤");
                    // Declaration order defines execution order: parents must already be declared.
                    if (!stepsByKey.containsKey(parentKey)) {
                        throw new ServiceException("引用了未在其之前声明的步骤：" + parentKey);
                    }
                    String outputKey = text(ref, "output", 32, "引用输出");
                    Edge edge = findEdge(stepsByKey.get(parentKey).getString("toolCode"), tool,
                            fieldName, outputKey);
                    stepRefs.put(fieldName, new Dependency(stepKey, fieldName,
                            parentKey, outputKey, edge.snapshotOutputKey(), edge.snapshotField()));
                }
            }

            JSONObject normalizedInput = normalizeV2Input(tool, rawInput, allowedInputs.keySet());
            for (String fieldName : allowedInputs.keySet()) {
                if (normalizedInput.containsKey(fieldName)) {
                    throw new ServiceException("字段 " + fieldName + " 必须通过 refs 引用，不能写入 input");
                }
            }

            JSONObject out = new JSONObject(true);
            out.put("stepKey", stepKey);
            out.put("toolCode", tool);
            out.put("input", normalizedInput);
            stepsByKey.put(stepKey, out);
            normalized.add(out);
            refsByStep.put(stepKey, stepRefs);
        }

        return new ParsedPlan(title, normalized, link(stepsByKey, refsByStep));
    }

    /** Resolves declared parents and rejects back references, self references and type mismatches. */
    private static List<Dependency> link(Map<String, JSONObject> stepsByKey,
                                         Map<String, Map<String, Dependency>> refsByStep) {
        Map<String, Map<String, String>> outputsByStep = new HashMap<>();
        for (Map.Entry<String, JSONObject> entry : stepsByKey.entrySet()) {
            outputsByStep.put(entry.getKey(), OUTPUTS.getOrDefault(entry.getValue().getString("toolCode"), Map.of()));
        }
        List<Dependency> edges = new ArrayList<>();
        for (Map.Entry<String, Map<String, Dependency>> entry : refsByStep.entrySet()) {
            String stepKey = entry.getKey();
            String targetTool = stepsByKey.get(stepKey).getString("toolCode");
            for (Dependency ref : entry.getValue().values()) {
                JSONObject parent = stepsByKey.get(ref.parentStepKey());
                if (parent == null) {
                    throw new ServiceException("引用了未在其之前声明的步骤：" + ref.parentStepKey());
                }
                if (ref.parentStepKey().equals(stepKey)) {
                    throw new ServiceException("步骤不能引用自身：" + stepKey);
                }
                // The edge itself was validated at declaration time; keep the type check here
                // as a defensive guard against registry regressions.
                String expectedKind = outputsByStep.get(ref.parentStepKey()).get(ref.outputKey());
                if (expectedKind == null) {
                    throw new ServiceException("步骤 " + ref.parentStepKey() + " 不产出可引用的 " + ref.outputKey());
                }
                String inputKind = INPUTS.getOrDefault(targetTool, Map.of()).get(ref.fieldName());
                if (!expectedKind.equals(inputKind)) {
                    throw new ServiceException("引用类型不匹配：" + expectedKind + " 不能绑定到 " + ref.fieldName());
                }
                edges.add(ref);
            }
        }
        validateDepth(refsByStep);
        return edges;
    }

    private static void validateDepth(Map<String, Map<String, Dependency>> refsByStep) {
        for (String stepKey : refsByStep.keySet()) {
            if (depthOf(stepKey, refsByStep, new LinkedHashSet<>(), 0) > MAX_DEPTH) {
                throw new ServiceException("依赖深度超过 " + MAX_DEPTH + "，请拆分计划");
            }
        }
    }

    private static int depthOf(String stepKey, Map<String, Map<String, Dependency>> refsByStep,
                               Set<String> visiting, int depth) {
        if (!visiting.add(stepKey)) throw new ServiceException("计划依赖出现循环，请检查步骤顺序");
        int max = depth;
        Map<String, Dependency> refs = refsByStep.get(stepKey);
        if (refs != null) {
            for (Dependency ref : refs.values()) {
                max = Math.max(max, depthOf(ref.parentStepKey(), refsByStep, visiting, depth + 1));
            }
        }
        visiting.remove(stepKey);
        return max;
    }

    /**
     * V2 input validation against the extended-action schema, minus fields the executor
     * injects: the declared reference fields plus {@code expectedSnapshot} for target tools
     * (bound from the parent receipt at execution time).
     */
    private static JSONObject normalizeV2Input(String tool, JSONObject rawInput, Set<String> refFields) {
        Map<String, Object> schema = AgentExtendedActions.schema(tool);
        var properties = (Map<String, Object>) schema.get("properties");
        var required = (List<String>) schema.get("required");
        if (!properties.keySet().containsAll(rawInput.keySet())) {
            throw new ServiceException("步骤含未知字段，请使用当前工具定义");
        }
        Set<String> executorInjected = new LinkedHashSet<>(refFields);
        if (AgentExtendedActions.ACTIONS.get(tool).source() != null) executorInjected.add("expectedSnapshot");
        for (String field : rawInput.keySet()) {
            AgentExtendedActions.validate((Map<String, Object>) properties.get(field),
                    rawInput.get(field), "input." + field);
        }
        for (String field : required) {
            if (!executorInjected.contains(field) && !rawInput.containsKey(field)) {
                throw new ServiceException("缺少必填字段：" + field);
            }
        }
        JSONObject out = new JSONObject(true);
        out.putAll(rawInput);
        return out;
    }

    /** Looks up the single declared edge; an undeclared parent/output/field combination fails. */
    private static Edge findEdge(String parentTool, String childTool, String fieldName, String outputKey) {
        return ALLOWED_EDGES.stream()
                .filter(edge -> edge.parentTool().equals(parentTool)
                        && edge.childTool().equals(childTool)
                        && edge.fieldName().equals(fieldName)
                        && edge.outputKey().equals(outputKey))
                .findFirst()
                .orElseThrow(() -> new ServiceException(
                        "未注册的依赖引用：" + parentTool + "." + outputKey + " → " + childTool + "." + fieldName));
    }

    /** 模型/客户端不得提交已解析 ID、来源快照或父步骤回执。 */
    private static void rejectSubmittedReceipts(JSONObject input) {
        for (String forbidden : List.of("expectedSnapshot", "agentSourceBindings", "snapshot", "sourceId")) {
            if (input.containsKey(forbidden)) {
                throw new ServiceException("依赖计划不接受预解析 ID 或来源快照：" + forbidden);
            }
        }
    }

    private static Set<String> union(Set<String> a, Set<String> b) {
        Set<String> all = new LinkedHashSet<>(a);
        all.addAll(b);
        return all;
    }

    private static String title(JSONObject input) {
        Object raw = input.get("title");
        if (!(raw instanceof String value) || value.isBlank() || value.length() > 255) {
            throw new ServiceException("请提供 1 至 255 字的计划名称");
        }
        return value;
    }

    private static String text(JSONObject input, String key, int max, String label) {
        Object raw = input.get(key);
        if (!(raw instanceof String value) || value.isBlank() || value.length() > max) {
            throw new ServiceException("请提供有效的" + label);
        }
        return value;
    }
}
