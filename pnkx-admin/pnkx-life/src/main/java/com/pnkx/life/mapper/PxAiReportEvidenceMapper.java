package com.pnkx.life.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** 报告证据清单持久化；回看时据此再次校验引用权限。 */
@Mapper
public interface PxAiReportEvidenceMapper {

    @Insert("INSERT INTO px_ai_report_evidence(report_id, evidence_id, metric_key, metric_value, "
            + "display_unit, source_type, source_ref, range_start, range_end) VALUES(#{reportId}, "
            + "#{evidenceId}, #{metricKey}, #{metricValue}, #{displayUnit}, #{sourceType}, #{sourceRef}, "
            + "#{rangeStart}, #{rangeEnd})")
    int insert(@Param("reportId") long reportId, @Param("evidenceId") String evidenceId,
               @Param("metricKey") String metricKey, @Param("metricValue") String metricValue,
               @Param("displayUnit") String displayUnit, @Param("sourceType") String sourceType,
               @Param("sourceRef") String sourceRef, @Param("rangeStart") String rangeStart,
               @Param("rangeEnd") String rangeEnd);

    @Select("SELECT id, report_id reportId, evidence_id evidenceId, metric_key metricKey, "
            + "metric_value metricValue, display_unit displayUnit, source_type sourceType, "
            + "source_ref sourceRef, range_start rangeStart, range_end rangeEnd, create_time createTime "
            + "FROM px_ai_report_evidence WHERE report_id = #{reportId} ORDER BY id")
    List<Map<String, Object>> selectByReportId(@Param("reportId") long reportId);
}
