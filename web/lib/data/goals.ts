"use client";

import type { QueryClient } from "@tanstack/react-query";
import { supabase } from "./supabase";
import { putRow } from "./store";
import type { Goal, GoalEntry, GoalMode } from "@/lib/domain/types";

/**
 * Goals on the web: same rows and rules as the phone (GoalRepository). The server stamps user_id and
 * updated_at; each write patches the cache with the row it returns. Progress is never stored: pages work it
 * out from the entries.
 */

async function writeGoal(qc: QueryClient, id: string, changes: Partial<Goal>): Promise<Goal> {
  const { data, error } = await supabase.from("goals").update(changes as never).eq("id", id).select().single();
  if (error) throw error;
  putRow(qc, "goals", data as Goal);
  return data as Goal;
}

async function writeEntry(qc: QueryClient, id: string, changes: Partial<GoalEntry>): Promise<GoalEntry> {
  const { data, error } = await supabase.from("goal_entries").update(changes as never).eq("id", id).select().single();
  if (error) throw error;
  putRow(qc, "goal_entries", data as GoalEntry);
  return data as GoalEntry;
}

export interface GoalInput {
  title: string;
  description: string;
  mode: GoalMode;
  repeatDays: number | null;
  unit: string;
  target: number | null;
  period?: "weekly" | "monthly" | null;
}

/**
 * Adds a goal at the end of the group ([goal] null) or updates one. Fields that don't belong to the mode are
 * cleared, so a goal switched from Total to Weekly doesn't keep a stale unit.
 */
export async function saveGoal(qc: QueryClient, goal: Goal | null, commitmentId: string, others: Goal[], input: GoalInput): Promise<Goal> {
  const numeric = input.mode === "total" || input.mode === "best" || input.mode === "lowest";
  const fields = {
    title: input.title.trim(),
    description: input.description.trim() || null,
    mode: input.mode,
    repeat_days: input.mode === "interval" ? Math.max(1, input.repeatDays ?? 1) : null,
    unit: numeric ? input.unit.trim() || null : null,
    target: numeric && input.target != null && input.target > 0 ? input.target : null,
    period: numeric ? input.period ?? null : null,
  };
  if (goal) return writeGoal(qc, goal.id, fields);
  const mine = others.filter((o) => o.commitment_id === commitmentId);
  const row = { id: crypto.randomUUID(), commitment_id: commitmentId, deleted: 0, sort_order: Math.max(-1, ...mine.map((o) => o.sort_order)) + 1, ...fields };
  const { data, error } = await supabase.from("goals").insert(row as never).select().single();
  if (error) throw error;
  putRow(qc, "goals", data as Goal);
  return data as Goal;
}

/** Records an entry now: a tick for a repeating goal ([amount] null), an amount or value for a number goal. */
export async function logGoal(qc: QueryClient, goal: Goal, amount: number | null, remarks: string): Promise<GoalEntry> {
  const numeric = goal.mode === "total" || goal.mode === "best" || goal.mode === "lowest";
  if (numeric && amount == null) throw new Error("Enter an amount.");
  const row = { id: crypto.randomUUID(), goal_id: goal.id, done_at: Date.now(), deleted: 0, amount: numeric ? amount : null, remarks: remarks.trim() || null };
  const { data, error } = await supabase.from("goal_entries").insert(row as never).select().single();
  if (error) throw error;
  putRow(qc, "goal_entries", data as GoalEntry);
  return data as GoalEntry;
}

/** Takes back the latest entry of a goal (un-ticking it); returns it, so the caller can offer to restore it. */
export async function undoLastEntry(qc: QueryClient, entries: GoalEntry[]): Promise<GoalEntry | null> {
  const last = [...entries].sort((a, b) => b.done_at - a.done_at || b.id.localeCompare(a.id))[0];
  return last ? writeEntry(qc, last.id, { deleted: 1 }) : null;
}

export function editEntry(qc: QueryClient, entry: GoalEntry, goal: Goal, amount: number | null, remarks: string) {
  const numeric = goal.mode === "total" || goal.mode === "best" || goal.mode === "lowest";
  return writeEntry(qc, entry.id, { amount: numeric ? amount ?? entry.amount : null, remarks: remarks.trim() || null });
}

export const deleteEntry = (qc: QueryClient, id: string) => writeEntry(qc, id, { deleted: 1 });
export const restoreEntry = (qc: QueryClient, id: string) => writeEntry(qc, id, { deleted: 0 });

/** Deletes a goal and its entries (they would be orphans otherwise). */
export async function deleteGoal(qc: QueryClient, goal: Goal, entries: GoalEntry[]) {
  await Promise.all(entries.map((e) => writeEntry(qc, e.id, { deleted: 1 })));
  await writeGoal(qc, goal.id, { deleted: 1 });
}

/** Brings a deleted goal back along with [entries] (the undo toast). */
export async function restoreGoal(qc: QueryClient, goalId: string, entries: GoalEntry[]) {
  await writeGoal(qc, goalId, { deleted: 0 });
  await Promise.all(entries.map((e) => writeEntry(qc, e.id, { deleted: 0 })));
}

/** Saves [ids] as the new order of those goals, reusing the positions they held between them (as the phone does). */
export async function reorderGoals(qc: QueryClient, goals: Goal[], ids: string[]) {
  const byId = new Map(goals.map((g) => [g.id, g]));
  const moved = ids.map((id) => byId.get(id)).filter((g): g is Goal => g != null);
  const slots = moved.map((g) => g.sort_order).sort((a, b) => a - b);
  await Promise.all(moved.map((g, k) => (g.sort_order === slots[k] ? null : writeGoal(qc, g.id, { sort_order: slots[k] }))));
}
