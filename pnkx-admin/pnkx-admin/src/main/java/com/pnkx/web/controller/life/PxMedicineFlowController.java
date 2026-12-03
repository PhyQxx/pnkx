package com.pnkx.web.controller.life;

import com.pnkx.common.annotation.Log;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.core.page.TableDataInfo;
import com.pnkx.common.enums.BusinessType;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxMedicineFlow;
import com.pnkx.life.service.IPxMedicineFlowService;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * 家庭药箱-库存流水Controller
 *
 * @author phy
 * @date 2026/12/03
 */
@RestController
@RequestMapping("/admin/medicineFlow")
public class PxMedicineFlowController extends BaseController {

    @Resource
    private IPxMedicineFlowService pxMedicineFlowService;

    /**
     * 查询库存流水（medicineId/flowType/flowUserId 过滤）
     */
    @GetMapping("/list")
    public TableDataInfo list(PxMedicineFlow pxMedicineFlow) {
        startPage();
        List<PxMedicineFlow> list = pxMedicineFlowService.selectPxMedicineFlowList(pxMedicineFlow);
        return getDataTable(list);
    }

    /**
     * 记一笔流水（purchase购入/use取用/dispose报废/adjust校正），返回变动后的库存
     * adjust 类型 quantity 传「校正后的目标库存」
     */
    @Log(title = "家庭药箱流水", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody PxMedicineFlow pxMedicineFlow) {
        pxMedicineFlow.setCreateBy(SecurityUtils.getUserId());
        if (pxMedicineFlow.getFlowUserId() == null) {
            try {
                pxMedicineFlow.setFlowUserId(Long.valueOf(SecurityUtils.getUserId()));
            } catch (NumberFormatException ignored) {
            }
        }
        int newStock = pxMedicineFlowService.insertPxMedicineFlow(pxMedicineFlow);
        AjaxResult result = AjaxResult.success(newStock);
        return result;
    }
}
