"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { useTable } from "@/lib/data/store";
import { goalStatus, lastDoneOf, repeatLabel, ticks as isTickGoal } from "@/lib/domain/goals";
import type { Commitment, Goal } from "@/lib/domain/types";
import { LogDialog } from "@/components/GoalDialogs";
import { useGoalData } from "@/components/GoalBits";
import { OFFLINE_REASON, useOnline } from "@/components/Online";
import { daysBetween, startOfDay } from "@/lib/domain/dates";
import { isLate, openLabel } from "@/lib/domain/labels";
import { openItems, recurrenceLabel, type TodoItem } from "@/lib/domain/recurrence";
import { usePageTitle } from "@/components/AppShell";
import { useCommitments } from "@/components/Nav";
import { InlineAdd, TodoRow, TodoSection, tint, useTicks, type RowData } from "@/components/Todos";
import { EmptyText, Loading, PageTitle, TodoCheckbox, useNow } from "@/components/ui";

const SECTIONS = ["Overdue", "Today", "Tomorrow", "This week", "Later", "No date"] as const;

/**
 * Agenda (the app's Agenda tab): every open todo across commitments, sorted by when it's due, in
 * Overdue / Today / Tomorrow / This week / Later / No date. Each row names its commitment, tinted.
 */
export default function AgendaPage() {
  usePageTitle("Agenda");
  const now = useNow();
  const commitments = useCommitments();
  const todosQ = useTable("todos");
  const ticks = useTicks();
  const byId = useMemo(() => new Map(commitments.map((c) => [c.id, c])), [commitments]);
  const todoCommitments = commitments.filter((c) => c.type === "standard");

  const open = useMemo(
    () => openItems((todosQ.data ?? []).filter((t) => byId.get(t.commitment_id)?.type === "standard"), now),
    [todosQ.data, now, byId],
  );
  const items = ticks.merge(open);
  const today = startOfDay(now);
  const online = useOnline();
  const goalData = useGoalData();
  const [doneGoal, setDoneGoal] = useState<Goal | null>(null);
  // Open tick goals of live goals groups. A repeating one is due on the last day to do it; a one-off has no day.
  const goalRows = useMemo(() => {
    const rows: { goal: Goal; commitment: Commitment; dueAt: number | null }[] = [];
    for (const g of goalData.goals) {
      const c = byId.get(g.commitment_id);
      if (!c || c.type !== "goal" || !isTickGoal(g)) continue;
      const s = goalStatus(g, lastDoneOf(goalData.byGoal.get(g.id) ?? []), today);
      if (s.state === "open") rows.push({ goal: g, commitment: c, dueAt: s.dueDay });
      else if (s.state === "undated") rows.push({ goal: g, commitment: c, dueAt: null });
    }
    return rows.sort((a, b) => (a.dueAt ?? Infinity) - (b.dueAt ?? Infinity) || a.goal.title.localeCompare(b.goal.title));
  }, [goalData.goals, goalData.byGoal, byId, today]);
  const sectionOf = (dueAt: number | null, hasTime: boolean): (typeof SECTIONS)[number] => {
    if (dueAt == null) return "No date";
    if (isLate(dueAt, hasTime, now)) return "Overdue";
    const d = daysBetween(today, startOfDay(dueAt));
    return d <= 0 ? "Today" : d === 1 ? "Tomorrow" : d <= 6 ? "This week" : "Later";
  };
  const section = (i: TodoItem) => sectionOf(i.dueAt, i.hasTime);
  const row = (i: TodoItem): RowData => {
    const c = byId.get(i.todo.commitment_id);
    return {
      item: i,
      due: openLabel(i.dueAt, i.hasTime, now),
      second: [c?.name, i.isRecurring ? recurrenceLabel(i.todo) : ""].filter(Boolean).join(", "),
      secondStyle: c ? tint(c.color) : undefined,
    };
  };

  const late = open.filter((i) => isLate(i.dueAt, i.hasTime, now)).length + goalRows.filter((r) => isLate(r.dueAt, false, now)).length;
  const total = open.length + goalRows.length;
  const summary = total === 0 ? "" : late ? `${total} open, ${late} overdue.` : `${total} open.`;

  return (
    <div className="flex flex-col gap-10">
      <PageTitle title="Agenda" summary={todosQ.isPending || goalData.pending ? undefined : summary || undefined} />
      {todosQ.isPending || goalData.pending ? <Loading /> : (
        <div className="flex flex-col gap-7">
          {items.length === 0 && goalRows.length === 0 && <EmptyText>Nothing open.</EmptyText>}
          {SECTIONS.map((title) => {
            const list = items.filter((i) => section(i) === title);
            const goalsHere = goalRows.filter((r) => sectionOf(r.dueAt, false) === title);
            if (!list.length && !goalsHere.length) return null;
            return (
              <TodoSection key={title} title={title} danger={title === "Overdue"}>
                {list.map((i) => {
                  const t = ticks.ticked.get(i.todo.id);
                  return <TodoRow key={i.todo.id} row={row(i)} showNote={false} checked={!!t} fading={t?.fading} onToggle={(done) => (done ? ticks.tick(i) : ticks.untick(i))} />;
                })}
                {goalsHere.map((r) => (
                  <GoalAgendaRow key={r.goal.id} goal={r.goal} commitment={r.commitment} due={openLabel(r.dueAt, false, now)} online={online} onDone={() => setDoneGoal(r.goal)} />
                ))}
              </TodoSection>
            );
          })}
          {todoCommitments.length > 0 && <InlineAdd commitments={todoCommitments} />}
        </div>
      )}
      <LogDialog goal={doneGoal} entries={doneGoal ? goalData.byGoal.get(doneGoal.id) ?? [] : []} onClose={() => setDoneGoal(null)} />
    </div>
  );
}

/** A goal on the Agenda: due label, title (opens the goal), its group and repeat rule, and a tick that opens the Done dialog. */
function GoalAgendaRow({ goal, commitment, due, online, onDone }: { goal: Goal; commitment: Commitment; due: { text: string; late: boolean }; online: boolean; onDone: () => void }) {
  return (
    <li>
      <div className="-mx-3 flex min-h-16 items-center rounded-xl px-3 hover:bg-hover">
        <Link href={`/goal?id=${goal.id}`} className="flex min-w-0 flex-1 items-baseline gap-0 py-3 text-left">
          <span className={`w-14 shrink-0 text-body tabular-nums ${due.late ? "text-danger" : "text-muted"}`}>{due.text}</span>
          <span className="min-w-0 flex-1">
            <span className="block truncate text-body-l text-ink">{goal.title}</span>
            <span className="block truncate text-meta text-muted" style={tint(commitment.color)}>{commitment.name}, {repeatLabel(goal)}</span>
          </span>
        </Link>
        <TodoCheckbox checked={false} title={goal.title} disabled={!online} disabledReason={OFFLINE_REASON} onChange={onDone} />
      </div>
    </li>
  );
}
