package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxGiftIdea;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 礼物想法Mapper接口
 *
 * @author PHY
 */
public interface PxGiftIdeaMapper {

    /**
     * 查询礼物想法列表（数据权限：本人+群组成员）
     */
    List<PxGiftIdea> selectPxGiftIdeaList(PxGiftIdea pxGiftIdea);

    /**
     * 查询礼物想法（含纪念日名称）
     */
    PxGiftIdea selectPxGiftIdeaById(Long id);

    int insertPxGiftIdea(PxGiftIdea pxGiftIdea);

    /**
     * 修改礼物想法（写入全部可编辑列，不含状态）
     */
    int updatePxGiftIdea(PxGiftIdea pxGiftIdea);

    /**
     * 批量逻辑删除
     */
    int deletePxGiftIdeaByIds(Long[] ids);

    /**
     * 推进状态（可选关联记账单）
     */
    int updateStatus(@Param("id") Long id, @Param("status") String status,
                     @Param("bookkeepingRecordId") Long bookkeepingRecordId,
                     @Param("updateBy") String updateBy, @Param("updateTime") Date updateTime);
}
