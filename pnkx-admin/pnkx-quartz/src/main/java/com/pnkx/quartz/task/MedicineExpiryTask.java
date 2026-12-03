package com.pnkx.quartz.task;

import com.pnkx.life.service.IPxMedicineRemindService;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 家庭药箱效期提醒定时任务。
 * <p>
 * 由 sys_job 表配置 invokeTarget = "medicineExpiryTask.scan"（默认暂停，配置好提醒渠道后启用）。
 * 建议 cron：0 0 8 * * ?（每日 08:00）。分级窗口与重复间隔见 sys_config：
 * sys.medicine.remind.level.days / sys.medicine.webhook.url / sys.medicine.notify.emails。
 *
 * @author PHY
 * @date 2026/12/03
 */
@Component("medicineExpiryTask")
public class MedicineExpiryTask {

    private static final Logger log = LoggerFactory.getLogger(MedicineExpiryTask.class);

    @Resource
    private IPxMedicineRemindService medicineRemindService;

    /**
     * 扫描效期分级与低库存并投递摘要提醒。
     */
    public void scan() {
        long start = System.currentTimeMillis();
        try {
            var result = medicineRemindService.scan();
            int alerts = result.get("alerts") == null ? 0 : Integer.parseInt(String.valueOf(result.get("alerts")));
            if (alerts > 0) {
                log.info("【家庭药箱】效期扫描完成，触发 {} 条，耗时 {}ms", alerts, System.currentTimeMillis() - start);
            }
        } catch (Exception e) {
            log.error("【家庭药箱】效期扫描异常", e);
        }
    }
}
