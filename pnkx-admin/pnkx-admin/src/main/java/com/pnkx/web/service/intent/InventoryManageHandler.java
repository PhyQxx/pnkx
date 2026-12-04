package com.pnkx.web.service.intent;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.service.IPxInventoryService;
import com.pnkx.life.service.webarticle.WebArticleUtils;
import com.pnkx.common.core.domain.entity.SysDictData;
import com.pnkx.system.service.ISysDictTypeService;
import com.pnkx.web.service.operation.InventoryMutationTool;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 家庭库存意图处理器：查库存、列临期只读；登记入库、记录取用、盘点校正生成草稿进入持久化执行计划，确认后执行。
 * 只定位本人登记的库存项；购物清单的结算入库走购物结算，不在这里做。
 */
@Component
public class InventoryManageHandler implements ConfirmableIntentHandler {

    private static final Logger logger = LoggerFactory.getLogger(InventoryManageHandler.class);
    private static final String DICT_CATEGORY = "px_inventory_category";
    private static final String DICT_LOCATION = "px_inventory_location";
    private static final int MAX_LISTED = 20;
    private static final String PARSE_PROMPT = """
            你是家庭库存管理解析器。从用户输入提取 JSON：
            {"action":"add|use|adjust|query|list_expiry|unsupported","name":"物品名称或null","itemId":null,
             "quantity":2,"unit":"单位（盒/袋/瓶/个）或null","targetQuantity":null,
             "category":"食材/调料/饮品/零食/日用品/其他 或 null","location":"冰箱/冷冻/橱柜/储物间/其他 或 null",
             "expiryDate":"yyyy-MM-dd 或 null","keyword":"查询用的搜索词或null"}
            规则：
            买了东西登记入库（“买了两盒牛奶”“囤了五袋面粉”）= add，quantity 填数量，没说数量按 1；
            用掉或吃掉了（“牛奶喝了一盒”）= use；实际清点后修正数量（“牛奶其实还有3盒”“鸡蛋改成6个”“牛奶喝完了”）= adjust，
            targetQuantity 填清点后的数量，用完了就是 0。
            问还剩多少、有没有某样东西（“冰箱里还有几盒牛奶”）= query，name 填物品名；
            问什么快过期了、列临期清单 = list_expiry。
            往购物清单加东西、采购结算不属于本工具，action=unsupported。
            用户明确给出库存项编号时放 itemId，不得猜测编号。
            只返回 JSON，不要解释。
            """;

    @Resource
    private AiClient aiClient;
    @Resource
    private IPxInventoryService inventoryService;
    @Resource
    private InventoryMutationTool inventories;
    @Resource
    private ISysDictTypeService dictTypeService;
    @Resource
    private LocalIntentPlanService localPlans;
    @Resource
    private AiPendingActionService pendingActionService;

    @Override
    public String intentName() {
        return "family_inventory";
    }

    @Override
    public String promptDescription() {
        return "用户想管理家庭库存（食材、日用品）：登记买入入库、记录取用、盘点校正，或查询库存与临期列表。写操作必须确认。"
                + "slots: {\"action\":\"add/use/adjust/query/list_expiry\",\"name\":\"物品名\",\"quantity\":2,\"unit\":\"盒\","
                + "\"targetQuantity\":3,\"category\":\"食材\",\"location\":\"冰箱\",\"expiryDate\":\"yyyy-MM-dd\",\"itemId\":1}"
                + " 约束：购物清单的结算走 shopping_manage；本工具管库存余额本身。";
    }

    @Override
    public boolean handle(String question, JSONObject intentData, OutputStream out) throws IOException {
        try {
            String owner = SecurityUtils.getUserId();
            JSONObject parsed = parse(question, intentData);
            String requestId = intentData.getString("requestId");
            switch (normalize(parsed.getString("action"))) {
                case "query" -> query(parsed, owner, out);
                case "list_expiry" -> listExpiry(owner, out);
                case "add" -> add(parsed, requestId, owner, out);
                case "use" -> use(parsed, requestId, owner, out);
                case "adjust" -> adjust(parsed, requestId, owner, out);
                case "unsupported" -> reply(out, "往购物清单里加东西请说“把鸡蛋加入购物清单”；这里可以登记买了什么、"
                        + "用了多少、清点后还剩多少，例如“买了两盒牛奶”。");
                default -> reply(out, "库存管理支持登记入库、记录取用、盘点校正，也可以查库存和临期清单，请说明具体要做什么。");
            }
            return true;
        } catch (ServiceException e) {
            logger.warn("AI库存操作草稿生成失败: {}", e.getMessage());
            reply(out, e.getMessage() + "，请补充说明后重试。");
            return true;
        } catch (Exception e) {
            logger.error("AI库存操作解析失败: {}", e.getMessage(), e);
            return false;
        }
    }

    @Override
    public boolean confirm(JSONObject draft, OutputStream out) {
        try {
            return localPlans.confirm(draft, out);
        } catch (Exception e) {
            logger.error("AI库存确认执行失败: {}", e.getMessage(), e);
            return false;
        }
    }

    private JSONObject parse(String question, JSONObject intentData) {
        JSONObject parsed = null;
        var response = aiClient.chat(PARSE_PROMPT, question);
        if (response != null) parsed = WebArticleUtils.extractJson(response.getString("content"));
        // 解析模型未给出时退回意图识别提取到的 slots
        if (parsed == null) parsed = new JSONObject();
        for (String key : List.of("action", "name", "itemId", "quantity", "unit", "targetQuantity",
                "category", "location", "expiryDate", "keyword")) {
            if (!real(parsed.getString(key)) && real(intentData.getString(key))) {
                parsed.put(key, intentData.get(key));
            }
        }
        if (!real(parsed.getString("action"))) {
            throw new ServiceException("未能解析库存操作，请说明要登记入库、记录取用还是查询库存");
        }
        return parsed;
    }

    private void query(JSONObject parsed, String owner, OutputStream out) throws IOException {
        String name = text(parsed.getString("name"));
        String keyword = text(parsed.getString("keyword"));
        String search = name != null ? name : keyword;
        if (search != null) {
            PxInventoryItem query = scoped(new PxInventoryItem(), owner);
            query.setKeyword(search);
            List<PxInventoryItem> matched = inventoryService.selectPxInventoryItemList(query);
            if (matched.isEmpty()) {
                reply(out, "库存里没有找到「" + search + "」。可以说“买了…" + search + "”登记入库。");
                return;
            }
            StringBuilder msg = new StringBuilder("**库存查询**（").append(matched.size()).append(" 项）\n\n");
            matched.stream().limit(MAX_LISTED).forEach(item -> msg.append("- ").append(describe(item)).append("\n"));
            if (matched.size() > MAX_LISTED) msg.append("仅列出前 ").append(MAX_LISTED).append(" 项。\n");
            reply(out, msg.toString());
            return;
        }
        // 没说要查什么：给总览和低库存清单
        var overview = inventoryService.selectOverview(scoped(new PxInventoryItem(), owner));
        PxInventoryItem low = scoped(new PxInventoryItem(), owner);
        low.setExpiryFlag("low");
        List<PxInventoryItem> lowItems = inventoryService.selectPxInventoryItemList(low);
        StringBuilder msg = new StringBuilder("**家庭库存概览**\n\n");
        msg.append("- 共 ").append(count(overview.get("totalCount"))).append(" 项，30 天内到期 ")
                .append(count(overview.get("expiring30Count"))).append(" 项，已过期 ")
                .append(count(overview.get("expiredCount"))).append(" 项，低库存 ")
                .append(count(overview.get("lowStockCount"))).append(" 项\n");
        if (!lowItems.isEmpty()) {
            msg.append("\n**低库存**\n");
            lowItems.stream().limit(10).forEach(item -> msg.append("- ").append(describe(item)).append("\n"));
            if (lowItems.size() > 10) msg.append("仅列出前 10 项。\n");
        }
        msg.append("\n可以让我登记入库、记录取用，或查看临期清单。");
        reply(out, msg.toString());
    }

    private void listExpiry(String owner, OutputStream out) throws IOException {
        PxInventoryItem expired = scoped(new PxInventoryItem(), owner);
        expired.setExpiryFlag("expired");
        List<PxInventoryItem> expiredItems = inventoryService.selectPxInventoryItemList(expired);
        PxInventoryItem soon = scoped(new PxInventoryItem(), owner);
        soon.setExpiryFlag("soon");
        List<PxInventoryItem> soonItems = inventoryService.selectPxInventoryItemList(soon);
        if (expiredItems.isEmpty() && soonItems.isEmpty()) {
            reply(out, "30 天内没有临期的库存，也没有已过期的。");
            return;
        }
        StringBuilder msg = new StringBuilder("**临期与过期**\n\n");
        if (!expiredItems.isEmpty()) {
            msg.append("已过期（").append(expiredItems.size()).append("）：\n");
            expiredItems.stream().limit(MAX_LISTED).forEach(item -> msg.append("- ").append(describe(item)).append("\n"));
            if (expiredItems.size() > MAX_LISTED) msg.append("仅列出前 ").append(MAX_LISTED).append(" 项。\n");
            msg.append("\n");
        }
        if (!soonItems.isEmpty()) {
            msg.append("30 天内到期（").append(soonItems.size()).append("）：\n");
            soonItems.stream().limit(MAX_LISTED).forEach(item -> msg.append("- ").append(describe(item)).append("\n"));
            if (soonItems.size() > MAX_LISTED) msg.append("仅列出前 ").append(MAX_LISTED).append(" 项。\n");
        }
        reply(out, msg.toString());
    }

    private void add(JSONObject parsed, String requestId, String owner, OutputStream out) throws IOException {
        String name = text(parsed.getString("name"));
        if (name == null) {
            // 没有物品名时不猜测，直接反问
            reply(out, "请说明买了什么，例如“买了两盒牛奶，放进冰箱”。");
            return;
        }
        List<PxInventoryItem> candidates = candidates(parsed, owner, out);
        if (candidates == null) return;
        BigDecimal quantity = quantity(parsed, "quantity", false);
        if (quantity == null) quantity = BigDecimal.ONE;
        PxInventoryItem existing = candidates.isEmpty() ? null : candidates.get(0);
        JSONObject draft = new JSONObject(true);
        draft.put("name", existing == null ? name : existing.getName());
        if (existing != null) draft.put("itemId", existing.getId());
        draft.put("quantity", quantity);
        if (existing == null) {
            // 新建档案才带这些字段；已有库存项沿用原档案
            String unit = text(parsed.getString("unit"));
            if (unit != null) draft.put("unit", unit);
            mapDict(draft, parsed, "category", DICT_CATEGORY);
            mapDict(draft, parsed, "location", DICT_LOCATION);
            String expiry = text(parsed.getString("expiryDate"));
            if (expiry != null) draft.put("expiryDate", expiry);
        }
        prepare(draft, "inventory.add", "登记入库", requestId, out);
        StringBuilder msg = new StringBuilder("**库存草稿（确认后入库）**\n\n- 物品：")
                .append(draft.getString("name")).append(existing == null ? "（新建）\n" : "\n")
                .append("- 入库：").append(amount(quantity, unitOf(draft, existing))).append("\n");
        if (existing != null) {
            msg.append("- 库存：").append(stockText(existing)).append(" → ")
                    .append(amount(stockOf(existing).add(quantity), unitOf(draft, existing))).append("\n");
        } else {
            if (draft.containsKey("location")) msg.append("- 存放：").append(label(DICT_LOCATION, draft.getString("location"))).append("\n");
            if (draft.containsKey("expiryDate")) msg.append("- 保质期至：").append(draft.getString("expiryDate")).append("\n");
        }
        reply(out, msg.append("\n[PENDING_CONFIRM]").toString());
    }

    private void use(JSONObject parsed, String requestId, String owner, OutputStream out) throws IOException {
        List<PxInventoryItem> candidates = candidates(parsed, owner, out);
        if (candidates == null) return;
        String name = text(parsed.getString("name"));
        if (candidates.isEmpty()) {
            reply(out, "库存里还没有「" + name + "」。可以说“买了…" + name + "”先登记入库。");
            return;
        }
        PxInventoryItem item = candidates.get(0);
        BigDecimal quantity = quantity(parsed, "quantity", false);
        if (quantity == null) quantity = BigDecimal.ONE;
        BigDecimal current = stockOf(item);
        if (current.compareTo(quantity) < 0) {
            // 库存不够：多半是记录落后于实际，引导先校正
            reply(out, "「" + item.getName() + "」库存不足：当前 " + stockText(item) + "，取用 "
                    + amount(quantity, item.getUnit()) + "。可以先说“" + item.getName() + "其实还有…”校正库存。");
            return;
        }
        JSONObject draft = new JSONObject(true);
        draft.put("itemId", item.getId());
        draft.put("name", item.getName());
        draft.put("quantity", quantity);
        prepare(draft, "inventory.use", "记录取用", requestId, out);
        reply(out, "**库存草稿（确认后记录取用）**\n\n- 物品：" + item.getName()
                + "\n- 取用：" + amount(quantity, item.getUnit())
                + "\n- 库存：" + stockText(item) + " → " + amount(current.subtract(quantity), item.getUnit())
                + "\n\n[PENDING_CONFIRM]");
    }

    private void adjust(JSONObject parsed, String requestId, String owner, OutputStream out) throws IOException {
        List<PxInventoryItem> candidates = candidates(parsed, owner, out);
        if (candidates == null) return;
        String name = text(parsed.getString("name"));
        if (candidates.isEmpty()) {
            reply(out, "库存里还没有「" + name + "」。可以说“买了…" + name + "”先登记入库。");
            return;
        }
        PxInventoryItem item = candidates.get(0);
        BigDecimal target = quantity(parsed, "targetQuantity", true);
        if (target == null) {
            reply(out, "请说明清点后「" + item.getName() + "」还剩多少，例如“" + item.getName() + "其实还有3" + unitOf(null, item) + "”。");
            return;
        }
        BigDecimal current = stockOf(item);
        if (current.compareTo(target) == 0) {
            reply(out, "「" + item.getName() + "」的库存记录已经是 " + stockText(item) + "，不需要校正。");
            return;
        }
        JSONObject draft = new JSONObject(true);
        draft.put("itemId", item.getId());
        draft.put("name", item.getName());
        draft.put("targetQuantity", target);
        prepare(draft, "inventory.adjust", "盘点校正", requestId, out);
        reply(out, "**库存草稿（确认后校正）**\n\n- 物品：" + item.getName()
                + "\n- 库存：" + stockText(item) + " → " + amount(target, item.getUnit())
                + "\n\n[PENDING_CONFIRM]");
    }

    private void prepare(JSONObject draft, String code, String title, String requestId, OutputStream out)
            throws IOException {
        localPlans.prepare(draft, code, title);
        pendingActionService.save(requestId, intentName(), draft);
        IntentHandler.writePlanEvent(out, draft);
    }

    /**
     * 按编号或名称在本人的库存里找物品：没有返回空列表；不止一个时列出候选并返回 null。
     * 先按名称完全相等，再按包含匹配（“牛奶”可唯一匹配“纯牛奶”）。
     */
    private List<PxInventoryItem> candidates(JSONObject parsed, String owner, OutputStream out) throws IOException {
        List<PxInventoryItem> owned = inventories.ownedItems(owner);
        Long id = parsed.getLong("itemId");
        if (id != null) {
            for (PxInventoryItem item : owned) {
                if (id.equals(item.getId())) return List.of(item);
            }
            throw new ServiceException("库存项不存在或无权访问");
        }
        String name = text(parsed.getString("name"));
        if (name == null) return List.of();
        String key = InventoryMutationTool.nameKey(name);
        List<PxInventoryItem> exact = owned.stream()
                .filter(item -> key.equals(InventoryMutationTool.nameKey(item.getName()))).toList();
        if (exact.isEmpty()) {
            List<PxInventoryItem> partial = owned.stream()
                    .filter(item -> InventoryMutationTool.nameKey(item.getName()).contains(key)).toList();
            exact = partial.size() == 1 ? partial : List.of();
        }
        if (exact.size() > 1) {
            StringBuilder msg = new StringBuilder("库存里有多个同名的物品，请说明是哪一个：\n");
            exact.stream().limit(MAX_LISTED).forEach(item -> msg.append("- ").append(describe(item)).append("\n"));
            reply(out, msg.toString());
            return null;
        }
        return exact;
    }

    /** 数据范围：无登录上下文时只看本人；有登录上下文时由 DataScopeSelf 覆盖为本人+群组成员 */
    private static PxInventoryItem scoped(PxInventoryItem query, String owner) {
        query.getParams().put(DataScopeSelf.SCOPE_ALL, false);
        query.getParams().put(DataScopeSelf.SCOPE_USER_IDS, List.of(Long.valueOf(owner)));
        return query;
    }

    /** “#12 牛奶 · 3 盒 · 冰箱 · 食材 · 2026-12-20 到期（剩 16 天）” */
    private String describe(PxInventoryItem item) {
        StringBuilder text = new StringBuilder("#").append(item.getId()).append(" ").append(item.getName())
                .append(" · ").append(stockText(item));
        String location = label(DICT_LOCATION, item.getLocation());
        if (!location.isEmpty()) text.append(" · ").append(location);
        String category = label(DICT_CATEGORY, item.getCategory());
        if (!category.isEmpty()) text.append(" · ").append(category);
        if (item.getExpiryDate() != null) {
            long days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), localDate(item.getExpiryDate()));
            text.append(" · ").append(localDate(item.getExpiryDate())).append(days < 0 ? " 已过期 " + (-days) + " 天" : " 到期（剩 " + days + " 天）");
        }
        if (item.getLowStockThreshold() != null && item.getLowStockThreshold().signum() > 0
                && stockOf(item).compareTo(item.getLowStockThreshold()) <= 0) {
            text.append(" · 低库存");
        }
        if ("1".equals(item.getStatus())) text.append(" · 已停用");
        return text.toString();
    }

    private String stockText(PxInventoryItem item) {
        return amount(stockOf(item), item.getUnit());
    }

    private static String amount(BigDecimal value, String unit) {
        return InventoryMutationTool.plain(value) + (unit == null || unit.isBlank() ? "" : " " + unit.trim());
    }

    private static String unitOf(JSONObject draft, PxInventoryItem existing) {
        if (existing != null) return existing.getUnit();
        String unit = draft.getString("unit");
        return unit == null || unit.isBlank() ? null : unit.trim();
    }

    private static BigDecimal stockOf(PxInventoryItem item) {
        return item.getCurrentStock() == null ? BigDecimal.ZERO : item.getCurrentStock();
    }

    /** 字典值对应的显示名；查不到（旧数据直接存了文字）时原样显示 */
    private String label(String dictType, String value) {
        if (value == null || value.isBlank()) return "";
        List<SysDictData> options = dictTypeService.selectDictDataByType(dictType);
        if (options != null) {
            for (SysDictData option : options) {
                if (value.equals(option.getDictValue())) return option.getDictLabel();
            }
        }
        return value;
    }

    /**
     * 把用户说的品类 / 位置（字典标签）换成字典值；对不上就不写，不猜。
     * 显示名随草稿一起存（xxxLabel），供计划卡片展示，执行工具不读。
     */
    private void mapDict(JSONObject draft, JSONObject parsed, String key, String dictType) {
        String text = text(parsed.getString(key));
        if (text == null) return;
        List<SysDictData> options = dictTypeService.selectDictDataByType(dictType);
        if (options == null) return;
        for (SysDictData option : options) {
            if (text.equals(option.getDictLabel()) || text.equals(option.getDictValue())) {
                draft.put(key, option.getDictValue());
                draft.put(key + "Label", option.getDictLabel());
                return;
            }
        }
    }

    /** 数量解析：模型给出文字（如“两盒”）时提示而不是报错 */
    private static BigDecimal quantity(JSONObject parsed, String key, boolean allowZero) {
        String raw = text(parsed.getString(key));
        if (raw == null) return null;
        BigDecimal value;
        try {
            value = new BigDecimal(raw);
        } catch (NumberFormatException e) {
            throw new ServiceException("数量请用数字表示，例如“2盒”");
        }
        if (value.signum() < 0 || (value.signum() == 0 && !allowZero)) {
            throw new ServiceException(allowZero ? "目标库存不能为负" : "数量必须大于0");
        }
        return value;
    }

    private static LocalDate localDate(Date date) {
        if (date instanceof java.sql.Date sql) return sql.toLocalDate();
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static String count(Object value) {
        return value == null ? "0" : String.valueOf(value);
    }

    private void reply(OutputStream out, String text) throws IOException {
        IntentHandler.writeSse(out, text);
        IntentHandler.writeSse(out, "[DONE]");
    }

    private static boolean real(String value) {
        return value != null && !value.isBlank() && !"null".equalsIgnoreCase(value);
    }

    private static String text(String value) {
        return real(value) ? value.trim() : null;
    }

    private static String normalize(String value) {
        return value == null || "null".equalsIgnoreCase(value) ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
