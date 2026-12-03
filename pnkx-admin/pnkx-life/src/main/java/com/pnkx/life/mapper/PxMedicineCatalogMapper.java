package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxMedicineCatalog;

/**
 * 家庭药箱-药品目录Mapper接口
 *
 * @author phy
 * @date 2026/12/03
 */
public interface PxMedicineCatalogMapper {

    /**
     * 按条码查询目录
     */
    PxMedicineCatalog selectByBarcode(String barcode);

    /**
     * 新增/刷新目录（条码冲突时更新）
     */
    int insertOrUpdate(PxMedicineCatalog catalog);
}
