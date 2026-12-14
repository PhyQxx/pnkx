package com.pnkx.web.service.mail;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pnkx.common.exception.ServiceException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PersonalMailTest {
    private static final MailVault VAULT = new MailVault(Base64.getEncoder().encodeToString(new byte[32]));

    @Test
    void credentialEncryptionUsesFreshNonceAndOwnerContext() {
        String first = VAULT.seal("test-authorization", "alice:account");
        String second = VAULT.seal("test-authorization", "alice:account");
        assertNotEquals(first, second);
        assertFalse(first.contains("test-authorization"));
        assertEquals("test-authorization", VAULT.open(first, "alice:account"));
        assertThrows(ServiceException.class, () -> VAULT.open(first, "bob:account"));
        assertThrows(ServiceException.class, () -> VAULT.open(first, "alice:other-account"));
        assertFalse(new MailVault("not-base64").enabled());
    }

    @Test
    void disabledFeatureDoesNotTouchMailDatabaseOrTransport() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        MailProtocol transport = mock(MailProtocol.class);
        var service = new PersonalMailService(db, new MailVault(""), transport, new ObjectMapper());
        assertEquals(false, service.setup("alice").get("enabled"));
        assertEquals("key_required", service.setup("alice").get("status"));
        assertThrows(ServiceException.class, () -> service.list("alice", "x", "inbox", null));
        verifyNoInteractions(db, transport);
    }

    @Test
    void fixedProviderPreventsAddressMismatchAndEndpointInput() {
        assertEquals("smtp.qq.com", MailProviders.select("qq", MailProviders.address("example@foxmail.com")).smtp());
        assertEquals("imap.126.com", MailProviders.select("126", MailProviders.address("example@126.com")).imap());
        assertThrows(ServiceException.class, () -> MailProviders.select("localhost", "a@qq.com"));
        assertThrows(ServiceException.class, () -> MailProviders.select("qq", "a@other.example"));
        assertThrows(ServiceException.class, () -> PersonalMailService.recipients("a@example.test\nb@example.test"));
        assertEquals(2, PersonalMailService.recipients("a@example.test；b@example.test,a@example.test").length);
        assertThrows(ServiceException.class, () -> MailProtocol.Cursor.parse("1-4294967296"));
        assertEquals("12-30", MailProtocol.Cursor.parse("12-30").toString());
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "PNKX_MAIL_TEST_MYSQL_URL", matches = "jdbc:mysql://127\\.0\\.0\\.1:\\d+/pnkx_mail_test(?:\\?.*)?")
    void migrationOwnershipAndIdempotencyAgainstDisposableMysql(@TempDir Path migrations) throws Exception {
        var ds = new DriverManagerDataSource(System.getenv("PNKX_MAIL_TEST_MYSQL_URL"), "root", "pnkx_mail_test_only");
        var db = new JdbcTemplate(ds);
        var transport = mock(MailProtocol.class);
        var service = new PersonalMailService(db, VAULT, transport, new ObjectMapper());
        Files.writeString(migrations.resolve("V1.9.29__existing_feature.sql"), "CREATE TABLE mail_unrelated_fixture (id INT PRIMARY KEY);");
        String next="V1.9.30__personal_mail.sql";
        try (var stream = new ClassPathResource("db/migration/" + next).getInputStream()) {
            Files.copy(stream, migrations.resolve(next));
        }
        String location = "filesystem:" + migrations.toAbsolutePath();
        Flyway.configure().dataSource(ds).locations(location).target("1.9.29").load().migrate();
        assertEquals("migration_required", service.setup("alice").get("status"));
        verifyNoInteractions(transport);
        Flyway.configure().dataSource(ds).locations(location).load().migrate();
        assertEquals("ready", service.setup("alice").get("status"));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM mail_unrelated_fixture", Integer.class));
        var acct = service.bind("alice", new PersonalMailService.Bind(null, "qq", "alice@qq.com", "test", "local-auth"));
        assertNotEquals("local-auth", db.queryForObject("SELECT secret FROM px_personal_mail_account WHERE id=?", String.class, acct.id()));
        assertEquals(List.of(), service.setup("bob").get("accounts"));
        assertThrows(ServiceException.class, () -> service.list("bob", acct.id(), "inbox", null));
        assertThrows(ServiceException.class, () -> service.unlink("bob", acct.id()));
        assertThrows(ServiceException.class, () -> service.bind("bob", new PersonalMailService.Bind(acct.id(), "qq", "alice@qq.com", "", "other")));

        var compose = new PersonalMailService.Compose("local@example.test", "仅测试", "不应存成明文");
        var draft = service.saveDraft("alice", new PersonalMailService.DraftInput(null, acct.id(), compose));
        assertFalse(db.queryForObject("SELECT payload FROM px_personal_mail_draft WHERE id=?", String.class, draft.id()).contains(compose.body()));
        assertEquals(compose, service.drafts("alice", acct.id()).getFirst().content());
        assertThrows(ServiceException.class, () -> service.drafts("bob", acct.id()));
        service.removeDraft("bob", draft.id());
        assertEquals(1, service.drafts("alice", null).size());
        assertThrows(ServiceException.class,
            () -> service.saveDraft("bob", new PersonalMailService.DraftInput(draft.id(), acct.id(), compose)));

        var mime = new MimeMessage(MailProtocol.session());
        when(transport.outgoing(any(), any(), anyString(), anyString())).thenReturn(mime);
        when(transport.saveSent(any(), any())).thenReturn(false);
        var attempt = new PersonalMailService.SendInput("e81258e2-570c-4fbc-9610-0ce615f0c555", acct.id(), compose);
        assertEquals("sent_unfiled", service.send("alice", attempt).status());
        assertEquals("sent_unfiled", service.send("alice", attempt).status());
        verify(transport, times(1)).send(any(), any());

        doThrow(new MessagingException("simulated uncertain delivery")).when(transport).send(any(), any());
        var uncertain = new PersonalMailService.SendInput("e81258e2-570c-4fbc-9610-0ce615f0c556", acct.id(), compose);
        assertEquals("unknown", service.send("alice", uncertain).status());
        assertEquals("unknown", service.send("alice", uncertain).status());
        verify(transport, times(2)).send(any(), any());
        service.unlink("alice", acct.id());
        assertEquals(List.of(), service.drafts("alice", null));
    }
}
