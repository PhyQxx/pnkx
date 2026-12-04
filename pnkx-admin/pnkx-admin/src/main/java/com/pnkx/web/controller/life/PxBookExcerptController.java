package com.pnkx.web.controller.life;

import com.pnkx.common.annotation.Log;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.enums.BusinessType;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxBookExcerpt;
import com.pnkx.life.service.IPxBookExcerptService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * 我的书城 · 读书摘录
 *
 * @author PHY
 */
@RestController
@RequestMapping("/myBook/excerpt")
public class PxBookExcerptController extends BaseController {

    @Resource
    private IPxBookExcerptService excerptService;

    /**
     * 查询摘录列表（bookId 可选）
     */
    @GetMapping("/list")
    public AjaxResult list(PxBookExcerpt excerpt) {
        excerpt.setCreateBy(SecurityUtils.getUserId());
        List<PxBookExcerpt> list = excerptService.selectExcerptList(excerpt);
        return AjaxResult.success(list);
    }

    /**
     * 获取摘录详细
     */
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id) {
        return AjaxResult.success(excerptService.selectExcerptById(id, SecurityUtils.getUserId()));
    }

    /**
     * 新增摘录
     */
    @Log(title = "读书摘录", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody PxBookExcerpt excerpt) {
        excerpt.setCreateBy(SecurityUtils.getUserId());
        excerpt.setId(null);
        int rows = excerptService.insertExcerpt(excerpt);
        return rows > 0 ? AjaxResult.success(excerpt.getId()) : AjaxResult.error();
    }

    /**
     * 修改摘录
     */
    @Log(title = "读书摘录", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody PxBookExcerpt excerpt) {
        excerpt.setUpdateBy(SecurityUtils.getUserId());
        return toAjax(excerptService.updateExcerpt(excerpt));
    }

    /**
     * 删除摘录
     */
    @Log(title = "读书摘录", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids) {
        return toAjax(excerptService.deleteExcerptByIds(ids, SecurityUtils.getUserId()));
    }
}
