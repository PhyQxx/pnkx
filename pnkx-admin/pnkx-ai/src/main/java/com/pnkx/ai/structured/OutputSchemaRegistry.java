package com.pnkx.ai.structured;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry of locked output schemas. Domain modules register their DTO classes at assembly
 * time; a generation call may only reference registered keys, so an unregistered schema key
 * fails fast instead of letting the model pick its own output shape.
 */
@Component
public class OutputSchemaRegistry {

    public record SchemaDefinition(String key, Class<?> type, int maxRepairs) {
        public SchemaDefinition {
            if (key == null || !key.matches("[a-z0-9]+(\\.[a-z0-9]+)*")) {
                throw new IllegalArgumentException("schemaKey 只能是小写注册键");
            }
            if (type == null) throw new IllegalArgumentException("Schema 定义缺少输出类型");
            if (maxRepairs < 0 || maxRepairs > 1) throw new IllegalArgumentException("结构修复次数最多 1 次");
        }
    }

    private final Map<String, SchemaDefinition> definitions = new ConcurrentHashMap<>();

    /** Assembly-time registration; duplicate keys are an assembly error, not a runtime fallback. */
    public void register(SchemaDefinition definition) {
        SchemaDefinition previous = definitions.putIfAbsent(definition.key(), definition);
        if (previous != null && previous.type() != definition.type()) {
            throw new IllegalStateException("重复注册的输出 Schema: " + definition.key());
        }
    }

    public boolean isRegistered(String key) { return key != null && definitions.containsKey(key); }

    public SchemaDefinition require(String key) {
        SchemaDefinition definition = definitions.get(key);
        if (definition == null) throw new IllegalArgumentException("未注册的输出 Schema: " + key);
        return definition;
    }
}
