package com.pnkx.web.controller.life;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.preference.UserAiPreferenceService;
import com.pnkx.common.core.controller.BaseController;
import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.utils.SecurityUtils;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本人长期偏好：owner 一律从登录身份取得，请求体不带 userId。
 * "帮我记住"类请求只能生成预览，确认后才保存；模型没有免确认的 memory_write 工具。
 */
@RestController
@RequestMapping("/ai/preferences")
public class AiPreferenceController extends BaseController {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final UserAiPreferenceService preferences;

    public AiPreferenceController(UserAiPreferenceService preferences) {
        this.preferences = preferences;
    }

    /** 本人偏好列表 + 注入开关 + memoryVersion。 */
    @GetMapping
    public AjaxResult list() {
        long owner = Long.parseLong(SecurityUtils.getUserId());
        Map<String, Object> data = new LinkedHashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();
        for (UserAiPreferenceService.PreferenceView view : preferences.list(owner)) {
            items.add(view(view));
        }
        data.put("list", items);
        data.put("injectionEnabled", preferences.injectionEnabled(owner));
        data.put("memoryVersion", preferences.memoryVersion(owner));
        data.put("allowedKeys", allowedKeys());
        return AjaxResult.success(data);
    }

    /** 确认保存：带 key/revision；页面直接编辑提交走这里。 */
    @PutMapping
    public AjaxResult confirm(@RequestBody JSONObject body) {
        try {
            UserAiPreferenceService.PreferenceView view = preferences.confirm(
                    Long.parseLong(SecurityUtils.getUserId()),
                    body.getString("namespace"),
                    body.getString("key"),
                    body.getString("value"),
                    parseExpiry(body.getString("expiresAt")),
                    body.getLong("revision"));
            return AjaxResult.success(view(view));
        } catch (IllegalArgumentException e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    @DeleteMapping("/{namespace}/{key}")
    public AjaxResult delete(@PathVariable String namespace, @PathVariable String key) {
        try {
            preferences.delete(Long.parseLong(SecurityUtils.getUserId()), namespace, key);
            return AjaxResult.success();
        } catch (IllegalArgumentException e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    /** 注入开关：关闭只影响后续注入，不删除记录。 */
    @PutMapping("/injection/{enabled}")
    public AjaxResult injection(@PathVariable boolean enabled) {
        preferences.setInjectionEnabled(Long.parseLong(SecurityUtils.getUserId()), enabled);
        return AjaxResult.success();
    }

    /** 生成预览：绑定用户/请求与有效期；确认幂等。 */
    @PostMapping("/previews")
    public AjaxResult createPreview(@RequestBody JSONObject body) {
        try {
            UserAiPreferenceService.Preview preview = preferences.createPreview(
                    Long.parseLong(SecurityUtils.getUserId()),
                    body.getString("namespace"),
                    body.getString("key"),
                    body.getString("value"),
                    body.getString("requestId"));
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("previewId", preview.previewId());
            data.put("namespace", preview.namespace());
            data.put("key", preview.key());
            data.put("value", preview.value());
            data.put("expiresAt", preview.expiresAt().format(DATE_TIME));
            data.put("status", preview.status());
            return AjaxResult.success(data);
        } catch (IllegalArgumentException e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    /** 预览确认：幂等；过期拒绝。 */
    @PostMapping("/previews/{previewId}/confirm")
    public AjaxResult confirmPreview(@PathVariable String previewId) {
        try {
            UserAiPreferenceService.PreferenceView view = preferences.confirmPreview(
                    Long.parseLong(SecurityUtils.getUserId()), previewId);
            return AjaxResult.success(view(view));
        } catch (IllegalArgumentException e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    private static Map<String, Object> view(UserAiPreferenceService.PreferenceView view) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", view.id());
        item.put("namespace", view.namespace());
        item.put("key", view.key());
        item.put("label", UserAiPreferenceService.ALLOWED_KEYS.getOrDefault(
                view.namespace() + "." + view.key(), view.key()));
        item.put("value", view.value());
        item.put("revision", view.revision());
        item.put("source", view.source());
        item.put("confirmedAt", view.confirmedAt() == null ? null : view.confirmedAt().format(DATE_TIME));
        item.put("expiresAt", view.expiresAt() == null ? null : view.expiresAt().format(DATE_TIME));
        item.put("injectionEnabled", view.injectionEnabled());
        return item;
    }

    private static List<Map<String, Object>> allowedKeys() {
        List<Map<String, Object>> keys = new ArrayList<>();
        for (Map.Entry<String, String> entry : UserAiPreferenceService.ALLOWED_KEYS.entrySet()) {
            int dot = entry.getKey().indexOf('.');
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("namespace", entry.getKey().substring(0, dot));
            item.put("key", entry.getKey().substring(dot + 1));
            item.put("label", entry.getValue());
            keys.add(item);
        }
        return keys;
    }

    private static LocalDateTime parseExpiry(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return LocalDateTime.parse(raw, DATE_TIME);
    }
}
