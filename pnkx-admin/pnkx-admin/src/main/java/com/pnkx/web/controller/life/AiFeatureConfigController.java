package com.pnkx.web.controller.life;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.annotation.Log;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.enums.BusinessType;
import com.pnkx.web.service.agent.AiFeatureConfigService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/aiConfig/features")
public class AiFeatureConfigController {
    private final AiFeatureConfigService features;
    public AiFeatureConfigController(AiFeatureConfigService features){this.features=features;}
    @GetMapping public AjaxResult get(){AiFeatureConfigService.requireManager();return AjaxResult.success(features.current());}
    @PutMapping @Log(title="AI功能配置",businessType=BusinessType.UPDATE)
    public AjaxResult save(@RequestBody JSONObject input){return AjaxResult.success(features.save(input));}
}
