package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxBookkeepingBudget;
import com.pnkx.life.service.IPxBookkeepingBudgetService;
import com.pnkx.life.service.webarticle.WebArticleUtils;
import com.pnkx.web.service.operation.BudgetMutationTool;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 预算意图处理器：查询剩余额度只读；设置、删除预算生成草稿进入持久化执行计划，确认后执行。
 */
@Component
public class BudgetManageHandler implements ConfirmableIntentHandler {

    private static final Logger logger = LoggerFactory.getLogger(BudgetManageHandler.class);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final String PARSE_PROMPT = """
            你是预算操作解析器。今天是 %s。从用户输入提取 JSON：
            {"action":"query|set|delete","scope":"total|category|null","category":"分类名称或null",
             "amount":数字或null,"month":"yyyy-MM或null"}
            查询预算、剩余额度、是否超支 = query；设置或修改预算金额 = set；删除预算 = delete。
            用户说“总预算”，或没有提到具体分类时 scope=total；提到餐饮、交通等分类时 scope=category 并把分类名放 category。
            月份按今天推算：本月、下月、上月、12月等换算为 yyyy-MM；没有提到月份为 null。
            只返回 JSON，不要解释。
            """;

    @Resource
    private AiClient aiClient;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private StructuredIntentParser structuredParser;
    @Resource
    private IPxBookkeepingBudgetService budgetService;
    @Resource
    private BudgetMutationTool budgets;
    @Resource
    private LocalIntentPlanService localPlans;
    @Resource
    private AiPendingActionService pendingActionService;

    @Override
    public String intentName() {
        return "budget_manage";
    }

    @Override
    public String promptDescription() {
        return "用户想设置、查询或删除预算。设置/删除需确认后执行；查询剩余额度只读。"
                + "slots: {\"action\":\"set/query/delete\",\"month\":\"yyyy-MM\",\"categoryId\":0,\"amount\":2000}"
                + " 约束：categoryId 为 0 表示月度总预算；账单分析用 analysis，记一笔账用 bookkeeping，修改已有账单用 bookkeeping_manage。";
    }

    @Override
    public boolean handle(String question, JSONObject intentData, OutputStream out) throws IOException {
        try {
            JSONObject parsed = parse(question, intentData);
            String requestId = intentData.getString("requestId");
            String action = normalize(parsed.getString("action"));
            switch (action) {
                case "query" -> query(parsed, out);
                case "set" -> set(parsed, requestId, out);
                case "delete" -> delete(parsed, requestId, out);
                default -> reply(out, "预算管理支持查询剩余额度、设置预算和删除预算，请说明具体要做什么。");
            }
            return true;
        } catch (ServiceException e) {
            logger.warn("AI预算草稿生成失败: {}", e.getMessage());
            reply(out, e.getMessage() + "，请补充说明后重试。");
            return true;
        } catch (Exception e) {
            logger.error("AI预算操作解析失败: {}", e.getMessage(), e);
            return false;
        }
    }

    @Override
    public boolean confirm(JSONObject draft, OutputStream out) {
        try {
            return localPlans.confirm(draft, out);
        } catch (Exception e) {
            logger.error("AI预算确认执行失败: {}", e.getMessage(), e);
            return false;
        }
    }

    private JSONObject parse(String question, JSONObject intentData) {
        JSONObject parsed = null;
        String prompt = String.format(PARSE_PROMPT, YearMonth.now().format(MONTH));
        if (structuredParser != null) {
            var payload = structuredParser.parse("intent.budget.v1", prompt, question,
                    com.pnkx.web.service.intent.dto.BudgetManagePayload.class);
            if (payload.isPresent()) {
                parsed = JSONObject.from(payload.get());
            }
        }
        if (parsed == null) {
            var response = aiClient.chat(prompt, question);
            if (response != null) parsed = WebArticleUtils.extractJson(response.getString("content"));
        }
        // 解析模型未给出时退回意图识别提取到的 slots
        if (parsed == null) parsed = new JSONObject();
        for (String key : List.of("action", "scope", "category", "amount", "month")) {
            if (!real(parsed.getString(key)) && real(intentData.getString(key))) {
                parsed.put(key, intentData.get(key));
            }
        }
        if (!real(parsed.getString("action"))) {
            throw new ServiceException("未能解析预算操作，请说明要查询、设置还是删除预算");
        }
        return parsed;
    }

    private void query(JSONObject parsed, OutputStream out) throws IOException {
        String month = month(parsed.getString("month"));
        String owner = SecurityUtils.getUserId();
        List<PxBookkeepingBudget> list = budgetService.getBudgetStatus(month);
        StringBuilder msg = new StringBuilder("**").append(month).append(" 预算使用情况**\n\n");
        if (list.isEmpty()) {
            msg.append("这个月还没有设置预算，可以告诉我“把").append(month).append("总预算设为5000”。");
        } else {
            msg.append("| 分类 | 预算（元） | 已用（元） | 剩余（元） | 进度 |\n");
            msg.append("| --- | --- | --- | --- | --- |\n");
            List<String> exceeded = new ArrayList<>();
            for (PxBookkeepingBudget budget : list) {
                // 预算为家庭共享数据，标注他人设置的预算以免误以为是自己设的
                String name = budget.getTypeName();
                if (!Objects.equals(owner, budget.getCreateBy())) name += "（成员设置）";
                msg.append("| ").append(name)
                        .append(" | ").append(budget.getAmount())
                        .append(" | ").append(budget.getUsed() == null ? "0" : budget.getUsed())
                        .append(" | ").append(budget.getRemaining() == null ? "-" : budget.getRemaining())
                        .append(" | ").append(budget.getPercent() == null ? "-" : budget.getPercent()).append("% |\n");
                if (Boolean.TRUE.equals(budget.getExceeded())) exceeded.add(budget.getTypeName());
            }
            if (!exceeded.isEmpty()) {
                msg.append("\n⚠️ 已超支：").append(String.join("、", exceeded)).append("\n");
            }
        }
        reply(out, msg.toString());
    }

    private void set(JSONObject parsed, String requestId, OutputStream out) throws IOException {
        BigDecimal amount = BudgetMutationTool.amount(parsed);
        String month = month(parsed.getString("month"));
        String category = text(parsed.getString("category"));
        boolean byCategory = "category".equals(normalize(parsed.getString("scope")))
                || (!"total".equals(normalize(parsed.getString("scope"))) && !category.isEmpty());
        long typeId = 0L;
        String typeName = "总预算";
        if (byCategory) {
            Map<String, Object> matched = resolveCategory(category);
            if (matched == null) {
                reply(out, "请说明要设置预算的分类，可选：" + categoryNames()
                        + "。例如“餐饮预算设为1000”。");
                return;
            }
            typeId = ((Number) matched.get("id")).longValue();
            typeName = String.valueOf(matched.get("type_name"));
        }
        String owner = SecurityUtils.getUserId();
        String previous = budgets.currentAmount(month, typeId, owner);
        JSONObject draft = new JSONObject();
        draft.put("month", month);
        draft.put("typeId", typeId);
        draft.put("typeName", typeName);
        draft.put("amount", amount.toPlainString());
        localPlans.prepare(draft, "budget.set", "设置预算");
        pendingActionService.save(requestId, intentName(), draft);
        IntentHandler.writePlanEvent(out, draft);
        StringBuilder msg = new StringBuilder("**预算草稿（确认后保存）**\n\n");
        msg.append("- 月份：").append(month).append("\n");
        msg.append("- 分类：").append(typeName).append("\n");
        msg.append("- 预算金额：").append(amount.setScale(2).toPlainString()).append(" 元\n");
        msg.append("- 原金额：").append(previous == null ? "未设置（将新建）" : previous + " 元").append("\n");
        msg.append("\n[PENDING_CONFIRM]");
        reply(out, msg.toString());
    }

    private void delete(JSONObject parsed, String requestId, OutputStream out) throws IOException {
        String month = month(parsed.getString("month"));
        String category = text(parsed.getString("category"));
        String scope = normalize(parsed.getString("scope"));
        List<PxBookkeepingBudget> candidates = new ArrayList<>(budgetService.listBudgets(month));
        if ("total".equals(scope)) {
            candidates.removeIf(budget -> budget.getTypeId() != null && budget.getTypeId() != 0L);
        } else if ("category".equals(scope) || !category.isEmpty()) {
            Map<String, Object> matched = resolveCategory(category);
            if (matched == null) {
                reply(out, "请说明要删除哪个分类的预算，可选：" + categoryNames() + "。");
                return;
            }
            long typeId = ((Number) matched.get("id")).longValue();
            candidates.removeIf(budget -> budget.getTypeId() == null || budget.getTypeId() != typeId);
        }
        String owner = SecurityUtils.getUserId();
        // 优先定位本人设置的预算；只看得见成员的预算时不代删，请用户先说清楚
        List<PxBookkeepingBudget> own = candidates.stream()
                .filter(budget -> owner.equals(budget.getCreateBy())).toList();
        PxBookkeepingBudget target = null;
        if (own.size() == 1) target = own.get(0);
        else if (own.isEmpty() && candidates.size() == 1) target = candidates.get(0);
        if (target == null) {
            if (candidates.isEmpty()) {
                reply(out, month + " 没有符合条件的预算。");
            } else {
                StringBuilder msg = new StringBuilder(month + " 有多条预算，请说明要删除哪一条：\n");
                candidates.forEach(budget -> msg.append("- ").append(budget.getTypeName())
                        .append("（").append(budget.getAmount()).append(" 元")
                        .append(owner.equals(budget.getCreateBy()) ? "" : "，成员设置").append("）\n"));
                reply(out, msg.toString());
            }
            return;
        }
        long typeId = target.getTypeId() == null ? 0L : target.getTypeId();
        JSONObject draft = new JSONObject();
        draft.put("month", month);
        draft.put("typeId", typeId);
        draft.put("typeName", target.getTypeName());
        draft.put("budgetId", target.getId());
        localPlans.prepare(draft, "budget.delete", "删除预算");
        pendingActionService.save(requestId, intentName(), draft);
        IntentHandler.writePlanEvent(out, draft);
        reply(out, "**预算草稿（确认后删除）**\n\n- 月份：" + month + "\n- 分类：" + target.getTypeName()
                + "\n- 预算金额：" + target.getAmount() + " 元\n\n[PENDING_CONFIRM]");
    }

    /** 按名称在本人支出二级分类中定位：先精确、再包含；唯一才算命中。 */
    private Map<String, Object> resolveCategory(String name) {
        if (name.isEmpty()) return null;
        List<Map<String, Object>> categories = budgets.expenseCategories(SecurityUtils.getUserId());
        Map<String, Object> exact = null;
        Map<String, Object> partial = null;
        for (Map<String, Object> row : categories) {
            String typeName = String.valueOf(row.get("type_name"));
            if (typeName.equalsIgnoreCase(name)) {
                if (exact != null) return null;
                exact = row;
            } else if (typeName.contains(name)) {
                if (partial != null) return null;
                partial = row;
            }
        }
        return exact != null ? exact : partial;
    }

    private String categoryNames() {
        List<String> names = new ArrayList<>();
        for (Map<String, Object> row : budgets.expenseCategories(SecurityUtils.getUserId())) {
            names.add(String.valueOf(row.get("type_name")));
        }
        return names.isEmpty() ? "（暂无支出分类，请先在记账里添加分类）" : String.join("、", names);
    }

    private String month(String value) {
        if (!real(value)) return YearMonth.now().format(MONTH);
        String month = value.trim();
        if (!month.matches("\\d{4}-(0[1-9]|1[0-2])")) throw new ServiceException("预算月份格式应为 yyyy-MM");
        return month;
    }

    private void reply(OutputStream out, String text) throws IOException {
        IntentHandler.writeSse(out, text);
        IntentHandler.writeSse(out, "[DONE]");
    }

    private static boolean real(String value) {
        return value != null && !value.isBlank() && !"null".equalsIgnoreCase(value);
    }

    private static String normalize(String value) {
        return value == null || "null".equalsIgnoreCase(value) ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String text(String value) {
        return real(value) ? value.trim() : "";
    }
}
