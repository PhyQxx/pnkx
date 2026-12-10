package com.pnkx.ai.mapper;

import com.pnkx.ai.domain.po.PxAiRunSpan;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

/** 运行子步骤 Mapper；写入失败只影响可观测性，不中断业务运行本身。 */
@Mapper
public interface PxAiRunSpanMapper {

    @Insert("INSERT INTO px_ai_run_span(run_id, span_id, parent_span_id, kind, safe_name, status, "
            + "duration_ms, input_tokens, output_tokens, usage_source, create_time) "
            + "VALUES(#{runId}, #{spanId}, #{parentSpanId}, #{kind}, #{safeName}, #{status}, "
            + "#{durationMs}, #{inputTokens}, #{outputTokens}, #{usageSource}, NOW(3))")
    int insert(PxAiRunSpan span);

    @Delete("DELETE FROM px_ai_run_span WHERE create_time < #{cutoff} LIMIT #{batchSize}")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff, @Param("batchSize") int batchSize);
}
