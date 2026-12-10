package com.pnkx.life.service.report;

import java.util.List;

/**
 * 统一报告生成入口契约（life 模块持有，admin 提供实现）。
 * 三个报告入口（HTTP 页面、聊天意图、定时任务）共用同一实现，保证同条件同口径、
 * 只落库一次；失败或取消只保存 run 状态，不保存半份成功历史。
 */
public interface ReportGenerationPort {

    /** 异步启动一次运行（HTTP /runs）；立即返回运行句柄。 */
    Handle start(ReportRequest request);

    /** 同步生成（聊天意图与定时任务）；报告生成完整且校验通过后才返回。 */
    ReportResult generate(ReportRequest request);

    /** 本人运行状态查询；跨用户返回一致的不可用错误。 */
    Handle status(long requesterUserId, long runId);

    /** 仅本人请求取消，幂等；不是业务回滚。 */
    boolean cancel(long requesterUserId, long runId);

    /** 报告追问：校验归属并重新授权证据后进入 report Profile。 */
    String followUp(long requesterUserId, long reportId, String requestId, String sessionId, String question);

    /** 追问前重新校验报告归属与证据有效性。 */
    ReportDocument loadReport(long requesterUserId, long reportId);

    /** 报告生成请求。owner 一律来自服务端身份，不从请求体取。 */
    record ReportRequest(
            long ownerUserId,
            String requestId,
            String period,
            String reportType,
            LocalDateParam startDate,
            LocalDateParam endDate,
            String compareMode,
            List<String> sections,
            String channel,
            String scheduleId) {

        public ReportRequest {
            if (ownerUserId <= 0) throw new IllegalArgumentException("报告缺少 owner");
            if (requestId == null || requestId.isBlank() || requestId.length() > 64) {
                throw new IllegalArgumentException("报告缺少请求编号");
            }
            period = period == null || period.isBlank() ? "week" : period;
            reportType = reportType == null || reportType.isBlank() ? "summary" : reportType;
            channel = channel == null || channel.isBlank() ? "report" : channel;
        }
    }

    /** 可选字符串日期；空为未提供，非空必须是 ISO yyyy-MM-dd。 */
    record LocalDateParam(String value) {
        public static LocalDateParam of(String value) { return new LocalDateParam(value); }

        public java.time.LocalDate resolve() {
            if (value == null || value.isBlank()) return null;
            return java.time.LocalDate.parse(value);
        }
    }

    /** 运行句柄/状态。 */
    record Handle(long runId, String status, Long reportId, String errorCode) {
        public static final String RUNNING = "running";
        public static final String SUCCEEDED = "succeeded";
        public static final String FAILED = "failed";
        public static final String CANCELLED = "cancelled";
    }
}
