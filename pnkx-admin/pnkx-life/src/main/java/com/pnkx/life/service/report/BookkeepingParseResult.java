package com.pnkx.life.service.report;

import lombok.Data;

import java.util.List;

/**
 * 单笔记账结构化解析结果（bookkeeping.single.v1）。
 * 金额/日期/方向/候选 ID 只由模型按 Schema 产出；业务正确性（分类账户属本人、
 * 方向匹配、金额合法）仍由领域层校验，格式正确不代表业务正确。
 */
@Data
public class BookkeepingParseResult {
    /** 0=收入 1=支出；模型只允许二选一 */
    private String typeDifference;
    /** 精确金额字符串，最多两位小数；缺失时为 null 且进入 missingFields */
    private String money;
    /** 本人候选分类 ID；模型只能从给定候选中选，领域层再验证归属 */
    private Long typeId;
    /** 本人候选账户 ID */
    private Long accountId;
    /** yyyy-MM-dd HH:mm:ss；缺失时为 null 且进入 missingFields */
    private String payTime;
    private String remark;
    /** 无法从输入识别的字段；调用方按待人工补充处理，不自动填默认值 */
    private List<String> missingFields;
    /** true 表示需要人工确认（缺金额、缺分类等），不可直接入账 */
    private boolean needsReview;
}
