package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxInventoryFlow;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;

/**
 * 家庭库存-库存流水Mapper接口
 *
 * @author PHY
 */
public interface PxInventoryFlowMapper {

    /**
     * 查询库存流水列表（联库存项名称）
     */
    List<PxInventoryFlow> selectPxInventoryFlowList(PxInventoryFlow pxInventoryFlow);

    /**
     * 指定库存项的流水变动合计（校正重算用）
     */
    BigDecimal sumQuantity(@Param("itemId") Long itemId);

    /**
     * 新增库存流水
     */
    int insertPxInventoryFlow(PxInventoryFlow pxInventoryFlow);
}
