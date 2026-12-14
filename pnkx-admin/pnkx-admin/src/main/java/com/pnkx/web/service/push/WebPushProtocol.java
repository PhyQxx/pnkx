package com.pnkx.web.service.push;

import com.alibaba.fastjson2.JSON;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;

/** RFC 8291 / 8188 aes128gcm (single record) and RFC 8292 VAPID. */
final class WebPushProtocol {
    private static final ECGenParameterSpec CURVE = new ECGenParameterSpec("secp256r1");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder URL64 = Base64.getUrlEncoder().withoutPadding();
    private final PrivateKey signingKey;
    private final String publicKey;
    private final String subject;

    WebPushProtocol(String publicKey, String privateKey, String subject) throws GeneralSecurityException {
        this.publicKey = b64(decode(publicKey, 65));
        byte[] scalar = decode(privateKey, 32);
        URI identity = URI.create(subject);
        if (!"mailto".equals(identity.getScheme()) && !"https".equals(identity.getScheme())) {
            throw new IllegalArgumentException("VAPID subject");
        }
        if ("mailto".equals(identity.getScheme()) && !identity.getSchemeSpecificPart().contains("@")
                || "https".equals(identity.getScheme()) && identity.getHost() == null) {
            throw new IllegalArgumentException("VAPID subject");
        }
        this.subject = subject;
        signingKey = KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(new BigInteger(1, scalar), params()));
        var verifier = Signature.getInstance("SHA256withECDSAinP1363Format");
        verifier.initVerify(parsePoint(decode(this.publicKey, 65)));
        verifier.update(new byte[]{1});
        if (!verifier.verify(sign(new byte[]{1}))) throw new InvalidKeyException("VAPID key pair mismatch");
    }

    String publicKey() { return publicKey; }

    static URI endpoint(String value) {
        if (value == null || value.length() > 3072) throw new IllegalArgumentException("endpoint");
        URI uri = URI.create(value);
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || host == null || uri.getPort() != -1
                || uri.getRawUserInfo() != null || uri.getRawFragment() != null || uri.getRawQuery() != null
                || !uri.normalize().equals(uri) || !uri.getRawPath().matches("/[A-Za-z0-9/_:~+=.%\\-]+")
                || uri.getRawPath().contains("%")) throw new IllegalArgumentException("endpoint");
        host = host.toLowerCase(Locale.ROOT);
        String path = uri.getRawPath();
        boolean allowed = host.matches("[a-z0-9-]+\\.push\\.apple\\.com")
                || host.equals("push.apple.com")
                || host.equals("fcm.googleapis.com") && (path.startsWith("/fcm/send/") || path.startsWith("/wp/"))
                || host.equals("updates.push.services.mozilla.com") && path.startsWith("/wpush/")
                || host.equals("push.services.mozilla.com") && path.startsWith("/wpush/");
        if (!allowed) throw new IllegalArgumentException("provider");
        return uri;
    }

    String authorization(URI endpoint, Instant now) throws GeneralSecurityException {
        String header = b64(utf8("{\"typ\":\"JWT\",\"alg\":\"ES256\"}"));
        String claims = b64(utf8(JSON.toJSONString(Map.of(
                "aud", "https://" + endpoint.getHost().toLowerCase(Locale.ROOT), "sub", subject,
                "exp", now.plusSeconds(12 * 3600).getEpochSecond()))));
        String input = header + "." + claims;
        return "vapid t=" + input + "." + b64(sign(utf8(input))) + ", k=" + publicKey;
    }

    static void validateKeys(String publicKey, String auth) throws GeneralSecurityException {
        parsePoint(decode(publicKey, 65));
        decode(auth, 16);
    }

    static byte[] seal(String receiver, String auth, byte[] json) throws GeneralSecurityException {
        if (json.length > 3900) throw new IllegalArgumentException("payload");
        byte[] receiverPoint = decode(receiver, 65);
        var generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(CURVE);
        KeyPair ephemeral = generator.generateKeyPair();
        byte[] sender = encodePoint((ECPublicKey) ephemeral.getPublic());
        var agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(ephemeral.getPrivate());
        agreement.doPhase(parsePoint(receiverPoint), true);
        byte[] authPrk = hmac(decode(auth, 16), agreement.generateSecret());
        byte[] ikm = expand(authPrk, concat(utf8("WebPush: info\0"), receiverPoint, sender), 32);
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] prk = hmac(salt, ikm);
        byte[] cek = expand(prk, utf8("Content-Encoding: aes128gcm\0"), 16);
        byte[] nonce = expand(prk, utf8("Content-Encoding: nonce\0"), 12);
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
        return concat(salt, ByteBuffer.allocate(4).putInt(4096).array(), new byte[]{65}, sender,
                cipher.doFinal(concat(json, new byte[]{2})));
    }

    private byte[] sign(byte[] input) throws GeneralSecurityException {
        var signature = Signature.getInstance("SHA256withECDSAinP1363Format");
        signature.initSign(signingKey);
        signature.update(input);
        return signature.sign();
    }

    private static ECParameterSpec params() throws GeneralSecurityException {
        var p = AlgorithmParameters.getInstance("EC");
        p.init(CURVE);
        return p.getParameterSpec(ECParameterSpec.class);
    }

    static PublicKey parsePoint(byte[] value) throws GeneralSecurityException {
        if (value.length != 65 || value[0] != 4) throw new InvalidKeyException("EC point");
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(value, 1, 33));
        BigInteger y = new BigInteger(1, Arrays.copyOfRange(value, 33, 65));
        var spec = params();
        BigInteger p = ((ECFieldFp) spec.getCurve().getField()).getP();
        if (x.compareTo(p) >= 0 || y.compareTo(p) >= 0
                || !y.multiply(y).mod(p).equals(x.pow(3).add(spec.getCurve().getA().multiply(x))
                .add(spec.getCurve().getB()).mod(p))) throw new InvalidKeyException("EC point");
        return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), spec));
    }

    static byte[] encodePoint(ECPublicKey key) {
        return concat(new byte[]{4}, fixed(key.getW().getAffineX()), fixed(key.getW().getAffineY()));
    }

    private static byte[] fixed(BigInteger n) {
        byte[] src = n.toByteArray(), output = new byte[32];
        int keep = Math.min(src.length, 32);
        System.arraycopy(src, src.length - keep, output, 32 - keep, keep);
        return output;
    }

    static String b64(byte[] data) { return URL64.encodeToString(data); }
    private static byte[] decode(String value, int length) {
        if (value == null || value.length() > 92 || !value.matches("[A-Za-z0-9_-]+={0,2}")) {
            throw new IllegalArgumentException("key");
        }
        byte[] data = Base64.getUrlDecoder().decode(value);
        if (data.length != length) throw new IllegalArgumentException("key length");
        return data;
    }
    private static byte[] utf8(String value) { return value.getBytes(StandardCharsets.UTF_8); }
    private static byte[] expand(byte[] prk, byte[] info, int length) throws GeneralSecurityException {
        return Arrays.copyOf(hmac(prk, concat(info, new byte[]{1})), length);
    }
    private static byte[] hmac(byte[] key, byte[] input) throws GeneralSecurityException {
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(input);
    }
    private static byte[] concat(byte[]... inputs) {
        var out = new ByteArrayOutputStream();
        for (byte[] input : inputs) out.writeBytes(input);
        return out.toByteArray();
    }
}
