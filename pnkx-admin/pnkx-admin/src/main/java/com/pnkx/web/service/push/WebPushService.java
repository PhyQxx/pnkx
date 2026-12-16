package com.pnkx.web.service.push;

import com.alibaba.fastjson2.JSON;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.service.WebPushReminderEvent;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

@Service
public class WebPushService {
    private static final Logger LOG = LoggerFactory.getLogger(WebPushService.class);
    private static final int MAX_DEVICES = 8;
    static final int MAX_TITLE_CHARS = 80;
    static final int MAX_BODY_CHARS = 200;
    private final JdbcTemplate db;
    private final WebPushProtocol protocol;
    private final String keyHash;
    private final HttpClient http;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128), task -> {
                Thread t = new Thread(task, "pnkx-web-push");
                t.setDaemon(true);
                return t;
            });
    public record Subscription(String endpoint, String p256dh, String auth) {}
    private record Device(String hash, String endpoint, String publicKey, String auth) {}

    public WebPushService(JdbcTemplate db, @Value("${PNKX_WEB_PUSH_PUBLIC_KEY:}") String publicKey,
                          @Value("${PNKX_WEB_PUSH_PRIVATE_KEY:}") String privateKey,
                          @Value("${PNKX_WEB_PUSH_SUBJECT:}") String subject,
                          @Value("${PNKX_WEB_PUSH_FCM_PROXY_PORT:0}") int fcmProxyPort) {
        this.db = db;
        var builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NEVER);
        if (fcmProxyPort != 0) builder.proxy(fcmProxySelector(fcmProxyPort));
        http = builder.build();
        WebPushProtocol candidate = null;
        if (!publicKey.isBlank() || !privateKey.isBlank() || !subject.isBlank()) {
            try {
                candidate = new WebPushProtocol(publicKey.trim(), privateKey.trim(), subject.trim());
            } catch (GeneralSecurityException | IllegalArgumentException e) {
                LOG.warn("Web push disabled: invalid VAPID configuration");
            }
        }
        protocol = candidate;
        keyHash = protocol == null ? "" : hash(protocol.publicKey());
    }

    // Scope the route to Chrome push on this client only; never set JVM-wide proxy properties.
    static ProxySelector fcmProxySelector(int port) {
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid FCM proxy port");
        var proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", port));
        return new ProxySelector() {
            @Override
            public List<Proxy> select(URI uri) {
                if (uri == null) throw new IllegalArgumentException("Missing proxy request URI");
                return "https".equalsIgnoreCase(uri.getScheme())
                        && "fcm.googleapis.com".equalsIgnoreCase(uri.getHost())
                        && (uri.getPort() == -1 || uri.getPort() == 443)
                        ? List.of(proxy) : List.of(Proxy.NO_PROXY);
            }

            @Override
            public void connectFailed(URI uri, SocketAddress address, IOException error) {
                // The send path logs the exception without subscription details.
            }
        };
    }

    public Map<String,Object> config() {
        return ready() ? Map.of("enabled", true, "publicKey", protocol.publicKey()) : Map.of("enabled", false);
    }

    private boolean ready() {
        return protocol != null && Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM information_schema.tables
                WHERE table_schema=DATABASE() AND table_name='px_web_push_subscription')
                """, Boolean.class));
    }

    private void requireReady() {
        if (!ready()) throw new ServiceException("服务端尚未启用网页推送");
    }

    public boolean registered(String owner, String endpoint) {
        if (!ready()) return false;
        return Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM px_web_push_subscription
                WHERE owner_id=? AND endpoint_hash=? AND vapid_key_hash=?)
                """, Boolean.class, owner, endpointHash(endpoint), keyHash));
    }

    @Transactional
    public void register(String owner, Subscription sub) {
        requireReady();
        String h = endpointHash(sub.endpoint());
        try {
            WebPushProtocol.validateKeys(sub.p256dh(), sub.auth());
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new ServiceException("浏览器推送订阅无效，请重新授权");
        }
        // Serialise device count and writes for the same signed-in user.
        if (db.query("SELECT user_id FROM sys_user WHERE user_id=? FOR UPDATE",
                (rs, row) -> rs.getString(1), owner).isEmpty()) throw new ServiceException("账号不存在");
        var owners = db.query("SELECT owner_id FROM px_web_push_subscription WHERE endpoint_hash=?",
                (rs, row) -> rs.getString(1), h);
        if (!owners.isEmpty()) {
            if (!owner.equals(owners.getFirst())) {
                throw new ServiceException("此浏览器已有其他账号的订阅，请先关闭本机订阅再重新授权");
            }
            db.update("""
                    UPDATE px_web_push_subscription SET public_key=?,auth_secret=?,vapid_key_hash=?,updated_at=CURRENT_TIMESTAMP(3)
                    WHERE owner_id=? AND endpoint_hash=?
                    """, sub.p256dh(), sub.auth(), keyHash, owner, h);
            return;
        }
        Long count = db.queryForObject("SELECT COUNT(*) FROM px_web_push_subscription WHERE owner_id=? AND vapid_key_hash=?",
                Long.class, owner, keyHash);
        if (count != null && count >= MAX_DEVICES) throw new ServiceException("网页推送设备已达上限");
        // Unique endpoint prevents stealing a subscription already bound to another account.
        try {
            db.update("""
                    INSERT INTO px_web_push_subscription(endpoint_hash,owner_id,endpoint,public_key,auth_secret,vapid_key_hash)
                    VALUES(?,?,?,?,?,?)
                    """, h, owner, sub.endpoint(), sub.p256dh(), sub.auth(), keyHash);
        } catch (org.springframework.dao.DuplicateKeyException race) {
            throw new ServiceException("无法绑定此浏览器，请重新授权");
        }
    }

    public void remove(String owner, String endpoint) {
        if (ready()) delete(owner, endpointHash(endpoint));
    }

    public void test(String owner, String endpoint) {
        requireReady();
        var devices = devices(owner, endpointHash(endpoint));
        if (devices.isEmpty()) throw new ServiceException("请先连接本机推送");
        Device d = devices.getFirst();
        if (db.update("""
                UPDATE px_web_push_subscription SET last_test_at=CURRENT_TIMESTAMP(3)
                WHERE endpoint_hash=? AND owner_id=? AND vapid_key_hash=?
                  AND (last_test_at IS NULL OR last_test_at < TIMESTAMPADD(SECOND,-30,CURRENT_TIMESTAMP(3)))
                """, d.hash(), owner, keyHash) != 1) throw new ServiceException("请等 30 秒后再发送测试通知");
        if (!send(owner, d, "test", true, null, null)) throw new ServiceException("推送服务未接收测试通知，请重新授权后再试");
    }

    @EventListener
    public void enqueue(WebPushReminderEvent event) {
        if (protocol == null) return;
        try {
            worker.execute(() -> {
                try {
                    if (!ready()) return;
                    for (Device device : devices(event.owner(), null)) {
                        if (Thread.currentThread().isInterrupted()) return;
                        send(event.owner(), device, event.reminderId(), false, event.title(), event.body());
                    }
                } catch (RuntimeException failure) {
                    LOG.warn("Web push dispatch paused: {}", failure.getClass().getSimpleName());
                }
            });
        } catch (RejectedExecutionException busy) {
            // Only affects this best-effort channel; durable station reminders remain available.
            LOG.warn("Web push delivery queue full or stopping");
        }
    }

    @PreDestroy
    void stop() { worker.shutdownNow(); }

    private java.util.List<Device> devices(String owner, String endpoint) {
        String filter = endpoint == null ? "" : " AND endpoint_hash=?";
        Object[] args = endpoint == null ? new Object[]{owner, keyHash} : new Object[]{owner, keyHash, endpoint};
        return db.query("""
                SELECT endpoint_hash,endpoint,public_key,auth_secret FROM px_web_push_subscription
                WHERE owner_id=? AND vapid_key_hash=?
                """ + filter + " ORDER BY updated_at DESC LIMIT " + MAX_DEVICES,
                (rs, row) -> new Device(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), args);
    }

    static byte[] buildPayload(String tag, boolean test, String title, String body) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("kind", test ? "test" : "reminder");
        map.put("tag", tag);
        if (!test) {
            String safeTitle = clip(title, MAX_TITLE_CHARS);
            String safeBody = clip(body, MAX_BODY_CHARS);
            if (!safeTitle.isEmpty()) map.put("title", safeTitle);
            if (!safeBody.isEmpty()) map.put("body", safeBody);
        }
        return JSON.toJSONString(map).getBytes(StandardCharsets.UTF_8);
    }

    private static String clip(String value, int maxChars) {
        if (value == null) return "";
        String normalized = value.replaceAll("\\s+", " ").trim();
        if (normalized.length() <= maxChars) return normalized;
        return normalized.substring(0, maxChars - 1) + "…";
    }

    private boolean send(String owner, Device device, String event, boolean test, String title, String body) {
        try {
            URI endpoint = WebPushProtocol.endpoint(device.endpoint());
            String tag = (test ? "test-" : "life-") + hash(event).substring(0, 20);
            byte[] payload = buildPayload(tag, test, title, body);
            var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(7))
                    .header("Authorization", protocol.authorization(endpoint, Instant.now()))
                    .header("Content-Encoding", "aes128gcm")
                    .header("Content-Type", "application/octet-stream")
                    .header("TTL", test ? "120" : "3600")
                    .header("Urgency", "normal").header("Topic", tag)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(
                            WebPushProtocol.seal(device.publicKey(), device.auth(), payload))).build();
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status == 404 || status == 410) delete(owner, device.hash());
            if (status >= 200 && status < 300) return true;
            LOG.warn("Web push provider returned HTTP {}", status);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            LOG.warn("Web push delivery failed: {}", failure.getClass().getSimpleName());
        }
        return false;
    }

    private void delete(String owner, String endpointHash) {
        db.update("DELETE FROM px_web_push_subscription WHERE owner_id=? AND endpoint_hash=?", owner, endpointHash);
    }

    private static String endpointHash(String value) {
        try {
            return hash(WebPushProtocol.endpoint(value).toString());
        } catch (IllegalArgumentException invalid) {
            throw new ServiceException("此浏览器的推送服务不受支持");
        }
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
