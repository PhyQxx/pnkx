package com.pnkx.life.domain.po;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pnkx.common.core.domain.BaseEntity;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 礼物想法对象 px_gift_idea
 * <p>
 * 状态单向流转：idea（想法）→ decided（已定）→ purchased（已购买）→ given（已送出），允许跨级。
 *
 * @author PHY
 */
@Data
public class PxGiftIdea extends BaseEntity {
    private static final long serialVersionUID = 1L;

    /** 状态：想法 */
    public static final String STATUS_IDEA = "idea";
    /** 状态：已定 */
    public static final String STATUS_DECIDED = "decided";
    /** 状态：已购买 */
    public static final String STATUS_PURCHASED = "purchased";
    /** 状态：已送出 */
    public static final String STATUS_GIVEN = "given";

    /** 主键 */
    private Long id;

    /** 礼物名称 */
    private String name;

    /** 送予对象 */
    private String recipient;

    /** 关联纪念日（可空） */
    private Long commemorationId;

    /** 关联纪念日名称（联表展示，不落库） */
    private String commemorationName;

    /** 目标日期（纪念日当天） */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date occurrenceDate;

    /** 预算金额 */
    private BigDecimal budgetAmount;

    /** 状态 */
    private String status;

    /** 实购后关联的记账单 */
    private Long bookkeepingRecordId;

    /** 删除标志（0存在 2删除） */
    private String delFlag;

    // ---- 查询辅助字段（不入库） ----

    /** 关键字（礼物名称 / 送予对象 / 备注） */
    private String keyword;

    /** 目标日期起（含）yyyy-MM-dd */
    private String from;

    /** 目标日期止（含）yyyy-MM-dd */
    private String to;
}
