package com.pnkx.life.service;

import com.pnkx.life.domain.po.PxLifeNotification;
import com.pnkx.life.domain.po.PxLifeReminder;
import com.pnkx.life.domain.po.PxReminderPreference;

import java.util.List;

/**
 * @author PHY
 * @classname IPxLifeReminderService
 * @date 2026/07/02
 * @description 统一提醒引擎 Service 接口
 */
public interface IPxLifeReminderService {

    /**
     * 查询提醒配置
     *
     * @param id 主键
     * @return 提醒配置
     */
    PxLifeReminder selectPxLifeReminderById(Long id);

    /**
     * 查询提醒配置列表
     *
     * @param pxLifeReminder 提醒配置
     * @return 提醒配置集合
     */
    List<PxLifeReminder> selectPxLifeReminderList(PxLifeReminder pxLifeReminder);

    /**
     * 新增提醒配置
     *
     * @param pxLifeReminder 提醒配置
     * @return 结果
     */
    int insertPxLifeReminder(PxLifeReminder pxLifeReminder);

    /**
     * 修改提醒配置
     *
     * @param pxLifeReminder 提醒配置
     * @return 结果
     */
    int updatePxLifeReminder(PxLifeReminder pxLifeReminder);

    /**
     * 批量删除提醒配置
     *
     * @param ids 主键数组
     * @return 结果
     */
    int deletePxLifeReminderByIds(Long[] ids);

    /**
     * 删除提醒配置
     *
     * @param id 主键
     * @return 结果
     */
    int deletePxLifeReminderById(Long id);

    /**
     * 给来源实体绑定/更新用户自定义提醒（upsert 语义）。
     * <p>
     * 若同 source_type + source_id + user_id 已存在自定义提醒则更新，否则新增。
     * 同时根据 leadMinutes 重算 remindTime。待办的开始/到期/超时节点由系统按计划时间自动生成，不经此绑定。
     *
     * @param pxLifeReminder 提醒配置（需含 sourceType/sourceId/userId/eventTime/leadMinutes）
     * @return 结果
     */
    int bindReminder(PxLifeReminder pxLifeReminder);

    /**
     * 按来源实体解绑当前用户的自定义提醒
     *
     * @param sourceType 来源类型
     * @param sourceId   来源实体ID
     * @return 结果
     */
    int unbindReminder(String sourceType, Long sourceId, String userId);

    /**
     * 查询用户的通知列表（通知中心）
     *
     * @param userId 用户ID
     * @return 通知集合
     */
    List<PxLifeNotification> selectNotifications(String userId);

    /**
     * 统计用户未读通知数
     *
     * @param userId 用户ID
     * @return 未读数
     */
    int countUnread(String userId);

    /**
     * 标记已读
     *
     * @param userId 用户ID
     * @param ids    通知ID数组（为空则全部标记已读）
     * @return 结果
     */
    int markRead(String userId, Long[] ids);

    int deleteNotification(String userId, Long id);

    int retryNotification(String userId, Long id);

    PxReminderPreference getPreference(String userId);

    int savePreference(PxReminderPreference preference);

    /**
     * 调度入口：先把未完成待办按计划时间对齐成提醒节点（开始/到期/超时），再扫描到期提醒并分发投递
     * （WebSocket + 推送 + 邮件），记录投递日志防重发。
     * <p>
     * 由 Quartz 定时任务调用，每分钟一次；提醒是否触发取决于提醒自身时刻是否到达，与扫描时刻无关。
     *
     * @return 本次触发的提醒数
     */
    int dispatchReminders();
}
