package com.pnkx.web.service.mail;

import com.pnkx.common.exception.ServiceException;
import jakarta.mail.MessagingException;
import org.eclipse.angus.mail.imap.IMAPMessage;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MailBodyStructureTest {
    private IMAPMessage brokenStructure(byte[] raw) throws Exception {
        var message = mock(IMAPMessage.class);
        when(message.getSize()).thenReturn(-1);
        var failure = new MessagingException("simulated invalid BODYSTRUCTURE");
        failure.setStackTrace(new StackTraceElement[] {
                new StackTraceElement(IMAPMessage.class.getName(), "loadBODYSTRUCTURE", "IMAPMessage.java", 1)
        });
        when(message.getFileName()).thenAnswer(call -> { throw failure; });
        when(message.getMimeStream()).thenReturn(new ByteArrayInputStream(raw));
        return message;
    }

    @Test
    void brokenStructureFallsBackToBoundedPeekMimeAndKeepsAttachmentIds() throws Exception {
        byte[] raw = ("Subject: fixture\r\nMIME-Version: 1.0\r\nContent-Type: multipart/mixed; boundary=parts\r\n\r\n"
            + "--parts\r\nContent-Type: text/html; charset=UTF-8\r\n\r\n"
            + "<p>fixture body</p><script>never display</script><img src=\"https://no-fetch.invalid/img\">\r\n"
            + "--parts\r\nContent-Type: text/plain\r\nContent-Disposition: attachment; filename=fixture.txt\r\n\r\nfixture file\r\n"
            + "--parts--\r\n").getBytes(StandardCharsets.UTF_8);
        var message = brokenStructure(raw);
        var parts = MailProtocol.scanMessage(message, true);
        assertEquals("fixture body", parts.html);
        assertEquals(1, parts.files.size());
        verify(message).setPeek(true);
        var attachmentsOnly = MailProtocol.scanMessage(brokenStructure(raw), false);
        assertTrue(attachmentsOnly.html.isBlank());
        assertEquals(parts.files.size(), attachmentsOnly.files.size());
    }

    @Test
    void fallbackDoesNotDownloadKnownLargeOriginalOrIgnoreStreamingLimit() throws Exception {
        var known = brokenStructure(new byte[0]);
        when(known.getSize()).thenReturn(9 * 1024 * 1024);
        assertThrows(ServiceException.class, () -> MailProtocol.scanMessage(known,true));
        verify(known, never()).getMimeStream();
        var unknown = brokenStructure(new byte[8 * 1024 * 1024 + 1]);
        assertThrows(ServiceException.class, () -> MailProtocol.scanMessage(unknown,true));
    }

    @Test
    void unrelatedTransportFailureDoesNotTriggerFallback() throws Exception {
        var message = mock(IMAPMessage.class);
        when(message.getFileName()).thenThrow(new MessagingException("different failure"));
        assertThrows(MessagingException.class, () -> MailProtocol.scanMessage(message,true));
        verify(message, never()).getMimeStream();
    }
}
