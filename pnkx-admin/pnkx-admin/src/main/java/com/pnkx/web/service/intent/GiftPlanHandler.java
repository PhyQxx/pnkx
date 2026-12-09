package com.pnkx.web.service.intent;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxBookkeepingBudget;
import com.pnkx.life.domain.po.PxCommemorationDay;
import com.pnkx.life.domain.po.PxGiftIdea;
import com.pnkx.life.service.IPxBookkeepingBudgetService;
import com.pnkx.life.service.IPxCommemorationDayService;
import com.pnkx.life.service.impl.CommemorationSchedule;
import com.pnkx.life.service.impl.SubscriptionSchedule;
import com.pnkx.life.service.webarticle.WebArticleUtils;
import com.pnkx.web.service.operation.CommemorationPreparationService;
import com.pnkx.web.service.operation.GiftIdeaMutationTool;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 礼物规划意图处理器：结合未来 30 天的纪念日与当月预算给出礼物建议（只读），采纳建议或直接说的礼物想法生成草稿，
 * 进入持久化执行计划，确认后存为礼物想法；查询想法、推进准备状态同理。
 * 纪念日、预算、记账、筹备待办都复用既有能力，这里只定位本人登记的纪念日与礼物想法。
 */
@Component
public class GiftPlanHandler implements ConfirmableIntentHandler {

    private static final Logger logger = LoggerFactory.getLogger(GiftPlanHandler.class);
    private static final int MAX_SUGGESTIONS = 3;
    private static final int MAX_LISTED = 20;
    /** 建议缓存有效期：够用户看完再说“把第 2 条存下来” */
    private static final long SUGGEST_TTL_MILLIS = 30 * 60 * 1000L;
    /** 没有年份的日期：12月20日 / 12-20 / 12月20号 */
    /** 状态枚举值，下标即先后顺序 */
    private static final List<String> STATUS_VALUES = List.of("idea", "decided", "purchased", "given");
    private static final Pattern MONTH_DAY = Pattern.compile("^(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*[日号]?$|^(\\d{1,2})-(\\d{1,2})$");
    /** 非补零的日期 2026-12-1；严格解析，2 月 30 日这类不存在的日期不自动纠正 */
    private static final DateTimeFormatter DAY_NUM = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-M-d").toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private static final String PARSE_PROMPT = """
            你是礼物规划解析器。今天是 %s。从用户输入提取 JSON：
            {"action":"suggest|add|list|status|unsupported","choice":null,"name":"礼物名称或null","recipient":"送予对象或null",
             "commemorationId":null,"commemorationName":"用户提到的纪念日或日子的名称（如 妈妈生日）或null",
             "occurrenceDate":"赠送日期 yyyy-MM-dd 或 null","budgetAmount":300,"ideaId":null,
             "status":"decided|purchased|given 或 null","bookkeepingRecordId":null,"keyword":"用于定位已有礼物想法的词或null"}
            规则：
            问送什么礼物、要礼物建议（“她生日快到了送什么好”）= suggest；
            把一个礼物想法记下来（“给妈妈买条围巾，预算200”）= add；采纳刚才的某条建议（“把第2个建议存下来”）也是 add，choice 填建议序号；
            查看礼物想法 = list；
            推进某个想法的进度（“围巾定了”“买了”“已经送出去了”）= status，status 填 decided（已决定）/purchased（已购买）/given（已送出）；
            新建或修改纪念日、创建筹备待办、记账不属于本工具，action=unsupported。
            用户明确给出礼物想法编号时放 ideaId，不得猜测编号。
            只返回 JSON，不要解释。
            """;

    private static final String SUGGEST_PROMPT = """
            你是礼物规划助手。根据下面的纪念日与预算，给出最多 %d 条礼物建议。只返回 JSON 数组，不要解释：
            [{"name":"礼物名称，20字以内","recipient":"送予对象","occasion":"对应纪念日的名称","budgetAmount":300,"reason":"一句话理由，40字以内"}]
            规则：
            occasion 必须与下面某个纪念日的名称完全一致；一个纪念日可以给多条建议。
            全部建议的预算合计不要超过「本月预算剩余」；没有设置预算时给一个适中的档位。
            礼物要具体可买（写“羊绒围巾”而不是“饰品”），不要推荐现金、转账。
            不要出现涉黄、赌博类礼品。

            纪念日：
            %s
            预算：%s
            """;

    /** 每个人最近一次的建议，供“把第 N 条存下来”采纳 */
    private record Cached(List<JSONObject> items, long at) {}

    private final Map<String, Cached> recentSuggestions = new ConcurrentHashMap<>();

    @Resource
    private AiClient aiClient;
    @Resource
    private CommemorationPreparationService preparations;
    @Resource
    private IPxCommemorationDayService commemorationService;
    @Resource
    private IPxBookkeepingBudgetService budgetService;
    @Resource
    private GiftIdeaMutationTool gifts;
    @Resource
    private DataPermissionService dataPermissionService;
    @Resource
    private LocalIntentPlanService localPlans;
    @Resource
    private AiPendingActionService pendingActionService;

    @Override
    public String intentName() {
        return "gift_plan";
    }

    @Override
    public String promptDescription() {
        return "规划礼物：结合近 30 天纪念日与当月预算，生成礼物建议并存为礼物想法，或查询、推进想法状态。写操作必须确认。"
                + "slots: {\"action\":\"suggest/add/list/status\",\"name\":\"礼物\",\"recipient\":\"对象\",\"commemorationId\":1,"
                + "\"budgetAmount\":300,\"ideaId\":1,\"status\":\"decided/purchased/given\"}"
                + " 约束：纪念日本身用 commemoration_day 管理；筹备待办由纪念日筹备自动生成。";
    }

    @Override
    public boolean handle(String question, JSONObject intentData, OutputStream out) throws IOException {
        try {
            String owner = SecurityUtils.getUserId();
            JSONObject parsed = parse(question, intentData);
            String requestId = intentData.getString("requestId");
            switch (normalize(parsed.getString("action"))) {
                case "suggest" -> suggest(parsed, owner, out);
                case "add" -> add(parsed, requestId, owner, out);
                case "list" -> list(owner, out);
                case "status" -> status(parsed, requestId, owner, out);
                case "unsupported" -> reply(out, "纪念日的新增和修改请到「纪念日」页面；这里可以推荐礼物、记录礼物想法、更新准备进度。");
                default -> reply(out, "礼物准备可以推荐礼物、记录礼物想法、查看清单、更新准备进度，请说明具体要做什么。");
            }
            return true;
        } catch (ServiceException e) {
            logger.warn("AI礼物操作草稿生成失败: {}", e.getMessage());
            reply(out, e.getMessage() + "，请补充说明后重试。");
            return true;
        } catch (Exception e) {
            logger.error("AI礼物操作解析失败: {}", e.getMessage(), e);
            return false;
        }
    }

    @Override
    public boolean confirm(JSONObject draft, OutputStream out) {
        try {
            return localPlans.confirm(draft, out);
        } catch (Exception e) {
            logger.error("AI礼物确认执行失败: {}", e.getMessage(), e);
            return false;
        }
    }

    private JSONObject parse(String question, JSONObject intentData) {
        JSONObject parsed = null;
        var response = aiClient.chat(String.format(PARSE_PROMPT, today()), question);
        if (response != null) parsed = WebArticleUtils.extractJson(response.getString("content"));
        // 解析模型未给出时退回意图识别提取到的 slots
        if (parsed == null) parsed = new JSONObject();
        for (String key : List.of("action", "choice", "name", "recipient", "commemorationId", "commemorationName",
                "occurrenceDate", "budgetAmount", "ideaId", "status", "bookkeepingRecordId", "keyword")) {
            if (!real(parsed.getString(key)) && real(intentData.getString(key))) {
                parsed.put(key, intentData.get(key));
            }
        }
        if (!real(parsed.getString("action"))) {
            throw new ServiceException("未能解析礼物操作，请说明是要礼物建议、记录礼物想法还是更新准备进度");
        }
        return parsed;
    }

    // ---------- suggest：只读，结合纪念日窗口与当月预算 ----------

    private void suggest(JSONObject parsed, String owner, OutputStream out) throws IOException {
        LocalDate today = today();
        // 纪念日范围：本人 + 可共享纪念日的群组成员（同行动中心）
        List<String> owners = new ArrayList<>();
        List<Long> visible = dataPermissionService.getVisibleUserIds("commemoration");
        if (visible == null || visible.isEmpty()) {
            owners.add(owner);
        } else {
            visible.forEach(id -> owners.add(String.valueOf(id)));
        }
        List<Map<String, Object>> days = new ArrayList<>(preparations.upcoming(owners, owner, today));
        // 用户明确指定了纪念日（例如提前规划远期生日）时，即使超出未来 30 天窗口，也围绕该纪念日推荐
        PxCommemorationDay specifiedDay = locateDay(parsed, owner);
        if (specifiedDay != null) {
            LocalDate specifiedOccurrence = nextOccurrence(specifiedDay, today);
            if (specifiedOccurrence != null) {
                boolean alreadyListed = days.stream()
                        .anyMatch(day -> String.valueOf(day.get("id")).equals(String.valueOf(specifiedDay.getId())));
                if (!alreadyListed) {
                    Map<String, Object> one = new HashMap<>();
                    one.put("id", specifiedDay.getId());
                    one.put("name", specifiedDay.getName());
                    one.put("occurrenceDate", specifiedOccurrence.toString());
                    one.put("daysUntil", ChronoUnit.DAYS.between(today, specifiedOccurrence));
                    days.add(one);
                }
                // 指定了纪念日就只围绕它生成建议，避免被其他近期纪念日带偏
                days = days.stream()
                        .filter(day -> String.valueOf(day.get("id")).equals(String.valueOf(specifiedDay.getId())))
                        .toList();
            }
        }
        if (days.isEmpty()) {
            reply(out, "未来 30 天没有纪念日。可以直接告诉我礼物想法，例如“给妈妈买条围巾，12 月 20 号送，预算 300”。");
            return;
        }
        String budget = budgetText();
        StringBuilder lines = new StringBuilder();
        for (Map<String, Object> day : days) {
            lines.append("- ").append(day.get("name")).append(" · ").append(day.get("occurrenceDate"))
                    .append("（还有 ").append(day.get("daysUntil")).append(" 天）\n");
        }
        List<JSONObject> items = List.of();
        var response = aiClient.chat(String.format(SUGGEST_PROMPT, MAX_SUGGESTIONS, lines, budget), "请给出礼物建议");
        if (response != null) {
            items = normalizeSuggestions(extractObjects(response.getString("content")), days);
        }
        if (items.isEmpty()) {
            reply(out, "这次没能生成礼物建议，请稍后再试，或直接告诉我想送什么。");
            return;
        }
        recentSuggestions.put(owner, new Cached(items, System.currentTimeMillis()));
        StringBuilder msg = new StringBuilder("**礼物建议**（未来 30 天有 ").append(days.size()).append(" 个纪念日）\n\n");
        for (int i = 0; i < items.size(); i++) {
            JSONObject item = items.get(i);
            msg.append(i + 1).append(". **").append(item.getString("name")).append("**");
            String recipient = item.getString("recipient");
            if (recipient != null) msg.append(" · 送").append(recipient);
            if (item.containsKey("budgetAmount")) msg.append(" · 预算 ").append(plain(item.getBigDecimal("budgetAmount"))).append(" 元");
            msg.append("\n");
            if (item.get("daysUntil") instanceof Number until) {
                msg.append("   ").append(item.getString("occasion")).append(" · ")
                        .append(monthDay(item.getString("occurrenceDate"))).append("（还有 ").append(until).append(" 天）");
            }
            if (item.getString("reason") != null) {
                msg.append(item.get("daysUntil") instanceof Number ? " · " : "   ").append(item.getString("reason"));
            }
            msg.append("\n");
        }
        msg.append("\n").append(budget).append("。想采纳哪条？说“把第 1 条存下来”，或直接告诉我“给妈妈买条围巾，预算 300”。");
        reply(out, msg.toString());
    }

    /** 建议结果收敛：名称必填、预算为非负数，occasion 对应到纪念日；对不上的建议不绑定纪念日 */
    private static List<JSONObject> normalizeSuggestions(List<JSONObject> raw, List<Map<String, Object>> days) {
        List<JSONObject> items = new ArrayList<>();
        for (JSONObject source : raw) {
            String name = text(source.getString("name"));
            if (name == null) continue;
            if (name.length() > 100) name = name.substring(0, 100);
            JSONObject item = new JSONObject(true);
            item.put("name", name);
            String recipient = text(source.getString("recipient"));
            if (recipient != null) item.put("recipient", recipient.length() > 50 ? recipient.substring(0, 50) : recipient);
            BigDecimal budget = null;
            try {
                budget = source.getBigDecimal("budgetAmount");
            } catch (Exception ignored) {
                // 预算写成了文字：不写预算
            }
            if (budget != null && budget.signum() >= 0) item.put("budgetAmount", budget);
            Map<String, Object> day = matchDay(text(source.getString("occasion")), days);
            if (day != null) {
                item.put("commemorationId", ((Number) day.get("id")).longValue());
                item.put("occasion", day.get("name"));
                item.put("occurrenceDate", day.get("occurrenceDate"));
                item.put("daysUntil", day.get("daysUntil"));
            } else {
                item.put("occasion", text(source.getString("occasion")));
            }
            String reason = text(source.getString("reason"));
            if (reason != null) item.put("reason", reason.length() > 100 ? reason.substring(0, 100) : reason);
            items.add(item);
            if (items.size() >= MAX_SUGGESTIONS) break;
        }
        return items;
    }

    /** 按名称把建议对到纪念日：先完全相等，再按包含匹配且唯一；只有一个纪念日时直接对上 */
    private static Map<String, Object> matchDay(String occasion, List<Map<String, Object>> days) {
        if (occasion != null) {
            for (Map<String, Object> day : days) {
                if (occasion.equals(String.valueOf(day.get("name")))) return day;
            }
            List<Map<String, Object>> partial = days.stream()
                    .filter(day -> String.valueOf(day.get("name")).contains(occasion) || occasion.contains(String.valueOf(day.get("name"))))
                    .toList();
            if (partial.size() == 1) return partial.get(0);
        }
        return days.size() == 1 ? days.get(0) : null;
    }

    /** 当月总预算剩余；预算服务异常时不妨碍给建议 */
    private String budgetText() {
        List<PxBookkeepingBudget> budgets;
        try {
            budgets = budgetService.getBudgetStatus(YearMonth.now(SubscriptionSchedule.ZONE).toString());
        } catch (Exception e) {
            logger.warn("AI礼物建议读取预算失败: {}", e.getMessage());
            return "本月预算暂时读不到";
        }
        BigDecimal remaining = BigDecimal.ZERO;
        boolean found = false;
        for (PxBookkeepingBudget budget : budgets) {
            // typeId 为 0（或空）的是总预算
            if (budget.getTypeId() != null && budget.getTypeId() != 0L) continue;
            found = true;
            if (budget.getRemaining() != null) remaining = remaining.add(budget.getRemaining());
        }
        if (!found) return "本月还没有设置预算";
        if (remaining.signum() < 0) return "本月总预算已超支 " + plain(remaining.abs()) + " 元";
        return "本月预算剩余 " + plain(remaining) + " 元";
    }

    // ---------- add：存为礼物想法 ----------

    private void add(JSONObject parsed, String requestId, String owner, OutputStream out) throws IOException {
        JSONObject draft = new JSONObject(true);
        Integer choice = choiceOf(parsed.get("choice"));
        if (choice != null) {
            JSONObject picked = pick(owner, choice);
            // occasion / daysUntil 只用于草稿展示，执行工具不读
            for (String key : List.of("name", "recipient", "commemorationId", "occurrenceDate", "budgetAmount",
                    "occasion", "daysUntil")) {
                if (picked.containsKey(key)) draft.put(key, picked.get(key));
            }
        } else {
            String name = text(parsed.getString("name"));
            if (name == null) {
                reply(out, "请说明想送什么，例如“给妈妈买条围巾，预算 300”。");
                return;
            }
            draft.put("name", name);
            String recipient = text(parsed.getString("recipient"));
            if (recipient != null) draft.put("recipient", recipient);
            PxCommemorationDay day = locateDay(parsed, owner);
            if (day != null) draft.put("commemorationId", day.getId());
            LocalDate today = today();
            LocalDate occurrence = null;
            String date = text(parsed.getString("occurrenceDate"));
            if (date != null) {
                occurrence = LocalDate.parse(parseDate(date, today));
            } else if (day != null) {
                occurrence = nextOccurrence(day, today);
                if (occurrence == null) throw new ServiceException("纪念日「" + day.getName() + "」的日期已经过去了，请说明赠送日期");
            } else {
                reply(out, "哪天送呢？请说明赠送日期，例如“12 月 20 号送”。");
                return;
            }
            draft.put("occurrenceDate", occurrence.toString());
            if (day != null) {
                // occasion / daysUntil 只用于草稿展示，执行工具不读
                draft.put("occasion", day.getName());
                draft.put("daysUntil", ChronoUnit.DAYS.between(today, occurrence));
            }
            BigDecimal budget = amount(parsed, "budgetAmount");
            if (budget != null) draft.put("budgetAmount", budget);
        }
        prepare(draft, "gift.idea.create", "添加礼物想法", requestId, out);
        StringBuilder msg = new StringBuilder("**礼物草稿（确认后加入礼物准备）**\n\n");
        msg.append("- 礼物：").append(draft.getString("name")).append("\n");
        if (draft.getString("recipient") != null) msg.append("- 送给：").append(draft.getString("recipient")).append("\n");
        if (draft.getLong("commemorationId") != null) {
            msg.append("- 纪念日：").append(draft.getString("occasion")).append(" · ")
                    .append(draft.getString("occurrenceDate")).append("（还有 ")
                    .append(draft.get("daysUntil")).append(" 天）\n");
        } else {
            msg.append("- 赠送日期：").append(draft.getString("occurrenceDate")).append("\n");
        }
        if (draft.containsKey("budgetAmount")) msg.append("- 预算：").append(plain(draft.getBigDecimal("budgetAmount"))).append(" 元\n");
        reply(out, msg.append("\n[PENDING_CONFIRM]").toString());
    }

    /** “第2条”“2”“第 2 个建议”都能识别 */
    static Integer choiceOf(Object value) {
        if (value instanceof Number number) return number.intValue();
        if (value == null) return null;
        Matcher matcher = Pattern.compile("\\d+").matcher(String.valueOf(value));
        return matcher.find() ? Integer.parseInt(matcher.group()) : null;
    }

    /** 采纳第 N 条建议；超出范围或建议已过期时提示 */
    private JSONObject pick(String owner, int choice) {
        Cached cached = recentSuggestions.get(owner);
        if (cached == null || System.currentTimeMillis() - cached.at() > SUGGEST_TTL_MILLIS) {
            throw new ServiceException("没有找到刚才的礼物建议，请先让我推荐，或直接告诉我想送什么");
        }
        if (choice < 1 || choice > cached.items().size()) {
            throw new ServiceException("刚才的建议只有 " + cached.items().size() + " 条，请说明要采纳第几条");
        }
        return cached.items().get(choice - 1);
    }

    /**
     * 定位纪念日：按编号（必须归属本人）；或按名称在本人的纪念日里找，先完全相等再按包含匹配且唯一，对不上不猜。
     */
    private PxCommemorationDay locateDay(JSONObject parsed, String owner) {
        Long id = parsed.getLong("commemorationId");
        if (id != null) {
            PxCommemorationDay day = commemorationService.selectPxCommemorationDayById(id);
            if (day == null || Boolean.TRUE.equals(day.getDelFlag()) || !owner.equals(day.getCreateBy())) {
                throw new ServiceException("纪念日不存在或无权访问");
            }
            return day;
        }
        String name = text(parsed.getString("commemorationName"));
        if (name == null) return null;
        PxCommemorationDay query = new PxCommemorationDay();
        query.getParams().put(DataScopeSelf.SCOPE_ALL, false);
        query.getParams().put(DataScopeSelf.SCOPE_USER_IDS, List.of(Long.valueOf(owner)));
        List<PxCommemorationDay> owned = commemorationService.selectPxCommemorationDayList(query).stream()
                .filter(day -> owner.equals(day.getCreateBy()) && !Boolean.TRUE.equals(day.getDelFlag()))
                .toList();
        String key = key(name);
        List<PxCommemorationDay> exact = owned.stream().filter(day -> key.equals(key(day.getName()))).toList();
        if (exact.isEmpty()) {
            List<PxCommemorationDay> partial = owned.stream()
                    .filter(day -> !key.isBlank() && (key(day.getName()).contains(key) || key.contains(key(day.getName()))))
                    .toList();
            exact = partial.size() == 1 ? partial : List.of();
        }
        return exact.size() == 1 ? exact.get(0) : null;
    }

    private static LocalDate nextOccurrence(PxCommemorationDay day, LocalDate today) {
        if (day.getDate() == null) return null;
        return CommemorationSchedule.next(toLocalDate(day.getDate()), Boolean.TRUE.equals(day.getRepeat()), today);
    }

    // ---------- list ----------

    private void list(String owner, OutputStream out) throws IOException {
        List<PxGiftIdea> ideas = gifts.ownedIdeas(owner);
        List<PxGiftIdea> open = ideas.stream()
                .filter(idea -> GiftIdeaMutationTool.rank(idea.getStatus()) < GiftIdeaMutationTool.rank(PxGiftIdea.STATUS_GIVEN))
                .sorted(Comparator.comparing(GiftPlanHandler::occurrenceOf, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(PxGiftIdea::getId, Comparator.reverseOrder()))
                .toList();
        long given = ideas.size() - open.size();
        String givenText = given > 0 ? "，已送出 " + given + " 个" : "";
        if (open.isEmpty()) {
            reply(out, "还没有进行中的礼物想法" + (given > 0 ? "（已送出 " + given + " 个）" : "")
                    + "。可以让我推荐，例如“妈妈生日快到了，送什么好”。");
            return;
        }
        StringBuilder msg = new StringBuilder("**礼物准备**（进行中 ").append(open.size()).append(" 个").append(givenText).append("）\n\n");
        open.stream().limit(MAX_LISTED).forEach(idea -> msg.append("- ").append(describe(idea, today())).append("\n"));
        if (open.size() > MAX_LISTED) msg.append("仅列出前 ").append(MAX_LISTED).append(" 个。\n");
        msg.append("\n可以让我把某个想法标记为已定、已购买或已送出，例如“围巾买了”。");
        reply(out, msg.toString());
    }

    // ---------- status：推进准备状态 ----------

    private void status(JSONObject parsed, String requestId, String owner, OutputStream out) throws IOException {
        List<PxGiftIdea> owned = gifts.ownedIdeas(owner);
        // 按名称只在还没送出的想法里找，避免旧想法干扰
        List<PxGiftIdea> open = owned.stream()
                .filter(idea -> GiftIdeaMutationTool.rank(idea.getStatus()) < GiftIdeaMutationTool.rank(PxGiftIdea.STATUS_GIVEN))
                .toList();
        Long id = parsed.getLong("ideaId");
        PxGiftIdea idea = null;
        if (id != null) {
            for (PxGiftIdea candidate : owned) {
                if (id.equals(candidate.getId())) idea = candidate;
            }
            if (idea == null) throw new ServiceException("礼物想法不存在或无权访问");
        } else {
            String keyword = text(parsed.getString("keyword"));
            if (keyword == null) keyword = text(parsed.getString("name"));
            if (keyword == null) {
                list(owner, out);
                return;
            }
            String key = key(keyword);
            List<PxGiftIdea> exact = open.stream().filter(item -> key.equals(key(item.getName()))).toList();
            if (exact.isEmpty()) {
                // 包含匹配只在唯一时采用（“羊绒”可唯一匹配“羊绒围巾”）；匹配到多个就列出来让用户选
                List<PxGiftIdea> partial = open.stream()
                        .filter(item -> !key.isBlank() && key(item.getName()).contains(key))
                        .toList();
                if (partial.size() > 1) {
                    StringBuilder msg = new StringBuilder("有多个匹配的礼物想法，请说明是哪一个：\n");
                    partial.stream().limit(MAX_LISTED).forEach(item -> msg.append("- ").append(describe(item, today())).append("\n"));
                    reply(out, msg.toString());
                    return;
                }
                exact = partial;
            }
            if (exact.isEmpty()) {
                reply(out, "没有找到「" + keyword + "」这个礼物想法。可以让我推荐礼物，或直接说“给妈妈买条围巾”记下来。");
                return;
            }
            idea = exact.get(0);
        }
        int target = GiftIdeaMutationTool.rank(statusOf(parsed.getString("status")));
        if (target <= 0) {
            reply(out, "想把「" + idea.getName() + "」标记为哪种状态？可以说“定了”“买了”或“已经送出去了”。");
            return;
        }
        if (GiftIdeaMutationTool.rank(idea.getStatus()) >= target) {
            reply(out, "「" + idea.getName() + "」已经是「" + statusLabel(idea.getStatus()) + "」了，状态不能回退。");
            return;
        }
        JSONObject draft = new JSONObject(true);
        draft.put("ideaId", idea.getId());
        draft.put("name", idea.getName());
        draft.put("status", STATUS_VALUES.get(target));
        Long recordId = parsed.getLong("bookkeepingRecordId");
        if (recordId != null) draft.put("bookkeepingRecordId", recordId);
        prepare(draft, "gift.idea.status", "更新礼物状态", requestId, out);
        StringBuilder msg = new StringBuilder("**礼物草稿（确认后更新状态）**\n\n- 礼物：").append(idea.getName())
                .append("\n- 状态：").append(statusLabel(idea.getStatus())).append(" → ").append(statusLabel(draft.getString("status")));
        if (recordId != null) msg.append("\n- 关联账单：#").append(recordId);
        reply(out, msg.append("\n\n[PENDING_CONFIRM]").toString());
    }

    /** 模型给出的状态（英文枚举或中文说法）归一成枚举值；没给或不认识返回空串 */
    private static String statusOf(String raw) {
        String value = normalize(raw);
        if (value.isEmpty()) return "";
        for (String known : STATUS_VALUES) {
            if (known.equals(value)) return known;
        }
        if (value.contains("送") || value.contains("given") || value.contains("done")) return "given";
        if (value.contains("买") || value.contains("purchas")) return "purchased";
        if (value.contains("定") || value.contains("决定") || value.contains("decid")) return "decided";
        return "";
    }

    public static String statusLabel(String status) {
        return switch (status == null ? "" : status) {
            case "decided" -> "已定";
            case "purchased" -> "已购买";
            case "given" -> "已送出";
            default -> "想法";
        };
    }

    private void prepare(JSONObject draft, String code, String title, String requestId, OutputStream out)
            throws IOException {
        localPlans.prepare(draft, code, title);
        pendingActionService.save(requestId, intentName(), draft);
        IntentHandler.writePlanEvent(out, draft);
    }

    /** “#12 羊绒围巾 · 送妈妈 · 妈妈生日 · 2026-12-20（还有 16 天）· 预算 300 元 · 想法” */
    private static String describe(PxGiftIdea idea, LocalDate today) {
        StringBuilder text = new StringBuilder("#").append(idea.getId()).append(" ").append(idea.getName());
        if (real(idea.getRecipient())) text.append(" · 送").append(idea.getRecipient().trim());
        if (real(idea.getCommemorationName())) text.append(" · ").append(idea.getCommemorationName().trim());
        LocalDate occurrence = occurrenceOf(idea);
        if (occurrence != null) {
            long days = ChronoUnit.DAYS.between(today, occurrence);
            text.append(" · ").append(occurrence).append(days < 0 ? "（已过去 " + (-days) + " 天）" : "（还有 " + days + " 天）");
        }
        if (idea.getBudgetAmount() != null) text.append(" · 预算 ").append(plain(idea.getBudgetAmount())).append(" 元");
        return text.append(" · ").append(statusLabel(idea.getStatus())).toString();
    }

    private static LocalDate occurrenceOf(PxGiftIdea idea) {
        return idea.getOccurrenceDate() == null ? null : toLocalDate(idea.getOccurrenceDate());
    }

    /**
     * 日期说法：2026-12-20 / 2026-12-1 / 12月20日 / 12-20；没写年份且今年已过按明年算；早于今天拒绝。
     */
    static String parseDate(String raw, LocalDate today) {
        String value = raw.trim();
        if (value.endsWith("号")) value = value.substring(0, value.length() - 1);
        LocalDate date = parseQuietly(value);
        if (date == null) date = parseQuietly(value, DAY_NUM);
        if (date == null) {
            Matcher matcher = MONTH_DAY.matcher(value);
            if (!matcher.matches()) throw new ServiceException("赠送日期格式应为 yyyy-MM-dd");
            int month = Integer.parseInt(matcher.group(1) != null ? matcher.group(1) : matcher.group(3));
            int dayOfMonth = Integer.parseInt(matcher.group(2) != null ? matcher.group(2) : matcher.group(4));
            try {
                date = LocalDate.of(today.getYear(), month, dayOfMonth);
            } catch (DateTimeException e) {
                throw new ServiceException("赠送日期不存在，请检查月份和日期");
            }
            if (date.isBefore(today)) date = date.plusYears(1);
        }
        if (date.isBefore(today)) throw new ServiceException("赠送日期 " + date + " 已经过去了");
        return date.toString();
    }

    private static LocalDate parseQuietly(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static LocalDate parseQuietly(String value, DateTimeFormatter formatter) {
        try {
            return LocalDate.parse(value, formatter);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String monthDay(String date) {
        return date == null || date.length() < 10 ? String.valueOf(date) : date.substring(5);
    }

    private static BigDecimal amount(JSONObject parsed, String key) {
        String raw = text(parsed.getString(key));
        if (raw == null) return null;
        BigDecimal value;
        try {
            value = new BigDecimal(raw);
        } catch (NumberFormatException e) {
            throw new ServiceException("预算请用数字表示，例如“预算 300”");
        }
        if (value.signum() < 0) throw new ServiceException("预算不能为负");
        return value;
    }

    /** 从模型输出里取出所有对象：优先按 JSON 数组解析，失败后逐个提取顶层的 {...} */
    static List<JSONObject> extractObjects(String content) {
        if (content == null || content.isBlank()) return List.of();
        String text = content.trim()
                .replaceAll("(?s)^```(json)?\\s*", "")
                .replaceAll("(?s)\\s*```$", "");
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        if (start >= 0 && end > start) {
            try {
                List<JSONObject> items = new ArrayList<>();
                for (Object element : JSON.parseArray(text.substring(start, end + 1))) {
                    if (element instanceof JSONObject object) items.add(object);
                }
                return items;
            } catch (Exception ignored) {
                // 数组不合法：退回逐个对象提取
            }
            text = text.substring(start + 1);
        }
        List<JSONObject> items = new ArrayList<>();
        int depth = 0;
        boolean quoted = false;
        int from = -1;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                // 字符串里的引号与转义
                if (ch == '\\') i++;
                else if (ch == '"') quoted = false;
                continue;
            }
            if (ch == '"') quoted = true;
            else if (ch == '{') {
                if (depth == 0) from = i;
                depth++;
            } else if (ch == '}' && depth > 0) {
                depth--;
                if (depth == 0 && from >= 0) {
                    try {
                        items.add(JSON.parseObject(text.substring(from, i + 1)));
                    } catch (Exception ignored) {
                        // 单个对象不合法：跳过
                    }
                    from = -1;
                }
            }
        }
        return items;
    }

    private static LocalDate toLocalDate(Date date) {
        if (date instanceof java.sql.Date sql) return sql.toLocalDate();
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static LocalDate today() {
        return LocalDate.now(SubscriptionSchedule.ZONE);
    }

    private static String plain(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private static String key(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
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
