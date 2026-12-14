package com.pnkx.life.service;

/** Contains no reminder text, credentials or personal data for the lock screen. */
public record WebPushReminderEvent(String owner, String reminderId) {}
