/** Same cases as the phone's GoalsTest and GoalLabelsTest, in the same time zone (Europe/London), so both apps agree. */
import { describe, expect, it } from "vitest";
import { localDate } from "./dates";
import { achievedLabel, amountText, entryLabel, goalProgress, goalStatus, parseAmount, pastPeriods, periodLabel, periodStart, progressLabel, repeatLabel, resetOf, statusLabel, summarizeGoals, summaryLabel, whenText, withUnit } from "./goals";
import type { Goal, GoalEntry } from "./types";

const day = (y: number, m: number, d: number) => localDate(y, m, d);
const at = (y: number, m: number, d: number, h = 0, min = 0) => localDate(y, m, d, h, min);

const goal = (over: Partial<Goal> = {}): Goal => ({
  id: "g", user_id: "u", updated_at: 0, deleted: 0, commitment_id: "c", title: "Goal", description: null,
  mode: "weekly", repeat_days: null, unit: null, target: null, period: null, sort_order: 0, ...over,
});
const entry = (id: string, done_at: number, amount: number | null, over: Partial<GoalEntry> = {}): GoalEntry => ({
  id, user_id: "u", updated_at: 0, deleted: 0, goal_id: "g", done_at, amount, remarks: null, ...over,
});

describe("weekly goals", () => {
  const g = goal({ mode: "weekly" });
  it("never done is open until Sunday", () => {
    expect(goalStatus(g, null, day(2026, 11, 18))).toEqual({ state: "open", dueDay: day(2026, 11, 22), overdueDays: 0 });
  });
  it("done on Monday counts for the whole week and reopens the next Monday", () => {
    expect(goalStatus(g, at(2026, 11, 16, 9), day(2026, 11, 22))).toEqual({ state: "done", nextDay: day(2026, 11, 23) });
  });
  it("done on Sunday does not count for the next week", () => {
    expect(goalStatus(g, at(2026, 11, 15, 22), day(2026, 11, 16))).toEqual({ state: "open", dueDay: day(2026, 11, 22), overdueDays: 0 });
  });
});

describe("monthly goals", () => {
  const g = goal({ mode: "monthly" });
  it("due by the last day of each month length", () => {
    expect(goalStatus(g, null, day(2026, 2, 10))).toMatchObject({ state: "open", dueDay: day(2026, 2, 28) });
    expect(goalStatus(g, null, day(2028, 2, 10))).toMatchObject({ state: "open", dueDay: day(2028, 2, 29) });
    expect(goalStatus(g, null, day(2026, 4, 10))).toMatchObject({ state: "open", dueDay: day(2026, 4, 30) });
    expect(goalStatus(g, null, day(2026, 12, 10))).toMatchObject({ state: "open", dueDay: day(2026, 12, 31) });
  });
  it("done this month reopens on the 1st, across the year end", () => {
    expect(goalStatus(g, at(2026, 12, 1, 8), day(2026, 12, 31))).toEqual({ state: "done", nextDay: day(2027, 1, 1) });
    expect(goalStatus(g, at(2026, 11, 30, 23), day(2026, 12, 1))).toMatchObject({ state: "open" });
  });
});

describe("interval goals", () => {
  const g = goal({ mode: "interval", repeat_days: 3 });
  it("never done is due today", () => expect(goalStatus(g, null, day(2026, 11, 18))).toEqual({ state: "open", dueDay: day(2026, 11, 18), overdueDays: 0 }));
  it("not yet due", () => expect(goalStatus(g, at(2026, 11, 17, 10), day(2026, 11, 18))).toEqual({ state: "done", nextDay: day(2026, 11, 20) }));
  it("due exactly N days after", () => expect(goalStatus(g, at(2026, 11, 15, 10), day(2026, 11, 18))).toEqual({ state: "open", dueDay: day(2026, 11, 18), overdueDays: 0 }));
  it("overdue counts the days past", () => expect(goalStatus(g, at(2026, 11, 10, 10), day(2026, 11, 18))).toEqual({ state: "open", dueDay: day(2026, 11, 13), overdueDays: 5 }));
});

describe("goals that reset", () => {
  const saving = goal({ mode: "total", unit: "€", target: 300, period: "monthly" });
  it("a monthly total counts only this month", () => {
    const e = [entry("a", at(2026, 10, 20), 120), entry("b", at(2026, 11, 3), 100), entry("c", at(2026, 11, 17), 50)];
    const p = goalProgress(saving, e, day(2026, 11, 18));
    expect(p.value).toBe(150);
    expect(p.achievedAt).toBeNull();
    expect(p.fraction).toBe(0.5);
    expect(goalProgress(saving, e, day(2026, 10, 25)).value).toBe(120);
  });
  it("is reached within the month and starts again the next", () => {
    const e = [entry("a", at(2026, 10, 2), 200), entry("b", at(2026, 10, 28), 150)];
    expect(goalProgress(saving, e, day(2026, 10, 30)).achievedAt).toBe(at(2026, 10, 28));
    expect(goalProgress(saving, e, day(2026, 11, 1))).toMatchObject({ value: 0, achievedAt: null });
  });
  it("lists every past month since the first entry, misses included", () => {
    const e = [entry("a", at(2026, 9, 10), 320), entry("c", at(2026, 11, 3), 100)];
    const past = pastPeriods(saving, e, day(2026, 11, 18));
    expect(past.map((r) => r.start)).toEqual([day(2026, 10, 1), day(2026, 9, 1)]);
    expect(past[0]).toMatchObject({ logged: false });
    expect(past[0].progress.achievedAt).toBeNull();
    expect(past[1].logged).toBe(true);
    expect(past[1].progress).toMatchObject({ value: 320 });
    expect(past[1].progress.achievedAt).not.toBeNull();
  });
  it("weekly periods run Monday to Sunday", () => {
    expect(periodStart("weekly", day(2026, 11, 22))).toBe(day(2026, 11, 16));
    expect(periodStart("weekly", day(2026, 11, 23))).toBe(day(2026, 11, 23));
    expect(periodStart("monthly", day(2026, 11, 30))).toBe(day(2026, 11, 1));
  });
  it("the summary uses the current period, not the all-time total", () => {
    const last = [entry("a", at(2026, 10, 10), 500)];
    expect(summarizeGoals([saving], new Map([["g", last]]), day(2026, 11, 18)).achieved).toBe(0);
    expect(summarizeGoals([saving], new Map([["g", [...last, entry("b", at(2026, 11, 2), 300)]]]), day(2026, 11, 18)).achieved).toBe(1);
  });
  it("only number goals reset, and it shows in the words", () => {
    expect(resetOf(goal({ mode: "weekly", period: "monthly" }))).toBeNull();
    expect(resetOf(goal({ mode: "total" }))).toBeNull();
    expect(repeatLabel(saving)).toBe("Monthly running total");
    expect(periodLabel("monthly", day(2026, 10, 1), day(2026, 11, 18))).toBe("October");
    expect(periodLabel("monthly", day(2025, 12, 1), day(2026, 11, 18))).toBe("December 2025");
    expect(periodLabel("weekly", day(2026, 11, 9), day(2026, 11, 18))).toBe("Week of 9 Nov");
  });
});

describe("lower is better goals", () => {
  const g = goal({ mode: "lowest", unit: "min", target: 25 });
  it("keeps the lowest value and reaches the target at or under it", () => {
    const p = goalProgress(g, [entry("a", at(2026, 11, 1), 31), entry("b", at(2026, 11, 8), 27), entry("c", at(2026, 11, 15), 24.5), entry("d", at(2026, 11, 22), 26)]);
    expect(p.value).toBe(24.5);
    expect(p.achievedAt).toBe(at(2026, 11, 15));
    expect(p.fraction).toBe(1);
  });
  it("is not achieved above the target, and shows how close it is", () => {
    const p = goalProgress(g, [entry("a", at(2026, 11, 1), 31), entry("b", at(2026, 11, 8), 27.5)]);
    expect(p.value).toBe(27.5);
    expect(p.achievedAt).toBeNull();
    expect(p.fraction).toBeCloseTo(25 / 27.5);
  });
  it("is not achieved any more when the best entry is deleted", () => {
    const p = goalProgress(g, [entry("a", at(2026, 11, 1), 27), entry("c", at(2026, 11, 15), 24, { deleted: 1 })]);
    expect(p.value).toBe(27);
    expect(p.achievedAt).toBeNull();
  });
  it("with no entries has no value yet", () => expect(goalProgress(g, [])).toMatchObject({ value: 0, achievedAt: null, fraction: 0 }));
  it("counts as achieved in the summary", () => {
    const byGoal = new Map([["g", [entry("c", at(2026, 11, 15), 24)]]]);
    expect(summarizeGoals([g], byGoal, day(2026, 11, 18))).toEqual({ total: 1, due: 0, achieved: 1 });
  });
});

describe("one-off goals", () => {
  const g = goal({ mode: "once" });
  it("not done has no day", () => expect(goalStatus(g, null, day(2026, 11, 18))).toEqual({ state: "undated" }));
  it("stays finished on the day it was done", () => {
    expect(goalStatus(g, at(2026, 1, 5, 10), day(2026, 1, 5))).toEqual({ state: "finished", day: day(2026, 1, 5) });
    expect(goalStatus(g, at(2026, 1, 5, 10), day(2027, 6, 1))).toEqual({ state: "finished", day: day(2026, 1, 5) });
  });
  it("an open one counts as due in the summary", () => {
    const done = new Map([["b", [entry("e", at(2026, 11, 10), null, { goal_id: "b" })]]]);
    expect(summarizeGoals([goal({ id: "a", mode: "once" }), goal({ id: "b", mode: "once" })], done, day(2026, 11, 18))).toEqual({ total: 2, due: 1, achieved: 0 });
  });
  it("has words", () => {
    expect(repeatLabel(g)).toBe("One-off");
    expect(statusLabel(g, { state: "undated" }, day(2026, 11, 18))).toBe("Not done yet");
    expect(statusLabel(g, { state: "finished", day: day(2026, 11, 5) }, day(2026, 11, 18))).toBe("Done 5 Nov");
    expect(statusLabel(g, { state: "finished", day: day(2026, 1, 5) }, day(2027, 1, 1))).toBe("Done 5 Jan 2026");
  });
});

describe("number goals", () => {
  it("total adds up, with decimals, and remembers when the target was reached", () => {
    const g = goal({ mode: "total", target: 100, unit: "reps" });
    const p = goalProgress(g, [entry("a", 1000, 40.5), entry("b", 2000, 40), entry("c", 3000, 30)]);
    expect(p).toMatchObject({ value: 110.5, target: 100, achievedAt: 3000, fraction: 1 });
  });
  it("best keeps the highest", () => {
    const g = goal({ mode: "best", target: 100, unit: "kg" });
    expect(goalProgress(g, [entry("a", 1000, 80), entry("b", 2000, 95), entry("c", 3000, 90)])).toMatchObject({ value: 95, achievedAt: null });
    expect(goalProgress(g, [entry("a", 1000, 80), entry("b", 2000, 102)]).achievedAt).toBe(2000);
  });
  it("without a target it is never achieved", () => {
    expect(goalProgress(goal({ mode: "total" }), [entry("a", 1, 5)])).toMatchObject({ value: 5, achievedAt: null, fraction: null });
  });
  it("deleted entries are ignored, and dropping under the target un-achieves it", () => {
    const g = goal({ mode: "total", target: 10 });
    expect(goalProgress(g, [entry("a", 1, 6), entry("b", 2, 6, { deleted: 1 })])).toMatchObject({ value: 6, achievedAt: null });
  });
  it("summaries count open repeating goals and reached targets", () => {
    const goals = [goal({ id: "w", mode: "weekly" }), goal({ id: "t", mode: "total", target: 5 }), goal({ id: "b", mode: "best", target: 100 })];
    const by = new Map([["t", [entry("a", 1, 5, { goal_id: "t" })]], ["b", [entry("b", 1, 50, { goal_id: "b" })]]]);
    expect(summarizeGoals(goals, by, day(2026, 11, 18))).toEqual({ total: 3, due: 1, achieved: 1 });
  });
});

describe("words", () => {
  const today = day(2026, 11, 18);
  it("amounts", () => {
    expect(amountText(42)).toBe("42");
    expect(amountText(42.5)).toBe("42.5");
    expect(amountText(0.125)).toBe("0.13");
    expect(withUnit(42, "reps")).toBe("42 reps");
    expect(withUnit(42, null)).toBe("42");
    expect(parseAmount("12,5")).toBe(12.5);
    expect(parseAmount("")).toBeNull();
    expect(parseAmount("abc")).toBeNull();
  });
  it("repeat and status", () => {
    expect(repeatLabel(goal({ mode: "interval", repeat_days: 1 }))).toBe("The day after done");
    expect(repeatLabel(goal({ mode: "interval", repeat_days: 3 }))).toBe("3 days after done");
    expect(statusLabel(goal(), { state: "open", dueDay: day(2026, 11, 22), overdueDays: 0 }, today)).toBe("Due by Sunday");
    expect(statusLabel(goal(), { state: "open", dueDay: today, overdueDays: 0 }, today)).toBe("Due today");
    expect(statusLabel(goal({ mode: "interval" }), { state: "open", dueDay: day(2026, 11, 16), overdueDays: 2 }, today)).toBe("2 days overdue");
    expect(statusLabel(goal(), { state: "done", nextDay: day(2026, 11, 23) }, today)).toBe("Done this week");
    expect(statusLabel(goal({ mode: "interval" }), { state: "done", nextDay: day(2026, 11, 19) }, today)).toBe("Next tomorrow");
  });
  it("progress, achieved, entries and summary", () => {
    const g = goal({ mode: "total", unit: "reps", target: 100 });
    expect(progressLabel(g, goalProgress(g, [entry("a", 1, 42)]))).toBe("42 / 100 reps");
    expect(achievedLabel(day(2026, 1, 1))).toBe("Achieved 1 Jan");
    expect(entryLabel("total", 20, "reps")).toBe("+20 reps");
    expect(entryLabel("best", 100, "kg")).toBe("100 kg");
    expect(entryLabel("weekly", null, null)).toBeNull();
    expect(summaryLabel({ total: 0, due: 0, achieved: 0 })).toBe("Nothing here yet");
    expect(summaryLabel({ total: 3, due: 2, achieved: 1 })).toBe("2 due, 1 achieved");
    expect(summaryLabel({ total: 2, due: 0, achieved: 0 })).toBe("Up to date");
  });
  it("timeline dates", () => {
    expect(whenText(at(2026, 11, 18, 12, 25), today)).toBe("Today, 12:25");
    expect(whenText(at(2026, 11, 17, 9, 5), today)).toBe("Yesterday, 09:05");
    expect(whenText(at(2026, 11, 6, 18, 2), today)).toBe("Fri 6 Nov, 18:02");
    expect(whenText(at(2025, 12, 31, 23, 59), today)).toBe("Wed 31 Dec 2025, 23:59");
  });
});
