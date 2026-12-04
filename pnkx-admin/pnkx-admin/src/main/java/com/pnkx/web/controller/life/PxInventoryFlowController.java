package com.pnkx.web.controller.life;

import com.pnkx.common.annotation.Log;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.core.page.TableDataInfo;
import com.pnkx.common.enums.BusinessType;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxInventoryFlow;
import com.pnkx.life.service.IPxInventoryFlowService;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * 家庭库存-库存流水Controller
 *
 * @author PHY
 */
@RestController
@RequestMapping("/admin/inventoryFlow")
public class PxInventoryFlowController extends BaseController {

    @Resource
    private IPxInventoryFlowService pxInventoryFlowService;

    /**
     * 查询库存流水（itemId/flowType 过滤）
     */
    @GetMapping("/list")
    public TableDataInfo list(PxInventoryFlow pxInventoryFlow) {
        startPage();
        List<PxInventoryFlow> list = pxInventoryFlowService.selectPxInventoryFlowList(pxInventoryFlow);
        return getDataTable(list);
    }

    /**
     * 记一笔流水（purchase购入/use取用/dispose丢弃/adjust校正），返回变动后的库存
     * adjust 类型 quantity 传「校正后的目标库存」
     */
    @Log(title = "家庭库存流水", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody PxInventoryFlow pxInventoryFlow) {
        pxInventoryFlow.setCreateBy(SecurityUtils.getUserId());
        if (pxInventoryFlow.getSourceType() == null || pxInventoryFlow.getSourceType().isBlank()) {
            pxInventoryFlow.setSourceType("manual");
        }
        return AjaxResult.success(pxInventoryFlowService.insertPxInventoryFlow(pxInventoryFlow));
    }
}
