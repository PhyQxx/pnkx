package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxInventoryItem;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * 家庭库存-库存项Mapper接口
 *
 * @author PHY
 */
public interface PxInventoryItemMapper {

    /**
     * 查询库存项（含距到期天数）
     */
    PxInventoryItem selectPxInventoryItemById(Long id);

    /**
     * 行锁读取：流水写入前锁定库存项，同一物品的流水串行执行
     */
    PxInventoryItem selectPxInventoryItemForUpdate(Long id);

    /**
     * 查询库存项列表（数据权限：本人+群组成员）
     */
    List<PxInventoryItem> selectPxInventoryItemList(PxInventoryItem pxInventoryItem);

    /**
     * 概览统计（总数/30天内到期/已过期/低库存）
     */
    Map<String, Object> selectOverview(PxInventoryItem pxInventoryItem);

    /**
     * 效期日历：查询时间范围内的库存项（仅基础字段）
     */
    List<PxInventoryItem> selectExpiryCalendar(PxInventoryItem pxInventoryItem);

    /**
     * 效期提醒扫描：全部正常状态库存项（系统任务用，无数据权限）
     */
    List<PxInventoryItem> selectRemindList();

    /**
     * 家庭群组成员邮箱（去重，提醒邮件兜底收件人）
     */
    List<String> selectRemindEmails();

    /**
     * 家庭群组成员ID（站内通知接收人）
     */
    List<String> selectRemindUserIds();

    /**
     * 新增库存项
     */
    int insertPxInventoryItem(PxInventoryItem pxInventoryItem);

    /**
     * 修改库存项（不含库存与提醒状态，库存只由流水驱动）
     */
    int updatePxInventoryItem(PxInventoryItem pxInventoryItem);

    /**
     * 批量逻辑删除
     */
    int deletePxInventoryItemByIds(Long[] ids);

    /**
     * 清空保质期（日用品不需要保质期时用）
     */
    int clearExpiryDate(@Param("id") Long id);

    /**
     * 更新已触发的提醒级别
     */
    int updateRemindStage(@Param("id") Long id, @Param("remindStage") String remindStage);

    /**
     * 更新上次低库存提醒时间
     */
    int updateLowStockLastTime(@Param("id") Long id, @Param("lowStockLastTime") Date lowStockLastTime);

    /**
     * 直接更新当前库存（流水事务内调用；adjust 用重算值）
     */
    int updateCurrentStock(@Param("id") Long id, @Param("currentStock") BigDecimal currentStock);
}
