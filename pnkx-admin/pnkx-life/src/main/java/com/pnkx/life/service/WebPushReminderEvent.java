package com.pnkx.life.service;

/** Carries station notification metadata for Web Push delivery (truncated by WebPushService). */
public record WebPushReminderEvent(String owner, String reminderId, String title, String body) {
    public WebPushReminderEvent(String owner, String reminderId) {
        this(owner, reminderId, null, null);
    }
}
