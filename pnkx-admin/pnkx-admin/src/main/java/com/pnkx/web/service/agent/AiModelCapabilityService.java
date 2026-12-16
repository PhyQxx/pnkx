package com.pnkx.web.service.agent;

import com.pnkx.ai.domain.po.PxAiModelConfig;
import com.pnkx.ai.AiMessages;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.mapper.PxAiModelCapabilityMapper;
import com.pnkx.ai.mapper.PxAiModelConfigMapper;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.Msg;
import io.agentscope.core.model.ExecutionConfig;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 模型能力验证（文档 §7.3）：探测使用合成数据，不改默认模型与启用状态；
 * 记录 (modelConfigId, configFingerprint, schemaVersion, capability) 唯一；
 * 凭据与完整 endpoint 不进入 fingerprint 或日志；模型编辑后旧验证不背书。
 */
@Service
public class AiModelCapabilityService {

    private static final Logger logger = LoggerFactory.getLogger(AiModelCapabilityService.class);
    static final String VERIFIED_MODE = "native_or_fallback";

    @Resource
    private PxAiModelCapabilityMapper capabilityMapper;

    @Resource
    private PxAiModelConfigMapper modelConfigMapper;

    @Resource
    private com.pnkx.ai.AiClient aiClient;

    /** 指纹：不含密钥明文；模型关键参数变化即失效。 */
    public String fingerprint(PxAiModelConfig config) {
        return AiRunRegistryHolder.sha256(String.join("|",
                String.valueOf(config.getId()), nullSafe(config.getModelKey()),
                nullSafe(config.getBaseUrl()), String.valueOf(config.getThinking())));
    }

    /** 结构化输出探测（合成数据）：合成一条“把城市名改写为大写”的结构化指令验证 call(msgs,Class,ctx)。 */
    public Map<String, Object> probe(long modelConfigId) {
        PxAiModelConfig config = modelConfigMapper.selectPxAiModelConfigById(modelConfigId);
        if (config == null || Boolean.TRUE.equals(config.getDelFlag()) || !"1".equals(config.getIsEnabled())) {
            throw new com.pnkx.common.exception.ServiceException("模型不存在或未启用");
        }
        String fingerprint = fingerprint(config);
        String schemaVersion = "capability.v1";
        boolean success = false;
        String errorCode = null;
        try {
            AiRequestContext context = AiRequestContext.create(null, null,
                    "probe-" + modelConfigId, config.getThinking(), java.time.Duration.ofSeconds(30));
            // SDK 结构化路径不允许输入消息携带 SYSTEM 角色：规则并入 USER 消息，
            // 并与业务结构化服务保持一致携带空 toolkit。
            List<Msg> messages = AiMessages.request(null, List.of(),
                    "你是结构化输出探针。严格按 Schema 输出，不要输出其他文字。"
                            + "任务：把城市名「hangzhou」改写为规范名。城市：hangzhou");
            try (ReActAgent agent = ReActAgent.builder()
                    .name("capability_probe")
                    .model(aiClient.agentModel(modelConfigId, context))
                    .toolkit(new io.agentscope.core.tool.Toolkit())
                    .maxIters(1)
                    .modelExecutionConfig(ExecutionConfig.builder()
                            .maxAttempts(1).timeout(context.remaining()).build())
                    .build()) {
                RuntimeContext runtime = RuntimeContext.builder()
                        .userId("capability-probe")
                        .sessionId("probe-" + modelConfigId)
                        .build();
                Msg result = agent.call(messages, java.util.Map.class, runtime)
                        .block(context.remaining());
                success = result != null && result.hasStructuredData();
                if (!success) errorCode = "NO_STRUCTURED_OUTPUT";
            }
        } catch (Exception error) {
            errorCode = error.getMessage() == null ? error.getClass().getSimpleName()
                    : error.getMessage().substring(0, Math.min(error.getMessage().length(), 64));
            logger.warn("模型能力探测失败 modelId={} : {}", modelConfigId, errorCode);
        }
        capabilityMapper.upsert(modelConfigId, fingerprint, "structured_output",
                success ? VERIFIED_MODE : null, success ? "verified" : "failed",
                errorCode, schemaVersion, LocalDateTime.now());
        return Map.of("modelConfigId", modelConfigId,
                "capability", "structured_output",
                "status", success ? "verified" : "failed",
                "errorCode", errorCode == null ? "" : errorCode);
    }

    /** 模型编辑后（指纹变化）旧验证不再背书：查询时指纹不一致即视为未验证。 */
    public List<Map<String, Object>> listVerified(long modelConfigId) {
        PxAiModelConfig config = modelConfigMapper.selectPxAiModelConfigById(modelConfigId);
        if (config == null) return List.of();
        return capabilityMapper.selectByModelAndFingerprint(modelConfigId, fingerprint(config));
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }

    /** 避免循环依赖的小持有器（AiRunRegistry 在同模块）。 */
    private static final class AiRunRegistryHolder {
        static String sha256(String value) {
            try {
                return java.util.HexFormat.of().formatHex(
                        java.security.MessageDigest.getInstance("SHA-256")
                                .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
