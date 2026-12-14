package com.pnkx.web.controller.life;

import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.web.service.push.WebPushService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/reminder/web-push")
public class PxWebPushController {
    private final WebPushService push;
    public PxWebPushController(WebPushService push) { this.push = push; }
    public record Endpoint(String endpoint) {}

    @GetMapping("/config")
    public AjaxResult config() {
        return AjaxResult.success(push.config());
    }
    @PostMapping("/status")
    public AjaxResult status(@RequestBody Endpoint body) {
        return AjaxResult.success(java.util.Map.of("registered", push.registered(SecurityUtils.getUserId(), body.endpoint())));
    }
    @PostMapping("/subscribe")
    public AjaxResult subscribe(@RequestBody WebPushService.Subscription body) {
        push.register(SecurityUtils.getUserId(), body);
        return AjaxResult.success();
    }
    @PostMapping("/unsubscribe")
    public AjaxResult unsubscribe(@RequestBody Endpoint body) {
        push.remove(SecurityUtils.getUserId(), body.endpoint());
        return AjaxResult.success();
    }
    @PostMapping("/test")
    public AjaxResult test(@RequestBody Endpoint body) {
        push.test(SecurityUtils.getUserId(), body.endpoint());
        return AjaxResult.success();
    }
}
