package com.pnkx.web.service.intent;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxLifeReminder;
import com.pnkx.life.service.impl.ReminderRepeat;
import com.pnkx.life.service.impl.SubscriptionSchedule;
import com.pnkx.life.service.webarticle.WebArticleUtils;
import com.pnkx.web.service.operation.ReminderMutationTool;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 周期提醒意图处理器：查看自定义提醒只读；新建、暂停、恢复、删除生成草稿进入持久化执行计划，确认后执行。
 * 只管理独立的自定义提醒，待办、纪念日上的提醒由各自的工具管理。
 */
@Component
public class ReminderManageHandler implements ConfirmableIntentHandler {

    private static final Logger logger = LoggerFactory.getLogger(ReminderManageHandler.class);
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter SHOW = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final int MAX_LISTED = 30;
    private static final String PARSE_PROMPT = """
            你是提醒事项解析器。现在是 %s（%s）。从用户输入提取 JSON：
            {"action":"create|pause|resume|list|delete|unsupported","title":"提醒事项或null",
             "remindTime":"yyyy-MM-dd HH:mm:ss或null","repeatType":"none|daily|weekly|monthly|null",
             "repeatInterval":1,"repeatDays":"1,3,5 或 null","reminderId":null,"keyword":"用于定位已有提醒的词或null"}
            规则：
            新建一条独立的提醒（如“每天8点提醒我喝水”“每周一三五早上7点提醒我跑步”）= create；
            暂停/停用某个提醒 = pause；恢复/启用 = resume；查看我的提醒 = list；删除某个提醒 = delete。
            “每周一三五”“每周二”“每月1号和15号”“每两天”等换算为 repeatType、repeatInterval、repeatDays：
            每周用 1-7（周一到周日）逗号分隔，每月用日号 1-31 逗号分隔，按天重复时 repeatDays 为 null。
            只说了时刻（如“早上8点”）没说日期时，remindTime 取今天该时刻；周期提醒的 remindTime 是第一个触发的日期时间。
            没有提到周期时 repeatType=none。
            待办事项（如“明天下午取快递”）、纪念日、生理期提醒不属于本工具，action=unsupported。
            用户明确给出提醒编号时放 reminderId，不得猜测编号。
            只返回 JSON，不要解释。
            """;

    @Resource
    private AiClient aiClient;
    @Resource
    private ReminderMutationTool reminders;
    @Resource
    private LocalIntentPlanService localPlans;
    @Resource
    private AiPendingActionService pendingActionService;

    @Override
    public String intentName() {
        return "reminder_manage";
    }

    @Override
    public String promptDescription() {
        return "用户想创建周期提醒（每天/每周/每月），或暂停、恢复、删除、查看自定义提醒。写操作必须确认。"
                + "slots: {\"action\":\"create/pause/resume/list/delete\",\"title\":\"事项\",\"repeatType\":\"daily/weekly/monthly\","
                + "\"repeatDays\":\"1,3,5 或 日号\",\"remindTime\":\"HH:mm 或完整时间\",\"leadMinutes\":30}"
                + " 约束：待办/纪念日的节点提醒仍由各自工具管理，本工具只管独立的自定义提醒；一次性的“明天提醒我…”用 todo。";
    }

    @Override
    public boolean handle(String question, JSONObject intentData, OutputStream out) throws IOException {
        try {
            ZonedDateTime now = ZonedDateTime.now(SubscriptionSchedule.ZONE);
            JSONObject parsed = parse(question, intentData, now);
            String requestId = intentData.getString("requestId");
            switch (normalize(parsed.getString("action"))) {
                case "list" -> list(out);
                case "create" -> create(parsed, requestId, now, out);
                case "pause" -> toggle(parsed, requestId, false, out);
                case "resume" -> toggle(parsed, requestId, true, out);
                case "delete" -> delete(parsed, requestId, out);
                case "unsupported" -> reply(out, "待办、纪念日上的提醒请在对应事项里设置；这里可以管理独立的周期提醒，"
                        + "例如“每天8点提醒我喝水”。");
                default -> reply(out, "提醒管理支持新建提醒、查看、暂停、恢复和删除，请说明具体要做什么。");
            }
            return true;
        } catch (ServiceException e) {
            logger.warn("AI提醒操作草稿生成失败: {}", e.getMessage());
            reply(out, e.getMessage() + "，请补充说明后重试。");
            return true;
        } catch (Exception e) {
            logger.error("AI提醒操作解析失败: {}", e.getMessage(), e);
            return false;
        }
    }

    @Override
    public boolean confirm(JSONObject draft, OutputStream out) {
        try {
            return localPlans.confirm(draft, out);
        } catch (Exception e) {
            logger.error("AI提醒确认执行失败: {}", e.getMessage(), e);
            return false;
        }
    }

    private JSONObject parse(String question, JSONObject intentData, ZonedDateTime now) {
        JSONObject parsed = null;
        var response = aiClient.chat(String.format(PARSE_PROMPT, now.format(TIME),
                now.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.CHINA)), question);
        if (response != null) parsed = WebArticleUtils.extractJson(response.getString("content"));
        // 解析模型未给出时退回意图识别提取到的 slots
        if (parsed == null) parsed = new JSONObject();
        for (String key : List.of("action", "title", "remindTime", "repeatType", "repeatDays", "reminderId")) {
            if (!real(parsed.getString(key)) && real(intentData.getString(key))) {
                parsed.put(key, intentData.get(key));
            }
        }
        if (!real(parsed.getString("action"))) {
            throw new ServiceException("未能解析提醒操作，请说明要新建、查看还是暂停提醒");
        }
        return parsed;
    }

    private void list(OutputStream out) throws IOException {
        List<PxLifeReminder> rows = reminders.customReminders(SecurityUtils.getUserId());
        if (rows.isEmpty()) {
            reply(out, "还没有自定义提醒。可以说“每天8点提醒我喝水”来新建。");
            return;
        }
        StringBuilder msg = new StringBuilder("**我的提醒**\n\n");
        rows.stream().limit(MAX_LISTED).forEach(row -> msg.append("- ").append(describe(row)).append("\n"));
        if (rows.size() > MAX_LISTED) msg.append("仅列出前 ").append(MAX_LISTED).append(" 条。\n");
        msg.append("\n可以让我暂停、恢复或删除其中某一条。");
        reply(out, msg.toString());
    }

    private void create(JSONObject parsed, String requestId, ZonedDateTime now, OutputStream out) throws IOException {
        String title = text(parsed.getString("title"));
        if (title == null) {
            // 没有事项也没有明确时间时不猜测，直接反问
            reply(out, "请说明提醒事项和时间，例如“每天8点提醒我喝水”。");
            return;
        }
        String raw = text(parsed.getString("remindTime"));
        if (raw == null) {
            reply(out, "请说明“" + title + "”的提醒时间，例如“每天早上8点”或“每周一 9:00”。");
            return;
        }
        String repeatType = text(parsed.getString("repeatType"));
        if (repeatType == null) repeatType = PxLifeReminder.REPEAT_NONE;
        String days = text(parsed.getString("repeatDays"));
        ZonedDateTime start;
        try {
            start = parseTime(raw);
        } catch (ServiceException e) {
            reply(out, e.getMessage() + "，请按“每天 8:00”“每周一 9:00”这样的说法告诉我。");
            return;
        }
        // 每周 / 每月没说具体哪天：按首个触发时刻所在的星期 / 日号
        if (days == null) {
            if (PxLifeReminder.REPEAT_WEEKLY.equals(repeatType)) {
                days = String.valueOf(start.getDayOfWeek().getValue());
            } else if (PxLifeReminder.REPEAT_MONTHLY.equals(repeatType)) {
                days = String.valueOf(start.getDayOfMonth());
            }
        }
        ReminderRepeat.Rule rule;
        try {
            rule = ReminderRepeat.normalize(repeatType, parsed.getInteger("repeatInterval"), days);
        } catch (ServiceException e) {
            reply(out, e.getMessage() + "，请说明具体的重复方式。");
            return;
        }
        ZonedDateTime first = rule.none() ? start : ReminderRepeat.first(rule, start);
        if (rule.none() && !first.isAfter(now)) {
            reply(out, "今天 " + first.format(CLOCK) + " 已经过去了，请说明是哪一天，"
                    + "例如“明天早上" + first.format(CLOCK) + "提醒我" + title + "”。");
            return;
        }
        JSONObject draft = new JSONObject(true);
        draft.put("title", title);
        draft.put("remindTime", TIME.format(first));
        draft.put("repeatType", rule.type());
        draft.put("repeatInterval", rule.interval());
        if (rule.days() != null) draft.put("repeatDays", rule.days());
        localPlans.prepare(draft, "reminder.create", "新建提醒");
        pendingActionService.save(requestId, intentName(), draft);
        IntentHandler.writePlanEvent(out, draft);
        reply(out, "**提醒草稿（确认后创建）**\n\n- 事项：" + title
                + "\n- 首次提醒：" + when(first, now)
                + "\n- 重复：" + (rule.none() ? "不重复" : ReminderRepeat.describe(rule.type(), rule.interval(), rule.days()))
                + "\n\n[PENDING_CONFIRM]");
    }

    private void toggle(JSONObject parsed, String requestId, boolean enable, OutputStream out) throws IOException {
        PxLifeReminder target = locate(parsed, SecurityUtils.getUserId(), out);
        if (target == null) return;
        String title = titleOf(target);
        if (Boolean.TRUE.equals(target.getEnabled()) == enable) {
            reply(out, "“" + title + "”已经是" + (enable ? "启用" : "暂停") + "状态。");
            return;
        }
        JSONObject draft = new JSONObject(true);
        draft.put("reminderId", target.getId());
        draft.put("enabled", enable);
        localPlans.prepare(draft, "reminder.toggle", enable ? "恢复提醒" : "暂停提醒");
        pendingActionService.save(requestId, intentName(), draft);
        IntentHandler.writePlanEvent(out, draft);
        String state = enable ? "恢复提醒" : "暂停提醒";
        reply(out, "**提醒草稿（确认后" + (enable ? "恢复" : "暂停") + "）**\n\n- 操作：" + state
                + "\n- 提醒：" + describe(target) + "\n\n[PENDING_CONFIRM]");
    }

    private void delete(JSONObject parsed, String requestId, OutputStream out) throws IOException {
        PxLifeReminder target = locate(parsed, SecurityUtils.getUserId(), out);
        if (target == null) return;
        JSONObject draft = new JSONObject(true);
        draft.put("reminderId", target.getId());
        localPlans.prepare(draft, "reminder.delete", "删除提醒");
        pendingActionService.save(requestId, intentName(), draft);
        IntentHandler.writePlanEvent(out, draft);
        reply(out, "**提醒草稿（确认后删除）**\n\n- 提醒：" + describe(target) + "\n\n[PENDING_CONFIRM]");
    }

    /** 按编号或事项关键词定位本人的自定义提醒；不能唯一确定时列出候选并返回 null。 */
    private PxLifeReminder locate(JSONObject parsed, String owner, OutputStream out) throws IOException {
        List<PxLifeReminder> rows = reminders.customReminders(owner);
        Long id = parsed.getLong("reminderId");
        if (id != null) {
            for (PxLifeReminder row : rows) {
                if (id.equals(row.getId())) return row;
            }
            throw new ServiceException("提醒不存在或无权访问");
        }
        // 没给关键词时把提醒事项当关键词（如“把喝水提醒停了”）
        String keyword = text(parsed.getString("keyword"));
        if (keyword == null) keyword = text(parsed.getString("title"));
        List<PxLifeReminder> matched = new ArrayList<>();
        if (keyword != null) {
            for (PxLifeReminder row : rows) {
                if (row.getTitle() != null && row.getTitle().contains(keyword)) matched.add(row);
            }
        }
        if (matched.size() == 1) return matched.get(0);
        if (matched.isEmpty()) {
            reply(out, rows.isEmpty() ? "你还没有自定义提醒。" : "没有找到匹配的提醒，请说明提醒事项或编号。");
        } else {
            StringBuilder msg = new StringBuilder("找到多条匹配的提醒，请说明是哪一条：\n");
            matched.forEach(row -> msg.append("- ").append(describe(row)).append("\n"));
            reply(out, msg.toString());
        }
        return null;
    }

    /** “#12 喝水 · 每天 08:00 · 下次 12-05 08:00 · 启用” */
    private static String describe(PxLifeReminder row) {
        StringBuilder text = new StringBuilder("#").append(row.getId()).append(" ").append(titleOf(row));
        if (row.getRemindTime() != null) {
            ZonedDateTime time = row.getRemindTime().toInstant().atZone(SubscriptionSchedule.ZONE);
            text.append(" · ").append(time.format(CLOCK));
            if (row.isRepeating()) text.append(" ").append(ruleLabel(row));
            text.append(" · 下次 ").append(time.format(SHOW));
        }
        text.append(" · ").append(Boolean.TRUE.equals(row.getEnabled()) ? "启用" : "已暂停");
        return text.toString();
    }

    private static String titleOf(PxLifeReminder row) {
        return row.getTitle() == null || row.getTitle().isBlank() ? "自定义提醒" : row.getTitle();
    }

    /** 周期规则的中文描述（如“每周一、三、五”）；规则数据异常时退回原始类型 */
    private static String ruleLabel(PxLifeReminder row) {
        try {
            return ReminderRepeat.describe(row.getRepeatType(), row.getRepeatInterval(), row.getRepeatDays());
        } catch (ServiceException e) {
            return String.valueOf(row.getRepeatType());
        }
    }

    private static ZonedDateTime parseTime(String value) {
        String text = value.trim().replace('T', ' ');
        try {
            LocalDateTime time;
            if (text.length() == 10) time = LocalDateTime.parse(text + " 00:00:00", TIME);
            else if (text.length() == 16) time = LocalDateTime.parse(text + ":00", TIME);
            else time = LocalDateTime.parse(text, TIME);
            return time.atZone(SubscriptionSchedule.ZONE);
        } catch (DateTimeParseException e) {
            throw new ServiceException("没能识别提醒时间");
        }
    }

    private static String when(ZonedDateTime time, ZonedDateTime now) {
        String day;
        switch ((int) java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), time.toLocalDate())) {
            case 0 -> day = "今天";
            case 1 -> day = "明天";
            case 2 -> day = "后天";
            default -> day = time.format(DateTimeFormatter.ofPattern("MM-dd"))
                    + "（" + time.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.CHINA) + "）";
        }
        return time.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) + " " + time.format(CLOCK) + "（" + day + "）";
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
