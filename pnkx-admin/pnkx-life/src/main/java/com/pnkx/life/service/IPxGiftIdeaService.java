package com.pnkx.life.service;

import com.pnkx.life.domain.po.PxGiftIdea;

import java.util.List;

/**
 * 礼物想法Service接口
 * <p>
 * 礼物想法承载 AI 给出的礼物建议与人工录入的想法；纪念日、预算、记账、筹备待办都复用既有能力。
 *
 * @author PHY
 */
public interface IPxGiftIdeaService {

    /**
     * 查询礼物想法列表（数据权限：本人+群组成员）
     */
    List<PxGiftIdea> selectPxGiftIdeaList(PxGiftIdea pxGiftIdea);

    /**
     * 查询礼物想法（含纪念日名称）
     */
    PxGiftIdea selectPxGiftIdeaById(Long id);

    /**
     * 某个人自己的、未删除的礼物想法（AI 助手定位用，不展开群组范围）
     */
    List<PxGiftIdea> selectOwnedIdeas(String owner);

    int insertPxGiftIdea(PxGiftIdea pxGiftIdea);

    /**
     * 修改礼物想法（整体覆盖可编辑列，不含状态）
     */
    int updatePxGiftIdea(PxGiftIdea pxGiftIdea);

    int deletePxGiftIdeaByIds(Long[] ids);

    /**
     * 推进状态（单向，允许跨级）；bookkeepingRecordId 为空时保留已关联的记账单
     */
    int updateStatus(Long id, String status, Long bookkeepingRecordId, String operator);
}
