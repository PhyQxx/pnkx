package com.pnkx.life.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiIntentRulesTest {
    @Test
    void legacyWriteIntentsStayWriteRegardlessOfAction() {
        assertTrue(AiIntentRules.isWrite("bookkeeping", null));
        assertTrue(AiIntentRules.isWrite("content_publish", null));
        assertTrue(AiIntentRules.isWrite("web_to_content", null));
        assertFalse(AiIntentRules.isWrite("analysis", null));
        assertFalse(AiIntentRules.isWrite("chat", null));
        assertFalse(AiIntentRules.isWrite(null, null));
    }

    @Test
    void noteIsOnlyAWriteWhenCreating() {
        assertTrue(AiIntentRules.isWrite("note", "create"));
        assertFalse(AiIntentRules.isWrite("note", "search"));
        assertTrue(AiIntentRules.isWrite("note", " Create "));
        assertFalse(AiIntentRules.isWrite("note", null));
    }

    @Test
    void mixedIntentsTreatListedReadActionsAsReadOnly() {
        assertFalse(AiIntentRules.isWrite("budget_manage", "query"));
        assertFalse(AiIntentRules.isWrite("bookkeeping_manage", "duplicates"));
        assertFalse(AiIntentRules.isWrite("reminder_manage", "list"));
        assertFalse(AiIntentRules.isWrite("reading_manage", "list_excerpts"));
        assertFalse(AiIntentRules.isWrite("family_inventory", "list_expiry"));
        assertFalse(AiIntentRules.isWrite("gift_plan", "suggest"));
    }

    @Test
    void mixedIntentsTreatEveryOtherActionAsWrite() {
        assertTrue(AiIntentRules.isWrite("budget_manage", "set"));
        assertTrue(AiIntentRules.isWrite("bookkeeping_manage", "delete"));
        assertTrue(AiIntentRules.isWrite("reminder_manage", "create"));
        assertTrue(AiIntentRules.isWrite("reading_manage", "add_excerpt"));
        assertTrue(AiIntentRules.isWrite("family_inventory", "use"));
        assertTrue(AiIntentRules.isWrite("gift_plan", "status"));
        // 动作缺失或陌生时按写库处理，走更严的置信度阈值
        assertTrue(AiIntentRules.isWrite("reminder_manage", null));
        assertTrue(AiIntentRules.isWrite("family_inventory", "something-new"));
    }
}
