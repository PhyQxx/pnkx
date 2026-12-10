package com.pnkx.web.service.intent.dto;

import lombok.Data;

import java.util.List;

/**
 * 网页转内容统一结构化输出（web.convert.v1）。
 * 各目标（to_note/to_recipe/to_book）按需输出子集字段；not_recipe/not_a_book 以
 * error 字段表达，由领域层兜底处理。字段类型（servings 为整数等）由 Schema 锁定。
 */
@Data
public class WebConvertPayload {
    /** 模型判断内容不符合目标类型时返回（not_recipe / not_a_book） */
    private String error;
    private String title;
    /** to_note：HTML 正文 */
    private String content;
    private Integer servings;
    private List<Ingredient> ingredients;
    /** to_recipe：做法步骤 */
    private String notes;
    private String author;
    /** to_book：简介 */
    private String description;

    @Data
    public static class Ingredient {
        private String name;
        private String quantity;
    }
}
