package com.pnkx.web.service.mail;

import com.pnkx.common.exception.ServiceException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

@Component
public class MailVault {
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public MailVault(@Value("${PNKX_MAIL_KEY:}") String encoded) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded.trim());
        } catch (IllegalArgumentException ignored) {
            bytes = new byte[0];
        }
        key = bytes.length == 32 ? new SecretKeySpec(bytes, "AES") : null;
        Arrays.fill(bytes, (byte) 0);
    }

    boolean enabled() { return key != null; }

    String seal(String text, String context) { return crypt(true, text, context); }
    String open(String text, String context) { return crypt(false, text, context); }

    private String crypt(boolean seal, String text, String context) {
        if (!enabled()) throw new ServiceException("邮件服务未配置加密密钥");
        try {
            byte[] input = seal ? text.getBytes(StandardCharsets.UTF_8) : Base64.getDecoder().decode(text);
            byte[] nonce = seal ? new byte[12] : Arrays.copyOf(input, 12);
            if (seal) random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(seal ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, nonce));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            if (!seal) return new String(cipher.doFinal(input, 12, input.length - 12), StandardCharsets.UTF_8);
            byte[] encrypted = cipher.doFinal(input);
            byte[] payload = Arrays.copyOf(nonce, nonce.length + encrypted.length);
            System.arraycopy(encrypted, 0, payload, nonce.length, encrypted.length);
            return Base64.getEncoder().encodeToString(payload);
        } catch (Exception ignored) {
            throw new ServiceException("邮件安全数据无法读取，请检查服务端加密配置");
        }
    }
}
