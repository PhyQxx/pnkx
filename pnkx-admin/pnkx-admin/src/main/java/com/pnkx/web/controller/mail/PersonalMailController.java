package com.pnkx.web.controller.mail;

import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.web.service.mail.PersonalMailService;
import com.pnkx.web.service.mail.PersonalMailNotifications;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/myapp/mail")
public class PersonalMailController {
    private final PersonalMailService mail;
    private final PersonalMailNotifications notifications;
    public PersonalMailController(PersonalMailService mail, PersonalMailNotifications notifications) {
        this.mail = mail;
        this.notifications = notifications;
    }
    private String owner() { return SecurityUtils.getUserId(); }

    @ModelAttribute
    public void privateResponse(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
    }

    @PostMapping("/setup")
    public AjaxResult setup() { return AjaxResult.success(mail.setup(owner())); }

    @PostMapping("/accounts")
    public AjaxResult bind(@RequestBody PersonalMailService.Bind form) {
        return AjaxResult.success(mail.bind(owner(), form));
    }

    @DeleteMapping("/accounts/{id}")
    public AjaxResult unlink(@PathVariable String id) {
        mail.unlink(owner(), id);
        return AjaxResult.success();
    }

    public record NoticePreference(Boolean enabled) {}

    @PostMapping("/accounts/{id}/notification-preference")
    public AjaxResult notificationPreference(@PathVariable String id, @RequestBody NoticePreference preference) {
        if (preference.enabled() == null) return AjaxResult.error("请选择是否启用站内提醒");
        return AjaxResult.success(java.util.Map.of("enabled", notifications.setEnabled(owner(), id, preference.enabled())));
    }

    @PostMapping("/accounts/{id}/messages/query")
    public AjaxResult list(@PathVariable String id, @RequestParam String folder,
                           @RequestParam(required = false) String before) {
        return AjaxResult.success(mail.list(owner(), id, folder, before));
    }

    @PostMapping("/accounts/{id}/messages/{key}/read")
    public AjaxResult message(@PathVariable String id, @PathVariable String key, @RequestParam String folder) {
        return AjaxResult.success(mail.detail(owner(), id, folder, key));
    }

    @PostMapping("/accounts/{id}/messages/{key}/action")
    public AjaxResult action(@PathVariable String id, @PathVariable String key, @RequestBody Action body) {
        mail.action(owner(), id, body.folder(), key, body.type());
        return AjaxResult.success();
    }

    public record Action(String folder, String type) {}

    @PostMapping("/accounts/{id}/messages/{key}/attachments/{part}")
    public ResponseEntity<byte[]> attachment(@PathVariable String id, @PathVariable String key,
                                             @PathVariable int part, @RequestParam String folder) {
        var file = mail.download(owner(), id, folder, key, part);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(file.name(), StandardCharsets.UTF_8).build().toString())
            .body(file.bytes());
    }

    @PostMapping("/drafts/query")
    public AjaxResult drafts(@RequestParam(required = false) String accountId) {
        return AjaxResult.success(mail.drafts(owner(), accountId));
    }

    @PostMapping("/drafts")
    public AjaxResult draft(@RequestBody PersonalMailService.DraftInput form) {
        return AjaxResult.success(mail.saveDraft(owner(), form));
    }

    @DeleteMapping("/drafts/{id}")
    public AjaxResult removeDraft(@PathVariable String id) {
        mail.removeDraft(owner(), id);
        return AjaxResult.success();
    }

    @PostMapping("/send")
    public AjaxResult send(@RequestBody PersonalMailService.SendInput form) {
        return AjaxResult.success(mail.send(owner(), form));
    }
}
