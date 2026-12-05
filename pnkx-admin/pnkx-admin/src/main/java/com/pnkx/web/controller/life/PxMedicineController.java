package com.pnkx.web.controller.life;

import com.pnkx.common.annotation.Log;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.core.page.TableDataInfo;
import com.pnkx.common.enums.BusinessType;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxMedicine;
import com.pnkx.life.service.IPxMedicineService;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * 家庭药箱-药品档案Controller
 *
 * @author phy
 * @date 2026/12/03
 */
@RestController
@RequestMapping("/admin/medicine")
public class PxMedicineController extends BaseController {

    @Resource
    private IPxMedicineService pxMedicineService;

    /**
     * 查询药品列表（支持 keyword/category/location/ownerUserId/status/expiryFlag）
     */
    @GetMapping("/list")
    public TableDataInfo list(PxMedicine pxMedicine) {
        startPage();
        List<PxMedicine> list = pxMedicineService.selectPxMedicineList(pxMedicine);
        return getDataTable(list);
    }

    /**
     * 概览统计：总品种数 / 30天内到期 / 已过期 / 低库存
     */
    @GetMapping("/overview")
    public AjaxResult overview(PxMedicine pxMedicine) {
        return AjaxResult.success(pxMedicineService.selectOverview(pxMedicine));
    }

    /**
     * 归属成员下拉选项（家庭群组成员 + 当前用户）
     */
    @GetMapping("/members")
    public AjaxResult members() {
        return AjaxResult.success(pxMedicineService.selectMemberOptions());
    }

    /**
     * 效期日历：month=yyyy-MM，缺省当前月
     */
    @GetMapping("/expiryCalendar")
    public AjaxResult expiryCalendar(PxMedicine pxMedicine,
                                     @RequestParam(value = "month", required = false) String month) {
        YearMonth ym = (month == null || month.isBlank())
                ? YearMonth.now()
                : YearMonth.parse(month, DateTimeFormatter.ofPattern("yyyy-MM"));
        pxMedicine.setBeginDate(ym.atDay(1).toString());
        pxMedicine.setEndDate(ym.atEndOfMonth().toString());
        return AjaxResult.success(pxMedicineService.selectExpiryCalendar(pxMedicine));
    }

    /**
     * 按条码查已有档案（防重复录入）
     */
    @GetMapping("/barcode/{barcode}")
    public AjaxResult byBarcode(@PathVariable String barcode) {
        return AjaxResult.success(pxMedicineService.selectPxMedicineByBarcode(barcode));
    }

    /**
     * 扫码条码信息查询：NMPA本地目录 → 在线API → 空
     */
    @GetMapping("/lookup/{barcode}")
    public AjaxResult lookup(@PathVariable String barcode) {
        return AjaxResult.success(pxMedicineService.lookupBarcode(barcode));
    }

    /**
     * 药品详情
     */
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id) {
        return AjaxResult.success(pxMedicineService.selectPxMedicineById(id));
    }

    /**
     * 新增药品
     */
    @Log(title = "家庭药箱", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody PxMedicine pxMedicine) {
        pxMedicine.setCreateBy(SecurityUtils.getUserId());
        int rows = pxMedicineService.insertPxMedicine(pxMedicine);
        if (rows > 0) {
            return AjaxResult.success(pxMedicine.getId());
        }
        return AjaxResult.error();
    }

    /**
     * 修改药品
     */
    @Log(title = "家庭药箱", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody PxMedicine pxMedicine) {
        pxMedicine.setUpdateBy(SecurityUtils.getUserId());
        return toAjax(pxMedicineService.updatePxMedicine(pxMedicine));
    }

    /**
     * 批量修改药品
     */
    @Log(title = "家庭药箱", businessType = BusinessType.UPDATE)
    @PutMapping("/batch")
    public AjaxResult batchEdit(@RequestBody List<PxMedicine> rows) {
        return toAjax(pxMedicineService.updatePxMedicines(rows, SecurityUtils.getUserId()));
    }

    /**
     * 删除药品（逻辑删除）
     */
    @Log(title = "家庭药箱", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids) {
        return toAjax(pxMedicineService.deletePxMedicineByIds(ids));
    }
}
