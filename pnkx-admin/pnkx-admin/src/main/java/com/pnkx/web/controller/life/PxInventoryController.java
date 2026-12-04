package com.pnkx.web.controller.life;

import com.pnkx.common.annotation.Log;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.core.page.TableDataInfo;
import com.pnkx.common.enums.BusinessType;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.service.IPxInventoryService;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 家庭库存-库存项Controller
 *
 * @author PHY
 */
@RestController
@RequestMapping("/admin/inventory")
public class PxInventoryController extends BaseController {

    @Resource
    private IPxInventoryService pxInventoryService;

    /**
     * 查询库存项列表（支持 keyword/category/location/status/expiryFlag）
     */
    @GetMapping("/list")
    public TableDataInfo list(PxInventoryItem pxInventoryItem) {
        startPage();
        List<PxInventoryItem> list = pxInventoryService.selectPxInventoryItemList(pxInventoryItem);
        return getDataTable(list);
    }

    /**
     * 概览统计：总品种数 / 30天内到期 / 已过期 / 低库存
     */
    @GetMapping("/overview")
    public AjaxResult overview(PxInventoryItem pxInventoryItem) {
        return AjaxResult.success(pxInventoryService.selectOverview(pxInventoryItem));
    }

    /**
     * 效期日历：month=yyyy-MM，缺省当前月
     */
    @GetMapping("/expiryCalendar")
    public AjaxResult expiryCalendar(PxInventoryItem pxInventoryItem,
                                     @RequestParam(value = "month", required = false) String month) {
        YearMonth ym = (month == null || month.isBlank())
                ? YearMonth.now()
                : YearMonth.parse(month, DateTimeFormatter.ofPattern("yyyy-MM"));
        pxInventoryItem.setBeginDate(ym.atDay(1).toString());
        pxInventoryItem.setEndDate(ym.atEndOfMonth().toString());
        return AjaxResult.success(pxInventoryService.selectExpiryCalendar(pxInventoryItem));
    }

    /**
     * 库存项详情
     */
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id) {
        return AjaxResult.success(pxInventoryService.selectPxInventoryItemById(id));
    }

    /**
     * 新增库存项（只登记档案，库存从 0 开始，入库记流水）
     */
    @Log(title = "家庭库存", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody PxInventoryItem pxInventoryItem) {
        pxInventoryItem.setCreateBy(SecurityUtils.getUserId());
        int rows = pxInventoryService.insertPxInventoryItem(pxInventoryItem);
        if (rows > 0) {
            return AjaxResult.success(pxInventoryItem.getId());
        }
        return AjaxResult.error();
    }

    /**
     * 修改库存项
     */
    @Log(title = "家庭库存", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody PxInventoryItem pxInventoryItem) {
        pxInventoryItem.setUpdateBy(SecurityUtils.getUserId());
        return toAjax(pxInventoryService.updatePxInventoryItem(pxInventoryItem));
    }

    /**
     * 删除库存项（逻辑删除，流水保留）
     */
    @Log(title = "家庭库存", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids) {
        return toAjax(pxInventoryService.deletePxInventoryItemByIds(ids));
    }
}
