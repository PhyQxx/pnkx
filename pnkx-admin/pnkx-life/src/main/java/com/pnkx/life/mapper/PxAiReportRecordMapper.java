package com.pnkx.life.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 报告运行/订阅/投递 Mapper。唯一键 (owner_id, idempotency_key) 争抢生成任务；
 * 报告完成与 outbox/delivery 事件由服务层在同一事务内提交。
 */
@Mapper
public interface PxAiReportRecordMapper {

    @Select("SELECT id, run_id runId, owner_id ownerId, period, start_date startDate, end_date endDate, "
            + "compare_mode compareMode, report_type reportType, sections, request_version requestVersion, "
            + "schedule_id scheduleId, idempotency_key idempotencyKey, status, report_id reportId, "
            + "error_code errorCode, create_time createTime, end_time endTime "
            + "FROM px_ai_report_run WHERE owner_id = #{ownerId} AND idempotency_key = #{idempotencyKey}")
    Map<String, Object> selectByIdempotencyKey(@Param("ownerId") long ownerId,
                                               @Param("idempotencyKey") String idempotencyKey);

    @Select("SELECT id, run_id runId, owner_id ownerId, period, start_date startDate, end_date endDate, "
            + "compare_mode compareMode, report_type reportType, sections, request_version requestVersion, "
            + "schedule_id scheduleId, idempotency_key idempotencyKey, status, report_id reportId, "
            + "error_code errorCode, create_time createTime, end_time endTime "
            + "FROM px_ai_report_run WHERE id = #{id}")
    Map<String, Object> selectById(@Param("id") long id);

    @Insert("INSERT INTO px_ai_report_run(run_id, owner_id, period, start_date, end_date, compare_mode, "
            + "report_type, sections, request_version, schedule_id, idempotency_key, status) VALUES("
            + "#{runId}, #{ownerId}, #{period}, #{startDate}, #{endDate}, #{compareMode}, #{reportType}, "
            + "#{sections}, #{requestVersion}, #{scheduleId}, #{idempotencyKey}, 'running')")
    int insertRun(@Param("runId") Long runId, @Param("ownerId") long ownerId, @Param("period") String period,
                  @Param("startDate") String startDate, @Param("endDate") String endDate,
                  @Param("compareMode") String compareMode, @Param("reportType") String reportType,
                  @Param("sections") String sections, @Param("requestVersion") String requestVersion,
                  @Param("scheduleId") String scheduleId, @Param("idempotencyKey") String idempotencyKey);

    @Update("UPDATE px_ai_report_run SET status = 'failed', error_code = #{errorCode}, end_time = NOW(3) "
            + "WHERE id = #{id} AND status = 'running'")
    int markRunFailed(@Param("id") long id, @Param("errorCode") String errorCode);

    @Update("UPDATE px_ai_report_run SET status = 'cancelled', error_code = 'CANCELLED', end_time = NOW(3) "
            + "WHERE id = #{id} AND status = 'running'")
    int markRunCancelled(@Param("id") long id);

    @Update("UPDATE px_ai_report_run SET status = #{status}, report_id = #{reportId}, end_time = NOW(3) "
            + "WHERE id = #{id} AND status = 'running'")
    int markRunFinished(@Param("id") long id, @Param("status") String status,
                        @Param("reportId") Long reportId);

    /** 失败/取消后的重试：重置为 running 并改绑新 run，同 idempotency_key 不新增行。 */
    @Update("UPDATE px_ai_report_run SET status = 'running', error_code = NULL, report_id = NULL, "
            + "run_id = #{runId}, end_time = NULL WHERE id = #{id} AND status IN ('failed', 'cancelled')")
    int restartRun(@Param("id") long id, @Param("runId") Long runId);

    @Select("SELECT id, run_id runId, owner_id ownerId, period, start_date startDate, end_date endDate, "
            + "compare_mode compareMode, report_type reportType, sections, request_version requestVersion, "
            + "schedule_id scheduleId, idempotency_key idempotencyKey, status, report_id reportId, "
            + "error_code errorCode, create_time createTime, end_time endTime "
            + "FROM px_ai_report_run WHERE run_id = #{runId} ORDER BY id DESC LIMIT 1")
    Map<String, Object> selectByRunId(@Param("runId") long runId);

    /** 订阅：只有显式启用的行才参与任务调度；停订后不继续生成或发送。 */
    @Select("SELECT id, owner_id ownerId, enabled, period, report_type reportType, delivery_enabled deliveryEnabled, "
            + "allowed_domains allowedDomains, revision, next_run_date nextRunDate "
            + "FROM px_ai_report_subscription WHERE owner_id = #{ownerId}")
    Map<String, Object> selectSubscription(@Param("ownerId") long ownerId);

    @Insert("INSERT IGNORE INTO px_ai_report_subscription(owner_id, enabled, period, report_type, "
            + "delivery_enabled, revision) VALUES(#{ownerId}, 0, 'week', 'summary', 0, 0)")
    int ensureSubscription(@Param("ownerId") long ownerId);

    @Update("UPDATE px_ai_report_subscription SET enabled = #{enabled}, period = #{period}, "
            + "report_type = #{reportType}, delivery_enabled = #{deliveryEnabled}, revision = revision + 1 "
            + "WHERE owner_id = #{ownerId} AND revision = #{revision}")
    int updateSubscription(@Param("ownerId") long ownerId, @Param("enabled") boolean enabled,
                           @Param("period") String period, @Param("reportType") String reportType,
                           @Param("deliveryEnabled") boolean deliveryEnabled, @Param("revision") long revision);

    /** 投递记录：报告完成后登记；实际发送在事务外。 */
    @Insert("INSERT IGNORE INTO px_ai_report_delivery(report_id, channel, recipient_ref) VALUES("
            + "#{reportId}, #{channel}, #{recipientRef})")
    int insertDelivery(@Param("reportId") long reportId, @Param("channel") String channel,
                       @Param("recipientRef") String recipientRef);

    @Update("UPDATE px_ai_report_delivery SET status = #{status}, attempts = attempts + 1, "
            + "last_error = #{lastError}, update_time = NOW(3) "
            + "WHERE id = #{id} AND (lease_until IS NULL OR lease_until < #{now})")
    int markDelivery(@Param("id") long id, @Param("status") String status,
                     @Param("lastError") String lastError, @Param("now") LocalDateTime now);

    @Select("SELECT id, report_id reportId, channel, recipient_ref recipientRef, status, attempts "
            + "FROM px_ai_report_delivery WHERE report_id = #{reportId} AND channel = #{channel} "
            + "AND recipient_ref = #{recipientRef}")
    Map<String, Object> selectDelivery(@Param("reportId") long reportId, @Param("channel") String channel,
                                       @Param("recipientRef") String recipientRef);
}
