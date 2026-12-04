package com.pnkx.life.service;

import com.pnkx.life.domain.po.PxBookExcerpt;

import java.util.List;

/**
 * 读书摘录 Service
 *
 * @author PHY
 */
public interface IPxBookExcerptService {

    /**
     * 查询摘录列表（只查 excerpt.createBy 的数据，按录入时间倒序）
     *
     * @param excerpt 查询条件（bookId / createBy / content）
     * @return 摘录集合
     */
    List<PxBookExcerpt> selectExcerptList(PxBookExcerpt excerpt);

    /**
     * 查询本人的摘录
     *
     * @param id     主键
     * @param userId 创建者
     * @return 摘录
     */
    PxBookExcerpt selectExcerptById(Long id, String userId);

    /**
     * 新增摘录（书必须属于创建者）
     *
     * @param excerpt 摘录（bookId/content/createBy 必填）
     * @return 结果
     */
    int insertExcerpt(PxBookExcerpt excerpt);

    /**
     * 修改摘录（未传的字段保持原值）
     *
     * @param excerpt 摘录（id/updateBy 必填）
     * @return 结果
     */
    int updateExcerpt(PxBookExcerpt excerpt);

    /**
     * 批量逻辑删除本人的摘录
     *
     * @param ids    主键集合
     * @param userId 创建者
     * @return 结果
     */
    int deleteExcerptByIds(Long[] ids, String userId);
}
