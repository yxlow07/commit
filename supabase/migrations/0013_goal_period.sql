-- Migration 0013: number goals that start again every week or month ("save 300 euros a month", "run 20 km a week").
-- goals.period is 'weekly', 'monthly' or null (never resets). It only applies to total, best and lowest goals:
-- their value is then worked out from the entries of the current calendar week or month, and earlier periods are
-- kept as history. 'lowest' is a new goals.mode (a best value where lower wins, like a 5k time), as is 'once'
-- (a one-off goal, done once). Mirrors Room v13. Safe to run more than once.

alter table public.goals add column if not exists period text;

comment on column public.goals.mode is 'weekly | monthly | interval | once | total | best | lowest';
comment on column public.goals.period is 'weekly | monthly | null: number goals only; the value restarts each calendar week or month';
