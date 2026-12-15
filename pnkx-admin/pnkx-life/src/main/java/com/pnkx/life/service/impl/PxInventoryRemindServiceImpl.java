package com.pnkx.life.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.domain.po.PxLifeNotification;
import com.pnkx.life.mapper.PxInventoryItemMapper;
import com.pnkx.life.mapper.PxLifeNotificationMapper;
import com.pnkx.life.service.IPxInventoryRemindService;
import com.pnkx.life.service.ReminderPushChannel;
import com.pnkx.life.service.WebPushReminderEvent;
import com.pnkx.system.domain.SysEmail;
import com.pnkx.system.service.ISysConfigService;
import com.pnkx.system.service.ISysEmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 家庭库存-效期/低库存提醒Service实现
 * <p>
 * 同构家庭药箱提醒（PxMedicineRemindServiceImpl）：独立于统一提醒引擎，效期是「按天分级」的扫描语义。
 * 每日聚合一次摘要投递，级别推进（d90→d30→d7→expired）才再次发送，低库存 7 天内不重复。
 * 渠道：邮件（SysEmailService，飞书推送由其内置 sys.notify.feishu.* 开关完成）+ 站内通知，
 * 收件人复用家庭群组成员的 sys_user.email，不单独维护提醒配置。
 *
 * @author PHY
 */
@Service
public class PxInventoryRemindServiceImpl implements IPxInventoryRemindService {

    private static final Logger log = LoggerFactory.getLogger(PxInventoryRemindServiceImpl.class);

    /** 效期分级阈值配置键 */
    static final String CONFIG_KEY = "sys.inventory.remind.level.days";
    static final String DEFAULT_LEVELS = "90,30,7";
    static final String CHANNEL = "inventory";

    /** 低库存重复提醒间隔（毫秒）：7天 */
    private static final long LOW_STOCK_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000;

    @Resource
    private PxInventoryItemMapper pxInventoryItemMapper;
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

    @Autowired(required = false)
    private ApplicationEventPublisher events;

    @Override
    public Map<String, Object> scan() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Integer> levels = parseLevels();
        Date now = DateUtils.getNowDate();
        LocalDate today = LocalDate.now();

        List<PxInventoryItem> items = pxInventoryItemMapper.selectRemindList();
        List<String> lines = new ArrayList<>();
        int effectCount = 0;

        for (PxInventoryItem item : items) {
            // 阈值留空即关闭效期提醒（低库存仍照常）
            if (item.getExpiryDate() != null && !levels.isEmpty()) {
                long daysLeft = ChronoUnit.DAYS.between(today, localDate(item.getExpiryDate()));
                // 效期分级：级别比已记录的更紧迫才发
                String currentLevel = currentLevel(daysLeft, levels);
                if (currentLevel != null && isMoreUrgent(currentLevel, item.getRemindStage(), levels)) {
                    lines.add(formatExpiryLine(item, daysLeft, currentLevel));
                    pxInventoryItemMapper.updateRemindStage(item.getId(), currentLevel);
                    effectCount++;
                }
            }

            // 低库存：阈值触发 + 7天内不重复
            if (isLowStock(item) && isLowStockDue(item, now)) {
                lines.add(formatLowStockLine(item));
                pxInventoryItemMapper.updateLowStockLastTime(item.getId(), now);
                effectCount++;
            }
        }

        result.put("scanned", items.size());
        result.put("alerts", effectCount);
        if (lines.isEmpty()) {
            result.put("delivered", false);
            return result;
        }

        String title = "家庭库存提醒";
        String digest = "家庭库存有 " + lines.size() + " 条需要处理：\n" + String.join("\n", lines);
        boolean delivered = deliver(title, digest);
        result.put("delivered", delivered);
        log.info("【家庭库存】扫描 {} 个库存项，触发 {} 条提醒，投递={}", items.size(), effectCount, delivered);
        return result;
    }

    /** 阈值配置：逗号分隔的天数，升序（下标越小越紧迫）；留空关闭效期提醒 */
    static List<Integer> parseLevels(String config) {
        List<Integer> levels = new ArrayList<>();
        for (String part : (config == null ? DEFAULT_LEVELS : config).split(",")) {
            try {
                int days = Integer.parseInt(part.trim());
                if (days > 0) {
                    levels.add(days);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        levels.sort(Integer::compareTo);
        return levels;
    }

    /**
     * 当前应处的效期级别：expired / d{days}；距到期超出最大级别窗口返回 null（不提醒）
     */
    static String currentLevel(long daysLeft, List<Integer> levels) {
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
    static int levelRank(String level, List<Integer> levels) {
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

    static boolean isMoreUrgent(String current, String stage, List<Integer> levels) {
        return levelRank(current, levels) < levelRank(stage, levels);
    }

    static boolean isLowStock(PxInventoryItem item) {
        return item.getLowStockThreshold() != null && item.getLowStockThreshold().signum() > 0
                && item.getCurrentStock() != null && item.getCurrentStock().compareTo(item.getLowStockThreshold()) <= 0;
    }

    private static boolean isLowStockDue(PxInventoryItem item, Date now) {
        return item.getLowStockLastTime() == null
                || now.getTime() - item.getLowStockLastTime().getTime() >= LOW_STOCK_INTERVAL_MS;
    }

    private static String formatExpiryLine(PxInventoryItem item, long daysLeft, String level) {
        String expiryText = localDate(item.getExpiryDate()).toString();
        String stock = stockText(item);
        if (daysLeft < 0) {
            return "· 【已过期】" + item.getName() + "（" + expiryText + " 到期，过期 " + (-daysLeft) + " 天，剩余 " + stock + "）";
        }
        return "· 【临期】" + item.getName() + "（" + expiryText + " 到期，剩 " + daysLeft + " 天，剩余 " + stock + "）";
    }

    private static String formatLowStockLine(PxInventoryItem item) {
        return "· 【低库存】" + item.getName() + "（剩 " + stockText(item)
                + "，低于阈值 " + PxInventoryFlowServiceImpl.plain(item.getLowStockThreshold())
                + StringUtils.defaultIfBlank(item.getUnit(), "") + "）";
    }

    private static String stockText(PxInventoryItem item) {
        return PxInventoryFlowServiceImpl.plain(item.getCurrentStock()) + StringUtils.defaultIfBlank(item.getUnit(), "");
    }

    /** 数据库日期列转 LocalDate：java.sql.Date 不支持 toInstant() */
    static LocalDate localDate(Date date) {
        if (date instanceof java.sql.Date sql) {
            return sql.toLocalDate();
        }
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    /**
     * 双渠道投递聚合摘要（飞书 webhook 由 sendMail 内置开关附带），任一渠道失败不影响其他渠道
     */
    private boolean deliver(String title, String digest) {
        boolean anySent = false;
        try {
            anySent |= sendEmails(title, digest);
        } catch (Exception e) {
            log.error("【家庭库存】邮件投递失败", e);
        }
        try {
            anySent |= sendInApp(title, digest);
        } catch (Exception e) {
            log.error("【家庭库存】站内通知投递失败", e);
        }
        return anySent;
    }

    private List<Integer> parseLevels() {
        return parseLevels(sysConfigService.selectConfigByKey(CONFIG_KEY));
    }

    private boolean sendEmails(String title, String digest) {
        List<String> emails = pxInventoryItemMapper.selectRemindEmails();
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
                log.error("【家庭库存】发送提醒邮件失败 email={}", email, e);
            }
        }
        return sent;
    }

    private String buildEmailHtml(String digest) {
        return "<div style=\"font-family:-apple-system,'PingFang SC',sans-serif;max-width:560px\">"
                + "<h2 style=\"color:#d03050\">🧺 家庭库存提醒</h2>"
                + "<div style=\"white-space:pre-line;line-height:1.8;color:#333\">" + digest + "</div>"
                + "<p style=\"color:#999;font-size:12px;margin-top:16px\">来自 PNKX 家庭库存 · 本提醒按分级窗口推进，处理后不会自动重复</p>"
                + "</div>";
    }

    /**
     * 站内：给家庭群组成员写通知中心记录 + 在线者 WebSocket 实时推送
     */
    private boolean sendInApp(String title, String digest) {
        Date now = DateUtils.getNowDate();
        List<String> userIds = pxInventoryItemMapper.selectRemindUserIds();
        boolean sent = false;
        for (String userId : userIds) {
            PxLifeNotification notification = new PxLifeNotification();
            notification.setUserId(userId);
            notification.setChannel(CHANNEL);
            notification.setSourceType(CHANNEL);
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
                    payload.put("sourceType", CHANNEL);
                    payload.put("title", title);
                    payload.put("content", digest);
                    payload.put("sendTime", DateUtils.dateTimeNow());
                    pushChannel.pushWebSocket(userId, payload.toJSONString());
                } catch (Exception e) {
                    log.warn("【家庭库存】WebSocket推送失败 userId={}", userId);
                }
            }
            if (events != null) {
                events.publishEvent(new WebPushReminderEvent(userId, CHANNEL + "-" + now.getTime(), title, digest));
            }
            sent = true;
        }
        return sent;
    }
}
