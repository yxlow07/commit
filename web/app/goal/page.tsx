"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import { useTable } from "@/lib/data/store";
import { deleteEntry, editEntry, restoreEntry } from "@/lib/data/goals";
import { startOfDay } from "@/lib/domain/dates";
import { cssColor } from "@/lib/domain/format";
import { achievedLabel, amountText, entryLabel, goalProgress, goalStatus, isNumeric, lastDoneOf, pastPeriods, periodLabel, progressLabel, progressLine, repeatLabel, resetOf, statusLabel, ticks, whenText } from "@/lib/domain/goals";
import type { Goal, GoalEntry } from "@/lib/domain/types";
import { usePageTitle } from "@/components/AppShell";
import { EntryForm, GoalForm, LogDialog } from "@/components/GoalDialogs";
import { ProgressBar, useGoalData } from "@/components/GoalBits";
import { commitmentHref } from "@/components/Nav";
import { OFFLINE_REASON, useOnline } from "@/components/Online";
import { useToast } from "@/components/Toast";
import { BackLink, Dialog, EmptyText, IconButton, Icons, Loading, PageTitle, RoundAdd, SectionHeading, useNow } from "@/components/ui";

const lower = (s: string) => s.replace(/^./, (c) => c.toLowerCase());

/**
 * One goal: its title and where it stands, the description, then everything logged on it as a timeline,
 * newest first, each entry with its date, the amount for a number goal and the remark. Click an entry to
 * edit or delete it; the pencil edits the goal; + logs or ticks it.
 */
export default function GoalPage() {
  const id = useSearchParams().get("id");
  const router = useRouter();
  const commitmentsQ = useTable("commitments");
  const { goals, byGoal, pending } = useGoalData();
  const goal = goals.find((g) => g.id === id);
  const commitment = commitmentsQ.data?.find((c) => c.id === goal?.commitment_id);
  usePageTitle(goal?.title ?? "Goal");
  const qc = useQueryClient();
  const toast = useToast();
  const online = useOnline();
  const now = useNow();
  const [editingGoal, setEditingGoal] = useState(false);
  const [logging, setLogging] = useState(false);
  const [editing, setEditing] = useState<string | null>(null);

  const entries = useMemo(() => (goal ? byGoal.get(goal.id) ?? [] : []).slice().sort((a, b) => b.done_at - a.done_at || b.id.localeCompare(a.id)), [byGoal, goal]);

  // Deleting the goal from its own page sends you back to its group.
  const seen = useRef(false);
  useEffect(() => {
    if (goal) seen.current = true;
    else if (seen.current && !pending && commitment == null) router.replace("/");
  }, [goal, pending, commitment, router]);

  if (commitmentsQ.isPending || pending) return <Loading />;
  if (!goal || !commitment) {
    return <EmptyText>This goal doesn&apos;t exist any more. <Link href="/" className="font-bold hover:underline">Back to Groups</Link></EmptyText>;
  }

  const today = startOfDay(now);
  const accent = cssColor(commitment.color);
  const progress = isNumeric(goal) ? goalProgress(goal, entries, today) : null;
  const reset = resetOf(goal);
  const past = reset ? pastPeriods(goal, entries, today) : [];
  const status = ticks(goal) ? goalStatus(goal, lastDoneOf(entries), today) : null;
  const statusLine = status
    ? `${repeatLabel(goal)}, ${lower(statusLabel(goal, status, today))}`
    : `${progressLine(goal, progress!)}${progress!.achievedAt != null ? `, ${lower(achievedLabel(progress!.achievedAt))}` : ""}`;
  const picked = entries.find((e) => e.id === editing) ?? null;
  const numeric = isNumeric(goal);

  return (
    <div className="flex flex-col gap-8">
      <div className="flex items-start gap-4">
        <div className="min-w-0 flex-1">
          <PageTitle title={goal.title} before={<BackLink href={commitmentHref(commitment)} label={commitment.name} />} summary={statusLine}>
            <IconButton label={`Edit ${goal.title}`} onClick={() => setEditingGoal(true)}>{Icons.pencil}</IconButton>
          </PageTitle>
        </div>
        <RoundAdd label={numeric ? `Log ${goal.title}` : `Mark ${goal.title} done`} className="mt-15" disabled={!online} title={online ? undefined : OFFLINE_REASON}
          onClick={() => setLogging(true)} />
      </div>

      {(goal.description || progress?.fraction != null) && (
        <div className="-mt-2 flex flex-col gap-4">
          {goal.description && <p className="whitespace-pre-line text-body-l text-text-strong">{goal.description}</p>}
          {progress?.fraction != null && <ProgressBar fraction={progress.fraction} color={accent} />}
        </div>
      )}

      {reset && past.length > 0 && (
        <section className="flex flex-col" aria-labelledby="h-past">
          <SectionHeading id="h-past" className="pb-2">{reset === "monthly" ? "Past months" : "Past weeks"}</SectionHeading>
          <ul className="flex flex-col">
            {past.map((r) => (
              <li key={r.start} className="flex min-h-11 items-center gap-3 text-body">
                <span className="min-w-0 flex-1 truncate">{periodLabel(reset, r.start, today)}</span>
                <span className="tabular-nums text-muted">{r.logged ? progressLabel(goal, r.progress) : "Nothing logged"}</span>
                {r.progress.achievedAt != null && <span className="text-meta" style={{ color: accent }}>Reached</span>}
              </li>
            ))}
          </ul>
        </section>
      )}

      <section className="flex flex-col" aria-labelledby="h-timeline">
        <SectionHeading id="h-timeline" className="pb-2">Timeline</SectionHeading>
        {entries.length === 0 ? (
          <p className="py-2 text-body-l text-text-strong">{numeric ? "Nothing logged yet. Tap + to log the first entry." : "Not done yet. Tap + when you do it."}</p>
        ) : (
          <ol className="flex flex-col">
            {entries.map((e, i) => (
              <TimelineRow key={e.id} entry={e} goal={goal} today={today} accent={accent} first={i === 0} last={i === entries.length - 1} onClick={() => setEditing(e.id)} />
            ))}
          </ol>
        )}
      </section>

      <Dialog open={editingGoal} onClose={() => setEditingGoal(false)} title="Edit goal">
        {editingGoal && (
          <GoalForm goal={goal} commitmentId={goal.commitment_id} all={goals} entries={entries}
            onClose={(deleted) => { setEditingGoal(false); if (deleted) router.replace(commitmentHref(commitment)); }} />
        )}
      </Dialog>
      <LogDialog goal={logging ? goal : null} entries={entries} onClose={() => setLogging(false)} />
      <Dialog open={picked != null} onClose={() => setEditing(null)} title={goal.title}>
        {picked && (
          <EntryForm numeric={picked.amount != null} unit={goal.unit} initialAmount={picked.amount != null ? amountText(picked.amount) : ""} initialRemarks={picked.remarks ?? ""} confirm="Save"
            onSave={(amount, remarks) => editEntry(qc, picked, goal, amount, remarks)}
            onDelete={async () => {
              await deleteEntry(qc, picked.id);
              toast({ message: "Entry deleted", action: { label: "Undo", run: () => restoreEntry(qc, picked.id) } });
            }}
            onClose={() => setEditing(null)} />
        )}
      </Dialog>
    </div>
  );
}

/** One node on the timeline: a dot on a vertical line (the line starts at the first dot and ends at the last), the date and amount on one line, the remark under them. */
function TimelineRow({ entry, goal, today, accent, first, last, onClick }: {
  entry: GoalEntry; goal: Goal; today: number; accent: string; first: boolean; last: boolean; onClick: () => void;
}) {
  const amount = entryLabel(goal.mode, entry.amount, goal.unit);
  return (
    <li className="relative">
      <button type="button" onClick={onClick} aria-label={`Edit entry, ${whenText(entry.done_at, today)}`}
        className="-mx-3 flex w-[calc(100%+1.5rem)] cursor-pointer gap-4 rounded-xl px-3 text-left hover:bg-hover">
        <span className="relative w-3 shrink-0" aria-hidden>
          {!(first && last) && <span className="absolute left-1/2 w-0.5 -translate-x-1/2 bg-track" style={{ top: first ? 22 : 0, bottom: last ? "auto" : 0, height: last ? 22 : undefined }} />}
          <span className="absolute left-1/2 top-[17px] size-2.5 -translate-x-1/2 rounded-full" style={{ background: accent }} />
        </span>
        <span className="flex min-w-0 flex-1 flex-col gap-1 py-3">
          <span className="flex items-baseline gap-3">
            <span className="min-w-0 flex-1 truncate text-body tabular-nums text-muted">{whenText(entry.done_at, today)}</span>
            {amount && <span className="shrink-0 text-body-l tabular-nums text-ink">{amount}</span>}
          </span>
          {entry.remarks ? <span className="text-body-l text-text-strong">{entry.remarks}</span> : amount == null && <span className="text-body-l text-ink">Done</span>}
        </span>
      </button>
    </li>
  );
}
