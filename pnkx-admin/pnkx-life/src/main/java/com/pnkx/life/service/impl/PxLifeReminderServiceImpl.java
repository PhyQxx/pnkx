package com.pnkx.life.service.impl;

import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.life.domain.po.PxLifeNotification;
import com.pnkx.life.domain.po.PxLifeReminder;
import com.pnkx.life.domain.po.PxCommemorationDay;
import com.pnkx.life.domain.po.PxToDo;
import com.pnkx.life.domain.po.PxBookkeepingAccount;
import com.pnkx.life.domain.po.PxMenstruationRecord;
import com.pnkx.life.domain.po.PxReminderPreference;
import com.pnkx.life.mapper.PxCommemorationDayMapper;
import com.pnkx.life.mapper.PxLifeNotificationMapper;
import com.pnkx.life.mapper.PxLifeReminderMapper;
import com.pnkx.life.mapper.PxToDoMapper;
import com.pnkx.life.mapper.PxBookkeepingAccountMapper;
import com.pnkx.life.mapper.PxMenstruationRecordMapper;
import com.pnkx.life.mapper.PxReminderPreferenceMapper;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.template.TemplateUtils;
import com.pnkx.life.service.IPxLifeReminderService;
import com.pnkx.life.service.ReminderPushChannel;
import com.pnkx.system.domain.SysEmail;
import com.pnkx.common.core.domain.entity.SysUser;
import com.pnkx.system.mapper.SysUserMapper;
import com.pnkx.system.service.ISysConfigService;
import com.pnkx.system.service.ISysEmailService;
import com.alibaba.fastjson.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Arrays;
import java.util.Objects;
import java.time.LocalTime;

/**
 * @author PHY
 * @classname PxLifeReminderServiceImpl
 * @date 2026/07/02
 * @description 统一提醒引擎 Service 实现
 */
@Service
public class PxLifeReminderServiceImpl implements IPxLifeReminderService {
    @Resource private LifeFeatureGate featureGate;

    private static final Logger log = LoggerFactory.getLogger(PxLifeReminderServiceImpl.class);

    @Resource
    private PxLifeReminderMapper pxLifeReminderMapper;
    @Resource
    private PxLifeNotificationMapper pxLifeNotificationMapper;
    @Resource private ReminderEventService reminderEventService;
    @Resource
    private PxToDoMapper pxToDoMapper;
    @Resource
    private PxCommemorationDayMapper pxCommemorationDayMapper;
    @Resource
    private PxBookkeepingAccountMapper pxBookkeepingAccountMapper;
    @Resource
    private PxMenstruationRecordMapper pxMenstruationRecordMapper;
    @Resource
    private PxReminderPreferenceMapper pxReminderPreferenceMapper;
    @Resource
    private SysUserMapper sysUserMapper;
    @Resource
    private ISysConfigService sysConfigService;
    @Resource
    private ISysEmailService sysEmailService;

    /**
     * 推送通道（由 pnkx-admin 实现，可能为 null——如单元测试环境）。
     * 普通调度按可用能力跳过未配置通道；用户显式重试时则返回失败，避免误记为已发送。
     */
    @Autowired(required = false)
    @Qualifier("webSocketReminderPushChannel")
    private ReminderPushChannel pushChannel;

    /** 待办邮件模板（todo.html），加载一次后复用 */
    private static volatile String todoEmailTemplate;

    // ==================== CRUD ====================

    @Override
    public PxLifeReminder selectPxLifeReminderById(Long id) {
        return pxLifeReminderMapper.selectPxLifeReminderById(id);
    }

    @DataScopeSelf
    @Override
    public List<PxLifeReminder> selectPxLifeReminderList(PxLifeReminder pxLifeReminder) {
        return pxLifeReminderMapper.selectPxLifeReminderList(pxLifeReminder);
    }


    @Override
    public int insertPxLifeReminder(PxLifeReminder pxLifeReminder) {
        pxLifeReminder.setCreateTime(DateUtils.getNowDate());
        return pxLifeReminderMapper.insertPxLifeReminder(pxLifeReminder);
    }

    @Override
    public int updatePxLifeReminder(PxLifeReminder pxLifeReminder) {
        pxLifeReminder.setUpdateTime(DateUtils.getNowDate());
        return pxLifeReminderMapper.updatePxLifeReminder(pxLifeReminder);
    }

    @Override
    public int deletePxLifeReminderByIds(Long[] ids) {
        return pxLifeReminderMapper.deletePxLifeReminderByIds(ids);
    }

    @Override
    public int deletePxLifeReminderById(Long id) {
        return pxLifeReminderMapper.deletePxLifeReminderById(id);
    }

    // ==================== 绑定 / 解绑 ====================

    @Override
    public int bindReminder(PxLifeReminder reminder) {
        // 绑定进来的都是用户自定义提醒；自动节点由待办计划时间生成，不接受手工绑定
        reminder.setStage(PxLifeReminder.STAGE_CUSTOM);
        validateReminderSource(reminder);
        PxLifeReminder existing = pxLifeReminderMapper.selectBySource(
                reminder.getSourceType(), reminder.getSourceId(), reminder.getUserId(), PxLifeReminder.STAGE_CUSTOM);
        reminder.setUpdateTime(DateUtils.getNowDate());
        if (existing != null) {
            reminder.setId(existing.getId());
            return pxLifeReminderMapper.updatePxLifeReminder(reminder);
        }
        reminder.setCreateTime(DateUtils.getNowDate());
        return pxLifeReminderMapper.insertPxLifeReminder(reminder);
    }

    private void validateReminderSource(PxLifeReminder reminder) {
        if (reminder == null || reminder.getSourceId() == null || reminder.getRemindTime() == null
                || !Arrays.asList("todo", "commemoration", "menstruation").contains(reminder.getSourceType())) {
            throw new ServiceException("提醒来源或提醒时间无效");
        }
        boolean owned;
        switch (reminder.getSourceType()) {
            case "todo":
                PxToDo todo = pxToDoMapper.selectPxToDoById(reminder.getSourceId());
                owned = todo != null && (Objects.equals(reminder.getUserId(), todo.getCreateBy())
                        || containsUser(todo.getPerformer(), reminder.getUserId()));
                break;
            case "commemoration":
                PxCommemorationDay day = pxCommemorationDayMapper.selectPxCommemorationDayById(reminder.getSourceId());
                owned = day != null && Objects.equals(reminder.getUserId(), day.getCreateBy());
                break;
            case "menstruation":
                PxMenstruationRecord record = pxMenstruationRecordMapper.selectPxMenstruationRecordById(reminder.getSourceId());
                owned = record != null && (Objects.equals(reminder.getUserId(), record.getCreateBy())
                        || Objects.equals(reminder.getUserId(), String.valueOf(record.getUserId())));
                break;
            default:
                owned = false;
        }
        if (!owned) throw new ServiceException("提醒来源不存在或不属于当前用户");
    }

    private boolean containsUser(String csv, String userId) {
        if (csv == null || userId == null) return false;
        return Arrays.stream(csv.split(",")).map(String::trim).anyMatch(userId::equals);
    }

    @Override
    public int unbindReminder(String sourceType, Long sourceId, String userId) {
        PxLifeReminder reminder = pxLifeReminderMapper.selectBySource(
                sourceType, sourceId, userId, PxLifeReminder.STAGE_CUSTOM);
        return reminder == null ? 0 : pxLifeReminderMapper.deletePxLifeReminderById(reminder.getId());
    }

    // ==================== 通知中心 ====================

    @Override
    public List<PxLifeNotification> selectNotifications(String userId) {
        return pxLifeNotificationMapper.selectByUser(userId, null);
    }

    @Override
    public int countUnread(String userId) {
        return pxLifeNotificationMapper.countUnread(userId);
    }

    @Override
    public int markRead(String userId, Long[] ids) {
        return pxLifeNotificationMapper.markRead(userId, ids);
    }

    @Override
    public int deleteNotification(String userId, Long id) {
        return pxLifeNotificationMapper.deleteByUser(userId, id);
    }

    @Override
    public int retryNotification(String userId, Long id) {
        PxLifeNotification notification = pxLifeNotificationMapper.selectByIdForUser(userId, id);
        if (notification == null || !"1".equals(notification.getStatus())) {
            throw new ServiceException("仅发送失败的通知可以重试");
        }
        if (!reminderEventService.sendable(notification.getEventId(), userId)) throw new ServiceException("提醒已处理、已延期或为历史通知，请查看来源最新状态");
        try {
            if ("email".equals(notification.getChannel())) {
                SysUser user = sysUserMapper.selectUserById(Long.valueOf(userId));
                if (user == null || StringUtils.isEmpty(user.getEmail())) throw new ServiceException("未绑定邮箱");
                SysEmail email = new SysEmail();
                email.setReceiverEmail(user.getEmail());
                email.setSubject(notification.getTitle());
                email.setContent(notification.getContent());
                sysEmailService.sendMail(email);
            } else {
                if (pushChannel == null) {
                    throw new ServiceException("推送通道不可用");
                }
                JSONObject payload = new JSONObject();
                payload.put("type", "life_reminder");
                payload.put("sourceType", notification.getSourceType());
                payload.put("sourceId", notification.getSourceId());
                payload.put("title", notification.getTitle());
                payload.put("content", notification.getContent());
                if ("unipush".equals(notification.getChannel())) {
                    if (!pushChannel.isAppPushEnabled()) throw new ServiceException("uniPush 未启用");
                    pushChannel.pushApp(userId, payload.toJSONString());
                } else if ("websocket".equals(notification.getChannel())) {
                    pushChannel.pushWebSocket(userId, payload.toJSONString());
                } else {
                    throw new ServiceException("不支持的通知渠道：" + notification.getChannel());
                }
            }
            return pxLifeNotificationMapper.updateStatus(userId, id, "0", DateUtils.getNowDate());
        } catch (Exception e) {
            pxLifeNotificationMapper.updateStatus(userId, id, "1", DateUtils.getNowDate());
            throw new ServiceException("重试失败：" + e.getMessage());
        }
    }

    @Override
    public PxReminderPreference getPreference(String userId) {
        PxReminderPreference preference = pxReminderPreferenceMapper.selectByUserId(userId);
        if (preference != null) return preference;
        preference = new PxReminderPreference();
        preference.setUserId(userId);
        preference.setWebsocketEnabled(true);
        preference.setEmailEnabled(true);
        preference.setPushEnabled(true);
        preference.setQuietStart("23:00");
        preference.setQuietEnd("07:00");
        return preference;
    }

    @Override
    public int savePreference(PxReminderPreference preference) {
        return pxReminderPreferenceMapper.upsert(preference);
    }

    // ==================== 调度核心 ====================

    @Override
    public int dispatchReminders() {
        int stopDaysAfter = getIntConfig("sys.life.remind.stop.days.after", 3);
        Date now = DateUtils.getNowDate();
        // 待办节点先与待办当前的计划时间对齐，再参与本轮到期分发
        syncTodoStages(now);
        TodoReminderSchedule.Dispatch dispatch = TodoReminderSchedule.collapseTodoStages(
                pxLifeReminderMapper.selectDueReminders(now, stopDaysAfter));
        for (PxLifeReminder superseded : dispatch.skip()) {
            pxLifeReminderMapper.updateLastTriggeredTime(superseded.getId(), now);
        }
        List<PxLifeReminder> dueList = new ArrayList<>(dispatch.deliver());
        for (PxLifeReminder snoozed : reminderEventService.snoozed()) {
            if(dueList.stream().noneMatch(r -> r.getId().equals(snoozed.getId()))) dueList.add(snoozed);
        }
        if (dueList.isEmpty()) {
            return 0;
        }

        boolean wsEnabled = "true".equalsIgnoreCase(getConfig("sys.life.remind.channel.websocket", "true"));
        boolean emailEnabled = "true".equalsIgnoreCase(getConfig("sys.life.remind.channel.email", "true"));
        int triggered = 0;

        for (PxLifeReminder reminder : dueList) {
            if(featureGate!=null&&!featureGate.enabled("reminderEventV2",reminder.getUserId()))continue;
            try {
                ReminderContent rc = buildContent(reminder);
                if (rc == null) {
                    // 来源实体已不存在（被删除），跳过并标记
                    pxLifeReminderMapper.updateLastTriggeredTime(reminder.getId(), now);
                    continue;
                }
                if (isQuiet(getPreference(reminder.getUserId()), LocalTime.now(SubscriptionSchedule.ZONE))) {
                    continue;
                }
                deliver(reminder, rc, wsEnabled, emailEnabled, now);
                pxLifeReminderMapper.updateLastTriggeredTime(reminder.getId(), now);
                triggered++;
            } catch (Exception e) {
                log.error("分发提醒失败 reminderId={} sourceType={} sourceId={}",
                        reminder.getId(), reminder.getSourceType(), reminder.getSourceId(), e);
            }
        }
        if (triggered > 0) {
            log.info("提醒调度完成，共触发 {} 条提醒", triggered);
        }
        return triggered;
    }

    /**
     * 待办节点同步：把未完成待办按自身计划时间展开成提醒节点，与 px_life_reminder 里的节点行对齐
     * （缺的新增、计划时间变了的改期、不再适用的删除）。
     * <p>
     * 每轮调度先同步再分发，因此待办的新增、改期、完成、删除、更换执行人都会在下一次同步时自动体现，
     * 各写入点无需各自挂钩子。
     */
    private void syncTodoStages(Date now) {
        List<Long> overdueSteps = TodoReminderSchedule.overdueSteps(getConfig("sys.todo.remind.overdue.steps", null));
        TodoReminderSchedule.SyncPlan plan = TodoReminderSchedule.diff(
                pxToDoMapper.selectUnfinishedForReminder(),
                pxLifeReminderMapper.selectTodoStageReminders(),
                overdueSteps,
                now.toInstant().atZone(SubscriptionSchedule.ZONE));
        for (PxLifeReminder row : plan.insert()) {
            row.setCreateTime(now);
            pxLifeReminderMapper.insertPxLifeReminder(row);
        }
        for (PxLifeReminder row : plan.reschedule()) {
            row.setUpdateTime(now);
            pxLifeReminderMapper.updatePxLifeReminder(row);
        }
        for (PxLifeReminder row : plan.obsolete()) {
            pxLifeReminderMapper.deletePxLifeReminderById(row.getId());
        }
    }

    /**
     * 分发单条提醒到各渠道并记录投递日志。
     */
    private void deliver(PxLifeReminder reminder, ReminderContent rc,
                         boolean wsEnabled, boolean emailEnabled, Date now) {
        PxReminderPreference preference = getPreference(reminder.getUserId());
        if (isQuiet(preference, LocalTime.now(SubscriptionSchedule.ZONE))) {
            return;
        }
        var businessEvent = reminderEventService.ensure(reminder, rc.title);
        if (!reminderEventService.sendable(businessEvent)) return;
        // 每个渠道发出前重新检查业务事件，避免已处理事件继续投递。
        if (!reminderEventService.sendable(businessEvent.getId(), reminder.getUserId())) return;
        // 1. WebSocket 站内推送
        if (wsEnabled && Boolean.TRUE.equals(preference.getWebsocketEnabled()) && pushChannel != null) {
            try {
                JSONObject payload = new JSONObject();
                payload.put("type", "life_reminder");
                payload.put("sourceType", reminder.getSourceType());
                payload.put("sourceId", reminder.getSourceId());
                payload.put("title", rc.title);
                payload.put("content", rc.content);
                payload.put("sendTime", DateUtils.dateTimeNow());
                // WebSocket key 为用户名（userName），userId 在本系统即存储用户名
                pushChannel.pushWebSocket(reminder.getUserId(), payload.toJSONString());
                recordNotification(reminder, "websocket", rc, "0", now);
            } catch (Exception e) {
                log.error("WebSocket 推送失败 userId={}", reminder.getUserId(), e);
            }
        }

        if (!reminderEventService.sendable(businessEvent.getId(), reminder.getUserId())) return;
        if (Boolean.TRUE.equals(preference.getPushEnabled()) && pushChannel != null
                && pushChannel.isAppPushEnabled()) {
            try {
                JSONObject payload = new JSONObject();
                payload.put("type", "life_reminder");
                payload.put("sourceType", reminder.getSourceType());
                payload.put("sourceId", reminder.getSourceId());
                payload.put("title", rc.title);
                payload.put("content", rc.content);
                pushChannel.pushApp(reminder.getUserId(), payload.toJSONString());
                recordNotification(reminder, "unipush", rc, "0", now);
            } catch (Exception e) {
                recordNotification(reminder, "unipush", rc, "1", now);
            }
        }

        if (!reminderEventService.sendable(businessEvent.getId(), reminder.getUserId())) return;
        // 2. 邮件推送
        if (emailEnabled && Boolean.TRUE.equals(preference.getEmailEnabled())) {
            try {
                SysUser user = sysUserMapper.selectUserById(Long.valueOf(reminder.getUserId()));
                if (user != null && StringUtils.isNotEmpty(user.getEmail())) {
                    SysEmail email = new SysEmail();
                    email.setReceiverEmail(user.getEmail());
                    email.setSubject(StringUtils.isNotEmpty(rc.subject) ? rc.subject : rc.title);
                    email.setContent(rc.emailHtml != null ? rc.emailHtml : rc.content);
                    sysEmailService.sendMail(email);
                    recordNotification(reminder, "email", rc, "0", now);
                }
            } catch (Exception e) {
                log.error("邮件推送失败 userId={}", reminder.getUserId(), e);
                recordNotification(reminder, "email", rc, "1", now);
            }
        }
        reminderEventService.delivered(businessEvent);
        // 新的待办节点已经送达，同一待办更早的待处理提醒随之结束，避免行动中心堆积
        if (TodoReminderSchedule.isStageNode(reminder)) {
            reminderEventService.supersedeEarlier(businessEvent);
        }
    }

    static boolean isQuiet(PxReminderPreference preference, LocalTime now) {
        if (preference == null || preference.getQuietStart() == null || preference.getQuietEnd() == null) return false;
        try {
            LocalTime start = LocalTime.parse(preference.getQuietStart());
            LocalTime end = LocalTime.parse(preference.getQuietEnd());
            if (start.equals(end)) return false;
            return start.isBefore(end)
                    ? !now.isBefore(start) && now.isBefore(end)
                    : !now.isBefore(start) || now.isBefore(end);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 记录投递日志（防重发依据 + 通知中心历史）
     */
    private void recordNotification(PxLifeReminder reminder, String channel,
                                    ReminderContent rc, String status, Date now) {
        PxLifeNotification n = new PxLifeNotification();
        n.setEventId(reminderEventService.ensure(reminder, rc.title).getId());
        n.setReminderId(reminder.getId());
        n.setUserId(reminder.getUserId());
        n.setChannel(channel);
        n.setSourceType(reminder.getSourceType());
        n.setSourceId(reminder.getSourceId());
        n.setTitle(rc.title);
        n.setContent(rc.content);
        n.setSendTime(now);
        n.setStatus(status);
        n.setCreateTime(now);
        pxLifeNotificationMapper.insertPxLifeNotification(n);
    }

    /**
     * 根据来源类型读取实体，构建通知标题与内容。
     *
     * @return 实体不存在时返回 null
     */
    private ReminderContent buildContent(PxLifeReminder reminder) {
        String type = reminder.getSourceType();
        switch (type == null ? "" : type) {
            case "todo": {
                PxToDo todo = pxToDoMapper.selectPxToDoById(reminder.getSourceId());
                if (todo == null) return null;
                return todoContent(reminder, todo);
            }
            case "commemoration": {
                PxCommemorationDay day = pxCommemorationDayMapper.selectPxCommemorationDayById(reminder.getSourceId());
                if (day == null) return null;
                return new ReminderContent(
                        "🎉 叮咚！纪念日提醒：" + day.getName(),
                        "纪念日「" + day.getName() + "」即将到来");
            }
            case "menstruation": {
                return new ReminderContent(
                        "💗 叮咚！经期提醒",
                        "根据周期预测，经期即将到来，请注意");
            }
            default:
                return new ReminderContent("叮咚！生活提醒", "您有一条新的提醒");
        }
    }

    /**
     * 待办提醒文案按节点区分开始/到期/超时；超时时长按投递时刻计算，免打扰顺延后依然准确。
     * 邮件沿用原待办提醒的模板。
     */
    private ReminderContent todoContent(PxLifeReminder reminder, PxToDo todo) {
        String stage = reminder.getStage();
        String kind = "待办提醒";
        String remind = "即将到期，请及时处理~";
        if (PxLifeReminder.STAGE_START.equals(stage)) {
            kind = "待办开始提醒";
            remind = "已到计划开始时间（" + TodoReminderSchedule.formatTime(reminder.getRemindTime()) + "），请及时处理~";
        } else if (PxLifeReminder.STAGE_DUE.equals(stage)) {
            kind = "待办到期提醒";
            remind = "已到计划结束时间（" + TodoReminderSchedule.formatTime(reminder.getRemindTime()) + "），请及时处理~";
        } else if (stage != null && stage.startsWith(PxLifeReminder.STAGE_OVERDUE_PREFIX)) {
            kind = "待办超时提醒";
            remind = "已超时" + TodoReminderSchedule.formatDuration(Duration.between(
                    TodoReminderSchedule.dueTime(reminder), ZonedDateTime.now(SubscriptionSchedule.ZONE))) + "，请及时处理~";
        }
        // 待办内容最长 2000 字，邮件主题放不下，超长时截断
        String content = Objects.toString(todo.getContent(), "");
        String title = content.length() > 60 ? content.substring(0, 60) + "…" : content;
        ReminderContent rc = new ReminderContent("👉 叮咚！" + kind + "：" + title, "您的待办《" + title + "》" + remind);
        rc.subject = "👉 叮咚！「Pei你看雪博客」" + kind + ": " + title;
        rc.emailHtml = renderTodoEmail(reminder.getUserId(), title, remind);
        return rc;
    }

    /** 渲染待办提醒邮件；模板或用户信息异常时返回 null，退回纯文本，不影响提醒本身 */
    private String renderTodoEmail(String userId, String title, String remind) {
        try {
            String template = todoEmailTemplate;
            if (template == null) {
                todoEmailTemplate = template = TemplateUtils.getTemplate("todo");
            }
            SysUser user = sysUserMapper.selectUserById(Long.valueOf(userId));
            String nickName = user == null || user.getNickName() == null ? "" : user.getNickName();
            return template.replace("template-nickName", nickName)
                    .replace("template-todoTitle", title)
                    .replace("template-todoRemind", remind);
        } catch (Exception e) {
            log.warn("待办提醒邮件模板渲染失败 userId={}", userId, e);
            return null;
        }
    }

    private int getIntConfig(String key, int defaultValue) {
        String val = sysConfigService.selectConfigByKey(key);
        if (StringUtils.isNotEmpty(val)) {
            try {
                return Integer.parseInt(val);
            } catch (NumberFormatException e) {
                log.error("配置 {} 格式错误: {}", key, val);
            }
        }
        return defaultValue;
    }

    private String getConfig(String key, String defaultValue) {
        String val = sysConfigService.selectConfigByKey(key);
        return StringUtils.isNotEmpty(val) ? val : defaultValue;
    }

    /**
     * 通知内容内部载体
     */
    private static class ReminderContent {
        final String title;
        final String content;
        /** 邮件主题与正文；为空时沿用 title / content */
        String subject;
        String emailHtml;

        ReminderContent(String title, String content) {
            this.title = title;
            this.content = content;
        }
    }
}
