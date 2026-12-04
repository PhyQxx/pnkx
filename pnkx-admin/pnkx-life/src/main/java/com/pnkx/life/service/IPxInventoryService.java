package com.pnkx.life.service;

import com.pnkx.life.domain.po.PxInventoryItem;

import java.util.List;
import java.util.Map;

/**
 * 家庭库存-库存项Service接口
 *
 * @author PHY
 */
public interface IPxInventoryService {

    PxInventoryItem selectPxInventoryItemById(Long id);

    /**
     * 库存项列表（数据权限：本人+群组成员）
     */
    List<PxInventoryItem> selectPxInventoryItemList(PxInventoryItem pxInventoryItem);

    /**
     * 某个人自己登记的、未删除的库存项（AI 助手按名称定位用，不走数据权限）
     */
    List<PxInventoryItem> selectOwnedItems(String owner);

    /**
     * 概览统计：totalCount / expiring30Count / expiredCount / lowStockCount
     */
    Map<String, Object> selectOverview(PxInventoryItem pxInventoryItem);

    /**
     * 效期日历
     */
    List<PxInventoryItem> selectExpiryCalendar(PxInventoryItem pxInventoryItem);

    int insertPxInventoryItem(PxInventoryItem pxInventoryItem);

    int updatePxInventoryItem(PxInventoryItem pxInventoryItem);

    int deletePxInventoryItemByIds(Long[] ids);
}
