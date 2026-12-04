import test from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const src = await readFile(
  new URL("../../../src/utils/giftIdeas.js", import.meta.url),
  "utf8"
);
const m = await import(
  `data:text/javascript;base64,${Buffer.from(src).toString("base64")}`
);

const today = new Date(2026, 11, 4);

test("gift status only moves forward through the four stages", () => {
  assert.equal(m.nextGiftStatus("idea"), "decided");
  assert.equal(m.nextGiftStatus("decided"), "purchased");
  assert.equal(m.nextGiftStatus("purchased"), "given");
  assert.equal(m.nextGiftStatus("given"), null);
  assert.equal(m.nextGiftStatus(undefined), null);
  assert.equal(m.giftStatusLabel("purchased"), "已购买");
  assert.equal(m.isGiftOpen("purchased"), true);
  assert.equal(m.isGiftOpen("given"), false);
  assert.equal(m.isGiftOpen(undefined), false);
});

test("amounts drop trailing zeros and the budget total ignores given ideas", () => {
  assert.equal(m.plainAmount(300), "300");
  assert.equal(m.plainAmount("300.50"), "300.5");
  assert.equal(m.plainAmount("abc"), "");
  assert.equal(
    m.giftBudgetTotal([
      { status: "idea", budgetAmount: 300 },
      { status: "decided", budgetAmount: "120.5" },
      { status: "given", budgetAmount: 999 },
      { status: "idea", budgetAmount: null }
    ]),
    420.5
  );
  assert.equal(m.giftBudgetTotal([{ status: "idea", budgetAmount: null }]), null);
});

test("countdown counts whole days in the local timezone", () => {
  assert.equal(m.daysUntil("2026-12-20", today), 16);
  assert.equal(m.daysUntil("2026-12-04", today), 0);
  assert.equal(m.daysUntil("2026-12-01T10:00:00", today), -3);
  assert.equal(m.daysUntil("", today), null);
  assert.equal(m.giftCountdown("2026-12-20", today), "还有 16 天");
  assert.equal(m.giftCountdown("2026-12-04", today), "今天");
  assert.equal(m.giftCountdown("2026-12-01", today), "已过去 3 天");
  assert.equal(m.giftCountdown(null, today), "");
});

test("the next occurrence follows the anniversary rules used by commemorations", () => {
  assert.equal(m.nextOccurrence({ date: "1990-12-20", repeat: true }, today), "2026-12-20");
  // 今天就是周年也算
  assert.equal(m.nextOccurrence({ date: "1990-12-04", repeat: true }, today), "2026-12-04");
  // 今年的周年已过：明年
  assert.equal(m.nextOccurrence({ date: "1990-01-02", repeat: true }, today), "2027-01-02");
  // 一次性的：只取原日期，已过不再出现
  assert.equal(m.nextOccurrence({ date: "2026-12-25", repeat: false }, today), "2026-12-25");
  assert.equal(m.nextOccurrence({ date: "2026-11-01", repeat: false }, today), null);
  // 2 月 29 日在平年落到 2 月最后一天
  assert.equal(m.nextOccurrence({ date: "2024-02-29", repeat: true }, new Date(2026, 0, 10)), "2026-02-28");
  assert.equal(m.nextOccurrence({ date: null, repeat: true }, today), null);
});

test("the preparation due date is a week before the occasion but never in the past", () => {
  assert.equal(m.suggestedDueDate("2026-12-20", today), "2026-12-13");
  assert.equal(m.suggestedDueDate("2026-12-08", today), "2026-12-04");
  assert.equal(m.suggestedDueDate("2026-11-30", today), "2026-12-04");
  assert.equal(m.suggestedDueDate("", today), "2026-12-04");
});

test("ideas are grouped by commemoration with the earliest occasion first", () => {
  const ideas = [
    { id: 12, commemorationId: 3, commemorationName: "妈妈生日", occurrenceDate: "2026-12-20", budgetAmount: 300, status: "idea" },
    { id: 15, commemorationId: null, commemorationName: null, occurrenceDate: "2026-12-05", budgetAmount: 50, status: "idea" },
    { id: 13, commemorationId: 3, commemorationName: "妈妈生日", occurrenceDate: "2026-12-18", budgetAmount: 120, status: "decided" },
    { id: 14, commemorationId: 4, commemorationName: "结婚纪念日", occurrenceDate: "2026-12-10", budgetAmount: null, status: "purchased" }
  ];
  const groups = m.groupGiftIdeas(ideas);
  assert.deepEqual(
    groups.map((g) => [g.key, g.title, g.date, g.budget, g.ideas.map((i) => i.id)]),
    [
      ["d4", "结婚纪念日", "2026-12-10", null, [14]],
      ["d3", "妈妈生日", "2026-12-18", 420, [13, 12]],
      ["none", "未关联纪念日", null, 50, [15]]
    ]
  );
  // 原数组不被改动
  assert.equal(ideas[0].id, 12);
  assert.deepEqual(m.groupGiftIdeas([]), []);
});
