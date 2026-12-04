package com.pnkx.web.controller.life;

import com.pnkx.common.annotation.Log;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.core.page.TableDataInfo;
import com.pnkx.common.enums.BusinessType;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxGiftIdea;
import com.pnkx.life.service.IPxGiftIdeaService;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * 礼物想法Controller
 *
 * @author PHY
 */
@RestController
@RequestMapping("/giftIdea")
public class PxGiftIdeaController extends BaseController {

    @Resource
    private IPxGiftIdeaService pxGiftIdeaService;

    /**
     * 查询礼物想法列表（支持 status/from/to/keyword）
     */
    @GetMapping("/list")
    public TableDataInfo list(PxGiftIdea pxGiftIdea) {
        startPage();
        List<PxGiftIdea> list = pxGiftIdeaService.selectPxGiftIdeaList(pxGiftIdea);
        return getDataTable(list);
    }

    /**
     * 礼物想法详情
     */
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id) {
        return AjaxResult.success(pxGiftIdeaService.selectPxGiftIdeaById(id));
    }

    /**
     * 新增礼物想法
     */
    @Log(title = "礼物准备", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody PxGiftIdea pxGiftIdea) {
        pxGiftIdea.setCreateBy(SecurityUtils.getUserId());
        int rows = pxGiftIdeaService.insertPxGiftIdea(pxGiftIdea);
        if (rows > 0) {
            return AjaxResult.success(pxGiftIdea.getId());
        }
        return AjaxResult.error();
    }

    /**
     * 修改礼物想法（不含状态，状态走 /{id}/status）
     */
    @Log(title = "礼物准备", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody PxGiftIdea pxGiftIdea) {
        pxGiftIdea.setUpdateBy(SecurityUtils.getUserId());
        return toAjax(pxGiftIdeaService.updatePxGiftIdea(pxGiftIdea));
    }

    /**
     * 删除礼物想法（逻辑删除）
     */
    @Log(title = "礼物准备", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids) {
        return toAjax(pxGiftIdeaService.deletePxGiftIdeaByIds(ids));
    }

    /**
     * 推进状态：请求体 {status: decided|purchased|given, bookkeepingRecordId?}
     */
    @Log(title = "礼物准备", businessType = BusinessType.UPDATE)
    @PutMapping("/{id}/status")
    public AjaxResult status(@PathVariable Long id, @RequestBody PxGiftIdea pxGiftIdea) {
        return toAjax(pxGiftIdeaService.updateStatus(id, pxGiftIdea.getStatus(),
                pxGiftIdea.getBookkeepingRecordId(), SecurityUtils.getUserId()));
    }
}
