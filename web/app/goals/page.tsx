"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import { useTable } from "@/lib/data/store";
import { reorderGoals, restoreEntry, undoLastEntry } from "@/lib/data/goals";
import { cssColor } from "@/lib/domain/format";
import { achievedLabel, goalProgress, goalStatus, lastDoneOf, progressLine, repeatLabel, statusLabel, ticks, summarizeGoals, summaryLabel } from "@/lib/domain/goals";
import { startOfDay } from "@/lib/domain/dates";
import type { Goal } from "@/lib/domain/types";
import { usePageTitle } from "@/components/AppShell";
import { CommitmentDialog } from "@/components/CommitmentDialog";
import { GoalForm, LogDialog } from "@/components/GoalDialogs";
import { ProgressBar, useGoalData } from "@/components/GoalBits";
import { useCommitments } from "@/components/Nav";
import { OFFLINE_REASON, useOnline } from "@/components/Online";
import { SortableList } from "@/components/Sortable";
import { useToast } from "@/components/Toast";
import { tint } from "@/components/Todos";
import { BackLink, Button, Dialog, EmptyText, IconButton, Icons, Loading, PageTitle, RoundAdd, TodoCheckbox, useNow } from "@/components/ui";

/**
 * A goals group (commitment type "goal"), as on the phone: repeating goals with a tick and where they stand,
 * number goals with their progress and a Log button. Click a goal to open its timeline; drag the grip to reorder.
 */
export default function GoalsPage() {
  const id = useSearchParams().get("id");
  const commitmentsQ = useTable("commitments");
  const commitments = useCommitments();
  const commitment = commitmentsQ.data?.find((c) => c.id === id);
  usePageTitle(commitment?.name ?? "Goals");
  const qc = useQueryClient();
  const toast = useToast();
  const online = useOnline();
  const now = useNow();
  const { goals: allGoals, byGoal, pending } = useGoalData();
  const [editingGroup, setEditingGroup] = useState(false);
  const [editing, setEditing] = useState<Goal | "new" | null>(null);
  const [entryFor, setEntryFor] = useState<Goal | null>(null);

  const goals = useMemo(() => allGoals.filter((g) => g.commitment_id === id).sort((a, b) => a.sort_order - b.sort_order || a.title.localeCompare(b.title)), [allGoals, id]);

  if (commitmentsQ.isPending || pending) return <Loading />;
  if (!commitment || commitment.archived) {
    return <EmptyText>These goals don&apos;t exist any more. <Link href="/" className="font-bold hover:underline">Back to Groups</Link></EmptyText>;
  }

  const today = startOfDay(now);
  const accent = cssColor(commitment.color);
  const summary = summaryLabel(summarizeGoals(goals, byGoal, today));
  const fail = () => toast({ message: "Couldn't save. Check your connection." });

  const untick = async (goal: Goal) => {
    try {
      const undone = await undoLastEntry(qc, byGoal.get(goal.id) ?? []);
      if (undone) toast({ message: `${goal.title} un-ticked`, action: { label: "Undo", run: () => restoreEntry(qc, undone.id) } });
    } catch { fail(); }
  };

  return (
    <div className="flex flex-col gap-8">
      <div className="flex items-start gap-4">
        <div className="min-w-0 flex-1">
          <PageTitle title={commitment.name} before={<BackLink href="/" label="Groups" />} summary={summary}>
            <IconButton label={`Edit ${commitment.name}`} onClick={() => setEditingGroup(true)}>{Icons.pencil}</IconButton>
          </PageTitle>
        </div>
        <RoundAdd label={`Add a goal to ${commitment.name}`} className="mt-15" disabled={!online} title={online ? `Add a goal to ${commitment.name}` : OFFLINE_REASON}
          onClick={() => setEditing("new")} />
      </div>

      {goals.length === 0 ? (
        <p className="text-body-l text-text-strong">Add the first goal with +.</p>
      ) : (
        <SortableList items={goals} getId={(g) => g.id} getLabel={(g) => g.title} className="flex flex-col"
          onReorder={(ids) => reorderGoals(qc, goals, ids).catch(() => toast({ message: "Couldn't save the order. Check your connection." }))}
          renderItem={(goal, handle) => {
            const entries = byGoal.get(goal.id) ?? [];
            const repeating = ticks(goal);
            const status = repeating ? goalStatus(goal, lastDoneOf(entries), today) : null;
            const progress = repeating ? null : goalProgress(goal, entries, today);
            const line = status
              ? `${repeatLabel(goal)}, ${statusLabel(goal, status, today).replace(/^./, (c) => c.toLowerCase())}`
              : `${progressLine(goal, progress!)}${progress!.achievedAt != null ? `, ${achievedLabel(progress!.achievedAt).replace(/^./, (c) => c.toLowerCase())}` : ""}`;
            const overdue = status?.state === "open" && status.overdueDays > 0;
            return (
              <div className="-ml-9 flex items-center">
                {handle}
                <div className="-mr-3 flex min-h-[72px] min-w-0 flex-1 items-center gap-3 rounded-xl px-3 hover:bg-hover">
                  <Link href={`/goal?id=${goal.id}`} className="flex min-w-0 flex-1 flex-col gap-1 py-3" aria-label={`Open ${goal.title}`}>
                    <span className="block truncate text-row">{goal.title}</span>
                    <span className={`block truncate text-body ${overdue ? "text-danger" : ""}`} style={overdue ? undefined : tint(commitment.color)}>{line}</span>
                    {progress?.fraction != null && <ProgressBar fraction={progress.fraction} color={accent} className="mt-1" />}
                  </Link>
                  {repeating ? (
                    <TodoCheckbox checked={status!.state === "done" || status!.state === "finished"} title={goal.title} disabled={!online} disabledReason={OFFLINE_REASON}
                      onChange={(on) => (on ? setEntryFor(goal) : untick(goal))} />
                  ) : (
                    <Button variant="text" disabled={!online} title={online ? undefined : OFFLINE_REASON} onClick={() => setEntryFor(goal)}>Log</Button>
                  )}
                </div>
              </div>
            );
          }} />
      )}

      <CommitmentDialog open={editingGroup} onClose={() => setEditingGroup(false)} commitment={commitment}
        nextSortOrder={commitments.length ? Math.max(...commitments.map((c) => c.sort_order)) + 1 : 0} />
      <Dialog open={editing != null} onClose={() => setEditing(null)} title={editing === "new" ? "New goal" : "Edit goal"}>
        {editing != null && (
          <GoalForm goal={editing === "new" ? null : editing} commitmentId={commitment.id} all={allGoals}
            entries={editing === "new" ? [] : byGoal.get(editing.id) ?? []} onClose={() => setEditing(null)} />
        )}
      </Dialog>
      <LogDialog goal={entryFor} entries={entryFor ? byGoal.get(entryFor.id) ?? [] : []} onClose={() => setEntryFor(null)} />
    </div>
  );
}
