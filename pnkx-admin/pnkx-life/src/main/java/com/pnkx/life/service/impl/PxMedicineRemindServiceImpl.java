package com.pnkx.life.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.life.domain.po.PxLifeNotification;
import com.pnkx.life.domain.po.PxMedicine;
import com.pnkx.life.mapper.PxLifeNotificationMapper;
import com.pnkx.life.mapper.PxMedicineMapper;
import com.pnkx.life.service.IPxMedicineRemindService;
import com.pnkx.life.service.ReminderPushChannel;
import com.pnkx.system.domain.SysEmail;
import com.pnkx.system.service.ISysConfigService;
import com.pnkx.system.service.ISysEmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 家庭药箱-效期/低库存提醒Service实现
 * <p>
 * 独立于统一提醒引擎（lifeReminderTask 按提醒时刻逐条投递），效期是「按天分级」的扫描语义：
 * 每日聚合一次摘要投递，级别推进（d90→d30→d7→expired）才再次发送，低库存 7 天内不重复。
 * 渠道：邮件（SysEmailService）+ 通用 webhook（自动识别飞书/钉钉/通用格式）+ 站内通知（通知中心历史）。
 *
 * @author phy
 * @date 2026/12/03
 */
@Service
public class PxMedicineRemindServiceImpl implements IPxMedicineRemindService {

    private static final Logger log = LoggerFactory.getLogger(PxMedicineRemindServiceImpl.class);

    /** 低库存重复提醒间隔（毫秒）：7天 */
    private static final long LOW_STOCK_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000;

    @Resource
    private PxMedicineMapper pxMedicineMapper;
    @Resource
    private PxLifeNotificationMapper pxLifeNotificationMapper;
    @Resource
    private ISysConfigService sysConfigService;
    @Resource
    private ISysEmailService sysEmailService;

    /** 站内实时推送通道（pnkx-admin 实现，测试环境可能缺失） */
    @Autowired(required = false)
    @Qualifier("webSocketReminderPushChannel")
    private ReminderPushChannel pushChannel;

    @Override
    public Map<String, Object> scan() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Integer> levels = parseLevels();
        Date now = DateUtils.getNowDate();
        LocalDate today = LocalDate.now();

        List<PxMedicine> medicines = pxMedicineMapper.selectRemindList();
        List<String> lines = new ArrayList<>();
        int effectCount = 0;

        for (PxMedicine medicine : medicines) {
            if (medicine.getExpiryDate() == null) {
                continue;
            }
            LocalDate expiry = medicine.getExpiryDate().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            long daysLeft = ChronoUnit.DAYS.between(today, expiry);

            // 效期分级：级别比已记录的更紧迫才发
            String currentLevel = currentLevel(daysLeft, levels);
            if (currentLevel != null && isMoreUrgent(currentLevel, medicine.getRemindStage(), levels)) {
                lines.add(formatExpiryLine(medicine, daysLeft, currentLevel));
                pxMedicineMapper.updateRemindStage(medicine.getId(), currentLevel);
                effectCount++;
            }

            // 低库存：阈值触发 + 7天内不重复
            if (isLowStock(medicine) && isLowStockDue(medicine, now)) {
                lines.add(formatLowStockLine(medicine));
                pxMedicineMapper.updateLowStockLastTime(medicine.getId(), now);
                effectCount++;
            }
        }

        result.put("scanned", medicines.size());
        result.put("alerts", effectCount);
        if (lines.isEmpty()) {
            result.put("delivered", false);
            return result;
        }

        String title = "家庭药箱效期提醒";
        String digest = "家庭药箱有 " + lines.size() + " 条需要处理：\n" + String.join("\n", lines);
        boolean delivered = deliver(title, digest);
        result.put("delivered", delivered);
        log.info("【家庭药箱】扫描 {} 个药品，触发 {} 条提醒，投递={}", medicines.size(), effectCount, delivered);
        return result;
    }

    private List<Integer> parseLevels() {
        String config = sysConfigService.selectConfigByKey("sys.medicine.remind.level.days");
        if (StringUtils.isEmpty(config)) {
            config = "90,30,7";
        }
        List<Integer> levels = new ArrayList<>();
        for (String part : config.split(",")) {
            try {
                int days = Integer.parseInt(part.trim());
                if (days > 0) {
                    levels.add(days);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        // 升序：下标越小越紧迫
        levels.sort(Integer::compareTo);
        return levels;
    }

    /**
     * 当前应处的效期级别：expired / d{days}；距到期超出最大级别窗口返回 null（不提醒）
     */
    private String currentLevel(long daysLeft, List<Integer> levels) {
        if (daysLeft < 0) {
            return "expired";
        }
        for (Integer days : levels) {
            if (daysLeft <= days) {
                return "d" + days;
            }
        }
        return null;
    }

    /**
     * 级别序：expired=-1，d{最小}=0 依次递增；current 序号更小即更紧迫
     */
    private int levelRank(String level, List<Integer> levels) {
        if (level == null) {
            return Integer.MAX_VALUE;
        }
        if ("expired".equals(level)) {
            return -1;
        }
        for (int i = 0; i < levels.size(); i++) {
            if (("d" + levels.get(i)).equals(level)) {
                return i;
            }
        }
        return Integer.MAX_VALUE;
    }

    private boolean isMoreUrgent(String current, String stage, List<Integer> levels) {
        return levelRank(current, levels) < levelRank(stage, levels);
    }

    private boolean isLowStock(PxMedicine medicine) {
        return medicine.getLowStockThreshold() != null && medicine.getLowStockThreshold() > 0
                && medicine.getCurrentStock() != null && medicine.getCurrentStock() <= medicine.getLowStockThreshold();
    }

    private boolean isLowStockDue(PxMedicine medicine, Date now) {
        return medicine.getLowStockLastTime() == null
                || now.getTime() - medicine.getLowStockLastTime().getTime() >= LOW_STOCK_INTERVAL_MS;
    }

    private String formatExpiryLine(PxMedicine medicine, long daysLeft, String level) {
        String expiryText = medicine.getExpiryDate().toInstant().atZone(ZoneId.systemDefault()).toLocalDate().toString();
        if (daysLeft < 0) {
            return "· 【已过期】" + medicine.getName() + "（" + expiryText + " 到期，过期 " + (-daysLeft) + " 天）";
        }
        return "· 【临期】" + medicine.getName() + "（" + expiryText + " 到期，剩 " + daysLeft + " 天）";
    }

    private String formatLowStockLine(PxMedicine medicine) {
        return "· 【低库存】" + medicine.getName() + "（剩 " + medicine.getCurrentStock()
                + StringUtils.defaultIfBlank(medicine.getUnit(), "") + "，低于阈值 " + medicine.getLowStockThreshold() + "）";
    }

    /**
     * 三渠道投递聚合摘要，任一渠道失败不影响其他渠道
     */
    private boolean deliver(String title, String digest) {
        boolean anySent = false;
        try {
            anySent |= sendEmails(title, digest);
        } catch (Exception e) {
            log.error("【家庭药箱】邮件投递失败", e);
        }
        try {
            anySent |= sendWebhook(title, digest);
        } catch (Exception e) {
            log.error("【家庭药箱】webhook投递失败", e);
        }
        try {
            anySent |= sendInApp(title, digest);
        } catch (Exception e) {
            log.error("【家庭药箱】站内通知投递失败", e);
        }
        return anySent;
    }

    private boolean sendEmails(String title, String digest) {
        String configEmails = sysConfigService.selectConfigByKey("sys.medicine.notify.emails");
        List<String> emails = new ArrayList<>();
        if (StringUtils.isNotEmpty(configEmails)) {
            for (String email : configEmails.split(",")) {
                if (StringUtils.isNotEmpty(email.trim())) {
                    emails.add(email.trim());
                }
            }
        } else {
            emails = pxMedicineMapper.selectRemindEmails();
        }
        boolean sent = false;
        for (String email : emails) {
            try {
                SysEmail mail = new SysEmail();
                mail.setReceiverEmail(email);
                mail.setSubject(title);
                mail.setContent(buildEmailHtml(digest));
                sysEmailService.sendMail(mail);
                sent = true;
            } catch (Exception e) {
                log.error("【家庭药箱】发送提醒邮件失败 email={}", email, e);
            }
        }
        return sent;
    }

    private String buildEmailHtml(String digest) {
        StringBuilder html = new StringBuilder();
        html.append("<div style=\"font-family:-apple-system,'PingFang SC',sans-serif;max-width:560px\">")
                .append("<h2 style=\"color:#d03050\">💊 家庭药箱提醒</h2>")
                .append("<div style=\"white-space:pre-line;line-height:1.8;color:#333\">")
                .append(digest)
                .append("</div>")
                .append("<p style=\"color:#999;font-size:12px;margin-top:16px\">来自 PNKX 家庭药箱 · 本提醒按分级窗口推进，处理后不会自动重复</p>")
                .append("</div>");
        return html.toString();
    }

    /**
     * 通用 webhook：按 URL 特征识别飞书 / 钉钉 / 通用格式
     */
    private boolean sendWebhook(String title, String digest) {
        String url = sysConfigService.selectConfigByKey("sys.medicine.webhook.url");
        if (StringUtils.isEmpty(url)) {
            return false;
        }
        String text = title + "\n" + digest;
        JSONObject payload = new JSONObject();
        if (url.contains("oapi.dingtalk.com")) {
            payload.put("msgtype", "text");
            JSONObject content = new JSONObject();
            content.put("content", text);
            payload.put("text", content);
        } else if (url.contains("open.feishu.cn") || url.contains("feishu") || url.contains("larksuite")) {
            payload.put("msg_type", "text");
            JSONObject content = new JSONObject();
            content.put("text", text);
            payload.put("content", content);
        } else {
            payload.put("title", title);
            payload.put("content", digest);
            payload.put("text", text);
        }
        return postJson(url, payload.toJSONString());
    }

    private boolean postJson(String urlStr, String json) {
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(urlStr).openConnection();
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setDoOutput(true);
            try (OutputStream os = connection.getOutputStream()) {
                os.write(json.getBytes(StandardCharsets.UTF_8));
            }
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                log.warn("【家庭药箱】webhook响应码 {}", code);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.error("【家庭药箱】webhook请求失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 站内：给家庭群组成员写通知中心记录 + 在线者 WebSocket 实时推送
     */
    private boolean sendInApp(String title, String digest) {
        Date now = DateUtils.getNowDate();
        List<String> userIds = pxMedicineMapper.selectRemindUserIds();
        boolean sent = false;
        for (String userId : userIds) {
            PxLifeNotification notification = new PxLifeNotification();
            notification.setUserId(userId);
            notification.setChannel("medicine");
            notification.setSourceType("medicine");
            notification.setTitle(title);
            notification.setContent(digest);
            notification.setSendTime(now);
            notification.setStatus("0");
            notification.setCreateTime(now);
            pxLifeNotificationMapper.insertPxLifeNotification(notification);
            if (pushChannel != null) {
                try {
                    JSONObject payload = new JSONObject();
                    payload.put("type", "life_reminder");
                    payload.put("sourceType", "medicine");
                    payload.put("title", title);
                    payload.put("content", digest);
                    payload.put("sendTime", DateUtils.dateTimeNow());
                    pushChannel.pushWebSocket(userId, payload.toJSONString());
                } catch (Exception e) {
                    log.warn("【家庭药箱】WebSocket推送失败 userId={}", userId);
                }
            }
            sent = true;
        }
        return sent;
    }
}
