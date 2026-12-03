package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxMedicineFlow;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 家庭药箱-库存流水Mapper接口
 *
 * @author phy
 * @date 2026/12/03
 */
public interface PxMedicineFlowMapper {

    /**
     * 查询库存流水列表（联药品名称与成员昵称）
     */
    List<PxMedicineFlow> selectPxMedicineFlowList(PxMedicineFlow pxMedicineFlow);

    /**
     * 查询单条流水
     */
    PxMedicineFlow selectPxMedicineFlowById(Long id);

    /**
     * 指定药品的流水变动合计（校正重算用）
     */
    int sumQuantity(@Param("medicineId") Long medicineId);

    /**
     * 新增库存流水
     */
    int insertPxMedicineFlow(PxMedicineFlow pxMedicineFlow);
}
