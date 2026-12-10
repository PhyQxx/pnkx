package com.pnkx.ai.runtime;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Holds the server-registered profiles. Domain modules register their concrete profiles at
 * assembly time; a run may only reference keys that exist here, so unregistered profile keys
 * fail fast instead of silently running without tools.
 */
@Component
public class AgentProfileRegistry {
    private final Map<String, AgentProfile> profiles;

    public AgentProfileRegistry(List<AgentProfile> beans) {
        this.profiles = beans == null ? Map.of()
                : beans.stream().collect(Collectors.toUnmodifiableMap(AgentProfile::key, Function.identity(),
                        (a, b) -> { throw new IllegalStateException("重复注册的 AgentProfile: " + a.key()); }));
    }

    public Optional<AgentProfile> find(String key) {
        return Optional.ofNullable(key == null ? null : profiles.get(key));
    }

    public AgentProfile require(String key) {
        AgentProfile profile = profiles.get(key);
        if (profile == null) throw new IllegalArgumentException("未注册的 AgentProfile: " + key);
        return profile;
    }
}
