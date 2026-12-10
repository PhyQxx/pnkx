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

    @Select("SELECT id, actor_key AS actorKey, owner_id AS ownerId, channel, request_key AS requestKey, "
            + "input_hash AS inputHash, profile, session_id AS sessionId, turn_id AS turnId, status, "
            + "config_version AS configVersion, prompt_version AS promptVersion, "
            + "schema_version AS schemaVersion, model_id AS modelId, deadline_at AS deadlineAt, "
            + "payload_ref AS payloadRef, result_ref AS resultRef, error_code AS errorCode, "
            + "input_tokens AS inputTokens, output_tokens AS outputTokens, usage_source AS usageSource, "
            + "create_time AS createTime, end_time AS endTime "
            + "FROM px_ai_run WHERE actor_key = #{actorKey} AND channel = #{channel} AND request_key = #{requestKey}")
    PxAiRun selectByDedupKey(@Param("actorKey") String actorKey, @Param("channel") String channel,
                             @Param("requestKey") String requestKey);

    @Select("SELECT id, actor_key AS actorKey, owner_id AS ownerId, channel, request_key AS requestKey, "
            + "input_hash AS inputHash, profile, session_id AS sessionId, turn_id AS turnId, status, "
            + "model_id AS modelId, deadline_at AS deadlineAt, payload_ref AS payloadRef, "
            + "result_ref AS resultRef, error_code AS errorCode, input_tokens AS inputTokens, "
            + "output_tokens AS outputTokens, usage_source AS usageSource, "
            + "create_time AS createTime, end_time AS endTime "
            + "FROM px_ai_run WHERE id = #{id}")
    PxAiRun selectById(@Param("id") Long id);

    @Update("UPDATE px_ai_run SET status = #{status}, error_code = #{errorCode}, "
            + "input_tokens = #{inputTokens}, output_tokens = #{outputTokens}, "
            + "usage_source = #{usageSource}, result_ref = #{resultRef}, end_time = NOW(3) "
            + "WHERE id = #{id} AND status IN ('queued', 'running')")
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
