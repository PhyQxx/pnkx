package com.pnkx.life.domain.po;

import com.pnkx.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 读书摘录 px_book_excerpt
 *
 * @author PHY
 */
@Data
public class PxBookExcerpt extends BaseEntity {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 所属书 px_book.id */
    private Long bookId;

    /** 书名（联表展示用，不落库） */
    private String bookTitle;

    /** 摘录正文 */
    private String content;

    /** 章节名或页码引用 */
    private String chapterRef;

    /** 个人感想 */
    private String note;

    /** 删除标志（0存在 1删除） */
    private String delFlag;
}
