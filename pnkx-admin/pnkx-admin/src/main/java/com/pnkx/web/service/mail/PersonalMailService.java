package com.pnkx.web.service.mail;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pnkx.common.exception.ServiceException;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import org.springframework.dao.DuplicateKeyException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Semaphore;

@Service
public class PersonalMailService {
    private static final Logger LOG = LoggerFactory.getLogger(PersonalMailService.class);
    private final JdbcTemplate db;
    private final MailVault vault;
    private final MailProtocol protocol;
    private final ObjectMapper json;
    private final Semaphore connections = new Semaphore(12, true);

    PersonalMailService(JdbcTemplate db, MailVault vault, MailProtocol protocol, ObjectMapper json) {
        this.db = db;
        this.vault = vault;
        this.protocol = protocol;
        this.json = json;
    }

    record Account(String id, String address, String label, String provider, String secret) {
        AccountView view() { return new AccountView(id, address, label, provider); }
    }
    public record AccountView(String id, String address, String name, String provider, boolean notificationsEnabled) {
        public AccountView(String id, String address, String name, String provider) {
            this(id, address, name, provider, false);
        }
    }
    public record Bind(String id, String provider, String address, String label, String authorizationCode) {}
    public record Compose(String to, String subject, String body) {}
    public record DraftInput(String id, String accountId, Compose content) {}
    public record Draft(String id, String accountId, Compose content, Instant date) {}
    public record SendInput(String requestId, String accountId, Compose content) {}
    public record SendResult(String status) {}
    public record AttachmentFile(String name, byte[] bytes) {}

    public Map<String, Object> setup(String owner) {
        if (!vault.enabled()) return unavailable("key_required");
        if (!schemaReady()) return unavailable("migration_required");
        boolean noticesAvailable = PersonalMailNotifications.schemaReady(db);
        var accounts = db.query(noticesAvailable ? """
            SELECT a.id, a.address, a.label, a.provider, n.account_id IS NOT NULL
            FROM px_personal_mail_account a LEFT JOIN px_personal_mail_notice_cursor n
              ON n.account_id=a.id AND n.owner_id=a.owner_id
            WHERE a.owner_id=? ORDER BY a.created_at,a.id
            """ : """
            SELECT id,address,label,provider,FALSE FROM px_personal_mail_account
            WHERE owner_id=? ORDER BY created_at,id
            """, (rs, n) -> new AccountView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5)), owner);
        return Map.of("enabled", true, "status", "ready", "notificationsAvailable", noticesAvailable,
            "providers", MailProviders.CATALOG.stream().map(MailProviders.Provider::publicView).toList(), "accounts", accounts);
    }

    private Map<String, Object> unavailable(String status) {
        return Map.of("enabled", false, "status", status, "notificationsAvailable", false, "providers", List.of(), "accounts", List.of());
    }

    private boolean schemaReady() {
        Integer count = db.queryForObject("""
            SELECT COUNT(*) FROM information_schema.tables
            WHERE table_schema = DATABASE()
              AND table_name IN ('px_personal_mail_account', 'px_personal_mail_draft', 'px_personal_mail_send')
            """, Integer.class);
        return Integer.valueOf(3).equals(count);
    }

    public AccountView bind(String owner, Bind input) {
        enabled();
        if (!schemaReady()) throw new ServiceException("邮件数据库准备尚未完成，请先应用邮箱迁移");
        String address = MailProviders.address(input.address()).toLowerCase(Locale.ROOT);
        var provider = MailProviders.select(input.provider(), address);
        String label = bounded(input.label(), 80).strip();
        String code = bounded(input.authorizationCode(), 128).strip();
        if (code.isBlank() || code.chars().anyMatch(Character::isISOControl)) throw new ServiceException("请输入邮箱授权码");
        boolean update = input.id() != null && !input.id().isBlank();
        String id;
        if (update) {
            Account existing = account(owner, input.id());
            if (!existing.address().equals(address) || !existing.provider().equals(provider.id())) {
                throw new ServiceException("更新授权时不能更换邮箱地址");
            }
            id = existing.id();
        } else {
            Integer current = db.queryForObject("SELECT COUNT(*) FROM px_personal_mail_account WHERE owner_id = ?", Integer.class, owner);
            if (current != null && current >= 6) throw new ServiceException("每个用户最多添加 6 个邮箱");
            id = UUID.randomUUID().toString();
        }
        // Authenticate both protocols. This does not fetch message bodies or send a message.
        limited(() -> { protocol.verify(new MailProtocol.Connection(provider, address, code)); return null; });
        String secret = vault.seal(code, context(owner, id, "account"));
        try {
            if (update) {
                int changed = db.update("UPDATE px_personal_mail_account SET label=?, secret=? WHERE owner_id=? AND id=?",
                    label, secret, owner, id);
                if (changed == 0) throw new ServiceException("邮箱不存在或已解除绑定");
            } else {
                db.update("INSERT INTO px_personal_mail_account (id,owner_id,address,label,provider,secret) VALUES (?,?,?,?,?,?)",
                    id, owner, address, label, provider.id(), secret);
            }
        } catch (DuplicateKeyException ignored) {
            throw new ServiceException("已添加此邮箱，可在邮箱管理中更新授权");
        }
        return new AccountView(id, address, label, provider.id());
    }

    public void unlink(String owner, String id) {
        enabled();
        account(owner, id);
        db.update("DELETE FROM px_personal_mail_account WHERE owner_id=? AND id=?", owner, id);
    }

    public Object list(String owner, String id, String folder, String before) {
        if (!MailProtocol.FOLDERS.contains(folder)) throw new ServiceException("文件夹无效");
        var c = connection(owner, id);
        var cursor = before == null || before.isBlank() ? null : MailProtocol.Cursor.parse(before);
        return limited(() -> protocol.list(c, folder, cursor));
    }

    public Object detail(String owner, String id, String folder, String key) {
        var c = connection(owner, id);
        var cursor = MailProtocol.Cursor.parse(key);
        return limited("detail", () -> protocol.detail(c, folder, cursor));
    }

    public AttachmentFile download(String owner, String id, String folder, String key, int part) {
        if (part < 1 || part > 80) throw new ServiceException("附件标识无效");
        var c = connection(owner, id);
        var cursor = MailProtocol.Cursor.parse(key);
        var file = limited(() -> protocol.download(c, folder, cursor, part));
        return new AttachmentFile(file.name(), file.bytes());
    }

    public void action(String owner, String id, String folder, String key, String type) {
        if (!List.of("read", "star", "unstar", "trash", "restore").contains(Objects.requireNonNullElse(type, ""))) {
            throw new ServiceException("不支持此邮件操作");
        }
        var c = connection(owner, id);
        var cursor = MailProtocol.Cursor.parse(key);
        limited("flag-" + type, () -> { protocol.update(c, folder, cursor, type); return null; });
    }

    public List<Draft> drafts(String owner, String accountId) {
        enabled();
        if (accountId == null || accountId.isBlank()) {
            return db.query("""
                SELECT id,account_id,payload,updated_at FROM px_personal_mail_draft
                WHERE owner_id=? ORDER BY updated_at DESC LIMIT 100
                """, (r, n) -> draft(owner, r.getString(1), r.getString(2), r.getString(3), r.getTimestamp(4).toInstant()), owner);
        }
        account(owner, accountId);
        return db.query("""
            SELECT id,account_id,payload,updated_at FROM px_personal_mail_draft
            WHERE owner_id=? AND account_id=? ORDER BY updated_at DESC LIMIT 100
            """, (r, n) -> draft(owner, r.getString(1), r.getString(2), r.getString(3), r.getTimestamp(4).toInstant()), owner, accountId);
    }

    public Draft saveDraft(String owner, DraftInput input) {
        enabled();
        var acct = account(owner, input.accountId());
        Compose content = validatedCompose(input.content());
        boolean update = input.id() != null && !input.id().isBlank();
        String id = update ? uuid(input.id()) : UUID.randomUUID().toString();
        String serialized;
        try {
            serialized = json.writeValueAsString(content);
        } catch (JsonProcessingException ignored) {
            throw new ServiceException("草稿无法保存");
        }
        String payload = vault.seal(serialized, context(owner, id, "draft:" + acct.id()));
        if (update) {
            int changed = db.update("UPDATE px_personal_mail_draft SET payload=? WHERE owner_id=? AND account_id=? AND id=?",
                payload, owner, acct.id(), id);
            if (changed == 0) throw new ServiceException("草稿不存在或已删除");
        } else {
            Integer count = db.queryForObject("SELECT COUNT(*) FROM px_personal_mail_draft WHERE owner_id=?", Integer.class, owner);
            if (count != null && count >= 100) throw new ServiceException("最多保存 100 份草稿，请先清理");
            db.update("INSERT INTO px_personal_mail_draft (id,account_id,owner_id,payload) VALUES (?,?,?,?)",
                id, acct.id(), owner, payload);
        }
        return new Draft(id, acct.id(), content, Instant.now());
    }

    public void removeDraft(String owner, String id) {
        enabled();
        db.update("DELETE FROM px_personal_mail_draft WHERE owner_id=? AND id=?", owner, uuid(id));
    }

    public SendResult send(String owner, SendInput request) {
        var c = connection(owner, request.accountId());
        String key = uuid(request.requestId());
        Compose compose = validatedCompose(request.content());
        if (compose.subject().isBlank() && compose.body().isBlank()) throw new ServiceException("请填写主题或正文");
        InternetAddress[] to = recipients(compose.to());
        // Reserve the user-supplied operation ID before touching SMTP; a timeout is not safe to resend.
        return limited(() -> {
            var message = protocol.outgoing(c, to, compose.subject(), compose.body());
            try {
                db.update("INSERT INTO px_personal_mail_send (owner_id,request_id,result) VALUES (?,?,'unknown')", owner, key);
            } catch (DuplicateKeyException ignored) {
                String result = db.queryForObject("SELECT result FROM px_personal_mail_send WHERE owner_id=? AND request_id=?", String.class, owner, key);
                return new SendResult(result);
            }
            try {
                protocol.send(c, message);
            } catch (AuthenticationFailedException ignored) {
                saveResult(owner, key, "auth_failed");
                return new SendResult("auth_failed");
            } catch (MessagingException ignored) {
                return new SendResult("unknown");
            }
            // SMTP has accepted the message. A failure to archive must not trigger another send.
            saveResult(owner, key, "sent_unfiled");
            if (protocol.saveSent(c, message)) {
                saveResult(owner, key, "sent");
                return new SendResult("sent");
            }
            return new SendResult("sent_unfiled");
        });
    }

    private void saveResult(String owner, String key, String result) {
        db.update("UPDATE px_personal_mail_send SET result=? WHERE owner_id=? AND request_id=?", result, owner, key);
    }

    Account account(String owner, String id) {
        var rows = db.query("""
            SELECT id,address,label,provider,secret FROM px_personal_mail_account
            WHERE owner_id=? AND id=?
            """, (rs, n) -> new Account(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)),
            owner, uuid(id));
        if (rows.isEmpty()) throw new ServiceException("邮箱不存在或已解除绑定");
        return rows.getFirst();
    }

    MailProtocol.Connection connection(String owner, String id) {
        enabled();
        Account a = account(owner, id);
        return new MailProtocol.Connection(MailProviders.select(a.provider(), a.address()), a.address(),
            vault.open(a.secret(), context(owner, a.id(), "account")));
    }

    private Draft draft(String owner, String id, String account, String payload, Instant date) {
        try {
            return new Draft(id, account, json.readValue(vault.open(payload, context(owner, id, "draft:" + account)), Compose.class), date);
        } catch (JsonProcessingException ignored) {
            throw new ServiceException("草稿格式无效");
        }
    }

    static InternetAddress[] recipients(String raw) {
        String[] list = raw.split("[,;，；]", -1);
        if (list.length > 10) throw new ServiceException("每封邮件最多 10 位收件人");
        return java.util.Arrays.stream(list).map(MailProviders::address).distinct().map(value -> {
            InternetAddress address = new InternetAddress();
            address.setAddress(value);
            return address;
        }).toArray(InternetAddress[]::new);
    }

    private static Compose validatedCompose(Compose input) {
        if (input == null) throw new ServiceException("缺少邮件内容");
        String subject = bounded(input.subject(), 200).strip();
        if (subject.chars().anyMatch(Character::isISOControl)) throw new ServiceException("邮件主题不能包含换行或控制字符");
        return new Compose(bounded(input.to(), 2600), subject, bounded(input.body(), 60_000));
    }

    private static String bounded(String value, int max) {
        if (value == null) return "";
        if (value.length() > max) throw new ServiceException("输入内容过长，最多 " + max + " 字符");
        return value;
    }

    private static String uuid(String value) {
        if (value == null || !value.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
            throw new ServiceException("邮箱操作标识无效");
        }
        return value;
    }
    private void enabled() {
        if (!vault.enabled()) throw new ServiceException("邮件服务未配置加密密钥");
    }
    private static String context(String owner, String id, String kind) { return kind + ":" + owner + ":" + id; }
    interface IO<T> { T run() throws MessagingException, IOException; }
    <T> T limited(IO<T> op) { return limited(null, op); }
    private <T> T limited(String operation, IO<T> op) {
        if (!connections.tryAcquire()) throw new ServiceException("邮件连接较忙，请稍后再试");
        try {
            return op.run();
        } catch (AuthenticationFailedException ignored) {
            throw new ServiceException("邮箱授权失败，请检查客户端服务是否已开启、授权码是否有效");
        } catch (MessagingException | IOException failure) {
            if (operation != null) {
                // Exception text can include server response data. Log only types and code locations.
                var frames = java.util.Arrays.stream(failure.getStackTrace())
                    .filter(frame -> frame.getClassName().startsWith("com.pnkx.web.service.mail.") ||
                        frame.getClassName().startsWith("org.eclipse.angus.mail."))
                    .limit(6).map(StackTraceElement::toString).toList();
                var cause = failure.getCause();
                LOG.warn("Personal Mail {} failed: type={}, cause={}, frames={}", operation, failure.getClass().getSimpleName(),
                    cause == null ? "none" : cause.getClass().getSimpleName(), frames);
            }
            throw new ServiceException("无法完成邮箱操作，请检查邮箱服务状态后重试");
        } finally {
            connections.release();
        }
    }
}
