package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxBookExcerpt;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 读书摘录 Mapper
 *
 * @author PHY
 */
@Mapper
public interface PxBookExcerptMapper {

    /**
     * 查询摘录列表（createBy 必填，只查本人数据）
     *
     * @param excerpt 查询条件（bookId / createBy / content）
     * @return 摘录集合，按录入时间倒序
     */
    List<PxBookExcerpt> selectExcerptList(PxBookExcerpt excerpt);

    /**
     * 按编号查询本人的摘录
     *
     * @param id     主键
     * @param userId 创建者
     * @return 摘录
     */
    PxBookExcerpt selectExcerptById(@Param("id") Long id, @Param("userId") String userId);

    int insertExcerpt(PxBookExcerpt excerpt);

    int updateExcerpt(PxBookExcerpt excerpt);

    /**
     * 批量逻辑删除本人的摘录
     *
     * @param ids    主键集合
     * @param userId 创建者
     * @return 结果
     */
    int deleteExcerptByIds(@Param("ids") Long[] ids, @Param("userId") String userId);

    /**
     * 书被删除时一并逻辑删除其摘录
     *
     * @param bookIds 书籍ID集合
     * @param userId  创建者
     * @return 结果
     */
    int deleteByBookIds(@Param("bookIds") Long[] bookIds, @Param("userId") String userId);
}
