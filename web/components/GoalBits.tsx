"use client";

import { useMemo } from "react";
import { useTable } from "@/lib/data/store";
import { entriesByGoal } from "@/lib/domain/goals";
import type { Goal, GoalEntry } from "@/lib/domain/types";

/** Every live goal and entry, with the entries grouped by goal; [pending] until both tables have loaded. */
export function useGoalData(): { goals: Goal[]; entries: GoalEntry[]; byGoal: Map<string, GoalEntry[]>; pending: boolean } {
  const goalsQ = useTable("goals");
  const entriesQ = useTable("goal_entries");
  const goals = useMemo(() => goalsQ.data ?? [], [goalsQ.data]);
  const entries = useMemo(() => entriesQ.data ?? [], [entriesQ.data]);
  const byGoal = useMemo(() => entriesByGoal(entries), [entries]);
  return { goals, entries, byGoal, pending: goalsQ.isPending || entriesQ.isPending };
}

/** A thin bar towards a target: a track with the group's colour filling [fraction] of it. */
export function ProgressBar({ fraction, color, className = "" }: { fraction: number; color: string; className?: string }) {
  return (
    <div role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(fraction * 100)} className={`h-1 w-full overflow-hidden rounded-full bg-track ${className}`}>
      <div className="h-full rounded-full" style={{ width: `${Math.round(fraction * 100)}%`, background: color }} />
    </div>
  );
}
