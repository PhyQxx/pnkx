package com.pnkx.web.service.intent.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 预算管理意图结构化解析结果（intent.budget.v1）。 */
@Data
public class BudgetManagePayload {
    private String action;
    private String scope;
    private String category;
    private BigDecimal amount;
    private String month;
}
