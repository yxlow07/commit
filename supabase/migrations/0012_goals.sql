-- Migration 0012: goals, a fifth commitment type (commitments.type = 'goal').
-- A goal has a title, a description and one way of tracking: repeating (weekly, monthly, or some days after it was
-- last done), a running total (push-ups, wins) or a best value (bench kg), with an optional unit and target.
-- Progress is never stored: it is worked out from the goal's entries, so sync cannot drift.
-- Mirrors Room v12 (goals, goal_entries) minus the phone-only `dirty`. Safe to run more than once.

create table if not exists public.goals (
  id text primary key,
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  updated_at bigint not null,
  deleted bigint not null default 0,
  commitment_id text not null,
  title text not null,
  description text,
  mode text not null,            -- weekly | monthly | interval | total | best
  repeat_days bigint,            -- interval only
  unit text,
  target double precision,
  sort_order bigint not null
);
alter table public.goals enable row level security;
drop policy if exists "goals: own rows" on public.goals;
create policy "goals: own rows" on public.goals for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());
drop trigger if exists goals_row_meta on public.goals;
create trigger goals_row_meta before insert or update on public.goals
  for each row execute function public.commit_row_meta();
create index if not exists idx_goals_user_id_updated_at on public.goals (user_id, updated_at);

create table if not exists public.goal_entries (
  id text primary key,
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  updated_at bigint not null,
  deleted bigint not null default 0,
  goal_id text not null,
  done_at bigint not null,
  amount double precision,       -- null for a tick on a repeating goal
  remarks text
);
alter table public.goal_entries enable row level security;
drop policy if exists "goal_entries: own rows" on public.goal_entries;
create policy "goal_entries: own rows" on public.goal_entries for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());
drop trigger if exists goal_entries_row_meta on public.goal_entries;
create trigger goal_entries_row_meta before insert or update on public.goal_entries
  for each row execute function public.commit_row_meta();
create index if not exists idx_goal_entries_user_id_updated_at on public.goal_entries (user_id, updated_at);

-- Realtime, as for the other synced tables (RLS still applies to the events).
do $$
declare t text;
begin
  foreach t in array array['goals', 'goal_entries'] loop
    if not exists (
      select 1 from pg_publication_tables
      where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = t
    ) then
      execute format('alter publication supabase_realtime add table public.%I', t);
    end if;
  end loop;
end $$;
