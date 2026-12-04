package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxBook;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

@Mapper
public interface PxBookMapper {
    List<PxBook> selectBookList(PxBook book);
    PxBook selectBookById(@Param("id") Long id, @Param("userId") String userId);
    PxBook selectByClientUuid(@Param("clientUuid") String clientUuid);
    int insertBook(PxBook book);
    int updateBook(PxBook book);
    int deleteBooks(@Param("ids") Long[] ids, @Param("userId") String userId);
    int updateReadingProgress(@Param("chapterId") Long chapterId, @Param("userId") String userId);

    /**
     * 把阅读进度写回指定的章节与时间（撤销进度更新用）
     *
     * @param chapterId    最后阅读章节，可为空
     * @param lastReadTime 最后阅读时间，可为空
     */
    int restoreReadingProgress(@Param("id") Long id, @Param("userId") String userId,
                               @Param("chapterId") Long chapterId, @Param("lastReadTime") Date lastReadTime);
}
