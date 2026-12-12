package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.ai.preference.UserAiPreferenceService;
import com.pnkx.common.utils.SecurityUtils;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * "帮我记住…"意图（A6）：只生成偏好预览，回复确认指引；确认在 AI 偏好页完成。
 * 模型没有免确认的 memory_write 工具，本 handler 也不直接落库——预览由用户确认才生效。
 * 键从白名单里由一次轻量 LLM 抽取（失败回退 response 类型偏好）。
 */
@Component
public class AiPreferenceSaveHandler implements IntentHandler {

    private static final Logger logger = LoggerFactory.getLogger(AiPreferenceSaveHandler.class);

    @Resource
    private AiClient aiClient;

    @Resource
    private UserAiPreferenceService preferences;

    @Override
    public String intentName() {
        return "preference_save";
    }

    @Override
    public String promptDescription() {
        return "用户想让你记住一个长期偏好。slots: {\"content\": \"要记住的偏好内容\"}。"
                + "例如：帮我记住我不太能吃辣 / 记住我今年想读 12 本书";
    }

    @Override
    public boolean handle(String question, JSONObject intentData, OutputStream out) throws IOException {
        long owner = Long.parseLong(SecurityUtils.getUserId());
        String content = extractContent(intentData, question);
        String namespace = "response";
        String key = "length";
        try {
            String[] picked = pickKeyByLlm(content);
            if (picked != null) {
                namespace = picked[0];
                key = picked[1];
            }
        } catch (Exception extractionError) {
            logger.warn("偏好键抽取失败，使用默认键: {}", extractionError.getMessage());
        }
        try {
            var preview = preferences.createPreview(owner, namespace, key, content,
                    String.valueOf(System.currentTimeMillis()));
            String reply = "已生成偏好预览（10 分钟内有效）：\n"
                    + "「" + labelOf(namespace, key) + "」：" + preview.value() + "\n\n"
                    + "请到「AI 配置 → 我的 AI 偏好」确认后生效；未确认不会保存。";
            writeText(out, reply);
            return true;
        } catch (IllegalArgumentException e) {
            writeText(out, e.getMessage());
            return true;
        } catch (Exception e) {
            logger.warn("偏好预览生成失败", e);
            writeText(out, "偏好预览生成失败，请稍后重试。");
            return true;
        }
    }

    /** 一次轻量 LLM 抽取偏好键；失败返回 null 走默认键。 */
    private String[] pickKeyByLlm(String content) {
        String keys = String.join("、", UserAiPreferenceService.ALLOWED_KEYS.keySet());
        var result = aiClient.chat(
                "你是偏好分类器。从给定的偏好键列表中选择最匹配的一项。只返回 JSON：{\"namespace\":\"...\",\"key\":\"...\"}，"
                        + "无法判断返回 {}。",
                "偏好键列表：" + keys + "\n用户输入：" + content);
        if (result == null || result.getString("content") == null) return null;
        String raw = result.getString("content");
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) return null;
        JSONObject json = JSON.parseObject(raw.substring(start, end + 1));
        String namespace = json.getString("namespace");
        String key = json.getString("key");
        if (namespace == null || key == null) return null;
        if (UserAiPreferenceService.ALLOWED_KEYS.containsKey(namespace + "." + key)) {
            return new String[]{namespace, key};
        }
        return null;
    }

    private static String extractContent(JSONObject intentData, String question) {
        if (intentData != null && intentData.getJSONObject("slots") != null
                && intentData.getJSONObject("slots").getString("content") != null) {
            return intentData.getJSONObject("slots").getString("content");
        }
        // 去掉常见引导语，保留偏好本体
        return question.replaceFirst("^.*(帮我记住|记住我喜欢|记住我想|记住).*?(我|你)?", "").strip();
    }

    private static String labelOf(String namespace, String key) {
        return UserAiPreferenceService.ALLOWED_KEYS.getOrDefault(namespace + "." + key, key);
    }

    private static void writeText(OutputStream out, String text) {
        try {
            for (String line : text.split("\r?\n", -1)) {
                out.write(("data:" + line + "\n").getBytes(StandardCharsets.UTF_8));
            }
            out.write("\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException ignored) {
        }
    }
}
