/**
 * Row types mirroring the Supabase tables (supabase/migrations/0001_init.sql), which mirror the
 * phone's Room tables. Booleans are stored as 0/1 and times as epoch milliseconds on both sides,
 * so rows round-trip between phone and web unchanged.
 */

export type Flag = 0 | 1;

interface Synced {
  id: string;
  user_id: string;
  updated_at: number;
  deleted: Flag;
}

/** standard = todos, workout = routines, collection = a collection tracker, list = entries with places, goal = repeating goals and numbers to reach. */
export type CommitmentType = "standard" | "workout" | "collection" | "list" | "goal";

export interface Commitment extends Synced {
  name: string;
  type: CommitmentType;
  /** ARGB colour as a signed 32-bit int (Kotlin Int). */
  color: number;
  sort_order: number;
  show_in_widget: Flag;
  archived: Flag;
}

export interface Todo extends Synced {
  commitment_id: string;
  title: string;
  /** Due instant; when has_time is 0 only the local date matters (stored as local midnight). */
  due_at: number | null;
  has_time: Flag;
  /** Completion time of a one-off todo. */
  done_at: number | null;
  /** Interval recurrence: due again N days after last_done_at. */
  recur_interval_days: number | null;
  /** Calendar recurrence: weekday bitmask (Mon = 1 ... Sun = 64). */
  recur_days: number | null;
  last_done_at: number | null;
  /** Reminder lead time in minutes before due_at (e.g. 0, 15, 30, 60). */
  reminder_lead_minutes: number | null;
  /** Optional notes under the title; null when empty. */
  description: string | null;
}

export interface Completion extends Synced {
  todo_id: string;
  done_at: number;
}

export interface Routine extends Synced {
  commitment_id: string;
  name: string;
  rest_between_exercises_s: number;
  sort_order: number;
  /** Weekday bitmask, Monday = 1 … Sunday = 64. */
  planned_days: number;
  /** Icon key for the watch app (see app routine editor); empty when none was chosen. */
  icon?: string;
}

export interface Exercise extends Synced {
  routine_id: string;
  name: string;
  sets: number;
  reps: number;
  weight: number;
  rest_seconds: number;
  /** Set for timed exercises (e.g. plank). */
  duration_seconds: number | null;
  sort_order: number;
}

export interface WorkoutSession extends Synced {
  routine_id: string;
  started_at: number;
  ended_at: number | null;
  notes: string | null;
}

export interface WorkoutSet extends Synced {
  session_id: string;
  exercise_id: string;
  set_no: number;
  reps: number;
  weight: number;
  done_at: number | null;
  skipped: Flag;
}

/** How a collection group orders its items. */
export type CollectionSort = "manual" | "name" | "missing_first" | "collected_first" | "newest";

/** A group inside a collection commitment (e.g. "1990s" in "Stamps"). */
export interface CollectionGroup extends Synced {
  commitment_id: string;
  name: string;
  sort_order: number;
  sort_mode: CollectionSort;
}

/** An item: a name, a photo (Storage key in the private `collection-photos` bucket), or both. */
export interface CollectionItem extends Synced {
  group_id: string;
  name: string | null;
  photo_path: string | null;
  collected: Flag;
  sort_order: number;
  created_at: number;
}

/** An entry on a list: a title, optional formatted notes and an optional place; no dates. */
export interface ListItem extends Synced {
  commitment_id: string;
  title: string;
  description: string | null;
  /** Set when ticked off; orders the Done tab. */
  done_at: number | null;
  sort_order: number;
  location_name: string | null;
  /** Street, city and country. Starts with U+2063 for a spot pinned by hand (see places.ts). */
  location_address: string | null;
  location_lat: number | null;
  location_lng: number | null;
}

/** How a goal is tracked: repeating (weekly, monthly, some days after it was last done), a running total, or a best value. */
export type GoalMode = "weekly" | "monthly" | "interval" | "once" | "total" | "best" | "lowest";

/** A goal inside a goals group (commitment of type "goal"). Progress is never stored: it comes from its entries. */
export interface Goal extends Synced {
  commitment_id: string;
  title: string;
  description: string | null;
  mode: GoalMode;
  /** Interval goals only: due again this many days after it was last done. */
  repeat_days: number | null;
  /** Total and best goals only. */
  unit: string | null;
  target: number | null;
  /** Number goals only: "weekly" or "monthly" when the value starts again each calendar week or month; null never resets. */
  period: "weekly" | "monthly" | null;
  sort_order: number;
}

/** One time a goal was done: a tick for a repeating goal (amount null), an amount or value for a number goal. */
export interface GoalEntry extends Synced {
  goal_id: string;
  done_at: number;
  amount: number | null;
  remarks: string | null;
}

export interface Settings extends Synced {
  morning_recap_time: number;
  night_recap_time: number;
  morning_recap_enabled: Flag;
  night_recap_enabled: Flag;
  active_theme_id: string | null;
}

export interface Theme extends Synced {
  name: string;
  json: string;
}

export interface Tables {
  commitments: Commitment;
  todos: Todo;
  completions: Completion;
  routines: Routine;
  exercises: Exercise;
  workout_sessions: WorkoutSession;
  workout_sets: WorkoutSet;
  collection_groups: CollectionGroup;
  collection_items: CollectionItem;
  list_items: ListItem;
  goals: Goal;
  goal_entries: GoalEntry;
  settings: Settings;
  themes: Theme;
}

export type TableName = keyof Tables;

export const TABLES: TableName[] = [
  "commitments", "todos", "completions", "routines", "exercises", "workout_sessions", "workout_sets",
  "collection_groups", "collection_items", "list_items", "goals", "goal_entries", "settings", "themes",
];
