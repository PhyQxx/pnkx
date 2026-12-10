package com.pnkx.quartz.task;

import com.pnkx.ai.mapper.PxAiRunMapper;
import com.pnkx.ai.mapper.PxAiRunSpanMapper;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * AI 运行记录清理：通用 run 与 span 默认保留 30 天，分批删除。
 * 由 sys_job 手动配置调用（invokeTarget = aiRunCleanupTask.clean），不自动注册。
 * 同时把超过墙上截止时间仍为 running 的僵尸行收尾为 failed。
 *
 * @author PHY
 * @date 2026/12/10
 */
@Component("aiRunCleanupTask")
public class AiRunCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(AiRunCleanupTask.class);

    private static final int RETENTION_DAYS = 30;
    private static final int BATCH_SIZE = 500;

    @Resource
    private PxAiRunMapper runMapper;

    @Resource
    private PxAiRunSpanMapper spanMapper;

    /** invokeTarget: aiRunCleanupTask.clean */
    public void clean() {
        LocalDateTime cutoff = LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(System.currentTimeMillis() - RETENTION_DAYS * 24L * 3600 * 1000),
                ZoneOffset.UTC);
        try {
            int expired = runMapper.failExpired(LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(System.currentTimeMillis()), ZoneOffset.UTC));
            int runDeleted = 0;
            int spanDeleted = 0;
            int batch;
            while ((batch = runMapper.deleteOlderThan(cutoff, BATCH_SIZE)) > 0) {
                runDeleted += batch;
                if (batch < BATCH_SIZE) break;
            }
            while ((batch = spanMapper.deleteOlderThan(cutoff, BATCH_SIZE)) > 0) {
                spanDeleted += batch;
                if (batch < BATCH_SIZE) break;
            }
            log.info("【AI运行清理】过期收尾 {} 行；run 删除 {} 行，span 删除 {} 行（保留 {} 天）",
                    expired, runDeleted, spanDeleted, RETENTION_DAYS);
        } catch (Exception e) {
            log.warn("【AI运行清理】执行失败: {}", e.getMessage());
        }
    }
}
