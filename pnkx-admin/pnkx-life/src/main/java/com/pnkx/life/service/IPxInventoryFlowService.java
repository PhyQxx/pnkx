package com.pnkx.life.service;

import com.pnkx.life.domain.po.PxInventoryFlow;
import com.pnkx.life.domain.po.PxShoppingItem;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 家庭库存-库存流水Service接口
 *
 * @author PHY
 */
public interface IPxInventoryFlowService {

    /**
     * 库存流水列表（数据权限：本人+群组成员）
     */
    List<PxInventoryFlow> selectPxInventoryFlowList(PxInventoryFlow pxInventoryFlow);

    /**
     * 记录流水并事务驱动库存变动（库存唯一事实来源是流水）
     *
     * @return 更新后的当前库存
     */
    BigDecimal insertPxInventoryFlow(PxInventoryFlow pxInventoryFlow);

    /**
     * 购物结算入库：勾选的采购条目按名称匹配本人库存项，命中写 purchase 流水，
     * 未命中新建库存项并写首条流水。
     *
     * @return stockedIn 入库条数 / skipped 因单位对不上而跳过的条目名称
     */
    Map<String, Object> stockInFromShopping(String user, Long batchId, List<PxShoppingItem> purchased);
}
