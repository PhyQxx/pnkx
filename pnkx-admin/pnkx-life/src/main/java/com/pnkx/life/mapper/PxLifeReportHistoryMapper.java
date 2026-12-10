package com.pnkx.life.mapper;

import com.pnkx.life.domain.po.PxLifeReportHistory;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface PxLifeReportHistoryMapper {
    @Insert("INSERT INTO px_life_report_history(user_id, period, report_type, source, content, create_time) "
            + "VALUES(#{userId}, #{period}, #{reportType}, #{source}, #{content}, NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(PxLifeReportHistory history);

    /** 新路径专用：携带 run/schema/证据清单一次写入；run_id 唯一，保证同运行只落库一次。 */
    @Insert("INSERT INTO px_life_report_history(user_id, period, report_type, source, content, run_id, "
            + "schema_version, evidence_manifest, create_time) VALUES(#{userId}, #{period}, #{reportType}, "
            + "#{source}, #{content}, #{runId}, #{schemaVersion}, #{evidenceManifest}, NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertWithRun(PxLifeReportHistory history);

    @Select("SELECT id, user_id userId, period, report_type reportType, source, content, create_time createTime "
            + "FROM px_life_report_history WHERE user_id = #{userId} ORDER BY create_time DESC LIMIT #{limit}")
    List<PxLifeReportHistory> selectRecent(@Param("userId") String userId, @Param("limit") int limit);

    @Select("SELECT id, user_id userId, period, report_type reportType, source, content, run_id runId, "
            + "schema_version schemaVersion, evidence_manifest evidenceManifest, create_time createTime "
            + "FROM px_life_report_history WHERE id = #{id}")
    PxLifeReportHistory selectById(@Param("id") long id);

    @Select("SELECT id, user_id userId, period, report_type reportType, source, content, run_id runId, "
            + "schema_version schemaVersion, evidence_manifest evidenceManifest, create_time createTime "
            + "FROM px_life_report_history WHERE run_id = #{runId}")
    PxLifeReportHistory selectByRunId(@Param("runId") long runId);
}
