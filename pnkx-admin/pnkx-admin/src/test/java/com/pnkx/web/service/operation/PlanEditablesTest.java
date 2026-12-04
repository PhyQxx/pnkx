package com.pnkx.web.service.operation;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 确认前可编辑的草稿字段：与前端 planEditing.js 的 schemas 配套。 */
class PlanEditablesTest {
    @Test
    void everyPlanToolHasAStatusAndReferenceFieldsStayLocked() {
        // 可编辑：各工具放行的字段都会被 validate 重新校验
        assertEquals(Set.of("amount"), PlanEditables.fields("budget.set"));
        assertEquals(Set.of("title", "remindTime"), PlanEditables.fields("reminder.create"));
        assertEquals(Set.of("title", "author", "description", "targetFinishDate", "remark"), PlanEditables.fields("book.create"));
        assertEquals(Set.of("content", "chapterRef", "note"), PlanEditables.fields("book.excerpt.create"));
        assertEquals(Set.of("quantity", "unit", "category", "location", "expiryDate", "lowStockThreshold"),
                PlanEditables.fields("inventory.add"));
        assertEquals(Set.of("quantity"), PlanEditables.fields("inventory.use"));
        assertEquals(Set.of("targetQuantity"), PlanEditables.fields("inventory.adjust"));
        assertEquals(Set.of("name", "recipient", "occurrenceDate", "budgetAmount", "remark"), PlanEditables.fields("gift.idea.create"));

        // 只读查询、删除、状态流转、网页转内容（内容在 payload 里）不支持编辑
        for (String code : new String[] {"budget.delete", "bookkeeping.update", "bookkeeping.delete", "reminder.toggle",
                "reminder.delete", "web_to_content.convert", "book.update", "book.progress", "gift.idea.status",
                "shopping.manage", "assignment.transfer", "web_to_content"}) {
            assertNull(PlanEditables.fields(code), code);
        }
        assertNull(PlanEditables.fields(null));
    }

    @Test
    void referenceFieldsAreNeverEditable() {
        for (String code : new String[] {"budget.set", "reminder.create", "book.create", "book.excerpt.create",
                "inventory.add", "inventory.use", "inventory.adjust", "gift.idea.create", "todo.create", "note.create"}) {
            Set<String> fields = PlanEditables.fields(code);
            for (String locked : new String[] {"id", "itemId", "bookId", "chapterId", "ideaId", "commemorationId",
                    "recordId", "budgetId", "reminderId", "bookHash", "ideaHash", "sourceHash", "operationPlanId", "owner"}) {
                assertFalse(fields.contains(locked), code + " 不应允许编辑 " + locked);
            }
        }
    }
}
