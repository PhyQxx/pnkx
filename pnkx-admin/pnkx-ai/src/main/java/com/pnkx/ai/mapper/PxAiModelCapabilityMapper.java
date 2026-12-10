package com.pnkx.ai.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 模型能力验证记录 Mapper（A3 §7.3）。凭据与探针原始答复不入库。 */
@Mapper
public interface PxAiModelCapabilityMapper {

    @Insert("INSERT INTO px_ai_model_capability(model_config_id, config_fingerprint, capability, "
            + "mode, status, error_code, schema_version, validated_at) "
            + "VALUES(#{modelConfigId}, #{configFingerprint}, #{capability}, #{mode}, #{status}, "
            + "#{errorCode}, #{schemaVersion}, #{validatedAt}) "
            + "ON DUPLICATE KEY UPDATE mode=VALUES(mode), status=VALUES(status), "
            + "error_code=VALUES(error_code), validated_at=VALUES(validated_at)")
    int upsert(@Param("modelConfigId") long modelConfigId,
               @Param("configFingerprint") String configFingerprint,
               @Param("capability") String capability,
               @Param("mode") String mode,
               @Param("status") String status,
               @Param("errorCode") String errorCode,
               @Param("schemaVersion") String schemaVersion,
               @Param("validatedAt") LocalDateTime validatedAt);

    @Select("SELECT capability, mode, status, error_code AS errorCode, "
            + "schema_version AS schemaVersion, validated_at AS validatedAt "
            + "FROM px_ai_model_capability "
            + "WHERE model_config_id = #{modelConfigId} AND config_fingerprint = #{configFingerprint}")
    List<Map<String, Object>> selectByModelAndFingerprint(@Param("modelConfigId") long modelConfigId,
                                                          @Param("configFingerprint") String configFingerprint);
}
