package com.pnkx.web.service.mail;

import com.pnkx.common.exception.ServiceException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class MailProviders {
    record Provider(String id, String label, List<String> domains, String imap, String smtp) {
        Map<String, Object> publicView() { return Map.of("id", id, "label", label, "domains", domains); }
    }

    static final List<Provider> CATALOG = List.of(
        new Provider("qq", "QQ 邮箱 / Foxmail", List.of("qq.com", "foxmail.com"), "imap.qq.com", "smtp.qq.com"),
        new Provider("163", "网易 163 邮箱", List.of("163.com"), "imap.163.com", "smtp.163.com"),
        new Provider("126", "网易 126 邮箱", List.of("126.com"), "imap.126.com", "smtp.126.com")
    );

    static Provider select(String id, String address) {
        String domain = address.substring(address.lastIndexOf('@') + 1).toLowerCase(Locale.ROOT);
        return CATALOG.stream().filter(p -> p.id().equals(id) && p.domains().contains(domain)).findFirst()
            .orElseThrow(() -> new ServiceException("邮箱地址与所选服务商不匹配"));
    }

    static String address(String input) {
        String value = input == null ? "" : input.trim();
        if (value.length() > 254 || !value.matches("[^\\s<>\\p{Cntrl}]+@[^\\s<>\\p{Cntrl}]+")) {
            throw new ServiceException("请输入有效的邮箱地址");
        }
        try {
            InternetAddress parsed = new InternetAddress(value, true);
            parsed.validate();
            if (!value.equals(parsed.getAddress()) || parsed.getPersonal() != null || parsed.isGroup()) {
                throw new AddressException();
            }
            return value;
        } catch (AddressException ignored) {
            throw new ServiceException("请输入有效的邮箱地址");
        }
    }

    private MailProviders() {}
}
