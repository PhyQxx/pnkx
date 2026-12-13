package com.pnkx.web.service.intent.dto;

import lombok.Data;

import java.util.List;

/** 待办意图结构化解析结果（intent.todo.v1）。 */
@Data
public class TodoParsePayload {
    private String action;
    private String content;
    private String targetKeyword;
    private List<Long> targetIds;
    private String newContent;
    private String planStartTime;
    private String planEndTime;
    private String label;
    private String status;
}
