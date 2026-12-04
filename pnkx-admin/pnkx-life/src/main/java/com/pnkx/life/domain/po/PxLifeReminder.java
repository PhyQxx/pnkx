package com.pnkx.life.domain.po;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pnkx.common.annotation.Excel;
import com.pnkx.common.core.domain.BaseEntity;

import java.util.Date;

/**
 * @author PHY
 * @classname PxLifeReminder
 * @date 2026/07/02
 * @description 统一提醒配置对象（按实体挂载，支持 todo/commemoration/menstruation，以及独立的 custom 自定义提醒；
 *              支持每天 / 每周 / 每月周期重复）
 */
public class PxLifeReminder extends BaseEntity {
    private static final long serialVersionUID = 1L;

    /**
     * 主键
     */
    private Long id;

    /**
     * 来源类型（todo 待办 / commemoration 纪念日 / menstruation 经期 / subscription 订阅）
     */
    @Excel(name = "来源类型")
    private String sourceType;

    /**
     * 来源实体ID
     */
    @Excel(name = "来源实体ID")
    private Long sourceId;

    /**
     * 接收提醒的用户ID（userId）
     */
    @Excel(name = "接收用户ID")
    private String userId;

    /**
     * 提醒触发时间（已计算提前量后的绝对时间）
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "提醒时间", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date remindTime;

    /**
     * 提前量（分钟），相对来源事件时间的提前分钟数
     */
    @Excel(name = "提前量(分钟)")
    private Integer leadMinutes;

    /** 自定义提醒（用户在「设置提醒」里绑定） */
    public static final String STAGE_CUSTOM = "custom";
    /** 待办计划开始时 */
    public static final String STAGE_START = "start";
    /** 待办计划到期时 */
    public static final String STAGE_DUE = "due";
    /** 待办到期后第 N 分钟（节点值形如 overdue:60） */
    public static final String STAGE_OVERDUE_PREFIX = "overdue:";

    /**
     * 提醒节点（custom 自定义；start 待办开始；due 待办到期；overdue:N 到期后第 N 分钟）
     */
    @Excel(name = "提醒节点")
    private String stage;

    /** 不重复 */
    public static final String REPEAT_NONE = "none";
    /** 每天（每 N 天） */
    public static final String REPEAT_DAILY = "daily";
    /** 每周（每 N 周的指定星期） */
    public static final String REPEAT_WEEKLY = "weekly";
    /** 每月（每 N 月的指定日号） */
    public static final String REPEAT_MONTHLY = "monthly";

    /**
     * 重复类型（none 不重复；daily 每天；weekly 每周；monthly 每月）
     */
    @Excel(name = "重复类型")
    private String repeatType;

    /**
     * 重复间隔数（daily 每 N 天；weekly 每 N 周；monthly 每 N 月）
     */
    private Integer repeatInterval;

    /**
     * weekly：1-7 逗号分隔（周一至周日）；monthly：日号 1-31 逗号分隔
     */
    private String repeatDays;

    /**
     * 自定义提醒（source_type=custom）的标题；没有来源实体，投递时用标题组织内容
     */
    private String title;

    /**
     * 是否启用（1启用 0停用）
     */
    @Excel(name = "是否启用")
    private Boolean enabled;

    /**
     * 上次触发时间（防重发）
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date lastTriggeredTime;

    /**
     * 版本号
     */
    @Excel(name = "版本号")
    private String version;

    /**
     * 客户端唯一标识（离线幂等去重）
     */
    private String clientUuid;

    /**
     * 删除标志（0存在 1删除）
     */
    private String delFlag;

    public void setId(Long id) {
        this.id = id;
    }

    public Long getId() {
        return id;
    }

    public void setSourceType(String sourceType) {
        this.sourceType = sourceType;
    }

    public String getSourceType() {
        return sourceType;
    }

    public void setSourceId(Long sourceId) {
        this.sourceId = sourceId;
    }

    public Long getSourceId() {
        return sourceId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getUserId() {
        return userId;
    }

    public void setRemindTime(Date remindTime) {
        this.remindTime = remindTime;
    }

    public Date getRemindTime() {
        return remindTime;
    }

    public void setLeadMinutes(Integer leadMinutes) {
        this.leadMinutes = leadMinutes;
    }

    public Integer getLeadMinutes() {
        return leadMinutes;
    }

    public String getStage() {
        return stage;
    }

    /** 是否为周期提醒：投递完成后由引擎滚动到下一次 */
    public boolean isRepeating() {
        return repeatType != null && !REPEAT_NONE.equals(repeatType);
    }

    public String getRepeatType() {
        return repeatType;
    }

    public void setRepeatType(String repeatType) {
        this.repeatType = repeatType;
    }

    public Integer getRepeatInterval() {
        return repeatInterval;
    }

    public void setRepeatInterval(Integer repeatInterval) {
        this.repeatInterval = repeatInterval;
    }

    public String getRepeatDays() {
        return repeatDays;
    }

    public void setRepeatDays(String repeatDays) {
        this.repeatDays = repeatDays;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public void setStage(String stage) {
        this.stage = stage;
    }

    /**
     * 节点的展示名：自定义 / 开始时 / 到期时 / 超时1小时 …
     */
    public String getStageLabel() {
        if (stage == null || STAGE_CUSTOM.equals(stage)) return "自定义";
        if (STAGE_START.equals(stage)) return "开始时";
        if (STAGE_DUE.equals(stage)) return "到期时";
        if (!stage.startsWith(STAGE_OVERDUE_PREFIX)) return stage;
        try {
            return "超时" + humanize(Long.parseLong(stage.substring(STAGE_OVERDUE_PREFIX.length())));
        } catch (NumberFormatException e) {
            return stage;
        }
    }

    /** 60→1小时，720→12小时，1440→24小时，4320→3天 */
    private static String humanize(long minutes) {
        if (minutes >= 2880 && minutes % 1440 == 0) return minutes / 1440 + "天";
        if (minutes % 60 == 0) return minutes / 60 + "小时";
        return minutes + "分钟";
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setLastTriggeredTime(Date lastTriggeredTime) {
        this.lastTriggeredTime = lastTriggeredTime;
    }

    public Date getLastTriggeredTime() {
        return lastTriggeredTime;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getVersion() {
        return version;
    }

    public void setClientUuid(String clientUuid) {
        this.clientUuid = clientUuid;
    }

    public String getClientUuid() {
        return clientUuid;
    }

    public void setDelFlag(String delFlag) {
        this.delFlag = delFlag;
    }

    public String getDelFlag() {
        return delFlag;
    }
}
