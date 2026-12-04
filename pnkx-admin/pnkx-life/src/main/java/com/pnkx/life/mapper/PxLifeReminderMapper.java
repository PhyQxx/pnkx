package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxLifeReminder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.ResultMap;
import org.apache.ibatis.annotations.Select;

import java.util.Date;
import java.util.List;

/**
 * @author PHY
 * @classname PxLifeReminderMapper
 * @date 2026/07/02
 * @description 统一提醒配置 Mapper
 */
@Mapper
public interface PxLifeReminderMapper {
    @org.apache.ibatis.annotations.Update("update px_life_reminder set remind_time=#{time},last_triggered_time=null,update_time=now() where id=#{id} and enabled=1 and del_flag='0'")
    int reschedule(@Param("id")Long id,@Param("time")Date time);

    /** 改为不重复或按天重复后清空星期/日号：动态更新语句不会把空值写回数据库 */
    @org.apache.ibatis.annotations.Update("update px_life_reminder set repeat_days=null where id=#{id}")
    int clearRepeatDays(@Param("id") Long id);

    /**
     * 周期提醒滚动到下一次：以当前 remind_time 为条件，提醒被改期、暂停或删除后不再滚动。
     * delivered 为 true 表示这一次已投递，同时记触发时间防重发；为 false 表示错过了投递窗口只顺延。
     *
     * @param id        提醒配置ID
     * @param expected  当前的 remind_time（条件）
     * @param next      下一次触发时间
     * @param now       当前时间
     * @param delivered 这一次是否已投递
     * @return 结果（0 表示提醒已被改动，未滚动）
     */
    @org.apache.ibatis.annotations.Update("update px_life_reminder set remind_time=#{next},"
            + " last_triggered_time=if(#{delivered},#{now},last_triggered_time),update_time=#{now}"
            + " where id=#{id} and remind_time=#{expected} and repeat_type<>'none' and enabled=1 and del_flag='0'")
    int rollForward(@Param("id") Long id, @Param("expected") Date expected, @Param("next") Date next,
                    @Param("now") Date now, @Param("delivered") boolean delivered);

    /**
     * 错过投递窗口的周期提醒（停机等原因，remind_time 早于指定时刻），只顺延到下一次而不补发
     *
     * @param before 早于该时刻的才算错过
     * @return 提醒配置集合
     */
    @Select("select * from px_life_reminder where repeat_type<>'none' and enabled=1 and del_flag='0'"
            + " and remind_time < #{before} order by remind_time limit 200")
    @ResultMap("PxLifeReminderResult")
    List<PxLifeReminder> selectMissedRepeating(@Param("before") Date before);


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
     * 删除提醒配置（软删除）
     *
     * @param id 主键
     * @return 结果
     */
    int deletePxLifeReminderById(Long id);

    /**
     * 批量删除提醒配置（软删除）
     *
     * @param ids 主键数组
     * @return 结果
     */
    int deletePxLifeReminderByIds(Long[] ids);

    /**
     * 根据来源类型、来源实体ID与提醒节点查询提醒配置（查重）
     *
     * @param sourceType 来源类型
     * @param sourceId   来源实体ID
     * @param userId     接收用户ID
     * @param stage      提醒节点（自定义提醒传 PxLifeReminder.STAGE_CUSTOM）
     * @return 提醒配置
     */
    PxLifeReminder selectBySource(@Param("sourceType") String sourceType,
                                  @Param("sourceId") Long sourceId,
                                  @Param("userId") String userId,
                                  @Param("stage") String stage);

    /**
     * 待办自动生成的提醒节点（不含自定义提醒）
     *
     * @return 提醒配置集合
     */
    List<PxLifeReminder> selectTodoStageReminders();

    /**
     * 扫描到期需要触发的提醒
     * <p>
     * 条件：启用 + 未删除 + remind_time <= now + 来源事件未超过停止提醒天数
     *
     * @param now            当前时间
     * @param stopDaysAfter  来源事件过期停止提醒天数
     * @return 到期提醒集合
     */
    List<PxLifeReminder> selectDueReminders(@Param("now") Date now,
                                            @Param("stopDaysAfter") int stopDaysAfter);

    /**
     * 更新上次触发时间（防重发）
     *
     * @param id     提醒配置ID
     * @param time   触发时间
     * @return 结果
     */
    int updateLastTriggeredTime(@Param("id") Long id, @Param("time") Date time);

    /**
     * 根据客户端唯一标识查询（幂等去重）
     */
    PxLifeReminder selectByClientUuid(@Param("clientUuid") String clientUuid);

    /**
     * 增量查询（离线同步用）
     */
    List<PxLifeReminder> selectIncremental(@Param("createBy") String createBy,
                                           @Param("since") String since,
                                           @Param("offset") int offset,
                                           @Param("limit") int limit);
}
