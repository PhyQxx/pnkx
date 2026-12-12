package com.pnkx.web.controller.life;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.service.report.ReportSubscriptionPort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 本人报告订阅；owner 从登录身份取得，请求体不带 userId。 */
@RestController
@RequestMapping("/lifeReport/subscription")
public class PxReportSubscriptionController extends BaseController {

    private final ReportSubscriptionPort subscriptions;

    public PxReportSubscriptionController(ReportSubscriptionPort subscriptions) {
        this.subscriptions = subscriptions;
    }

    @GetMapping
    public AjaxResult get() {
        return AjaxResult.success(subscriptions.get(Long.parseLong(SecurityUtils.getUserId())));
    }

    @PutMapping
    public AjaxResult update(@RequestBody JSONObject body) {
        Long revision = body.getLong("revision");
        if (revision == null || revision < 0) return AjaxResult.error("缺少订阅版本号");
        try {
            return AjaxResult.success(subscriptions.update(Long.parseLong(SecurityUtils.getUserId()),
                    new ReportSubscriptionPort.SubscriptionInput(
                            body.getBoolean("enabled"),
                            body.getString("period"),
                            body.getString("reportType"),
                            body.getBoolean("deliveryEnabled"),
                            revision)));
        } catch (IllegalArgumentException e) {
            return AjaxResult.error(e.getMessage());
        }
    }
}
