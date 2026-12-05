package com.pnkx.life.service;

import com.pnkx.life.domain.po.PxMedicine;

import java.util.List;
import java.util.Map;

/**
 * 家庭药箱-药品档案Service接口
 *
 * @author phy
 * @date 2026/12/03
 */
public interface IPxMedicineService {

    PxMedicine selectPxMedicineById(Long id);

    PxMedicine selectPxMedicineByBarcode(String barcode);

    /**
     * 扫码条码三级降级查询：NMPA本地目录 → 在线条码API → 空
     *
     * @return 命中返回目录信息（含名称/规格/厂家/文号），未命中返回 null
     */
    Map<String, Object> lookupBarcode(String barcode);

    List<PxMedicine> selectPxMedicineList(PxMedicine pxMedicine);

    /**
     * 概览统计：totalCount / expiring30Count / expiredCount / lowStockCount
     */
    Map<String, Object> selectOverview(PxMedicine pxMedicine);

    List<PxMedicine> selectExpiryCalendar(PxMedicine pxMedicine);

    int insertPxMedicine(PxMedicine pxMedicine);

    int updatePxMedicine(PxMedicine pxMedicine);

    /**
     * 批量修改药品：循环复用单条更新规则，任一条失败整体回滚
     *
     * @return 实际更新条数
     */
    int updatePxMedicines(List<PxMedicine> rows, String updateBy);

    int deletePxMedicineByIds(Long[] ids);

    /**
     * 归属成员下拉选项：家庭群组成员 + 当前登录用户
     */
    List<Map<String, Object>> selectMemberOptions();
}
