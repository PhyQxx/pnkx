package com.pnkx.web.controller.monitor;

import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.web.service.ai.AiObservabilityService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * AI 运行观测看板接口（TD-02）：基于 px_ai_run / px_ai_run_span 的只读聚合。
 * 只读统计，不暴露 prompt/结果正文；权限集中在类级（ai:observability:query）。
 */
@RestController
@RequestMapping("/ai/observability")
@PreAuthorize("@ss.hasPermi('ai:observability:query')")
public class PxAiObservabilityController extends BaseController {

    private final AiObservabilityService observability;

    public PxAiObservabilityController(AiObservabilityService observability) {
        this.observability = observability;
    }

    /** 按天概览：调用量、成功率、Token 总量、P50/P95 耗时；days 限 1–90，默认 7。 */
    @GetMapping("/summary")
    public AjaxResult summary(@RequestParam(defaultValue = "7") int days) {
        LocalDate to = LocalDate.now();
        LocalDate from = to.minusDays(Math.min(Math.max(days, 1), 90) - 1L);
        return AjaxResult.success(observability.dailySummary(from, to));
    }

    /** 按 Profile 聚合：调用分布、平均耗时与 Token。 */
    @GetMapping("/by-profile")
    public AjaxResult byProfile(@RequestParam(defaultValue = "7") int days) {
        LocalDate to = LocalDate.now();
        LocalDate from = to.minusDays(Math.min(Math.max(days, 1), 90) - 1L);
        return AjaxResult.success(observability.byProfile(from, to));
    }

    /** 按模型 ID 聚合：调用分布、成功率、平均耗时与 Token。 */
    @GetMapping("/by-model")
    public AjaxResult byModel(@RequestParam(defaultValue = "7") int days) {
        LocalDate to = LocalDate.now();
        LocalDate from = to.minusDays(Math.min(Math.max(days, 1), 90) - 1L);
        return AjaxResult.success(observability.byModel(from, to));
    }

    /** 近期失败/取消明细（分页）。 */
    @GetMapping("/recent-errors")
    public AjaxResult recentErrors(@RequestParam(defaultValue = "1") int pageNum,
                                   @RequestParam(defaultValue = "20") int pageSize) {
        return AjaxResult.success(observability.recentErrors(pageNum, pageSize));
    }
}
