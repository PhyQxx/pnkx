package com.pnkx.web.service.operation;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.domain.po.PxLifeReminder;
import com.pnkx.life.mapper.PxLifeReminderMapper;
import com.pnkx.life.service.IPxLifeReminderService;
import com.pnkx.life.service.impl.ReminderRepeat;
import com.pnkx.life.service.impl.SubscriptionSchedule;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * AI 管理独立的自定义提醒：新建（可按天 / 周 / 月重复）、暂停或恢复、删除。
 * 只操作本人的自定义提醒（source_type=custom）；待办、纪念日上的提醒由各自的工具管理。
 * 写入与投递都走统一提醒引擎；结果可撤销。
 */
@Service
public class ReminderMutationTool implements CompensatingTool {
  static final String KIND = "reminder";
  /** 自定义提醒的来源类型：没有来源实体，source_id 记 0 */
  static final String CUSTOM_SOURCE = "custom";
  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

  private final JdbcTemplate db;
  private final IPxLifeReminderService reminders;
  private final PxLifeReminderMapper reminderMapper;

  public ReminderMutationTool(
      JdbcTemplate db, IPxLifeReminderService reminders, PxLifeReminderMapper reminderMapper) {
    this.db = db;
    this.reminders = reminders;
    this.reminderMapper = reminderMapper;
  }

  public boolean supports(String code) {
    return Set.of("reminder.create", "reminder.toggle", "reminder.delete").contains(code);
  }

  /** 本人的自定义提醒（含已暂停），按下次提醒时间升序。 */
  public List<PxLifeReminder> customReminders(String owner) {
    PxLifeReminder query = new PxLifeReminder();
    query.setUserId(owner);
    query.setSourceType(CUSTOM_SOURCE);
    return reminderMapper.selectPxLifeReminderList(query);
  }

  public void validate(String code, JSONObject a, String owner, boolean lock) {
    if (!supports(code)) throw new ServiceException("不支持的计划工具");
    if ("reminder.create".equals(code)) {
      validateCreate(a, lock);
      return;
    }
    Long id = a.getLong("reminderId");
    if (id == null) throw new ServiceException("请指定要操作的提醒");
    Map<String, Object> row = row(id, lock);
    requireOwned(row, owner);
    if (RowSnapshots.deleted(row)) throw new ServiceException("提醒已被删除，请重新生成草稿");
    // 预览时记下提醒指纹：预览后被改过、触发过或删除过就不执行
    String fingerprint = RowSnapshots.fingerprint(row);
    String expected = a.getString("reminderHash");
    if (expected == null) a.put("reminderHash", fingerprint);
    else if (!expected.equals(fingerprint)) throw new ServiceException("提醒已被修改或已触发，请重新生成草稿");
    if ("reminder.toggle".equals(code) && a.getBoolean("enabled") == null)
      throw new ServiceException("请说明是暂停还是恢复提醒");
  }

  private static void validateCreate(JSONObject a, boolean executing) {
    String title = a.getString("title");
    if (title == null || title.isBlank()) throw new ServiceException("请填写提醒事项（最多100字）");
    title = title.trim();
    if (title.length() > 100) throw new ServiceException("提醒事项不能超过100字");
    a.put("title", title);
    ZonedDateTime start = parse(a.getString("remindTime")).atZone(SubscriptionSchedule.ZONE);
    ReminderRepeat.Rule rule = ReminderRepeat.normalize(
        a.getString("repeatType"), a.getInteger("repeatInterval"), a.getString("repeatDays"));
    // 周期提醒对齐到规则的第一个档期：如“每周一三五”从周三说起，首个就是周三
    if (!rule.none()) start = ReminderRepeat.first(rule, start);
    // 预览后到确认时首个时刻可能刚过：周期提醒执行时顺延到下一次，一次性提醒要求重新生成
    if (!start.isAfter(ZonedDateTime.now(SubscriptionSchedule.ZONE)) && (rule.none() || !executing))
      throw new ServiceException("提醒时间必须晚于当前时间");
    a.put("remindTime", TIME.format(start.toLocalDateTime()));
    a.put("repeatType", rule.type());
    a.put("repeatInterval", rule.interval());
    a.remove("repeatDays");
    if (rule.days() != null) a.put("repeatDays", rule.days());
  }

  private static LocalDateTime parse(String value) {
    if (value == null || value.isBlank()) throw new ServiceException("请说明提醒时间");
    String text = value.trim().replace('T', ' ');
    try {
      if (text.length() == 10) return LocalDateTime.parse(text + " 00:00:00", TIME);
      if (text.length() == 16) return LocalDateTime.parse(text + ":00", TIME);
      return LocalDateTime.parse(text, TIME);
    } catch (Exception e) {
      throw new ServiceException("提醒时间格式应为 yyyy-MM-dd HH:mm:ss");
    }
  }

  public JSONObject run(String code, JSONObject a, String key, String owner) {
    if ("reminder.create".equals(code)) {
      ReminderRepeat.Rule rule = ReminderRepeat.normalize(
          a.getString("repeatType"), a.getInteger("repeatInterval"), a.getString("repeatDays"));
      ZonedDateTime now = ZonedDateTime.now(SubscriptionSchedule.ZONE);
      ZonedDateTime start = parse(a.getString("remindTime")).atZone(SubscriptionSchedule.ZONE);
      if (!rule.none() && !start.isAfter(now)) start = ReminderRepeat.next(rule, start, now);
      if (start == null) throw new ServiceException("无法确定下一次提醒时间");
      PxLifeReminder reminder = new PxLifeReminder();
      reminder.setSourceType(CUSTOM_SOURCE);
      reminder.setSourceId(0L);
      reminder.setUserId(owner);
      reminder.setCreateBy(owner);
      reminder.setTitle(a.getString("title"));
      reminder.setRemindTime(Date.from(start.toInstant()));
      reminder.setLeadMinutes(0);
      reminder.setStage(PxLifeReminder.STAGE_CUSTOM);
      reminder.setEnabled(true);
      reminder.setDelFlag("0");
      reminder.setRepeatType(rule.type());
      reminder.setRepeatInterval(rule.interval());
      reminder.setRepeatDays(rule.days());
      reminder.setClientUuid("plan:" + key);
      if (reminders.insertPxLifeReminder(reminder) != 1 || reminder.getId() == null)
        throw new ServiceException("提醒保存失败");
      JSONObject result = result(reminder.getId(), "create");
      // 实际写入的首个触发时刻（周期提醒可能已顺延）
      result.put("remindTime", TIME.format(start.toLocalDateTime()));
      result.put("afterHash", RowSnapshots.fingerprint(row(reminder.getId(), false)));
      return result;
    }
    Long id = a.getLong("reminderId");
    Map<String, Object> before = row(id, true);
    requireOwned(before, owner);
    if ("reminder.delete".equals(code)) {
      if (reminders.deletePxLifeReminderById(id) != 1) throw new ServiceException("提醒删除失败");
      JSONObject result = result(id, "delete");
      result.put("afterHash", RowSnapshots.fingerprint(row(id, false)));
      return result;
    }
    Boolean enabled = a.getBoolean("enabled");
    PxLifeReminder update = new PxLifeReminder();
    update.setId(id);
    update.setUpdateBy(owner);
    update.setEnabled(enabled);
    if (reminders.updatePxLifeReminder(update) != 1) throw new ServiceException("提醒更新失败");
    JSONObject result = result(id, "toggle");
    JSONObject previous = new JSONObject();
    previous.put("enabled", enabled(before));
    result.put("before", previous);
    result.put("afterHash", RowSnapshots.fingerprint(row(id, false)));
    return result;
  }

  private static JSONObject result(Long id, String action) {
    JSONObject result = new JSONObject(true);
    result.put("sourceType", KIND);
    result.put("sourceId", id);
    result.put("action", action);
    return result;
  }

  @Override
  public boolean supportsCompensation(String kind) {
    return KIND.equals(kind);
  }

  @Override
  public void checkCompensation(String kind, JSONObject result, String owner, boolean lock) {
    Long id = result.getLong("sourceId");
    Map<String, Object> row = id == null ? null : rowOrNull(id, lock);
    if (row == null) throw new ServiceException("提醒已不存在，无法撤销");
    requireOwned(row, owner);
    if (!RowSnapshots.fingerprint(row).equals(result.getString("afterHash")))
      throw new ServiceException("目标已发生变化，不能覆盖后续编辑");
  }

  @Override
  public void compensate(String kind, JSONObject result, String owner) {
    Long id = result.getLong("sourceId");
    String action = result.getString("action");
    if ("create".equals(action)) {
      if (reminders.deletePxLifeReminderById(id) != 1) throw new ServiceException("撤销失败，提醒未删除");
      return;
    }
    if ("delete".equals(action)) {
      // 删除是逻辑删除：原行仍在，直接恢复
      if (db.update("update px_life_reminder set del_flag='0' where id=? and del_flag='1'", id) != 1)
        throw new ServiceException("撤销失败，提醒未恢复");
      return;
    }
    JSONObject previous = result.getJSONObject("before");
    if (previous == null || previous.get("enabled") == null)
      throw new ServiceException("缺少修改前的状态，无法撤销");
    PxLifeReminder update = new PxLifeReminder();
    update.setId(id);
    update.setUpdateBy(owner);
    update.setEnabled(previous.getBoolean("enabled"));
    if (reminders.updatePxLifeReminder(update) != 1) throw new ServiceException("撤销失败，提醒状态未恢复");
  }

  private static void requireOwned(Map<String, Object> row, String owner) {
    if (!owner.equals(row.get("user_id")) || !CUSTOM_SOURCE.equals(row.get("source_type")))
      throw new ServiceException("提醒不存在或无权访问");
  }

  /** enabled 列按驱动不同可能是布尔或 0/1 */
  private static boolean enabled(Map<String, Object> row) {
    Object value = row.get("enabled");
    if (value instanceof Boolean flag) return flag;
    return value instanceof Number number && number.intValue() != 0;
  }

  private Map<String, Object> row(Long id, boolean lock) {
    Map<String, Object> row = rowOrNull(id, lock);
    if (row == null) throw new ServiceException("提醒不存在或无权访问");
    return row;
  }

  private Map<String, Object> rowOrNull(Long id, boolean lock) {
    var rows =
        db.queryForList(
            "select * from px_life_reminder where id=?" + (lock ? " for update" : ""), id);
    return rows.isEmpty() ? null : rows.get(0);
  }
}
