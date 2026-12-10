package com.pnkx.web.service.intent.dto;

import lombok.Data;

import java.util.List;

/** 日记情绪分析结构化输出（diary.mood.v1）。moodScore ∈ [1,10]，themes 2-4 条。 */
@Data
public class DiaryMoodPayload {
    /** 1=低落 … 10=愉悦 */
    private Integer moodScore;
    /** 反复出现的主题，2-4 条 */
    private List<String> themes;
    /** 一句话概括情绪走向 */
    private String summary;
    /** 积极、可执行的建议，≤2 条 */
    private List<String> suggestions;
}
