package com.pnkx.web.service.intent.dto;

import lombok.Data;

/** 日记写入意图结构化解析结果（intent.diary.v1）。 */
@Data
public class DiaryWritePayload {
    private String content;
    private String mood;
    private String date;
}
