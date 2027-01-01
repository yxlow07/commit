import { addDays, daysBetween, startOfDay, startOfWeek } from "./dates";
import type { Goal, GoalEntry, GoalMode } from "./types";

/**
 * Goal rules, ported from the phone's domain/Goals.kt and ui/format/GoalLabels.kt. Repeating goals use calendar
 * weeks (Monday to Sunday) and calendar months: a weekly goal done on Wednesday is done until Monday, and due
 * again (by the next Sunday) from then. An interval goal is due N days after the day it was last done, and
 * never done means due today. Days are local-midnight epoch ms, as everywhere in this folder.
 */

export const repeats = (g: Pick<Goal, "mode">) => g.mode === "weekly" || g.mode === "monthly" || g.mode === "interval";
export const isNumeric = (g: Pick<Goal, "mode">) => g.mode === "total" || g.mode === "best" || g.mode === "lowest";
/** Best goals keep one value: the highest ("best") or, for a time or a weight to lose, the lowest ("lowest"). */
export const keepsBest = (g: Pick<Goal, "mode">) => g.mode === "best" || g.mode === "lowest";
/** Goals that are ticked off (with remarks) rather than given an amount: the repeating ones and one-offs. */
export const ticks = (g: Pick<Goal, "mode">) => !isNumeric(g);

export type GoalPeriod = "weekly" | "monthly";

/** When a number goal starts again (each calendar week or month), or null: only number goals reset. */
export const resetOf = (g: Pick<Goal, "mode" | "period">): GoalPeriod | null => (isNumeric(g) && (g.period === "weekly" || g.period === "monthly") ? g.period : null);

/**
 * Still to do (by [dueDay], the last day to do it; [overdueDays] above 0 only for interval goals), done until [nextDay],
 * or, for a one-off goal, not done yet with no day ("undated") or done on [day] for good ("finished").
 */
export type GoalStatus =
  | { state: "open"; dueDay: number; overdueDays: number }
  | { state: "done"; nextDay: number }
  | { state: "undated" }
  | { state: "finished"; day: number };

const monthStart = (day: number, offset = 0) => {
  const d = new Date(day);
  return new Date(d.getFullYear(), d.getMonth() + offset, 1).getTime();
};

/** Where a repeating goal stands on [today] (a day), given when it was last done. */
export function goalStatus(goal: Pick<Goal, "mode" | "repeat_days">, lastDoneAt: number | null, today: number): GoalStatus {
  const lastDone = lastDoneAt == null ? null : startOfDay(lastDoneAt);
  if (goal.mode === "once") return lastDone != null ? { state: "finished", day: lastDone } : { state: "undated" };
  if (goal.mode === "weekly") {
    const monday = startOfWeek(today);
    return lastDone != null && lastDone >= monday ? { state: "done", nextDay: addDays(monday, 7) } : { state: "open", dueDay: addDays(monday, 6), overdueDays: 0 };
  }
  if (goal.mode === "monthly") {
    const first = monthStart(today);
    return lastDone != null && lastDone >= first
      ? { state: "done", nextDay: monthStart(today, 1) }
      : { state: "open", dueDay: addDays(monthStart(today, 1), -1), overdueDays: 0 };
  }
  if (lastDone == null) return { state: "open", dueDay: today, overdueDays: 0 };
  const next = addDays(lastDone, Math.max(1, goal.repeat_days ?? 1));
  if (next > today) return { state: "done", nextDay: next };
  return { state: "open", dueDay: next, overdueDays: daysBetween(next, today) };
}

/** The first day (Monday, or the 1st) of the calendar week or month that contains [day]. */
export const periodStart = (period: GoalPeriod, day: number): number => (period === "weekly" ? startOfWeek(day) : monthStart(day));

/** The first day of the period [steps] after (or, negative, before) the one starting on [start]. */
export const periodShift = (period: GoalPeriod, start: number, steps = 1): number => (period === "weekly" ? addDays(start, 7 * steps) : monthStart(start, steps));

/** How far a total or best goal has got. [achievedAt] is when an entry first took it to the target. */
export interface GoalProgress {
  value: number;
  target: number | null;
  achievedAt: number | null;
  /** 0 to 1 towards the target; null without one. */
  fraction: number | null;
}

/**
 * Progress of a total (sum of amounts), best (highest amount) or lowest (lowest amount, for times and weights to lose)
 * goal from its entries, in any order. A lowest goal reaches its target at or under it.
 */
export function goalProgress(goal: Pick<Goal, "mode" | "target" | "period">, entries: GoalEntry[], today?: number): GoalProgress {
  // A goal that resets counts only the entries of the calendar week or month that contains [today] (none given: all of them).
  const period = resetOf(goal);
  const from = period && today != null ? periodStart(period, today) : null;
  const to = period && from != null ? periodShift(period, from) : null;
  const scoped = from == null || to == null ? entries : entries.filter((e) => startOfDay(e.done_at) >= from && startOfDay(e.done_at) < to);
  const sorted = scoped.filter((e) => !e.deleted && e.amount != null).sort((a, b) => a.done_at - b.done_at || a.id.localeCompare(b.id));
  const target = goal.target;
  const lower = goal.mode === "lowest";
  const reached = (v: number) => target != null && (lower ? v <= target : v >= target);
  let running: number | null = null;
  let achievedAt: number | null = null;
  for (const e of sorted) {
    const a = e.amount!;
    running = goal.mode === "best" ? Math.max(running ?? a, a) : lower ? Math.min(running ?? a, a) : (running ?? 0) + a;
    if (achievedAt == null && reached(running)) achievedAt = e.done_at;
  }
  // A later edit or delete can take the value back off the target: then it is not achieved any more.
  if (running == null || !reached(running)) achievedAt = null;
  const value = running ?? 0;
  const fraction =
    target == null || target <= 0 ? null
    : lower ? (running == null || running <= 0 ? 0 : Math.min(1, target / running))
    : Math.min(1, Math.max(0, value / target));
  return { value, target, achievedAt, fraction };
}

/** One finished week or month of a goal that resets: the period's first day and what was reached in it. [logged] is false when nothing was logged. */
export interface PeriodResult { start: number; progress: GoalProgress; logged: boolean }

/**
 * Each finished period of a goal that resets, newest first, from the one before [today]'s back to the period of the first
 * entry (at most [limit]); periods with nothing logged are included, as misses. Empty for a goal that never resets.
 */
export function pastPeriods(goal: Goal, entries: GoalEntry[], today: number, limit = 24): PeriodResult[] {
  const period = resetOf(goal);
  const live = entries.filter((e) => !e.deleted && e.amount != null);
  if (!period || live.length === 0) return [];
  const first = periodStart(period, Math.min(...live.map((e) => e.done_at)));
  const out: PeriodResult[] = [];
  const starts = new Set(live.map((e) => periodStart(period, e.done_at)));
  for (let s = periodShift(period, periodStart(period, today), -1); s >= first && out.length < limit; s = periodShift(period, s, -1)) {
    out.push({ start: s, progress: goalProgress(goal, live, s), logged: starts.has(s) });
  }
  return out;
}

/** What a group of goals adds up to: how many tick goals are still open, how many number goals reached their target. */
export interface GoalSummary { total: number; due: number; achieved: number }

export function summarizeGoals(goals: Goal[], entriesByGoal: Map<string, GoalEntry[]>, today: number): GoalSummary {
  let due = 0;
  let achieved = 0;
  for (const g of goals) {
    const entries = entriesByGoal.get(g.id) ?? [];
    if (ticks(g)) {
      const last = entries.reduce<number | null>((m, e) => (m == null || e.done_at > m ? e.done_at : m), null);
      const state = goalStatus(g, last, today).state;
      if (state === "open" || state === "undated") due++;
    } else if (goalProgress(g, entries, today).achievedAt != null) achieved++;
  }
  return { total: goals.length, due, achieved };
}

/** Entries grouped by goal, as the summaries and pages want them. */
export function entriesByGoal(entries: GoalEntry[]): Map<string, GoalEntry[]> {
  const out = new Map<string, GoalEntry[]>();
  for (const e of entries) out.set(e.goal_id, [...(out.get(e.goal_id) ?? []), e]);
  return out;
}

export const lastDoneOf = (entries: GoalEntry[]): number | null => entries.reduce<number | null>((m, e) => (m == null || e.done_at > m ? e.done_at : m), null);

// ---------------- Words ----------------

const weekdayLong = new Intl.DateTimeFormat("en-GB", { weekday: "long" });
const dayMonth = new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "short" });
const dayMonthYear = new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "short", year: "numeric" });
const weekdayDayMonth = new Intl.DateTimeFormat("en-GB", { weekday: "short", day: "numeric", month: "short" });
const weekdayDayMonthYear = new Intl.DateTimeFormat("en-GB", { weekday: "short", day: "numeric", month: "short", year: "numeric" });
const clock = new Intl.DateTimeFormat("en-GB", { hour: "2-digit", minute: "2-digit", hour12: false });

/** 42 as "42", 42.5 as "42.5", 0.125 as "0.13": no trailing zeros. */
export function amountText(value: number): string {
  return String(Math.round(value * 100) / 100);
}

/** "42 reps", "42", or "42.5 kg". */
export const withUnit = (value: number, unit: string | null | undefined) => (unit?.trim() ? `${amountText(value)} ${unit.trim()}` : amountText(value));

/** Parses what was typed in an amount field ("12", "12.5", "12,5"); null when it isn't a number. */
export function parseAmount(text: string): number | null {
  const n = Number(text.trim().replace(",", "."));
  return text.trim() !== "" && Number.isFinite(n) ? n : null;
}

/** "Once a week", "3 days after done", "Personal best". */
export function repeatLabel(goal: Pick<Goal, "mode" | "repeat_days"> & { period?: Goal["period"] }): string {
  const base = baseLabel(goal);
  const period = resetOf({ mode: goal.mode, period: goal.period ?? null });
  return period ? `${period === "weekly" ? "Weekly" : "Monthly"} ${base.charAt(0).toLowerCase()}${base.slice(1)}` : base;
}

function baseLabel(goal: Pick<Goal, "mode" | "repeat_days">): string {
  switch (goal.mode) {
    case "weekly": return "Once a week";
    case "monthly": return "Once a month";
    case "interval": return (goal.repeat_days ?? 1) === 1 ? "The day after done" : `${goal.repeat_days} days after done`;
    case "once": return "One-off";
    case "total": return "Running total";
    case "best": return "Personal best";
    case "lowest": return "Personal best (lowest)";
  }
}

/** "Due by Sunday", "Due today", "2 days overdue", "Done this week", "Next in 3 days". */
export function statusLabel(goal: Pick<Goal, "mode">, status: GoalStatus, today: number): string {
  if (status.state === "undated") return "Not done yet";
  if (status.state === "finished") return `Done ${(new Date(status.day).getFullYear() === new Date(today).getFullYear() ? dayMonth : dayMonthYear).format(status.day)}`;
  if (status.state === "open") {
    if (status.overdueDays === 1) return "1 day overdue";
    if (status.overdueDays > 1) return `${status.overdueDays} days overdue`;
    if (status.dueDay === today) return "Due today";
    return goal.mode === "weekly" ? `Due by ${weekdayLong.format(status.dueDay)}` : `Due by ${dayMonth.format(status.dueDay)}`;
  }
  if (goal.mode === "weekly") return "Done this week";
  if (goal.mode === "monthly") return "Done this month";
  const days = daysBetween(today, status.nextDay);
  return days === 1 ? "Next tomorrow" : `Next in ${days} days`;
}

/** "this week" or "this month" for a goal that resets; null otherwise. */
export const periodWord = (goal: Pick<Goal, "mode" | "period">): string | null => {
  const p = resetOf(goal);
  return p === "weekly" ? "this week" : p === "monthly" ? "this month" : null;
};

/** "240 / 300 € this month": the progress, with the period it counts for when the goal resets. */
export const progressLine = (goal: Pick<Goal, "mode" | "period" | "unit">, p: GoalProgress): string => progressLabel(goal, p) + (periodWord(goal) ? ` ${periodWord(goal)}` : "");

const monthLong = new Intl.DateTimeFormat("en-GB", { month: "long" });
const monthLongYear = new Intl.DateTimeFormat("en-GB", { month: "long", year: "numeric" });

/** "October", "October 2025" (another year), or "Week of 12 Oct": the heading of a finished period. */
export function periodLabel(period: GoalPeriod, start: number, today: number): string {
  const sameYear = new Date(start).getFullYear() === new Date(today).getFullYear();
  if (period === "monthly") return (sameYear ? monthLong : monthLongYear).format(start);
  return `Week of ${(sameYear ? dayMonth : dayMonthYear).format(start)}`;
}

/** "42 / 100 reps", or "42 reps" without a target. */
export function progressLabel(goal: Pick<Goal, "unit">, p: GoalProgress): string {
  return p.target == null ? withUnit(p.value, goal.unit) : `${amountText(p.value)} / ${withUnit(p.target, goal.unit)}`;
}

export const achievedLabel = (achievedAt: number) => `Achieved ${dayMonth.format(achievedAt)}`;

/** What an entry was: "+20 reps" for a total, "100 kg" for a best, null for a tick. */
export function entryLabel(mode: GoalMode, amount: number | null, unit: string | null): string | null {
  if (amount == null) return null;
  return mode === "total" ? `+${withUnit(amount, unit)}` : withUnit(amount, unit);
}

/** When an entry happened, for the timeline: "Today, 12:25", "Yesterday, 09:10", "Thu 20 Nov, 18:02". */
export function whenText(at: number, today: number): string {
  const day = startOfDay(at);
  const label = day === today ? "Today" : day === addDays(today, -1) ? "Yesterday"
    : new Date(day).getFullYear() === new Date(today).getFullYear() ? weekdayDayMonth.format(day).replace(",", "") : weekdayDayMonthYear.format(day).replace(",", "");
  return `${label}, ${clock.format(at)}`;
}

/** The Groups row and page subtitle: "2 due, 1 achieved". */
export function summaryLabel(s: GoalSummary): string {
  if (s.total === 0) return "Nothing here yet";
  const parts = [s.due > 0 ? `${s.due} due` : null, s.achieved > 0 ? `${s.achieved} achieved` : null].filter(Boolean);
  return parts.length ? parts.join(", ") : "Up to date";
}
