package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxMedicine;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 家庭药箱-药品档案Mapper接口
 *
 * @author phy
 * @date 2026/12/03
 */
public interface PxMedicineMapper {

    /**
     * 查询药品档案（含归属成员昵称、距到期天数）
     */
    PxMedicine selectPxMedicineById(Long id);

    /**
     * 按条码查询药品档案
     */
    PxMedicine selectPxMedicineByBarcode(String barcode);

    /**
     * 查询药品档案列表（数据权限：本人+群组成员）
     */
    List<PxMedicine> selectPxMedicineList(PxMedicine pxMedicine);

    /**
     * 概览统计（总数/30天内到期/已过期/低库存）
     */
    Map<String, Object> selectOverview(PxMedicine pxMedicine);

    /**
     * 效期日历：查询时间范围内的药品（仅基础字段）
     */
    List<PxMedicine> selectExpiryCalendar(PxMedicine pxMedicine);

    /**
     * 效期提醒扫描：全部正常状态药品（系统任务用，无数据权限）
     */
    List<PxMedicine> selectRemindList();

    /**
     * 家庭群组成员邮箱（去重，提醒邮件兜底收件人）
     */
    List<String> selectRemindEmails();

    /**
     * 家庭群组成员ID（站内通知接收人）
     */
    List<String> selectRemindUserIds();

    /**
     * 新增药品档案
     */
    int insertPxMedicine(PxMedicine pxMedicine);

    /**
     * 修改药品档案（不含库存与提醒状态，库存只由流水驱动）
     */
    int updatePxMedicine(PxMedicine pxMedicine);

    /**
     * 批量逻辑删除
     */
    int deletePxMedicineByIds(Long[] ids);

    /**
     * 更新已触发的提醒级别
     */
    int updateRemindStage(@Param("id") Long id, @Param("remindStage") String remindStage);

    /**
     * 更新上次低库存提醒时间
     */
    int updateLowStockLastTime(@Param("id") Long id, @Param("lowStockLastTime") java.util.Date lowStockLastTime);

    /**
     * 直接更新当前库存（流水事务内调用；adjust 用重算值）
     */
    int updateCurrentStock(@Param("id") Long id, @Param("currentStock") Integer currentStock);

    /**
     * 归属成员下拉选项：家庭群组成员（userId/nickName）
     */
    List<Map<String, Object>> selectMemberOptions();
}
