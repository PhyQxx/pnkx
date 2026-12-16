package com.pnkx.web.service.push;

import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WebPushProxyTest {
    @Test
    void chromePushUsesOnlyLoopbackHttpProxy() {
        var route = WebPushService.fcmProxySelector(7890)
                .select(URI.create("https://fcm.googleapis.com/fcm/send/test"));
        assertEquals(List.of(new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", 7890))), route);
    }

    @Test
    void otherDestinationsAndPortsAreNotProxied() {
        var selector = WebPushService.fcmProxySelector(7890);
        for (String uri : List.of("https://web.push.apple.com/test",
                "https://updates.push.services.mozilla.com/wpush/test", "https://api.deepseek.com/",
                "https://fcm.googleapis.com.example.org/", "https://fcm.googleapis.com:8443/",
                "http://fcm.googleapis.com/")) {
            assertEquals(List.of(Proxy.NO_PROXY), selector.select(URI.create(uri)), uri);
        }
    }

    @Test
    void rejectsInvalidProxyPorts() {
        assertThrows(IllegalArgumentException.class, () -> WebPushService.fcmProxySelector(-1));
        assertThrows(IllegalArgumentException.class, () -> WebPushService.fcmProxySelector(65536));
    }
}
