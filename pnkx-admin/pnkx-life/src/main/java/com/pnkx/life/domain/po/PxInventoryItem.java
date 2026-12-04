package com.pnkx.life.domain.po;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pnkx.common.core.domain.BaseEntity;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 家庭库存-库存项对象 px_inventory_item
 * <p>
 * 库存由流水驱动：currentStock 是同一事务内同步维护的冗余列，不能直接改（见 PxInventoryFlowServiceImpl）。
 *
 * @author PHY
 */
@Data
public class PxInventoryItem extends BaseEntity {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 名称 */
    private String name;

    /** 单位（袋/瓶/盒/个） */
    private String unit;

    /** 品类（字典 px_inventory_category） */
    private String category;

    /** 存放位置（字典 px_inventory_location） */
    private String location;

    /** 保质期至（日用品可不填） */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date expiryDate;

    /** 低库存阈值，0=不预警 */
    private BigDecimal lowStockThreshold;

    /** 当前库存（流水冗余列，由流水事务维护） */
    private BigDecimal currentStock;

    /** 状态（0正常 1停用） */
    private String status;

    /** 已触发的效期提醒级别：d90/d30/d7/expired，防重发 */
    private String remindStage;

    /** 上次低库存提醒时间，7天内不重复提醒 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date lowStockLastTime;

    /** 删除标志（0存在 2删除） */
    private String delFlag;

    // ---- 查询/展示辅助字段（不入库） ----

    /** 关键字（名称/备注模糊） */
    private String keyword;

    /** 筛选：expired 已过期 / soon 临期 / low 低库存 */
    private String expiryFlag;

    /** 日历查询起始日期 */
    private String beginDate;

    /** 日历查询结束日期 */
    private String endDate;

    /** 距到期天数（负数=已过期，SQL 计算） */
    private Integer daysLeft;

    /** 修改时清空保质期（JSON null 与未传无法区分，用它显式表示清空） */
    private Boolean clearExpiry;
}
