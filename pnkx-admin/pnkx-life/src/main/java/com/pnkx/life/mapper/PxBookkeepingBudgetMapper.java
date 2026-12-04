package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxBookkeepingBudget;

import java.util.List;
import org.apache.ibatis.annotations.Param;

/**
 * 记账预算 Mapper
 *
 * @author PHY
 * @date 2026-09-23
 */
public interface PxBookkeepingBudgetMapper {

    /**
     * 查询某用户某月的全部预算（联分类名）
     *
     * @param budget 查询条件（month + createBy 必填）
     * @return 预算列表
     */
    List<PxBookkeepingBudget> selectBudgetList(PxBookkeepingBudget budget);

    PxBookkeepingBudget selectBudgetById(Long id);

    /**
     * 查询某用户某月的预算及实时使用状态（已用/剩余/百分比/是否超支）
     *
     * @param budget 查询条件（month + createBy 必填）
     * @return 带状态的预算列表
     */
    List<PxBookkeepingBudget> selectBudgetStatus(PxBookkeepingBudget budget);

    /**
     * 按月 + 分类 + 用户精确查询（保存前判重）
     *
     * @param budget 查询条件
     * @return 预算
     */
    PxBookkeepingBudget selectByMonthAndType(PxBookkeepingBudget budget);

    /**
     * 新增预算
     *
     * @param budget 预算
     * @return 结果
     */
    int insertBudget(PxBookkeepingBudget budget);

    /**
     * 修改预算金额
     *
     * @param budget 预算
     * @return 结果
     */
    int updateBudget(PxBookkeepingBudget budget);

    /**
     * 复活同月同分类已删除的预算并更新金额
     * <p>
     * 删除为软删，已删除的行仍占用 (month, type_id, create_by) 唯一键，
     * 同月同分类重新设置时不能再插入新行。
     *
     * @param budget 预算（month/typeId/createBy/amount 必填）
     * @return 结果
     */
    int reviveDeletedBudget(PxBookkeepingBudget budget);

    /**
     * 删除预算（软删除：置 del_flag=1）
     *
     * @param id 预算ID
     * @return 结果
     */
    int deleteBudgetById(@Param("id") Long id, @Param("userId") String userId);
}
