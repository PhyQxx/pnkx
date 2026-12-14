package com.pnkx.web.service.push;

import com.alibaba.fastjson2.JSON;
import org.junit.jupiter.api.Test;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class WebPushProtocolTest {
    @Test
    void restrictsToPushProvidersOverHttps() {
        for (String ok : new String[]{"https://web.push.apple.com/QwE-12_3", "https://fcm.googleapis.com/fcm/send/Ab:cd",
                "https://updates.push.services.mozilla.com/wpush/v2/test"}) {
            assertNotNull(WebPushProtocol.endpoint(ok));
        }
        for (String bad : new String[]{"http://web.push.apple.com/path", "https://web.push.apple.com.evil.test/p",
                "https://127.0.0.1/a", "https://web.push.apple.com@evil.test/p", "https://web.push.apple.com:8443/p",
                "https://web.push.apple.com/a/../b", "https://web.push.apple.com/a/%2e%2e/b",
                "https://fcm.googleapis.com/metadata"}) {
            assertThrows(IllegalArgumentException.class, () -> WebPushProtocol.endpoint(bad));
        }
    }

    @Test
    void createsVerifiableVapidTokenWithProviderAudience() throws Exception {
        var kpg = KeyPairGenerator.getInstance("EC"); kpg.initialize(new ECGenParameterSpec("secp256r1"));
        var key = kpg.generateKeyPair();
        byte[] scalar = ((ECPrivateKey) key.getPrivate()).getS().toByteArray();
        byte[] padded = new byte[32];
        int count = Math.min(32, scalar.length);
        System.arraycopy(scalar, scalar.length-count, padded, 32-count, count);
        String pub = WebPushProtocol.b64(WebPushProtocol.encodePoint((ECPublicKey) key.getPublic()));
        var protocol = new WebPushProtocol(pub, WebPushProtocol.b64(padded), "mailto:push@example.test");
        var ep = WebPushProtocol.endpoint("https://web.push.apple.com/test");
        Instant time = Instant.parse("2026-12-14T12:00:00Z");
        String auth = protocol.authorization(ep, time);
        assertTrue(auth.endsWith(", k=" + pub));
        String[] token = auth.split(", ")[0].substring("vapid t=".length()).split("\\.");
        var claims = JSON.parseObject(new String(Base64.getUrlDecoder().decode(token[1]), StandardCharsets.UTF_8));
        assertEquals("https://web.push.apple.com", claims.getString("aud"));
        assertEquals(time.plusSeconds(43200).getEpochSecond(), claims.getLongValue("exp"));
        assertEquals("mailto:push@example.test", claims.getString("sub"));
        var verify = Signature.getInstance("SHA256withECDSAinP1363Format");
        verify.initVerify(key.getPublic());
        verify.update((token[0]+"."+token[1]).getBytes(StandardCharsets.US_ASCII));
        assertTrue(verify.verify(Base64.getUrlDecoder().decode(token[2])));
    }

    @Test
    void receiverCanDecryptSingleRecordAndChecksFinalDelimiter() throws Exception {
        var kpg=KeyPairGenerator.getInstance("EC");
        kpg.initialize(new ECGenParameterSpec("secp256r1"));
        var user=kpg.generateKeyPair();
        byte[] auth="0123456789012345".getBytes(StandardCharsets.US_ASCII);
        byte[] userPoint=WebPushProtocol.encodePoint((ECPublicKey) user.getPublic());
        byte[] json=JSON.toJSONString(Map.of("kind","test")).getBytes(StandardCharsets.UTF_8);
        ByteBuffer record=ByteBuffer.wrap(WebPushProtocol.seal(WebPushProtocol.b64(userPoint),WebPushProtocol.b64(auth),json));
        byte[] salt=new byte[16]; record.get(salt);
        assertEquals(4096,record.getInt());
        byte[] sender=new byte[Byte.toUnsignedInt(record.get())]; record.get(sender);
        byte[] encrypted=new byte[record.remaining()];record.get(encrypted);
        KeyAgreement agreement=KeyAgreement.getInstance("ECDH");
        agreement.init(user.getPrivate());
        agreement.doPhase(WebPushProtocol.parsePoint(sender),true);
        byte[] info=ByteBuffer.allocate(14+65+65+1).put("WebPush: info\0".getBytes(StandardCharsets.US_ASCII))
                .put(userPoint).put(sender).put((byte)1).array();
        byte[] ikm=mac(mac(auth,agreement.generateSecret()),info);
        byte[] prk=mac(salt,ikm);
        byte[] key=Arrays.copyOf(mac(prk,"Content-Encoding: aes128gcm\0\1".getBytes(StandardCharsets.US_ASCII)),16);
        byte[] nonce=Arrays.copyOf(mac(prk,"Content-Encoding: nonce\0\1".getBytes(StandardCharsets.US_ASCII)),12);
        var cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
        byte[] plain=cipher.doFinal(encrypted);
        assertEquals(2,plain[plain.length-1]);
        assertArrayEquals(json,Arrays.copyOf(plain,plain.length-1));
    }

    private static byte[] mac(byte[] key,byte[] data) throws Exception {
        var mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key,"HmacSHA256"));
        return mac.doFinal(data);
    }
}
