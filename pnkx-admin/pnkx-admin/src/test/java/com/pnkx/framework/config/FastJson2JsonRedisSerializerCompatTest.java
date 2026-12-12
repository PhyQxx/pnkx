package com.pnkx.framework.config;

import com.alibaba.fastjson2.JSONException;
import com.pnkx.common.core.domain.model.LoginUser;
import com.pnkx.system.domain.SysConfig;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TD-09：FastJson2JsonRedisSerializer 迁移 fastjson2 后的 Redis 兼容性测试。
 * 覆盖三类场景：fastjson 1.x 写入的历史 @type 载荷可读、fastjson2 往返一致、
 * 白名单（com.pnkx. 前缀）之外的类型被拒绝。历史数据发布仍建议按 DEPLOY.md
 * 配合一次清 Redis 会话缓存窗口。
 *
 * @author PHY
 */
class FastJson2JsonRedisSerializerCompatTest {

    private final FastJson2JsonRedisSerializer<Object> generic = new FastJson2JsonRedisSerializer<>(Object.class);
    private final FastJson2JsonRedisSerializer<SysConfig> typed = new FastJson2JsonRedisSerializer<>(SysConfig.class);

    /** fastjson 1.x 历史写入形状（WriteClassName）：@type + 字段名一致，fastjson2 必须可读。 */
    @Test
    void deserializeLegacyFastjson1Payload() {
        String legacy = "{\"@type\":\"com.pnkx.system.domain.SysConfig\",\"configId\":5,"
                + "\"configName\":\"皮肤主题\",\"configKey\":\"sys.index.skinName\",\"configValue\":\"skin-blue\",\"configType\":\"Y\"}";
        Object parsed = generic.deserialize(legacy.getBytes(StandardCharsets.UTF_8));
        SysConfig config = assertInstanceOf(SysConfig.class, parsed);
        assertEquals(5L, config.getConfigId());
        assertEquals("sys.index.skinName", config.getConfigKey());
        assertEquals("skin-blue", config.getConfigValue());
    }

    /** fastjson2 往返：写 @type → 读回同类实例，字段一致。 */
    @Test
    void roundTripWithClassName() {
        SysConfig source = new SysConfig();
        source.setConfigId(9L);
        source.setConfigKey("ai.knowledge.embedding");
        source.setConfigValue("{}");
        byte[] bytes = generic.serialize(source);
        assertTrue(new String(bytes, StandardCharsets.UTF_8)
                .contains("\"@type\":\"com.pnkx.system.domain.SysConfig\""));
        Object parsed = generic.deserialize(bytes);
        SysConfig config = assertInstanceOf(SysConfig.class, parsed);
        assertEquals(9L, config.getConfigId());
        assertEquals("ai.knowledge.embedding", config.getConfigKey());
    }

    /** 指定类型读取（非 Object.class）不受 autotype 影响。 */
    @Test
    void typedDeserialize() {
        byte[] bytes = generic.serialize(new SysConfig());
        SysConfig config = typed.deserialize(bytes);
        assertEquals(SysConfig.class, config.getClass());
    }

    /** 白名单外类型（java.lang. 前缀）必须被拒绝：fastjson2 对未放行 @type 直接抛异常。 */
    @Test
    void rejectOutsideAllowlist() {
        String foreign = "{\"@type\":\"java.lang.Thread\",\"name\":\"evil\"}";
        assertThrows(JSONException.class, () ->
                generic.deserialize(foreign.getBytes(StandardCharsets.UTF_8)));
    }

    /** fastjson 1.x 缓存过的纯 JSONObject/JSONArray 载荷（历史类型名）映射到 fastjson2 等价类型。 */
    @Test
    void legacyRawJsonObjectPayload() {
        String legacy = "{\"@type\":\"com.alibaba.fastjson.JSONObject\",\"k\":\"v\",\"n\":3}";
        Object parsed = generic.deserialize(legacy.getBytes(StandardCharsets.UTF_8));
        com.alibaba.fastjson2.JSONObject object = assertInstanceOf(com.alibaba.fastjson2.JSONObject.class, parsed);
        assertEquals("v", object.getString("k"));
        assertEquals(3, object.getIntValue("n"));
    }

    /** 登录会话载荷（TokenService 实际缓存对象）可读。 */
    @Test
    void loginSessionRoundTrip() {
        LoginUser user = new LoginUser();
        user.setToken("legacy-token-shape");
        user.setIpaddr("127.0.0.1");
        user.setLoginTime(System.currentTimeMillis());
        com.pnkx.common.core.domain.entity.SysUser sysUser = new com.pnkx.common.core.domain.entity.SysUser();
        sysUser.setUserId(1L);
        sysUser.setUserName("phy");
        user.setUser(sysUser);
        byte[] bytes = generic.serialize(user);
        Object parsed = generic.deserialize(bytes);
        LoginUser parsedUser = assertInstanceOf(LoginUser.class, parsed);
        assertEquals("legacy-token-shape", parsedUser.getToken());
        assertEquals("phy", parsedUser.getUsername());
    }
}
