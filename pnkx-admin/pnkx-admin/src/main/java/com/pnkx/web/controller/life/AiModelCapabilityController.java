package com.pnkx.web.controller.life;

import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.web.service.agent.AiModelCapabilityService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 模型能力验证：管理员手动探测（合成数据），模型编辑后指纹失效需重测。 */
@RestController
@RequestMapping("/aiModel/capability")
public class AiModelCapabilityController extends BaseController {

    private final AiModelCapabilityService capabilities;

    public AiModelCapabilityController(AiModelCapabilityService capabilities) {
        this.capabilities = capabilities;
    }

    /** 查询该模型当前指纹下的验证记录（空 = 未验证）。 */
    @GetMapping("/{modelConfigId}")
    public AjaxResult list(@PathVariable long modelConfigId) {
        return AjaxResult.success(capabilities.listVerified(modelConfigId));
    }

    /** 手动重测（合成数据，不改默认模型与启用状态）。真实探针调用耗时 ≤30 秒。 */
    @PostMapping("/{modelConfigId}/probe")
    public AjaxResult probe(@PathVariable long modelConfigId) {
        try {
            return AjaxResult.success(capabilities.probe(modelConfigId));
        } catch (Exception e) {
            return AjaxResult.error(e.getMessage());
        }
    }
}
