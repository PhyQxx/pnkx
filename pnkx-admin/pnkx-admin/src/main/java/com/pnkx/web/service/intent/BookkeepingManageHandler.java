package com.pnkx.web.service.intent;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.service.IPxBookkeepingRecordService;
import com.pnkx.life.service.impl.BookkeepingDuplicates;
import com.pnkx.life.service.webarticle.WebArticleUtils;
import com.pnkx.web.service.operation.BookkeepingMutationTool;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 账单管理意图处理器：排查疑似重复账单只读；修改、删除已有账单生成草稿进入持久化执行计划，确认后执行。
 */
@Component
public class BookkeepingManageHandler implements ConfirmableIntentHandler {

    private static final Logger logger = LoggerFactory.getLogger(BookkeepingManageHandler.class);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 定位账单时金额的容差（按分相等） */
    private static final BigDecimal CENT = new BigDecimal("0.005");
    private static final int MAX_LISTED = 8;
    private static final String PARSE_PROMPT = """
            你是账单管理操作解析器。今天是 %s（%s）。从用户输入提取 JSON：
            {"action":"update|duplicates|delete|unsupported","recordId":null,"keyword":"用于定位账单的词或null",
             "beginDate":"yyyy-MM-dd或null","endDate":"yyyy-MM-dd或null","money":数字或null,"newMoney":数字或null,
             "newCategory":"分类名或null","newPayTime":"yyyy-MM-dd HH:mm:ss或null","newRemark":"新备注或null",
             "newAccount":"账户名或null"}
            规则：
            修改已有账单的金额、分类、时间、备注或账户 = update；删除已有账单 = delete；检查有没有重复记账 = duplicates。
            新记一笔账不属于本工具，action=unsupported。
            用户说的金额、时间、分类、备注如果是在描述“哪一笔账单”，分别放 money、beginDate/endDate、keyword；
            只有明确要改成的新值才放 newMoney、newPayTime、newCategory、newRemark、newAccount。
            “昨天/上周/最近一周/本月/这个月”等换算为 beginDate、endDate（含当天）。
            用户明确给出账单编号时放 recordId，不得猜测编号。
            只返回 JSON，不要解释。
            """;

    @Resource
    private AiClient aiClient;
    @Resource
    private IPxBookkeepingRecordService recordService;
    @Resource
    private BookkeepingMutationTool bookkeepings;
    @Resource
    private LocalIntentPlanService localPlans;
    @Resource
    private AiPendingActionService pendingActionService;

    @Override
    public String intentName() {
        return "bookkeeping_manage";
    }

    @Override
    public String promptDescription() {
        return "用户想修改或删除已有账单，或检查疑似重复账单。修改/删除需确认。"
                + "slots: {\"action\":\"update/duplicates/delete\",\"recordId\":1,\"money\":28.5,"
                + "\"payTime\":\"yyyy-MM-dd HH:mm:ss\",\"category\":\"餐饮\",\"remark\":\"备注\",\"month\":\"yyyy-MM\"}"
                + " 约束：新增记账用 bookkeeping，本工具只改/删/查重；查重只读，删除建议以查重结果为依据。";
    }

    @Override
    public boolean handle(String question, JSONObject intentData, OutputStream out) throws IOException {
        try {
            JSONObject parsed = parse(question, intentData);
            String requestId = intentData.getString("requestId");
            switch (normalize(parsed.getString("action"))) {
                case "duplicates" -> duplicates(parsed, out);
                case "update" -> update(parsed, requestId, out);
                case "delete" -> delete(parsed, requestId, out);
                case "unsupported" -> reply(out, "新增记账请直接说“午饭花了28元”，我来生成记账草稿。");
                default -> reply(out, "账单管理支持修改、删除已有账单和检查重复记账，请说明具体要操作哪一笔。");
            }
            return true;
        } catch (ServiceException e) {
            logger.warn("AI账单操作草稿生成失败: {}", e.getMessage());
            reply(out, e.getMessage() + "，请补充说明后重试。");
            return true;
        } catch (Exception e) {
            logger.error("AI账单操作解析失败: {}", e.getMessage(), e);
            return false;
        }
    }

    @Override
    public boolean confirm(JSONObject draft, OutputStream out) {
        try {
            return localPlans.confirm(draft, out);
        } catch (Exception e) {
            logger.error("AI账单确认执行失败: {}", e.getMessage(), e);
            return false;
        }
    }

    private JSONObject parse(String question, JSONObject intentData) {
        LocalDate today = LocalDate.now();
        JSONObject parsed = null;
        var response = aiClient.chat(String.format(PARSE_PROMPT, today,
                today.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.CHINA)), question);
        if (response != null) parsed = WebArticleUtils.extractJson(response.getString("content"));
        // 解析模型未给出时退回意图识别提取到的 slots
        if (parsed == null) parsed = new JSONObject();
        for (String key : List.of("action", "recordId", "keyword", "money")) {
            if (!real(parsed.getString(key)) && real(intentData.getString(key))) {
                parsed.put(key, intentData.get(key));
            }
        }
        if (!real(parsed.getString("action"))) {
            throw new ServiceException("未能解析账单操作，请说明要修改、删除还是排查重复账单");
        }
        return parsed;
    }

    private void duplicates(JSONObject parsed, OutputStream out) throws IOException {
        PxBookkeepingRecord cond = scope(parsed);
        List<BookkeepingDuplicates.Group> groups = recordService.findDuplicateRecords(cond);
        StringBuilder msg = new StringBuilder("**疑似重复账单**\n\n");
        if (groups.isEmpty()) {
            msg.append("没有发现疑似重复的账单。");
        } else {
            msg.append("共发现 ").append(groups.size()).append(" 组疑点，仅供参考，确认前不会删除任何账单：\n");
            int shown = 0;
            for (BookkeepingDuplicates.Group group : groups) {
                if (shown == 10) {
                    msg.append("\n仅显示前 10 组，可缩小时间范围后再查。\n");
                    break;
                }
                msg.append("\n**第 ").append(++shown).append(" 组**（").append(group.reason()).append("）\n");
                for (PxBookkeepingRecord record : group.records()) {
                    msg.append("- ").append(describe(record)).append("\n");
                }
            }
            msg.append("\n如确认是重复记账，可以让我“删除账单#编号”。");
        }
        reply(out, msg.toString());
    }

    private void update(JSONObject parsed, String requestId, OutputStream out) throws IOException {
        String owner = SecurityUtils.getUserId();
        PxBookkeepingRecord target = locate(parsed, owner, out);
        if (target == null) return;
        JSONObject changes = new JSONObject(true);
        if (parsed.get("newMoney") != null) {
            changes.put("money", BookkeepingMutationTool.money(parsed.get("newMoney")).toPlainString());
        }
        String category = text(parsed.getString("newCategory"));
        if (!category.isEmpty()) {
            Long typeId = match(bookkeepings.classificationOptions(owner), "type_name", category);
            if (typeId == null) {
                reply(out, "没有找到唯一匹配的分类“" + category + "”，可选："
                        + names(bookkeepings.classificationOptions(owner), "type_name") + "。");
                return;
            }
            changes.put("typeId", typeId);
        }
        if (real(parsed.getString("newPayTime"))) {
            changes.put("payTime", BookkeepingMutationTool.payTime(parsed.getString("newPayTime")).format(TIME));
        }
        if (parsed.get("newRemark") != null) changes.put("remark", String.valueOf(parsed.get("newRemark")).trim());
        String account = text(parsed.getString("newAccount"));
        if (!account.isEmpty()) {
            Long accountId = match(bookkeepings.accountOptions(owner), "account_name", account);
            if (accountId == null) {
                reply(out, "没有找到唯一匹配的账户“" + account + "”，可选："
                        + names(bookkeepings.accountOptions(owner), "account_name") + "。");
                return;
            }
            changes.put("accountId", accountId);
        }
        if (changes.isEmpty()) {
            // 没说要改什么：先展示当前值，请用户补充
            reply(out, "**账单当前内容**\n\n- " + describe(target) + "\n\n请说明要修改哪一项：金额、分类、消费时间、备注或账户。");
            return;
        }
        JSONObject draft = new JSONObject(true);
        draft.put("recordId", target.getId());
        draft.put("changes", changes);
        localPlans.prepare(draft, "bookkeeping.update", "修改账单");
        pendingActionService.save(requestId, intentName(), draft);
        IntentHandler.writePlanEvent(out, draft);
        StringBuilder msg = new StringBuilder("**账单草稿（确认后修改）**\n\n- 账单：").append(describe(target)).append("\n");
        if (changes.containsKey("money")) diff(msg, "金额", target.getMoney() == null ? "-" : target.getMoney().toPlainString() + " 元", changes.getString("money") + " 元");
        if (changes.containsKey("typeId")) diff(msg, "分类", typeName(target), typeNameOf(changes.getLong("typeId"), owner));
        if (changes.containsKey("payTime")) diff(msg, "消费时间", target.getPayTime() == null ? "-" : TIME.format(target.getPayTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime()), changes.getString("payTime"));
        if (changes.containsKey("remark")) diff(msg, "备注", Objects.toString(target.getRemark(), "（空）"), Objects.toString(changes.getString("remark"), "（空）"));
        if (changes.containsKey("accountId")) diff(msg, "账户", accountName(target), accountNameOf(changes.getLong("accountId"), owner));
        msg.append("\n[PENDING_CONFIRM]");
        reply(out, msg.toString());
    }

    private void delete(JSONObject parsed, String requestId, OutputStream out) throws IOException {
        PxBookkeepingRecord target = locate(parsed, SecurityUtils.getUserId(), out);
        if (target == null) return;
        JSONObject draft = new JSONObject(true);
        draft.put("recordId", target.getId());
        localPlans.prepare(draft, "bookkeeping.delete", "删除账单");
        pendingActionService.save(requestId, intentName(), draft);
        IntentHandler.writePlanEvent(out, draft);
        reply(out, "**账单草稿（确认后删除）**\n\n- 账单：" + describe(target)
                + "\n- 说明：逻辑删除，执行后可在操作计划里撤销\n\n[PENDING_CONFIRM]");
    }

    /** 按编号或时间范围 + 关键词 + 金额定位本人账单；不能唯一确定时向用户说明并返回 null。 */
    private PxBookkeepingRecord locate(JSONObject parsed, String owner, OutputStream out) throws IOException {
        Long recordId = parsed.getLong("recordId");
        if (recordId != null) {
            PxBookkeepingRecord record = recordService.selectPxBookkeepingRecordById(recordId);
            // 与记账接口一致：只有本人账单可以修改、删除
            if (record == null || !owner.equals(record.getCreateBy())) {
                throw new ServiceException("账单不存在或无权访问");
            }
            return record;
        }
        List<PxBookkeepingRecord> candidates = new ArrayList<>(recordService.selectOwnedPxBookkeepingRecords(scope(parsed)));
        BigDecimal money = parsed.getBigDecimal("money");
        if (money != null) {
            // 匹配金额的账单才是要找的那一笔；被改过的旧值不再匹配，请用户带编号重试
            candidates.removeIf(record -> record.getMoney() == null
                    || record.getMoney().subtract(money).abs().compareTo(CENT) >= 0);
        }
        if (candidates.size() == 1) return candidates.get(0);
        if (candidates.isEmpty()) {
            reply(out, "没有找到符合条件的账单，请补充时间、金额或备注等线索，或直接给出账单编号。");
        } else {
            StringBuilder msg = new StringBuilder("找到 " + candidates.size() + " 笔符合条件的账单，请说明要操作哪一笔：\n");
            candidates.stream().limit(MAX_LISTED).forEach(record -> msg.append("- ").append(describe(record)).append("\n"));
            if (candidates.size() > MAX_LISTED) msg.append("仅列出前 ").append(MAX_LISTED).append(" 笔，可补充金额或备注缩小范围。\n");
            reply(out, msg.toString());
        }
        return null;
    }

    private PxBookkeepingRecord scope(JSONObject parsed) {
        PxBookkeepingRecord cond = new PxBookkeepingRecord();
        cond.setCreateBy(SecurityUtils.getUserId());
        String begin = date(parsed.getString("beginDate"));
        String end = date(parsed.getString("endDate"));
        if (begin != null) cond.getParams().put("beginTime", begin);
        if (end != null) cond.getParams().put("endTime", end);
        String keyword = text(parsed.getString("keyword"));
        cond.setSearchValue(keyword.isEmpty() ? null : keyword);
        return cond;
    }

    private String describe(PxBookkeepingRecord record) {
        StringBuilder text = new StringBuilder("#").append(record.getId());
        if (record.getPayTime() != null) {
            text.append(" ").append(TIME.format(record.getPayTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime()));
        }
        text.append(" · ").append(record.getMoney() == null ? "-" : record.getMoney().toPlainString()).append(" 元");
        text.append(" · ").append(typeName(record));
        String account = accountName(record);
        if (!account.isEmpty()) text.append(" · ").append(account);
        if (record.getRemark() != null && !record.getRemark().isBlank()) text.append(" · ").append(record.getRemark());
        return text.toString();
    }

    private static String typeName(PxBookkeepingRecord record) {
        return record.getTypeObject() == null || record.getTypeObject().getTypeName() == null
                ? "未分类" : record.getTypeObject().getTypeName();
    }

    private static String accountName(PxBookkeepingRecord record) {
        return record.getAccountObject() == null || record.getAccountObject().getAccountName() == null
                ? "" : record.getAccountObject().getAccountName();
    }

    private String typeNameOf(Long typeId, String owner) {
        for (Map<String, Object> row : bookkeepings.classificationOptions(owner)) {
            if (((Number) row.get("id")).longValue() == typeId) return String.valueOf(row.get("type_name"));
        }
        return String.valueOf(typeId);
    }

    private String accountNameOf(Long accountId, String owner) {
        for (Map<String, Object> row : bookkeepings.accountOptions(owner)) {
            if (((Number) row.get("id")).longValue() == accountId) return String.valueOf(row.get("account_name"));
        }
        return String.valueOf(accountId);
    }

    /** 按名称在候选中定位：先精确、再包含；唯一才算命中。 */
    private static Long match(List<Map<String, Object>> rows, String column, String name) {
        Map<String, Object> exact = null;
        Map<String, Object> partial = null;
        for (Map<String, Object> row : rows) {
            String value = String.valueOf(row.get(column));
            if (value.equalsIgnoreCase(name)) {
                if (exact != null) return null;
                exact = row;
            } else if (value.contains(name)) {
                if (partial != null) return null;
                partial = row;
            }
        }
        Map<String, Object> matched = exact != null ? exact : partial;
        return matched == null ? null : ((Number) matched.get("id")).longValue();
    }

    private static String names(List<Map<String, Object>> rows, String column) {
        List<String> names = new ArrayList<>();
        for (Map<String, Object> row : rows) names.add(String.valueOf(row.get(column)));
        return names.isEmpty() ? "（暂无可选项，请先在记账里添加）" : String.join("、", names);
    }

    private static void diff(StringBuilder msg, String label, String before, String after) {
        msg.append("- ").append(label).append("：").append(before).append(" → ").append(after).append("\n");
    }

    private static String date(String value) {
        if (!real(value)) return null;
        try {
            return LocalDate.parse(value.trim()).toString();
        } catch (Exception e) {
            throw new ServiceException("日期格式应为 yyyy-MM-dd");
        }
    }

    private void reply(OutputStream out, String text) throws IOException {
        IntentHandler.writeSse(out, text);
        IntentHandler.writeSse(out, "[DONE]");
    }

    private static boolean real(String value) {
        return value != null && !value.isBlank() && !"null".equalsIgnoreCase(value);
    }

    /** 可选文本字段：缺省时为空串，方便直接判空 */
    private static String text(String value) {
        return real(value) ? value.trim() : "";
    }

    private static String normalize(String value) {
        return value == null || "null".equalsIgnoreCase(value) ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
