package com.pnkx.framework.config;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONReader;
import com.alibaba.fastjson2.JSONWriter;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.type.TypeFactory;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;
import org.springframework.util.Assert;

import java.nio.charset.Charset;

/**
 * Redis使用Fastjson2序列化（TD-09：由 fastjson 1.x 兼容包迁移至 fastjson2）
 *
 * <p>序列化写入 {@code @type} 类型名（WriteClassName），反序列化仅放行 {@code com.pnkx.}
 * 前缀的类（等价旧实现的 ParserConfig.addAccept("com.pnkx.") 白名单，其余一律拒绝）。
 * fastjson2 可读取 fastjson 1.x 写入的同形 {@code @type} 载荷，但历史数据仍建议按
 * 发布窗口清理一次 Redis 会话缓存（见 docs/DEPLOY.md 升级说明）。
 *
 * @author phy
 */
public class FastJson2JsonRedisSerializer<T> implements RedisSerializer<T> {
    @SuppressWarnings("unused")
    private ObjectMapper objectMapper = new ObjectMapper();

    public static final Charset DEFAULT_CHARSET = Charset.forName("UTF-8");

    /** 反序列化 autotype 白名单：项目自身包前缀 + 常用 JDK 容器类型（Bean 内 Map/Set/List 字段会带 @type 写入）
     * + fastjson 1.x 历史数据的 JSONObject/JSONArray 类型名映射；其余直接拒绝。 */
    public static final JSONReader.AutoTypeBeforeHandler AUTO_TYPE = new JSONReader.AutoTypeBeforeHandler() {
        private static final String JDK_CONTAINERS = "java.util.HashMap,java.util.LinkedHashMap,java.util.TreeMap,"
                + "java.util.ArrayList,java.util.LinkedList,java.util.HashSet,java.util.LinkedHashSet,java.util.TreeSet,"
                + "java.util.Properties,java.util.Date,java.util.concurrent.ConcurrentHashMap";

        @Override
        public Class<?> apply(String typeName, Class<?> expectClass, long features) {
            if (typeName == null) {
                return null;
            }
            if (typeName.equals("com.alibaba.fastjson.JSONObject")) {
                return com.alibaba.fastjson2.JSONObject.class;
            }
            if (typeName.equals("com.alibaba.fastjson.JSONArray")) {
                return com.alibaba.fastjson2.JSONArray.class;
            }
            if (typeName.startsWith("com.pnkx.") || JDK_CONTAINERS.contains(typeName)) {
                ClassLoader[] loaders = {
                        Thread.currentThread().getContextClassLoader(),
                        FastJson2JsonRedisSerializer.class.getClassLoader()
                };
                for (ClassLoader loader : loaders) {
                    if (loader == null) continue;
                    try {
                        return loader.loadClass(typeName);
                    } catch (ClassNotFoundException ignored) {
                        // 尝试下一个类加载器
                    }
                }
                throw new JSONException("autoType class not found " + typeName);
            }
            throw new JSONException("autoType not support " + typeName);
        }
    };

    private Class<T> clazz;

    public FastJson2JsonRedisSerializer(Class<T> clazz) {
        super();
        this.clazz = clazz;
    }

    @Override
    public byte[] serialize(T t) throws SerializationException {
        if (t == null) {
            return new byte[0];
        }
        return JSON.toJSONString(t, JSONWriter.Feature.WriteClassName).getBytes(DEFAULT_CHARSET);
    }

    @Override
    public T deserialize(byte[] bytes) throws SerializationException {
        if (bytes == null || bytes.length <= 0) {
            return null;
        }
        String str = new String(bytes, DEFAULT_CHARSET);

        if (clazz == Object.class) {
            // 泛型缓存读取：@type 在白名单内才实例化
            return (T) JSON.parseObject(str, Object.class, AUTO_TYPE, JSONReader.Feature.SupportAutoType);
        }
        return JSON.parseObject(str, clazz);
    }

    public void setObjectMapper(ObjectMapper objectMapper) {
        Assert.notNull(objectMapper, "'objectMapper' must not be null");
        this.objectMapper = objectMapper;
    }

    protected JavaType getJavaType(Class<?> clazz) {
        return TypeFactory.defaultInstance().constructType(clazz);
    }
}
