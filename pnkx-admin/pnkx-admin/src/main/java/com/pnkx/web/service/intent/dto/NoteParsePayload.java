package com.pnkx.web.service.intent.dto;

import lombok.Data;

/** 笔记创建意图结构化解析结果（intent.note.v1）。 */
@Data
public class NoteParsePayload {
    private String title;
    private String content;
    private Long folderId;
}
