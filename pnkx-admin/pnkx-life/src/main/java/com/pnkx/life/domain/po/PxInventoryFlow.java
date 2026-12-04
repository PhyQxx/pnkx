package com.pnkx.life.domain.po;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pnkx.common.core.domain.BaseEntity;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 家庭库存-库存流水对象 px_inventory_flow
 * <p>
 * 流水是库存的唯一事实来源，不可删除；纠错一律写 adjust 盘点校正流水。
 *
 * @author PHY
 */
@Data
public class PxInventoryFlow extends BaseEntity {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 库存项ID */
    private Long itemId;

    /** 类型：purchase购入 use取用 dispose丢弃 adjust盘点校正 */
    private String type;

    /** 带符号变动量：购入为正，取用/丢弃为负，adjust按差值 */
    private BigDecimal quantity;

    /** 来源：manual手工 shopping_batch购物结算入库 ai助手 */
    private String sourceType;

    /** 来源单据ID（如购物结算批次） */
    private Long sourceId;

    /** 发生时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date flowTime;

    // ---- 查询/展示辅助字段（不入库） ----

    /** 库存项名称（展示） */
    private String itemName;

    /** 流水类型筛选 */
    private String flowType;
}
