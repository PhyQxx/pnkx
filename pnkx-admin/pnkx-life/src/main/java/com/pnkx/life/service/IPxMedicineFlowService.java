package com.pnkx.life.service;

import com.pnkx.life.domain.po.PxMedicineFlow;

import java.util.List;

/**
 * 家庭药箱-库存流水Service接口
 *
 * @author phy
 * @date 2026/12/03
 */
public interface IPxMedicineFlowService {

    List<PxMedicineFlow> selectPxMedicineFlowList(PxMedicineFlow pxMedicineFlow);

    /**
     * 记录流水并事务驱动库存变动（库存唯一事实来源是流水）
     *
     * @return 更新后的当前库存
     */
    int insertPxMedicineFlow(PxMedicineFlow pxMedicineFlow);
}
