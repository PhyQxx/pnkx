package com.pnkx.life.service.report;

import lombok.Data;

import java.util.List;

/**
 * 批量记账结构化解析结果（bookkeeping.batch.v1）。每项约束同单笔；
 * 超过 50 项拒绝并返回待人工拆分，不以半份结果入账。
 */
@Data
public class BookkeepingBatchParseResult {
    private List<Item> list;
    /** 输入总行数与成功解析行数，供前端展示差异 */
    private Integer sourceLines;
    private boolean needsReview;
    private String summary;

    @Data
    public static class Item {
        private String typeDifference;
        private String money;
        private Long typeId;
        private Long accountId;
        private String payTime;
        private String remark;
        /** 对应输入行号（1 起），便于逐行人工核对 */
        private Integer sourceLine;
        private List<String> missingFields;
        private boolean needsReview;
    }
}
