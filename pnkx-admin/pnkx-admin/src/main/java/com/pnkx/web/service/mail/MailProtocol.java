package com.pnkx.web.service.mail;

import com.pnkx.common.exception.ServiceException;
import jakarta.mail.*;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeUtility;
import org.eclipse.angus.mail.imap.IMAPFolder;
import org.eclipse.angus.mail.imap.IMAPStore;
import org.eclipse.angus.mail.imap.IMAPMessage;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@Component
class MailProtocol {
    static final Set<String> FOLDERS = Set.of("inbox", "starred", "sent", "trash", "spam");
    private static final int PAGE = 30, BODY_BYTES = 256 * 1024, ATTACH_BYTES = 8 * 1024 * 1024;
    private static final int MAX_PARTS = 80;
    private static final Map<String, List<String>> ALIASES = Map.of(
        "sent", List.of("Sent Messages", "Sent", "Sent Items", "已发送", "已发送邮件"),
        "trash", List.of("Deleted Messages", "Trash", "Deleted Items", "已删除", "已删除邮件"),
        "spam", List.of("Junk", "Spam", "Junk E-mail", "垃圾邮件", "垃圾箱")
    );
    private static final Map<String, String> ATTR = Map.of("sent", "\\Sent", "trash", "\\Trash", "spam", "\\Junk");

    record Connection(MailProviders.Provider provider, String address, String secret, int imapPort, int smtpPort) {
        Connection(MailProviders.Provider provider, String address, String secret) {
            this(provider, address, secret, 993, 465);
        }
    }
    record Cursor(long version, long uid) {
        static Cursor parse(String value) {
            if (value == null || !value.matches("[1-9][0-9]{0,9}-[1-9][0-9]{0,9}")) {
                throw new ServiceException("邮件标识无效");
            }
            String[] parts = value.split("-");
            long version = Long.parseLong(parts[0]), uid = Long.parseLong(parts[1]);
            if (version > 0xffffffffL || uid > 0xffffffffL) throw new ServiceException("邮件标识无效");
            return new Cursor(version, uid);
        }
        public String toString() { return version + "-" + uid; }
    }
    record Row(String key, String sender, String from, String to, String subject, Instant date,
               boolean unread, boolean starred) {}
    record Page(List<Row> rows, String next, Integer unread) {}
    record Attachment(int id, String name) {}
    record Detail(Row row, String body, List<Attachment> attachments) {}
    record Download(String name, byte[] bytes) {}
    record InboxDelta(long version, long throughUid, List<Long> unread, boolean more) {}

    static Session session() {
        Properties props = new Properties();
        for (String protocol : List.of("imaps", "smtps")) {
            String prefix = "mail." + protocol + ".";
            props.setProperty(prefix + "ssl.enable", "true");
            props.setProperty(prefix + "ssl.checkserveridentity", "true");
            props.setProperty(prefix + "connectiontimeout", "4500");
            props.setProperty(prefix + "timeout", "6500");
            props.setProperty(prefix + "writetimeout", "6500");
        }
        props.setProperty("mail.imaps.peek", "true");
        props.setProperty("mail.imaps.connectionpoolsize", "1");
        props.setProperty("mail.imaps.enableimapevents", "false");
        props.setProperty("mail.smtps.auth", "true");
        props.setProperty("mail.smtps.quitwait", "false");
        props.setProperty("mail.mime.address.strict", "true");
        return Session.getInstance(props);
    }

    void verify(Connection c) throws MessagingException {
        Store store = connectImap(c);
        close(store);
        Transport transport = session().getTransport("smtps");
        try {
            transport.connect(c.provider().smtp(), c.smtpPort(), c.address(), c.secret());
        } finally {
            close(transport);
        }
    }

    private Store connectImap(Connection c) throws MessagingException {
        Store store = session().getStore("imaps");
        try {
            store.connect(c.provider().imap(), c.imapPort(), c.address(), c.secret());
            if (store instanceof IMAPStore imap && imap.hasCapability("ID")) {
                imap.id(Map.of("name", "PNKX Mail", "version", "1.0"));
            }
            return store;
        } catch (MessagingException e) {
            close(store);
            throw e;
        }
    }

    Page list(Connection c, String category, Cursor before) throws MessagingException {
        Store store = connectImap(c);
        IMAPFolder folder = null;
        try {
            folder = find(store, category);
            if (folder == null) return new Page(List.of(), null, null);
            folder.open(Folder.READ_ONLY);
            Integer unread = "inbox".equals(category) ? Math.max(0, folder.getUnreadMessageCount()) : null;
            int end = before == null ? folder.getMessageCount() : find(folder, before).getMessageNumber() - 1;
            if (end <= 0) return new Page(List.of(), null, unread);
            int start = Math.max(1, end - PAGE + 1);
            Message[] slice = folder.getMessages(start, end);
            FetchProfile profile = new FetchProfile();
            profile.add(FetchProfile.Item.ENVELOPE);
            profile.add(FetchProfile.Item.FLAGS);
            profile.add(UIDFolder.FetchProfileItem.UID);
            folder.fetch(slice, profile);
            List<Row> rows = new ArrayList<>();
            for (int i = slice.length - 1; i >= 0; i--) {
                if (!slice[i].isExpunged() && !slice[i].isSet(Flags.Flag.DELETED)
                        && (!"starred".equals(category) || slice[i].isSet(Flags.Flag.FLAGGED))) {
                    rows.add(row(folder, slice[i]));
                }
            }
            String next = start > 1 ? key(folder, slice[0]) : null;
            return new Page(rows, next, unread);
        } finally {
            close(folder);
            close(store);
        }
    }

    InboxDelta notices(Connection c, long lastVersion, long afterUid) throws MessagingException {
        Store store = connectImap(c);
        IMAPFolder inbox = null;
        try {
            inbox = find(store, "inbox");
            inbox.open(Folder.READ_ONLY);
            long version = inbox.getUIDValidity();
            if (version <= 0) throw new MessagingException("IMAP does not provide stable message IDs");
            long next = inbox.getUIDNext();
            int count = inbox.getMessageCount();
            long high = next > 0 ? next - 1 : count == 0 ? 0 : inbox.getUID(inbox.getMessage(count));
            if (high < 0) throw new MessagingException("IMAP did not provide an inbox checkpoint");
            if (lastVersion != version) return new InboxDelta(version, high, List.of(), false);
            if (high <= afterUid) return new InboxDelta(version, afterUid, List.of(), false);

            // Only fetch UIDs and flags. No subject, sender, body, attachment or read change.
            long end = Math.min(high, afterUid + 60);
            Message[] batch = inbox.getMessagesByUID(afterUid + 1, end);
            FetchProfile flags = new FetchProfile();
            flags.add(FetchProfile.Item.FLAGS);
            flags.add(UIDFolder.FetchProfileItem.UID);
            if (batch.length > 0) inbox.fetch(batch, flags);
            var unread = new TreeSet<Long>();
            for (Message candidate : batch) {
                if (candidate == null || candidate.isExpunged()) continue;
                long uid = inbox.getUID(candidate);
                if (uid > afterUid && uid <= end && !candidate.isSet(Flags.Flag.SEEN)
                        && !candidate.isSet(Flags.Flag.DELETED)) unread.add(uid);
            }
            return new InboxDelta(version, end, List.copyOf(unread), end < high);
        } finally {
            close(inbox);
            close(store);
        }
    }

    Detail detail(Connection c, String folder, Cursor cursor) throws MessagingException, IOException {
        return withMessage(c, folder, cursor, Folder.READ_ONLY, (p, msg) -> {
            Parts parts = scanMessage(msg, true);
            String body = parts.plain.isBlank() ? parts.html : parts.plain;
            return new Detail(row(p, msg), body.isBlank() ? "（没有可显示的纯文本正文）" : body,
                parts.files.stream().map(f -> new Attachment(f.id(), f.name())).toList());
        });
    }

    Download download(Connection c, String folder, Cursor cursor, int id) throws MessagingException, IOException {
        return withMessage(c, folder, cursor, Folder.READ_ONLY, (p, msg) -> {
            Parts parts = scanMessage(msg, false);
            FilePart file = parts.files.stream().filter(f -> f.id() == id).findFirst()
                .orElseThrow(() -> new ServiceException("附件不存在"));
            try (InputStream stream = file.part().getInputStream()) {
                byte[] bytes = stream.readNBytes(ATTACH_BYTES + 1);
                if (bytes.length > ATTACH_BYTES) throw new ServiceException("仅支持下载 8 MB 以内的附件");
                return new Download(file.name(), bytes);
            }
        });
    }

    void update(Connection c, String category, Cursor cursor, String action) throws MessagingException, IOException {
        withMessage(c, category, cursor, Folder.READ_WRITE, (folder, msg) -> {
            switch (action) {
                case "read" -> msg.setFlag(Flags.Flag.SEEN, true);
                case "star" -> msg.setFlag(Flags.Flag.FLAGGED, true);
                case "unstar" -> msg.setFlag(Flags.Flag.FLAGGED, false);
                case "trash" -> {
                    if ("trash".equals(category)) throw new ServiceException("不会在此永久删除邮件");
                    move(folder, msg, "trash");
                }
                case "restore" -> {
                    if (!"trash".equals(category)) throw new ServiceException("只能恢复已删除的邮件");
                    move(folder, msg, "inbox");
                }
                default -> throw new ServiceException("不支持此邮件操作");
            }
            return null;
        });
    }

    private void move(IMAPFolder from, Message message, String target) throws MessagingException {
        IMAPFolder to = find(from.getStore(), target);
        if (to == null || from.getFullName().equalsIgnoreCase(to.getFullName())) {
            throw new ServiceException("没有可用的目标文件夹，邮件未被移动");
        }
        IMAPStore store = (IMAPStore) from.getStore();
        Message[] onlyThis = { message };
        try {
            if (store.hasCapability("MOVE")) from.moveMessages(onlyThis, to);
            else if (store.hasCapability("UIDPLUS")) {
                // Do not expunge messages that another client may already have marked deleted.
                from.copyMessages(onlyThis, to);
                message.setFlag(Flags.Flag.DELETED, true);
                from.expunge(onlyThis);
            } else {
                throw new ServiceException("服务商不支持安全移动，请使用邮箱服务商网页操作");
            }
        } catch (MessagingException ignored) {
            throw new ServiceException("无法确认邮件是否移动，请刷新检查源文件夹和目标文件夹");
        }
    }

    MimeMessage outgoing(Connection c, InternetAddress[] to, String subject, String body) throws MessagingException {
        MimeMessage message = new MimeMessage(session());
        message.setFrom(new InternetAddress(c.address()));
        message.setRecipients(Message.RecipientType.TO, to);
        message.setSubject(subject, "UTF-8");
        message.setText(body, "UTF-8");
        message.setSentDate(new Date());
        message.saveChanges();
        return message;
    }

    void send(Connection c, MimeMessage message) throws MessagingException {
        Transport transport = message.getSession().getTransport("smtps");
        try {
            transport.connect(c.provider().smtp(), c.smtpPort(), c.address(), c.secret());
            transport.sendMessage(message, message.getAllRecipients());
        } finally {
            close(transport);
        }
    }

    boolean saveSent(Connection c, MimeMessage message) {
        Store store = null;
        try {
            store = connectImap(c);
            IMAPFolder sent = find(store, "sent");
            if (sent == null) return false;
            // Providers may already archive SMTP messages. Only append when not found by Message-ID.
            sent.open(Folder.READ_ONLY);
            try {
                Message[] matches = sent.search(new jakarta.mail.search.MessageIDTerm(message.getMessageID()));
                if (matches.length > 0) return true;
            } finally {
                close(sent);
            }
            message.setFlag(Flags.Flag.SEEN, true);
            sent.appendMessages(new Message[]{message});
            return true;
        } catch (MessagingException ignored) {
            return false;
        } finally {
            close(store);
        }
    }

    private IMAPFolder find(Store store, String category) throws MessagingException {
        if (!FOLDERS.contains(category)) throw new ServiceException("文件夹无效");
        if ("inbox".equals(category) || "starred".equals(category)) return (IMAPFolder) store.getFolder("INBOX");
        Folder[] folders = store.getDefaultFolder().list("*");
        for (Folder candidate : folders) {
            if (!(candidate instanceof IMAPFolder f) || (f.getType() & Folder.HOLDS_MESSAGES) == 0) continue;
            for (String attribute : f.getAttributes()) if (ATTR.get(category).equalsIgnoreCase(attribute)) return f;
        }
        for (String candidate : ALIASES.get(category)) {
            Folder f = store.getFolder(candidate);
            if (f.exists() && (f.getType() & Folder.HOLDS_MESSAGES) != 0) return (IMAPFolder) f;
        }
        return null;
    }

    private static Message find(IMAPFolder folder, Cursor cursor) throws MessagingException {
        if (folder.getUIDValidity() != cursor.version()) throw new ServiceException("邮箱文件夹已变更，请刷新");
        Message message = folder.getMessageByUID(cursor.uid());
        if (message == null || message.isExpunged()) throw new ServiceException("邮件不存在或已移动，请刷新");
        return message;
    }

    private static String key(IMAPFolder folder, Message msg) throws MessagingException {
        return new Cursor(folder.getUIDValidity(), folder.getUID(msg)).toString();
    }

    private static Row row(IMAPFolder folder, Message msg) throws MessagingException {
        Address[] addresses = msg.getFrom();
        InternetAddress from = addresses != null && addresses.length > 0 && addresses[0] instanceof InternetAddress email ? email : null;
        Date date = msg.getSentDate();
        if (date == null) date = msg.getReceivedDate();
        return new Row(key(folder, msg), cut(from == null ? "未知发件人" : (from.getPersonal() == null ? from.getAddress() : from.getPersonal()), 254),
            from == null ? "" : cut(from.getAddress(), 254), cut(InternetAddress.toString(msg.getRecipients(Message.RecipientType.TO)), 1200),
            cut(msg.getSubject(), 400), date == null ? null : date.toInstant(), !msg.isSet(Flags.Flag.SEEN), msg.isSet(Flags.Flag.FLAGGED));
    }

    static String cut(String value, int limit) {
        if (value == null) return "";
        return value.length() <= limit ? value : value.substring(0, limit);
    }

    static Parts scanMessage(Message msg, boolean text) throws MessagingException, IOException {
        var parts = new Parts();
        try {
            int size = text ? msg.getSize() : -1;
            scan(msg, parts, 0, text && size >= 0 && size <= ATTACH_BYTES);
            return parts;
        } catch (MessagingException failure) {
            if (!(msg instanceof IMAPMessage remote) || !Arrays.stream(failure.getStackTrace())
                    .anyMatch(frame -> frame.getClassName().equals(IMAPMessage.class.getName())
                        && frame.getMethodName().equals("loadBODYSTRUCTURE"))) {
                throw failure;
            }
            int size = remote.getSize();
            if (size > ATTACH_BYTES) throw new ServiceException("该邮件过大，无法使用备用方式读取，请到原邮箱查看");
            // Some IMAP servers reject BODYSTRUCTURE for individual messages. Fetch the original
            // MIME with PEEK, cap the raw bytes, and parse locally without changing the SEEN flag.
            remote.setPeek(true);
            try (InputStream stream = remote.getMimeStream()) {
                byte[] raw = stream.readNBytes(ATTACH_BYTES + 1);
                if (raw.length == 0) throw failure;
                if (raw.length > ATTACH_BYTES) {
                    throw new ServiceException("该邮件过大，无法使用备用方式读取，请到原邮箱查看");
                }
                var fallback = new Parts();
                scan(new MimeMessage(session(), new ByteArrayInputStream(raw)), fallback, 0, text);
                return fallback;
            }
        }
    }

    static class Parts {
        int seen;
        String plain = "", html = "";
        final List<FilePart> files = new ArrayList<>();
    }
    private record FilePart(int id, String name, Part part) {}

    private static void scan(Part part, Parts parts, int depth, boolean text) throws MessagingException, IOException {
        if (depth > 12 || parts.seen >= MAX_PARTS) return;
        int id = ++parts.seen;
        String file = part.getFileName();
        if (file != null || Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())) {
            String name = file == null ? "attachment" : file;
            if (file != null) {
                try { name = MimeUtility.decodeText(file); } catch (java.io.UnsupportedEncodingException ignored) {}
            }
            name = cut(name.replaceAll("[\\p{Cntrl}/\\\\]", "_"), 180);
            parts.files.add(new FilePart(id, name.isBlank() ? "attachment" : name, part));
        } else if (part.isMimeType("multipart/*") && part.getContent() instanceof Multipart multi) {
            for (int i = 0; i < multi.getCount() && parts.seen < MAX_PARTS; i++) scan(multi.getBodyPart(i), parts, depth + 1, text);
        } else if (text && ((parts.plain.isBlank() && part.isMimeType("text/plain")) ||
                (parts.html.isBlank() && part.isMimeType("text/html")))) {
            String value;
            try (InputStream stream = part.getInputStream()) {
                String encoding = new jakarta.mail.internet.ContentType(part.getContentType()).getParameter("charset");
                Charset charset;
                try {
                    charset = encoding == null ? StandardCharsets.UTF_8 : Charset.forName(MimeUtility.javaCharset(encoding));
                } catch (IllegalArgumentException ignored) {
                    charset = StandardCharsets.UTF_8;
                }
                byte[] data = stream.readNBytes(BODY_BYTES + 1);
                value = new String(data, 0, Math.min(data.length, BODY_BYTES), charset);
                if (data.length > BODY_BYTES) value += "\n（正文过长，已截断）";
            }
            if (part.isMimeType("text/plain")) parts.plain = value;
            else {
                var document = Jsoup.parse(value);
                document.select("script,style,template,noscript").remove();
                parts.html = document.wholeText().strip();
            }
        }
    }

    private interface MessageOp<T> { T run(IMAPFolder folder, Message message) throws MessagingException, IOException; }
    private <T> T withMessage(Connection c, String category, Cursor cursor, int mode, MessageOp<T> op)
            throws MessagingException, IOException {
        Store store = connectImap(c);
        IMAPFolder folder = null;
        try {
            folder = find(store, category);
            if (folder == null) throw new ServiceException("邮箱文件夹不存在");
            folder.open(mode);
            return op.run(folder, find(folder, cursor));
        } finally {
            close(folder);
            close(store);
        }
    }

    private static void close(Folder folder) {
        try { if (folder != null && folder.isOpen()) folder.close(false); } catch (MessagingException ignored) {}
    }

    private static void close(Service service) {
        try { if (service != null && service.isConnected()) service.close(); } catch (MessagingException ignored) {}
    }
}
