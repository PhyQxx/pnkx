package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

/** C13 部分：能力配置读写同形——toConfig 输出必须恰好命中写入口白名单字段集。 */
class AiCapabilitiesLayoutTest {

    private AiCapabilitiesService service() {
        return new AiCapabilitiesService(null, null, new MockEnvironment());
    }

    @Test
    void 读写布局一致且可往返() {
        AiCapabilitiesService capabilities = service();
        AiCapabilitiesService.Capabilities current = new AiCapabilitiesService.Capabilities(
                1, 0, false, false, false, false, false, false, "", false, false, "", "", "", "");
        JSONObject config = capabilities.toConfig(current);

        // toConfig 的字段集必须与保存入口白名单完全一致（否则前端原样回传会被拒绝）
        assertEquals(AiCapabilitiesService.FIELDS, config.keySet(),
                "能力配置读写布局不一致，前端保存将被字段校验拒绝");

        // 默认全关
        assertFalse(config.getBoolean("reportEnabled"));
        assertFalse(config.getBoolean("analysisEnabled"));
        assertFalse(config.getBoolean("structuredEnabled"));
        assertNotNull(config.getJSONObject("profileModelIds"), "profileModelIds 必须是对象布局");

        // decode(toConfig) 往返保持默认值与 revision
        AiCapabilitiesService.Capabilities decoded = capabilities.decode(config.toJSONString());
        assertEquals(current.revision(), decoded.revision());
        assertFalse(decoded.reportEnabled());
        assertEquals(current.userIds(), decoded.userIds());
    }

    @Test
    void 名单语义空名单不开放星号仅用户() {
        var caps = new AiCapabilitiesService.Capabilities(
                1, 0, true, true, false, false, false, false, "", false, false, "", "", "", "");
        assertFalse(caps.userAllowed(null));
        assertFalse(caps.userAllowed("7"));
        var star = new AiCapabilitiesService.Capabilities(
                1, 0, true, true, false, false, false, false, "", false, false, "*", "", "", "");
        assertTrue(star.userAllowed("7"));
        var listed = new AiCapabilitiesService.Capabilities(
                1, 0, true, true, false, false, false, false, "", false, false, "7,9", "", "", "");
        assertTrue(listed.userAllowed("7"));
        assertFalse(listed.userAllowed("8"));
    }
}
