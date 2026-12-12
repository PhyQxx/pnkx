package com.pnkx.web.controller.life;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.annotation.Log;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.enums.BusinessType;
import com.pnkx.web.service.agent.AiCapabilitiesService;
import com.pnkx.web.service.agent.AiFeatureConfigService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/aiConfig/capabilities")
public class AiCapabilitiesController {
    private final AiCapabilitiesService capabilities;
    public AiCapabilitiesController(AiCapabilitiesService capabilities){this.capabilities=capabilities;}
    @GetMapping
    public AjaxResult get(){
        AiFeatureConfigService.requireManager();
        return AjaxResult.success(capabilities.toConfig(capabilities.current()));
    }
    @PutMapping @Log(title="AI能力配置",businessType=BusinessType.UPDATE)
    public AjaxResult save(@RequestBody JSONObject input){
        return AjaxResult.success(capabilities.toConfig(capabilities.save(input)));
    }
}
