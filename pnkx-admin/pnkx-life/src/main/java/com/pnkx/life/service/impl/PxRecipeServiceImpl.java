package com.pnkx.life.service.impl;

import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.life.domain.po.PxRecipe;
import com.pnkx.life.domain.po.PxRecipeIngredient;
import com.pnkx.life.mapper.PxRecipeIngredientMapper;
import com.pnkx.life.mapper.PxRecipeMapper;
import com.pnkx.life.service.IPxRecipeService;
import jakarta.annotation.Resource;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * @author PHY
 * @classname PxRecipeServiceImpl
 * @data 2026/07/05
 * @description 菜谱Service实现
 */
@Service
public class PxRecipeServiceImpl implements IPxRecipeService {
  @Resource private org.springframework.jdbc.core.JdbcTemplate db;

  private void validateLinks(PxRecipe recipe) {
    if (recipe.getIngredients() == null) return;
    if (recipe.getIngredients().size() > 100) throw new ServiceException("一次最多100种食材");
    for (var ingredient : recipe.getIngredients())
      if (ingredient.getInventoryItemId() != null) {
        var rows =
            db.queryForList(
                "select id from px_inventory_item where id=? and create_by=? and del_flag=0 and"
                    + " status='0' for update",
                ingredient.getInventoryItemId(),
                SecurityUtils.getUserId());
        if (rows.size() != 1) throw new ServiceException("关联库存不存在或不属于本人");
      }
  }

  @Resource private PxRecipeMapper pxRecipeMapper;

  @Resource private PxRecipeIngredientMapper pxRecipeIngredientMapper;

  /**
   * 查询菜谱
   *
   * @param id 菜谱ID
   * @return 菜谱
   */
  @Override
  public PxRecipe selectPxRecipeById(Long id) {
    return pxRecipeMapper.selectPxRecipeById(id);
  }

  /**
   * 查询菜谱列表
   *
   * @param pxRecipe 菜谱
   * @return 菜谱
   */
  @Override
  @DataScopeSelf
  public List<PxRecipe> selectPxRecipeList(PxRecipe pxRecipe) {
    return pxRecipeMapper.selectPxRecipeList(pxRecipe);
  }

  /**
   * 新增菜谱
   *
   * @param pxRecipe 菜谱
   * @return 结果
   */
  @Override
  @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
  public int insertPxRecipe(PxRecipe pxRecipe) {
    validateLinks(pxRecipe);
    if (StringUtils.isNotEmpty(pxRecipe.getClientUuid())) {
      PxRecipe existing = pxRecipeMapper.selectByClientUuid(pxRecipe.getClientUuid());
      if (existing != null) {
        pxRecipe.setId(existing.getId());
        return 1;
      }
    }
    pxRecipe.setCreateBy(SecurityUtils.getUserId());
    pxRecipe.setCreateTime(DateUtils.getNowDate());
    int rows = pxRecipeMapper.insertPxRecipe(pxRecipe);
    if (pxRecipe.getIngredients() != null) {
      pxRecipeIngredientMapper.deleteByRecipeId(pxRecipe.getId());
      for (PxRecipeIngredient ingredient : pxRecipe.getIngredients()) {
        ingredient.setRecipeId(pxRecipe.getId());
        pxRecipeIngredientMapper.insertPxRecipeIngredient(ingredient);
      }
    }
    return rows;
  }

  /**
   * 修改菜谱
   *
   * @param pxRecipe 菜谱
   * @return 结果
   */
  @Override
  @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
  public int updatePxRecipe(PxRecipe pxRecipe) {
    requireOwner(pxRecipeMapper.selectPxRecipeById(pxRecipe.getId()));
    if (pxRecipe.getIngredients() != null
        && pxRecipeIngredientMapper.selectByRecipeId(pxRecipe.getId()).stream()
            .anyMatch(row -> row.getInventoryItemId() != null)
        && pxRecipe.getIngredients().stream().anyMatch(row -> !row.inventoryLinkSpecified()))
      throw new ServiceException("菜谱含库存关联，请刷新新版页面后编辑，避免旧客户端覆盖关联");
    validateLinks(pxRecipe);
    pxRecipe.setUpdateTime(DateUtils.getNowDate());
    int rows = pxRecipeMapper.updatePxRecipe(pxRecipe);
    if (pxRecipe.getIngredients() != null) {
      pxRecipeIngredientMapper.deleteByRecipeId(pxRecipe.getId());
      for (PxRecipeIngredient ingredient : pxRecipe.getIngredients()) {
        ingredient.setRecipeId(pxRecipe.getId());
        pxRecipeIngredientMapper.insertPxRecipeIngredient(ingredient);
      }
    }
    return rows;
  }

  /**
   * 批量删除菜谱
   *
   * @param ids 需要删除的菜谱ID
   * @return 结果
   */
  @Override
  public int deletePxRecipeByIds(Long[] ids) {
    for (Long id : ids) requireOwner(pxRecipeMapper.selectPxRecipeById(id));
    return pxRecipeMapper.deletePxRecipeByIds(ids);
  }

  /**
   * 删除菜谱信息
   *
   * @param id 菜谱ID
   * @return 结果
   */
  @Override
  public int deletePxRecipeById(Long id) {
    requireOwner(pxRecipeMapper.selectPxRecipeById(id));
    return pxRecipeMapper.deletePxRecipeById(id);
  }

  private void requireOwner(PxRecipe entity) {
    if (entity == null || !Objects.equals(SecurityUtils.getUserId(), entity.getCreateBy())) {
      throw new ServiceException("记录不存在或无权操作");
    }
  }

  /**
   * 查询菜谱含食材列表
   *
   * @param id 菜谱ID
   * @return 菜谱（含食材列表）
   */
  @Override
  public PxRecipe selectRecipeWithIngredients(Long id) {
    PxRecipe pxRecipe = pxRecipeMapper.selectPxRecipeById(id);
    if (pxRecipe != null) {
      requireOwner(pxRecipe);
      List<PxRecipeIngredient> ingredients = pxRecipeIngredientMapper.selectByRecipeId(id);
      pxRecipe.setIngredients(ingredients);
    }
    return pxRecipe;
  }
}
