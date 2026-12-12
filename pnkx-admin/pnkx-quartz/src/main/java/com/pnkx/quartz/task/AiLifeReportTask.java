package com.pnkx.quartz.task;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.core.domain.entity.SysUser;
import com.pnkx.common.utils.MarkdownUtils;
import com.pnkx.life.mapper.PxAiReportRecordMapper;
import com.pnkx.life.service.AiLifeReportDataService;
import com.pnkx.life.domain.po.PxLifeReportHistory;
import com.pnkx.life.mapper.PxLifeReportHistoryMapper;
import com.pnkx.life.service.report.ReportDocument;
import com.pnkx.life.service.report.ReportGenerationPort;
import com.pnkx.life.service.report.ReportResult;
import com.pnkx.system.domain.SysEmail;
import com.pnkx.system.mapper.SysUserMapper;
import com.pnkx.system.service.ISysEmailService;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * AI 生活报告定时任务。
 * <p>
 * 由 sys_job 表配置 invokeTarget = "aiLifeReportTask.generate" + cron 表达式调用。
 * 建议 cron 每周一早上 9 点执行：0 0 9 ? * MON
 * <p>
 * 旧路径（默认）：固定目标用户聚合本周数据 → 单次调用模型 → 保存历史并发邮件，行为与
 * 升级前一致。新路径：仅当用户订阅显式启用时经统一报告 Port 生成（Port 自身校验能力开关
 * 与幂等），投递按订阅设置执行；任务默认不实发。
 *
 * @author PHY
 * @date 2026/08/04
 */
@Component("aiLifeReportTask")
public class AiLifeReportTask {

    private static final Logger log = LoggerFactory.getLogger(AiLifeReportTask.class);

    /**
     * 报告接收人（博主本人）。系统为单用户博客，固定取 admin。
     * 如需支持多用户，可改为遍历用户列表或读取 sys.life.report.target.user 配置。
     */
    private static final Long TARGET_USER_ID = 1L;

    private static final String PERIOD = "week";
    private static final String REPORT_TYPE = "summary";

    @Resource
    private AiLifeReportDataService lifeReportDataService;

    @Resource
    private AiClient aiClient;

    @Resource
    private ISysEmailService sysEmailService;

    @Resource
    private SysUserMapper userMapper;

    @Resource
    private PxAiReportRecordMapper reportRecords;

    @Resource
    private PxLifeReportHistoryMapper historyMapper;

    @Resource
    private ReportGenerationPort reportGenerationPort;

    /**
     * 生成本周生活报告并发送邮件。
     * <p>
     * invokeTarget: aiLifeReportTask.generate
     */
    public void generate() {
        long start = System.currentTimeMillis();
        log.info("【AI生活报告】开始生成本周报告，userId={}", TARGET_USER_ID);
        try {
            // 新路径：仅显式订阅生效；Port 未开放或生成失败时回退旧路径。
            if (tryGenerateViaSubscription()) {
                log.info("【AI生活报告】订阅路径完成，耗时 {}ms", System.currentTimeMillis() - start);
                return;
            }
            generateLegacy(start);
        } catch (Exception e) {
            log.error("【AI生活报告】生成异常", e);
        }
    }

    /** 订阅路径：显式启用 + Port 开放才执行；发送前重验订阅与地址归属。 */
    private boolean tryGenerateViaSubscription() {
        Map<String, Object> subscription;
        try {
            subscription = reportRecords.selectSubscription(TARGET_USER_ID);
        } catch (Exception e) {
            return false;
        }
        if (subscription == null || !truth(subscription.get("enabled"))) return false;
        try {
            ReportResult result = reportGenerationPort.generate(new ReportGenerationPort.ReportRequest(
                    TARGET_USER_ID,
                    java.util.UUID.randomUUID().toString(),
                    valueOf(subscription.get("period"), PERIOD),
                    valueOf(subscription.get("reportType"), REPORT_TYPE),
                    null, null, "none", null,
                    "schedule",
                    "aiLifeReportTask"));
            if (!ReportGenerationPort.Handle.SUCCEEDED.equals(result.getStatus())
                    || result.getDocument() == null) {
                log.warn("【AI生活报告】订阅路径未完成: {}", result.getErrorCode());
                return false;
            }
            // 发送前重验：订阅仍启用且用户显式开启投递才外发；生成成功不等于发送成功。
            Map<String, Object> latest = reportRecords.selectSubscription(TARGET_USER_ID);
            if (latest == null || !truth(latest.get("enabled")) || !truth(latest.get("deliveryEnabled"))) {
                log.info("【AI生活报告】订阅已关闭或未开启投递，跳过邮件发送");
                return true;
            }
            try {
                sendReportEmail(result.getDocument().getRenderedMarkdown(),
                        LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE));
            } catch (Exception sendError) {
                // 报告已生成并保存；发送失败只重试投递，不重新生成报告。
                log.warn("【AI生活报告】报告邮件发送失败，可稍后重试投递: {}", sendError.getMessage());
            }
            return true;
        } catch (Exception e) {
            log.warn("【AI生活报告】订阅路径未启用或失败，回退旧路径: {}", e.getMessage());
            return false;
        }
    }

    /** 旧路径：保持升级前行为不变（含关闭回退）。 */
    private void generateLegacy(long start) {
        // 1. 聚合本周数据
        JSONObject reportData = lifeReportDataService.buildReportData(
                TARGET_USER_ID.toString(), PERIOD, REPORT_TYPE);

        // 2. AI 生成 Markdown 报告
        //    prompt 末尾加生成时间，避免 AiClient 同步方法 1 小时 redis 缓存导致重复触发返回旧报告
        String generateTime = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
        String promptText = "你是一个生活分析专家。根据以下用户周度数据，生成一份生活报告。\n"
                + "数据：" + reportData.toJSONString() + "\n\n"
                + "报告要求：\n"
                + "1. 消费总览与建议\n"
                + "2. 心情与日记关键词\n"
                + "3. 待办完成情况\n"
                + "4. 下期建议\n"
                + "请用 Markdown 格式输出，突出重点。\n"
                + "（生成时间：" + generateTime + "）";

        JSONObject aiResult = aiClient.chat("你是一个专业的生活助理和数据分析师。", promptText);
        if (aiResult == null || aiResult.getString("content") == null) {
            log.warn("【AI生活报告】AI 返回为空，跳过发送");
            return;
        }
        String reportMarkdown = aiResult.getString("content");

        PxLifeReportHistory history = new PxLifeReportHistory();
        history.setUserId(TARGET_USER_ID.toString());
        history.setPeriod(PERIOD);
        history.setReportType(REPORT_TYPE);
        history.setSource("scheduled");
        history.setContent(reportMarkdown);
        lifeReportDataService.saveReportHistory(history);

        // 3. 邮件推送
        try {
            sendReportEmail(reportMarkdown, generateTime);
        } catch (Exception sendError) {
            log.error("【AI生活报告】邮件推送失败: {}", sendError.getMessage());
        }

        log.info("【AI生活报告】生成并发送完成，耗时 {}ms", System.currentTimeMillis() - start);
    }

    /**
     * 发送报告邮件
     */
    private void sendReportEmail(String reportMarkdown, String dateLabel) throws Exception {
        SysUser user = userMapper.selectUserById(TARGET_USER_ID);
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            log.warn("【AI生活报告】用户 {} 未配置邮箱，跳过邮件推送", TARGET_USER_ID);
            return;
        }

        SysEmail email = new SysEmail();
        email.setReceiverEmail(user.getEmail());
        email.setSubject("【Pei你看雪】本周生活报告 " + dateLabel);
        // 邮件正文必须转 HTML：邮件客户端不渲染 Markdown，### ** 等标记会原样显示
        email.setContent(MarkdownUtils.toEmailHtml(reportMarkdown, "本周生活报告 " + dateLabel));
        sysEmailService.sendMail(email);
        log.info("【AI生活报告】已发送至 {}", user.getEmail());
    }

    private static String valueOf(Object value, String fallback) {
        return value == null || String.valueOf(value).isBlank() ? fallback : String.valueOf(value);
    }

    private static boolean truth(Object value) {
        return Boolean.TRUE.equals(value) || (value instanceof Number number && number.intValue() != 0);
    }
}
