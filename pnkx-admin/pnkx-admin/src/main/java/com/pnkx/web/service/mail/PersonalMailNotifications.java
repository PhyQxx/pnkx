package com.pnkx.web.service.mail;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.life.service.ReminderPushChannel;
import com.pnkx.life.service.WebPushReminderEvent;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class PersonalMailNotifications {
    static final String SOURCE = "personal_mail";
    private static final Logger LOG = LoggerFactory.getLogger(PersonalMailNotifications.class);
    private final JdbcTemplate db;
    private final PersonalMailService mail;
    private final MailProtocol protocol;
    private final MailVault vault;
    private final TransactionTemplate tx;
    private final AtomicBoolean scheduled = new AtomicBoolean();
    @Autowired(required = false)
    private ApplicationEventPublisher events;
    @Autowired(required = false)
    @Qualifier("webSocketReminderPushChannel")
    private ReminderPushChannel pushChannel;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "pnkx-personal-mail-notices");
        thread.setDaemon(true);
        return thread;
    });

    public PersonalMailNotifications(JdbcTemplate db, PersonalMailService mail, MailProtocol protocol, MailVault vault,
                                     PlatformTransactionManager transactions) {
        this.db = db;
        this.mail = mail;
        this.protocol = protocol;
        this.vault = vault;
        this.tx = new TransactionTemplate(transactions);
    }

    static boolean schemaReady(JdbcTemplate db) {
        return Integer.valueOf(1).equals(db.queryForObject("""
            SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
              AND table_name='px_personal_mail_notice_cursor'
            """, Integer.class));
    }

    record Cursor(String account, String owner, long version, long lastUid) {}

    public boolean setEnabled(String owner, String id, boolean enabled) {
        mail.account(owner, id);
        if (!vault.enabled() || !schemaReady(db)) throw new ServiceException("邮件站内提醒暂未启用");
        if (!enabled) {
            db.update("DELETE FROM px_personal_mail_notice_cursor WHERE owner_id=? AND account_id=?", owner, id);
            return false;
        }
        if (Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM px_personal_mail_notice_cursor WHERE owner_id=? AND account_id=?)
            """, Boolean.class, owner, id))) return true;

        // Set baselines at opt-in, not at the first polling cycle; never replay old unread mail.
        MailProtocol.Connection connection = mail.connection(owner, id);
        MailProtocol.InboxDelta baseline = mail.limited(() -> protocol.notices(connection, 0, 0));
        int changed = db.update("""
            INSERT INTO px_personal_mail_notice_cursor(account_id,owner_id,uid_version,last_uid,next_check_at)
            SELECT id,owner_id,?,?,CURRENT_TIMESTAMP(3) FROM px_personal_mail_account WHERE owner_id=? AND id=?
            ON DUPLICATE KEY UPDATE account_id=px_personal_mail_notice_cursor.account_id
            """, baseline.version(), baseline.throughUid(), owner, id);
        if (changed == 0 && !Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM px_personal_mail_notice_cursor WHERE owner_id=? AND account_id=?)
            """, Boolean.class, owner, id))) throw new ServiceException("邮箱已解除绑定");
        return true;
    }

    // Offload provider network IO so the reminder scheduler is never blocked by an IMAP timeout.
    @Scheduled(initialDelayString = "${pnkx.personal-mail.notice-start-delay-ms:15000}",
               fixedDelayString = "${pnkx.personal-mail.notice-scan-ms:30000}")
    public void schedule() {
        if (!vault.enabled() || worker.isShutdown() || !scheduled.compareAndSet(false, true)) return;
        worker.execute(() -> {
            try {
                scanDue();
            } catch (RuntimeException failure) {
                LOG.warn("Personal mail notice cycle failed: {}", failure.getClass().getSimpleName());
            } finally {
                scheduled.set(false);
            }
        });
    }

    @PreDestroy
    void shutdown() { worker.shutdownNow(); }

    void scanDue() {
        if (!vault.enabled() || !schemaReady(db)) return;
        List<Cursor> due = db.query("""
            SELECT account_id,owner_id,uid_version,last_uid FROM px_personal_mail_notice_cursor
            WHERE next_check_at <= CURRENT_TIMESTAMP(3) ORDER BY next_check_at,account_id LIMIT 8
            """, (rs, row) -> new Cursor(rs.getString(1),rs.getString(2),rs.getLong(3),rs.getLong(4)));
        for (Cursor candidate : due) {
            if (Thread.currentThread().isInterrupted()) return;
            poll(candidate);
        }
    }

    void poll(Cursor expected) {
        // A lease avoids redundant provider connections across multiple app instances.
        String token = UUID.randomUUID().toString();
        int claimed = db.update("""
            UPDATE px_personal_mail_notice_cursor SET lease_token=?,next_check_at=TIMESTAMPADD(SECOND,120,CURRENT_TIMESTAMP(3))
            WHERE account_id=? AND owner_id=? AND uid_version=? AND last_uid=? AND next_check_at<=CURRENT_TIMESTAMP(3)
            """, token, expected.account(), expected.owner(), expected.version(), expected.lastUid());
        if (claimed != 1) return;
        try {
            MailProtocol.Connection connection = mail.connection(expected.owner(), expected.account());
            MailProtocol.InboxDelta delta = mail.limited(() -> protocol.notices(connection, expected.version(), expected.lastUid()));
            commit(expected, token, delta);
        } catch (RuntimeException failure) {
            // Leave the cursor intact to retry later; never log mail content or authorization data.
            LOG.warn("Personal mail notice poll paused: {}", failure.getClass().getSimpleName());
            db.update("""
                UPDATE px_personal_mail_notice_cursor SET lease_token=NULL,next_check_at=TIMESTAMPADD(SECOND,300,CURRENT_TIMESTAMP(3))
                WHERE account_id=? AND owner_id=? AND lease_token=?
                """, expected.account(), expected.owner(), token);
        }
    }

    void commit(Cursor expected, String token, MailProtocol.InboxDelta delta) {
        List<Long> committed = tx.execute(status -> {
            int changed = db.update("""
                UPDATE px_personal_mail_notice_cursor SET uid_version=?,last_uid=?,lease_token=NULL,
                  next_check_at=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(3))
                WHERE account_id=? AND owner_id=? AND lease_token=? AND uid_version=? AND last_uid=?
                """, delta.version(), delta.throughUid(), delta.more() ? 15 : 60, expected.account(), expected.owner(),
                token, expected.version(), expected.lastUid());
            if (changed != 1 || delta.version() != expected.version()) return List.of();
            var newUnread = delta.unread().stream()
                .filter(uid -> uid > expected.lastUid() && uid <= delta.throughUid())
                .distinct().toList();
            if (newUnread.isEmpty()) return List.of();

            // Persist the station messages and the cursor in the same transaction. If writes fail,
            // neither is committed; toggling off or unlinking invalidates any in-flight result.
            db.batchUpdate("""
                INSERT INTO px_life_notification(user_id,channel,source_type,title,content,send_time,status,create_time)
                VALUES (?, 'in_app', ?, '收到一封未读邮件', '请打开个人邮箱查看。', NOW(), '0', NOW())
                """, newUnread, newUnread.size(), (statement, uid) -> {
                    statement.setString(1, expected.owner());
                    statement.setString(2, SOURCE);
                });
            return newUnread;
        });
        if (committed == null || committed.isEmpty()) return;
        String title = committed.size() == 1 ? "收到一封未读邮件" : "收到 " + committed.size() + " 封未读邮件";
        String body = "请打开个人邮箱查看。";
        if (pushChannel != null) {
            try {
                JSONObject payload = new JSONObject();
                payload.put("type", "life_reminder");
                payload.put("sourceType", SOURCE);
                payload.put("title", title);
                payload.put("content", body);
                payload.put("sendTime", DateUtils.dateTimeNow());
                pushChannel.pushWebSocket(expected.owner(), payload.toJSONString());
            } catch (RuntimeException failure) {
                LOG.warn("Personal mail WebSocket push failed: {}", failure.getClass().getSimpleName());
            }
        }
        if (events != null) {
            events.publishEvent(new WebPushReminderEvent(
                expected.owner(), "mail-" + expected.account() + "-" + committed.getLast(), title, body));
        }
    }
}
