package com.pnkx.web.controller.mail;

import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.web.service.mail.PersonalMailService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PersonalMailControllerTest {
    @Test
    void privateQueriesUseAuthenticatedOwnerAndAreNeverHttpCacheable() throws Exception {
        var service = mock(PersonalMailService.class);
        when(service.setup("alice")).thenReturn(Map.of("enabled", true));
        when(service.download("alice","a","inbox","1-1",2))
            .thenReturn(new PersonalMailService.AttachmentFile("附件.txt", "test fixture".getBytes(StandardCharsets.UTF_8)));
        var mvc = MockMvcBuilders.standaloneSetup(new PersonalMailController(service, mock(com.pnkx.web.service.mail.PersonalMailNotifications.class))).build();
        try (var auth = mockStatic(SecurityUtils.class)) {
            auth.when(SecurityUtils::getUserId).thenReturn("alice");
            mvc.perform(post("/myapp/mail/setup").param("owner","bob"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(jsonPath("$.data.enabled").value(true));
            mvc.perform(get("/myapp/mail/setup")).andExpect(status().isMethodNotAllowed());
            mvc.perform(post("/myapp/mail/accounts/a/messages/1-1/attachments/2").param("folder","inbox"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(header().string("X-Content-Type-Options","nosniff"))
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
                .andExpect(content().string("test fixture"));
        }
        verify(service).setup("alice");
        verify(service).download("alice","a","inbox","1-1",2);
        verifyNoMoreInteractions(service);
    }
}
