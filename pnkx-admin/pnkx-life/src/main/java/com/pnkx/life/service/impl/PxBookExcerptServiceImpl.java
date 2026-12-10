package com.pnkx.life.service.impl;

import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.life.domain.po.PxBook;
import com.pnkx.life.domain.po.PxBookExcerpt;
import com.pnkx.life.mapper.PxBookExcerptMapper;
import com.pnkx.life.mapper.PxBookMapper;
import com.pnkx.life.service.IPxBookExcerptService;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * 读书摘录 Service 实现：摘录挂在书下面，书与摘录都只属于创建者本人。
 *
 * @author PHY
 */
@Service
public class PxBookExcerptServiceImpl implements IPxBookExcerptService {
    /** 与 px_book_excerpt 列宽一致 */
    static final int CONTENT_MAX = 2000;
    static final int REF_MAX = 100;
    static final int NOTE_MAX = 500;

    @Resource
    private PxBookExcerptMapper excerptMapper;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.context.ApplicationEventPublisher knowledgePublisher;

    /** A2 知识索引事件；无发布器时为空操作。归属由 chat 侧重新校验。 */
    private void publishKnowledgeEvent(String type, Long id, String action) {
        if (knowledgePublisher == null || id == null) return;
        try {
            knowledgePublisher.publishEvent(
                new com.pnkx.common.event.KnowledgeSourceChangedEvent(type, id,
                    Long.valueOf(com.pnkx.common.utils.SecurityUtils.getUserId()), action));
        } catch (Exception ignored) {
        }
    }
    @Resource
    private PxBookMapper bookMapper;

    @Override
    public List<PxBookExcerpt> selectExcerptList(PxBookExcerpt excerpt) {
        // 阅读域为纯个人数据：没有创建人时不返回任何人的摘录
        if (excerpt == null || StringUtils.isEmpty(excerpt.getCreateBy())) {
            throw new ServiceException("摘录只对创建者本人可见");
        }
        return excerptMapper.selectExcerptList(excerpt);
    }

    @Override
    public PxBookExcerpt selectExcerptById(Long id, String userId) {
        PxBookExcerpt excerpt = id == null ? null : excerptMapper.selectExcerptById(id, userId);
        if (excerpt == null) {
            throw new ServiceException("摘录不存在或无权访问");
        }
        return excerpt;
    }

    @Override
    public int insertExcerpt(PxBookExcerpt excerpt) {
        if (excerpt == null || excerpt.getBookId() == null) {
            throw new ServiceException("请选择摘录所属的书");
        }
        if (StringUtils.isEmpty(excerpt.getCreateBy())) {
            throw new ServiceException("摘录只对创建者本人可见");
        }
        validate(excerpt);
        requireOwnedBook(excerpt.getBookId(), excerpt.getCreateBy());
        excerpt.setDelFlag("0");
        excerpt.setCreateTime(DateUtils.getNowDate());
        int rows = excerptMapper.insertExcerpt(excerpt);
        publishKnowledgeEvent("book_excerpt", excerpt.getId(), "index");
        return rows;
    }

    @Override
    public int updateExcerpt(PxBookExcerpt excerpt) {
        if (excerpt == null || excerpt.getId() == null) {
            throw new ServiceException("请指定要修改的摘录");
        }
        PxBookExcerpt existing = selectExcerptById(excerpt.getId(), excerpt.getUpdateBy());
        // 未传的字段保持原值；传空串表示清空
        if (excerpt.getContent() == null) excerpt.setContent(existing.getContent());
        if (excerpt.getChapterRef() == null) excerpt.setChapterRef(existing.getChapterRef());
        if (excerpt.getNote() == null) excerpt.setNote(existing.getNote());
        if (excerpt.getRemark() == null) excerpt.setRemark(existing.getRemark());
        excerpt.setBookId(existing.getBookId());
        validate(excerpt);
        excerpt.setUpdateTime(DateUtils.getNowDate());
        return excerptMapper.updateExcerpt(excerpt);
    }

    @Override
    public int deleteExcerptByIds(Long[] ids, String userId) {
        if (ids == null || ids.length == 0) {
            return 0;
        }
        int rows = excerptMapper.deleteExcerptByIds(ids, userId);
        for (Long id : ids) publishKnowledgeEvent("book_excerpt", id, "delete");
        return rows;
    }

    private static void validate(PxBookExcerpt excerpt) {
        String content = excerpt.getContent();
        if (StringUtils.isEmpty(content) || content.isBlank()) {
            throw new ServiceException("请填写摘录内容");
        }
        if (content.length() > CONTENT_MAX) {
            throw new ServiceException("摘录内容不能超过" + CONTENT_MAX + "字");
        }
        if (excerpt.getChapterRef() != null && excerpt.getChapterRef().length() > REF_MAX) {
            throw new ServiceException("章节或页码引用不能超过" + REF_MAX + "字");
        }
        if (excerpt.getNote() != null && excerpt.getNote().length() > NOTE_MAX) {
            throw new ServiceException("感想不能超过" + NOTE_MAX + "字");
        }
    }

    private void requireOwnedBook(Long bookId, String userId) {
        PxBook book = bookMapper.selectBookById(bookId, userId);
        if (book == null) {
            throw new ServiceException("书不存在或无权访问");
        }
    }
}
