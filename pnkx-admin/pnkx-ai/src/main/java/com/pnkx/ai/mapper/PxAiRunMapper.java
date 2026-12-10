package com.pnkx.ai.mapper;

import com.pnkx.ai.domain.po.PxAiRun;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 通用运行记录 Mapper。request_key 为固定长度 SHA-256，唯一键 (actor_key, channel, request_key)
 * 承担同请求去重；input_hash 冲突由服务层判定。
 */
@Mapper
public interface PxAiRunMapper {

    @Insert("INSERT INTO px_ai_run(actor_key, owner_id, channel, request_key, input_hash, profile, "
            + "session_id, turn_id, status, config_version, prompt_version, schema_version, model_id, "
            + "deadline_at, create_time) VALUES(#{actorKey}, #{ownerId}, #{channel}, #{requestKey}, "
            + "#{inputHash}, #{profile}, #{sessionId}, #{turnId}, #{status}, #{configVersion}, "
            + "#{promptVersion}, #{schemaVersion}, #{modelId}, #{deadlineAt}, NOW(3))")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(PxAiRun run);

    @Select("SELECT id, actor_key actorKey, owner_id ownerId, channel, request_key requestKey, "
            + "input_hash inputHash, profile, session_id sessionId, turn_id turnId, status, "
            + "config_version configVersion, prompt_version promptVersion, schema_version schemaVersion, "
            + "model_id modelId, deadline_at deadlineAt, payload_ref payloadRef, result_ref resultRef, "
            + "error_code errorCode, input_tokens inputTokens, output_tokens outputTokens, "
            + "usage_source usageSource, create_time createTime, end_time endTime "
            + "FROM px_ai_run WHERE actor_key = #{actorKey} AND channel = #{channel} AND request_key = #{requestKey}")
    PxAiRun selectByDedupKey(@Param("actorKey") String actorKey, @Param("channel") String channel,
                             @Param("requestKey") String requestKey);

    @Select("SELECT id, actor_key actorKey, owner_id ownerId, channel, request_key requestKey, "
            + "input_hash inputHash, profile, session_id sessionId, turn_id turnId, status, "
            + "model_id modelId, deadline_at deadlineAt, payload_ref payloadRef, result_ref resultRef, "
            + "error_code errorCode, input_tokens inputTokens, output_tokens outputTokens, "
            + "usage_source usageSource, create_time createTime, end_time endTime "
            + "FROM px_ai_run WHERE id = #{id}")
    PxAiRun selectById(@Param("id") Long id);

    @Update("UPDATE px_ai_run SET status = #{status}, error_code = #{errorCode}, "
            + "input_tokens = #{inputTokens}, output_tokens = #{outputTokens}, usage_source = #{usageSource}, "
            + "result_ref = #{resultRef}, end_time = NOW(3) WHERE id = #{id} AND status IN ('queued', 'running')")
    int complete(PxAiRun run);

    @Update("UPDATE px_ai_run SET heartbeat = NOW(3) WHERE id = #{id} AND status = 'running'")
    int heartbeat(@Param("id") Long id);

    @Update("UPDATE px_ai_run SET status = 'cancelled', error_code = #{errorCode}, end_time = NOW(3) "
            + "WHERE id = #{id} AND status IN ('queued', 'running')")
    int markCancelled(@Param("id") Long id, @Param("errorCode") String errorCode);

    /** 租约到期或僵尸 running 行由小时任务收尾；跨实例恢复由持有方按 deadline_at 重建预算。 */
    @Update("UPDATE px_ai_run SET status = 'failed', error_code = 'LEASE_EXPIRED', end_time = NOW(3) "
            + "WHERE status = 'running' AND deadline_at < #{cutoff}")
    int failExpired(@Param("cutoff") LocalDateTime cutoff);

    @Delete("DELETE FROM px_ai_run WHERE create_time < #{cutoff} LIMIT #{batchSize}")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff, @Param("batchSize") int batchSize);
}
