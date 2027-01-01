"use client";

import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { deleteGoal, logGoal, restoreGoal, saveGoal } from "@/lib/data/goals";
import { startOfDay } from "@/lib/domain/dates";
import { amountText, goalProgress, parseAmount } from "@/lib/domain/goals";
import type { Goal, GoalEntry, GoalMode } from "@/lib/domain/types";
import { OFFLINE_REASON, useOnline } from "./Online";
import { useToast } from "./Toast";
import { Button, Dialog, ErrorText, Field, FieldGroup, IconTile, Icons, Segmented, Stepper, TextField, fieldClass, useAction, useNow } from "./ui";

type Kind = "repeats" | "once" | "total" | "best";
type Repeat = "weekly" | "monthly" | "interval";

const kindOf = (mode: GoalMode): Kind => (mode === "total" ? "total" : mode === "best" || mode === "lowest" ? "best" : mode === "once" ? "once" : "repeats");

/**
 * New or edit goal, as on the phone: title, how it is tracked (repeats, a running total, a best value),
 * then the repeat rule or the unit and optional target, and a description. Deleting takes its entries with it
 * and shows an undo toast.
 */
export function GoalForm({ goal, commitmentId, all, entries = [], onClose }: {
  goal: Goal | null; commitmentId: string; all: Goal[]; entries?: GoalEntry[]; onClose: (deleted?: boolean) => void;
}) {
  const qc = useQueryClient();
  const online = useOnline();
  const toast = useToast();
  const action = useAction();
  const [title, setTitle] = useState(goal?.title ?? "");
  const [description, setDescription] = useState(goal?.description ?? "");
  const [kind, setKind] = useState<Kind>(goal ? kindOf(goal.mode) : "repeats");
  const [repeat, setRepeat] = useState<Repeat>(goal && kindOf(goal.mode) === "repeats" ? (goal.mode as Repeat) : "weekly");
  const [days, setDays] = useState(goal?.repeat_days ?? 3);
  const [unit, setUnit] = useState(goal?.unit ?? "");
  const [target, setTarget] = useState(goal?.target != null ? amountText(goal.target) : "");
  const [lower, setLower] = useState(goal?.mode === "lowest");
  const [reset, setReset] = useState<"never" | "weekly" | "monthly">(goal?.period ?? "never");
  // "once" and "total" are modes as they are; a best goal is "lowest" when lower wins.
  const mode: GoalMode = kind === "repeats" ? repeat : kind === "best" && lower ? "lowest" : kind;
  const targetValue = parseAmount(target);

  async function save() {
    if (!title.trim() || action.busy || !online) return;
    const ok = await action.run(() => saveGoal(qc, goal, commitmentId, all, { title, description, mode, repeatDays: mode === "interval" ? days : null, unit, target: targetValue, period: reset === "never" ? null : reset }));
    if (ok) onClose();
  }

  return (
    <form className="flex flex-col gap-5" onSubmit={(e) => { e.preventDefault(); save(); }}
      onKeyDown={(e) => { if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) { e.preventDefault(); save(); } }}>
      <Field label="Title" htmlFor="goal-title">
        <TextField id="goal-title" autoFocus value={title} onChange={(e) => setTitle(e.target.value)} placeholder="Call mum, Push-ups, Bench press…" />
      </Field>
      <FieldGroup label="Track it as">
        <Segmented label="Track it as" value={kind} onChange={setKind} items={[{ id: "repeats", label: "Repeats" }, { id: "once", label: "One-off" }, { id: "total", label: "Total" }, { id: "best", label: "Best" }]} />
      </FieldGroup>
      {kind === "repeats" ? (
        <>
          <FieldGroup label="Repeat">
            <Segmented label="Repeat" value={repeat} onChange={setRepeat} items={[{ id: "weekly", label: "Weekly" }, { id: "monthly", label: "Monthly" }, { id: "interval", label: "After days" }]} />
          </FieldGroup>
          {repeat === "interval" && <Stepper label="Days after done" value={days} onChange={setDays} step={1} min={1} max={365} unit={days === 1 ? "day" : "days"} />}
        </>
      ) : kind === "once" ? null : (
        <>
          {kind === "best" && (
            <FieldGroup label="Better is">
              <Segmented label="Better is" value={lower ? "lower" : "higher"} onChange={(v) => setLower(v === "lower")} items={[{ id: "higher", label: "Higher" }, { id: "lower", label: "Lower" }]} />
            </FieldGroup>
          )}
          <FieldGroup label="Resets">
            <Segmented label="Resets" value={reset} onChange={setReset} items={[{ id: "never", label: "Never" }, { id: "weekly", label: "Weekly" }, { id: "monthly", label: "Monthly" }]} />
          </FieldGroup>
        <div className="grid grid-cols-2 gap-3">
          <Field label="Target" htmlFor="goal-target">
            <TextField id="goal-target" inputMode="decimal" value={target} onChange={(e) => setTarget(e.target.value)} placeholder="Optional" />
          </Field>
          <Field label="Unit" htmlFor="goal-unit">
            <TextField id="goal-unit" value={unit} onChange={(e) => setUnit(e.target.value)} placeholder={kind === "best" ? (lower ? "min" : "kg") : "reps"} />
          </Field>
        </div>
        </>
      )}
      <Field label="Description" htmlFor="goal-description">
        <textarea id="goal-description" value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Optional" rows={3}
          className={`${fieldClass} h-auto resize-y py-3`} />
      </Field>
      <ErrorText error={action.error} />
      <div className="flex items-center gap-2">
        {goal && (
          <IconTile label={`Delete ${goal.title}`} disabled={!online || action.busy} onClick={async () => {
            if (await action.run(() => deleteGoal(qc, goal, entries))) {
              onClose(true);
              toast({ message: `${goal.title} deleted`, action: { label: "Undo", run: () => restoreGoal(qc, goal.id, entries) } });
            }
          }}>{Icons.trash}</IconTile>
        )}
        <span className="flex-1" />
        <Button variant="quiet" onClick={() => onClose()}>Cancel</Button>
        <Button variant="primary" type="submit" title={online ? undefined : OFFLINE_REASON} disabled={!title.trim() || action.busy || !online}>
          {action.busy ? "Saving…" : goal ? "Save" : "Add"}
        </Button>
      </div>
    </form>
  );
}

/**
 * Done (a tick, remarks only), Log (an amount and remarks) or edit an entry (the same, with delete). An amount
 * field needs a number; blank remarks save as none.
 */
export function EntryForm({ numeric, unit, initialAmount, initialRemarks, confirm, onSave, onDelete, onClose }: {
  numeric: boolean; unit: string | null; initialAmount: string; initialRemarks: string; confirm: string;
  onSave: (amount: number | null, remarks: string) => Promise<unknown>; onDelete?: () => Promise<unknown>; onClose: () => void;
}) {
  const online = useOnline();
  const action = useAction();
  const [amount, setAmount] = useState(initialAmount);
  const [remarks, setRemarks] = useState(initialRemarks);
  const parsed = parseAmount(amount);
  const valid = !numeric || parsed != null;

  async function save() {
    if (!valid || action.busy || !online) return;
    if (await action.run(() => onSave(numeric ? parsed : null, remarks))) onClose();
  }

  return (
    <form className="flex flex-col gap-5" onSubmit={(e) => { e.preventDefault(); save(); }}
      onKeyDown={(e) => { if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) { e.preventDefault(); save(); } }}>
      {numeric && (
        <Field label={unit ? `Amount (${unit})` : "Amount"} htmlFor="entry-amount">
          <TextField id="entry-amount" autoFocus inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />
        </Field>
      )}
      <Field label="Remarks" htmlFor="entry-remarks">
        <TextField id="entry-remarks" autoFocus={!numeric} value={remarks} onChange={(e) => setRemarks(e.target.value)} placeholder="Optional" />
      </Field>
      <ErrorText error={action.error} />
      <div className="flex items-center gap-2">
        {onDelete && (
          <IconTile label="Delete entry" disabled={!online || action.busy} onClick={async () => { if (await action.run(onDelete)) onClose(); }}>{Icons.trash}</IconTile>
        )}
        <span className="flex-1" />
        <Button variant="quiet" onClick={onClose}>Cancel</Button>
        <Button variant="primary" type="submit" title={online ? undefined : OFFLINE_REASON} disabled={!valid || action.busy || !online}>
          {action.busy ? "Saving…" : confirm}
        </Button>
      </div>
    </form>
  );
}

/** Done (a tick with remarks) or Log (an amount; a total starts at 1, a best from the current best). */
export function LogDialog({ goal, entries, onClose }: { goal: Goal | null; entries: GoalEntry[]; onClose: () => void }) {
  const qc = useQueryClient();
  const now = useNow();
  const numeric = goal != null && (goal.mode === "total" || goal.mode === "best" || goal.mode === "lowest");
  let initial = "";
  if (goal && numeric) {
    if (goal.mode === "total") initial = "1";
    else {
      const best = goalProgress(goal, entries, startOfDay(now)).value;
      initial = best > 0 ? amountText(best) : "";
    }
  }
  return (
    <Dialog open={goal != null} onClose={onClose} title={goal ? (numeric ? `Log ${goal.title}` : `Done: ${goal.title}`) : ""}>
      {goal && (
        <EntryForm numeric={numeric} unit={goal.unit} initialAmount={initial} initialRemarks="" confirm={numeric ? "Log" : "Done"}
          onSave={(amount, remarks) => logGoal(qc, goal, amount, remarks)} onClose={onClose} />
      )}
    </Dialog>
  );
}
