package com.pnkx.quartz.task;

import com.pnkx.life.service.IPxInventoryRemindService;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 家庭库存效期提醒定时任务。
 * <p>
 * 由 sys_job 表配置 invokeTarget = "inventoryExpiryTask.scan"（默认暂停，配置好提醒渠道后启用）。
 * 建议 cron：0 0 8 * * ?（每日 08:00）。分级窗口见 sys_config：sys.inventory.remind.level.days。
 * 飞书 webhook 与邮件收件人复用系统既有通知配置（sys.notify.feishu.* 开关 + 群组成员邮箱）。
 *
 * @author PHY
 */
@Component("inventoryExpiryTask")
public class InventoryExpiryTask {

    private static final Logger log = LoggerFactory.getLogger(InventoryExpiryTask.class);

    @Resource
    private IPxInventoryRemindService inventoryRemindService;

    /**
     * 扫描效期分级与低库存并投递摘要提醒。
     */
    public void scan() {
        long start = System.currentTimeMillis();
        try {
            var result = inventoryRemindService.scan();
            int alerts = result.get("alerts") == null ? 0 : Integer.parseInt(String.valueOf(result.get("alerts")));
            if (alerts > 0) {
                log.info("【家庭库存】效期扫描完成，触发 {} 条，耗时 {}ms", alerts, System.currentTimeMillis() - start);
            }
        } catch (Exception e) {
            log.error("【家庭库存】效期扫描异常", e);
        }
    }
}
