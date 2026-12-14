package com.pnkx.web.service.mail;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pnkx.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PersonalMailNotificationsTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "PNKX_MAIL_TEST_MYSQL_URL", matches = "jdbc:mysql://127\\.0\\.0\\.1:\\d+/pnkx_mail_test(?:\\?.*)?")
    void onlyNewUnreadCreatesPrivateDeduplicatedStationMessages() throws Exception {
        var ds = new DriverManagerDataSource(System.getenv("PNKX_MAIL_TEST_MYSQL_URL"), "root", "pnkx_mail_test_only");
        var db = new JdbcTemplate(ds);
        new ResourceDatabasePopulator(
            new ClassPathResource("db/migration/V1.9.30__personal_mail.sql"),
            new ClassPathResource("db/migration/V1.9.31__personal_mail_notice.sql")).execute(ds);
        db.execute("""
            CREATE TABLE IF NOT EXISTS px_life_notification (
              id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
              user_id VARCHAR(64) NOT NULL, channel VARCHAR(16) NOT NULL,
              source_type VARCHAR(32), title VARCHAR(255) NOT NULL, content TEXT,
              send_time DATETIME NOT NULL, status CHAR(1), create_time DATETIME
            ) ENGINE=InnoDB
            """);
        var vault = new MailVault(Base64.getEncoder().encodeToString(new byte[32]));
        var protocol = mock(MailProtocol.class);
        var mail = new PersonalMailService(db, vault, protocol, new ObjectMapper());
        var notices = new PersonalMailNotifications(db, mail, protocol, vault, new DataSourceTransactionManager(ds));
        var a = mail.bind("mail-owner", new PersonalMailService.Bind(null, "qq", "notice-test@qq.com", "Synthetic", "test-only"));
        try {
            when(protocol.notices(any(), eq(0L), eq(0L))).thenReturn(new MailProtocol.InboxDelta(40,500,List.of(),false));
            assertThrows(ServiceException.class, () -> notices.setEnabled("different-owner", a.id(), true));
            assertEquals(0,count(db,"mail-owner"));
            assertTrue(notices.setEnabled("mail-owner",a.id(),true));
            assertTrue(notices.setEnabled("mail-owner",a.id(),true));
            verify(protocol,times(1)).notices(any(),eq(0L),eq(0L));
            assertEquals(0,count(db,"mail-owner"));
            assertEquals(500L,cursor(db,a.id()));
            assertEquals(true,mail.setup("mail-owner").get("notificationsAvailable"));

            when(protocol.notices(any(), eq(40L), eq(500L)))
                .thenReturn(new MailProtocol.InboxDelta(40,505,List.of(500L,501L,501L,504L),false));
            notices.scanDue();
            assertEquals(505L,cursor(db,a.id()));
            assertEquals(2,count(db,"mail-owner"));
            assertEquals(0,count(db,"different-owner"));
            assertEquals(2,db.queryForObject("""
                SELECT COUNT(*) FROM px_life_notification WHERE user_id='mail-owner'
                AND source_type='personal_mail' AND channel='in_app' AND status='0'
                """,Integer.class));
            notices.scanDue();
            assertEquals(2,count(db,"mail-owner"));

            when(protocol.notices(any(), eq(40L), eq(505L)))
                .thenReturn(new MailProtocol.InboxDelta(40,506,List.of(506L),false));
            db.execute("ALTER TABLE px_life_notification ADD CONSTRAINT mail_notice_fixture_fail CHECK (source_type <> 'personal_mail' OR source_type IS NULL OR user_id <> 'mail-owner' OR status = '2') NOT ENFORCED");
            // Existing notifications are kept: temporarily force the test constraint on new unread rows.
            db.update("UPDATE px_life_notification SET status='2' WHERE user_id='mail-owner'");
            db.execute("ALTER TABLE px_life_notification ALTER CHECK mail_notice_fixture_fail ENFORCED");
            due(db,a.id()); notices.scanDue();
            assertEquals(505L,cursor(db,a.id()));
            assertEquals(2,count(db,"mail-owner"));
            db.execute("ALTER TABLE px_life_notification DROP CHECK mail_notice_fixture_fail");
            due(db,a.id()); notices.scanDue();
            assertEquals(506L,cursor(db,a.id()));
            assertEquals(3,count(db,"mail-owner"));

            when(protocol.notices(any(), eq(40L), eq(506L)))
                .thenReturn(new MailProtocol.InboxDelta(41,20,List.of(),false));
            due(db,a.id()); notices.scanDue();
            assertEquals(20L,cursor(db,a.id()));
            assertEquals(3,count(db,"mail-owner"));

            when(protocol.notices(any(), eq(41L), eq(20L))).thenAnswer(call->{
                assertFalse(notices.setEnabled("mail-owner",a.id(),false));
                return new MailProtocol.InboxDelta(41,21,List.of(21L),false);
            });
            due(db,a.id()); notices.scanDue();
            assertEquals(3,count(db,"mail-owner"));
            assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM px_personal_mail_notice_cursor WHERE account_id=?",Integer.class,a.id()));
        } finally {
            notices.shutdown();
        }
    }

    private static int count(JdbcTemplate db,String owner) {
        return db.queryForObject("SELECT COUNT(*) FROM px_life_notification WHERE user_id=? AND source_type='personal_mail'",Integer.class,owner);
    }
    private static long cursor(JdbcTemplate db,String id) {
        return db.queryForObject("SELECT last_uid FROM px_personal_mail_notice_cursor WHERE account_id=?",Long.class,id);
    }
    private static void due(JdbcTemplate db,String id) {
        db.update("UPDATE px_personal_mail_notice_cursor SET next_check_at=TIMESTAMPADD(SECOND,-1,CURRENT_TIMESTAMP(3)) WHERE account_id=?",id);
    }
}
