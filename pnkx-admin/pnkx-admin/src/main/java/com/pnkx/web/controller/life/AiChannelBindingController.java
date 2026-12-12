package com.pnkx.web.controller.life;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.chat.knowledge.ChannelAssistantService;
import com.pnkx.chat.knowledge.ChannelBindingService;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.utils.SecurityUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 渠道绑定管理：只能在已登录管理端发起；绑定码一次性短时、只存哈希、失败限流。 */
@RestController
@RequestMapping("/ai/channel/bindings")
public class AiChannelBindingController extends BaseController {

    private final ChannelAssistantService channelAssistant;
    private final ChannelBindingService bindings;
    private final JdbcTemplate db;

    public AiChannelBindingController(ChannelAssistantService channelAssistant,
                                      ChannelBindingService bindings, JdbcTemplate db) {
        this.channelAssistant = channelAssistant;
        this.bindings = bindings;
        this.db = db;
    }

    @GetMapping
    public AjaxResult list() {
        long owner = Long.parseLong(SecurityUtils.getUserId());
        List<Map<String, Object>> items = bindings.listMine(owner);
        // 绑定码明文只在生成时返回一次；列表不回显
        return AjaxResult.success(new JSONObject()
                .fluentPut("list", items)
                .fluentPut("providers", List.of("wecom", "wechat", "telegram")));
    }

    /** 发起绑定：返回一次性绑定码（10 分钟有效，明文只出现一次）。 */
    @PostMapping("/codes")
    public AjaxResult start(@RequestBody JSONObject body) {
        try {
            String code = channelAssistant.startBinding(Long.parseLong(SecurityUtils.getUserId()),
                    body.getString("provider"), body.getString("externalSubject"));
            return AjaxResult.success(new JSONObject()
                    .fluentPut("code", code)
                    .fluentPut("message", "请在渠道内发送该绑定码完成绑定；10 分钟内有效，仅可使用一次。"));
        } catch (IllegalArgumentException e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    /** 解绑：立即生效。 */
    @DeleteMapping("/{provider}/{externalSubject}")
    public AjaxResult unbind(@PathVariable String provider, @PathVariable String externalSubject) {
        channelAssistant.unbind(Long.parseLong(SecurityUtils.getUserId()), provider, externalSubject);
        return AjaxResult.success();
    }
}
