package com.pnkx.web.service.operation;

import java.util.Map;
import java.util.Set;

/**
 * 确认前可编辑的草稿字段（按工具）。只放行各执行工具 validate 会重新校验的字段；
 * 与前端 planEditing.js 的 schemas 配套：前端列出的字段必须是这里的子集。
 * 引用类字段（账单编号、纪念日编号、行指纹等）不允许改，要换对象请重新生成草稿。
 */
final class PlanEditables {
  private static final Map<String, Set<String>> FIELDS =
      Map.ofEntries(
          Map.entry("todo.create", Set.of("content", "planStartTime", "planEndTime", "label", "dueDate")),
          Map.entry("note.create", Set.of("title", "content")),
          Map.entry("recipe.create", Set.of("title", "notes", "servings", "ingredients")),
          Map.entry("diary.create", Set.of("content", "date", "mood")),
          Map.entry("commemoration.create", Set.of("name", "date", "repeat")),
          Map.entry("bookkeeping.create", Set.of("money", "remark")),
          Map.entry("content.publish", Set.of("title", "content", "tags")),
          Map.entry("budget.set", Set.of("amount")),
          Map.entry("reminder.create", Set.of("title", "remindTime")),
          Map.entry("book.create", Set.of("title", "author", "description", "targetFinishDate", "remark")),
          Map.entry("book.excerpt.create", Set.of("content", "chapterRef", "note")),
          Map.entry("inventory.add",
              Set.of("quantity", "unit", "category", "location", "expiryDate", "lowStockThreshold")),
          Map.entry("inventory.use", Set.of("quantity")),
          Map.entry("inventory.adjust", Set.of("targetQuantity")),
          Map.entry("gift.idea.create", Set.of("name", "recipient", "occurrenceDate", "budgetAmount", "remark")));

  private PlanEditables() {}

  /** 该工具可编辑的字段；不支持编辑的工具返回 null */
  static Set<String> fields(String code) {
    return code == null ? null : FIELDS.get(code);
  }
}
