-- Live workout shared between the phone and the watch (docs/watch.md, "Live workout").
--
-- Until now the running workout lived only on the phone (`active_workout`, phone-only). It becomes a
-- synced table like the others: one row per workout, id = the session id, soft-deleted (`deleted = 1`)
-- when the workout ends so the other device learns it is over. Whichever device acts last wins: each
-- action writes the full new state, the trigger stamps `updated_at`, and the other device adopts any state
-- newer than the one it has.
--
-- Sets are not part of this row: they are `workout_sets`, as before. The watch writes them as it logs them,
-- with the same ids `watch_save_session` already uses (`session:exercise:set_no`), so saving a whole
-- session afterwards (the offline path) never duplicates them.
--
-- Apply in the Supabase SQL editor. Safe to run twice.

create table if not exists public.active_workout (
  id text primary key,
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  updated_at bigint not null,
  deleted bigint not null default 0,
  session_id text not null,
  routine_id text not null,
  exercise_index bigint not null,
  set_no bigint not null,
  phase text not null,
  phase_started_at bigint not null,
  phase_ends_at bigint,
  reps bigint not null,
  weight double precision not null
);
alter table public.active_workout enable row level security;
drop policy if exists "active_workout: own rows" on public.active_workout;
create policy "active_workout: own rows" on public.active_workout for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());
drop trigger if exists active_workout_row_meta on public.active_workout;
create trigger active_workout_row_meta before insert or update on public.active_workout
  for each row execute function public.commit_row_meta();
create index if not exists idx_active_workout_user_id_updated_at on public.active_workout (user_id, updated_at);

-- ---------------------------------------------------------------------------------------------------
-- Watch: what is running now.
--   { "state": { ...active_workout row... } | null, "started_at": session start, "sets": [ { id, exercise_id, set_no, reps, weight, done_at, skipped } ] }
create or replace function public.watch_active_get(p_token text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := public.watch_uid(p_token);
  v_state active_workout%rowtype;
begin
  select * into v_state from active_workout
  where user_id = v_user and deleted = 0
  order by updated_at desc limit 1;
  if not found then
    return jsonb_build_object('state', null, 'sets', '[]'::jsonb);
  end if;
  return jsonb_build_object(
    'state', to_jsonb(v_state) - 'user_id',
    'started_at', (select started_at from workout_sessions where id = v_state.session_id and user_id = v_user),
    'sets', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', s.id, 'exercise_id', s.exercise_id, 'set_no', s.set_no, 'reps', s.reps, 'weight', s.weight,
        'done_at', s.done_at, 'skipped', s.skipped
      ) order by s.done_at, s.set_no)
      from workout_sets s
      where s.user_id = v_user and s.session_id = v_state.session_id and s.deleted = 0
    ), '[]'::jsonb)
  );
end $$;

-- Watch: one step of the workout. p_state is the engine state (camelCase from the watch), p_sets the sets it
-- has logged so far (new ones are added, existing ones are left alone), p_started_at the session start
-- (it moves to "Start workout"). Returns the row's new `updated_at`, which the watch remembers as "mine".
create or replace function public.watch_active_put(p_token text, p_state jsonb, p_sets jsonb, p_started_at bigint)
returns bigint
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := public.watch_uid(p_token);
  v_now bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
  v_session text := p_state->>'sessionId';
  v_routine text := p_state->>'routineId';
  v_phase text := p_state->>'phase';
  v_started bigint := coalesce(p_started_at, v_now);
  v_ended bigint;
  v_stamp bigint;
begin
  if v_session is null or v_routine is null or v_phase is null then
    raise exception 'incomplete state' using errcode = '22023';
  end if;
  if v_phase not in ('prepare', 'ready', 'work', 'rest', 'complete') then
    raise exception 'unknown phase' using errcode = '22023';
  end if;
  if p_sets is not null and jsonb_typeof(p_sets) = 'array' and jsonb_array_length(p_sets) > 300 then
    raise exception 'too many sets' using errcode = '22023';
  end if;
  if not exists (select 1 from routines where id = v_routine and user_id = v_user and deleted = 0) then
    raise exception 'unknown routine' using errcode = '22023';
  end if;
  if exists (select 1 from workout_sessions where id = v_session and user_id <> v_user)
     or exists (select 1 from active_workout where id = v_session and user_id <> v_user) then
    raise exception 'unknown session' using errcode = '22023';
  end if;

  -- Like the phone: a finished workout has its end time; running again (e.g. "One more set") clears it.
  v_ended := case when v_phase = 'complete' then (p_state->>'phaseStartedAt')::bigint else null end;

  insert into workout_sessions (id, user_id, updated_at, deleted, routine_id, started_at, ended_at)
  values (v_session, v_user, v_now, 0, v_routine, v_started, v_ended)
  on conflict (id) do update set
    started_at = case when p_started_at is null then workout_sessions.started_at else excluded.started_at end,
    ended_at = excluded.ended_at,
    deleted = 0;

  if p_sets is not null and jsonb_typeof(p_sets) = 'array' and jsonb_array_length(p_sets) > 0 then
    insert into workout_sets (id, user_id, updated_at, deleted, session_id, exercise_id, set_no, reps, weight, done_at, skipped)
    select v_session || ':' || (e->>'exercise_id') || ':' || (e->>'set_no'), v_user, v_now, 0, v_session,
           e->>'exercise_id', (e->>'set_no')::bigint, (e->>'reps')::bigint, (e->>'weight')::double precision,
           (e->>'done_at')::bigint, case when coalesce((e->>'skipped')::boolean, false) then 1 else 0 end
    from jsonb_array_elements(p_sets) e
    on conflict (id) do nothing;
  end if;

  insert into active_workout (id, user_id, updated_at, deleted, session_id, routine_id, exercise_index, set_no, phase,
                              phase_started_at, phase_ends_at, reps, weight)
  values (v_session, v_user, v_now, 0, v_session, v_routine, (p_state->>'exerciseIndex')::bigint, (p_state->>'setNo')::bigint,
          v_phase, (p_state->>'phaseStartedAt')::bigint, (p_state->>'phaseEndsAt')::bigint,
          coalesce((p_state->>'reps')::bigint, 0), coalesce((p_state->>'weight')::double precision, 0))
  on conflict (id) do update set
    exercise_index = excluded.exercise_index, set_no = excluded.set_no, phase = excluded.phase,
    phase_started_at = excluded.phase_started_at, phase_ends_at = excluded.phase_ends_at,
    reps = excluded.reps, weight = excluded.weight, deleted = 0
  returning updated_at into v_stamp;
  return v_stamp;
end $$;

-- Watch: the workout is over (ended on the watch, or dismissed after it was done). Like the phone, a session with
-- no set actually done is discarded instead of showing up in History.
create or replace function public.watch_active_end(p_token text, p_session_id text, p_ended_at bigint)
returns boolean
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := public.watch_uid(p_token);
begin
  if not exists (select 1 from active_workout where id = p_session_id and user_id = v_user)
     and not exists (select 1 from workout_sessions where id = p_session_id and user_id = v_user) then
    return false;
  end if;
  update workout_sessions
  set ended_at = case when exists (
        select 1 from workout_sets s
        where s.session_id = p_session_id and s.user_id = v_user and s.deleted = 0 and s.skipped = 0
      ) then coalesce(workout_sessions.ended_at, p_ended_at) else workout_sessions.ended_at end,
      deleted = case when exists (
        select 1 from workout_sets s
        where s.session_id = p_session_id and s.user_id = v_user and s.deleted = 0 and s.skipped = 0
      ) then workout_sessions.deleted else 1 end
  where id = p_session_id and user_id = v_user;
  update active_workout set deleted = 1 where id = p_session_id and user_id = v_user;
  return true;
end $$;

-- The offline path (a finished workout kept on the watch): if the session already exists (it was running live),
-- it still gets its end time. Same ids and rules as before otherwise.
create or replace function public.watch_save_session(
  p_token text, p_session_id text, p_routine_id text, p_started_at bigint, p_ended_at bigint, p_sets jsonb
) returns boolean
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := public.watch_uid(p_token);
  v_now bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
begin
  if p_sets is null or jsonb_typeof(p_sets) <> 'array' or jsonb_array_length(p_sets) = 0 then
    return false;
  end if;
  if jsonb_array_length(p_sets) > 300 then
    raise exception 'too many sets' using errcode = '22023';
  end if;
  if not exists (select 1 from routines where id = p_routine_id and user_id = v_user and deleted = 0) then
    raise exception 'unknown routine' using errcode = '22023';
  end if;
  if exists (select 1 from workout_sessions where id = p_session_id and user_id <> v_user) then
    raise exception 'unknown session' using errcode = '22023';
  end if;

  insert into workout_sessions (id, user_id, updated_at, deleted, routine_id, started_at, ended_at)
  values (p_session_id, v_user, v_now, 0, p_routine_id, p_started_at, p_ended_at)
  on conflict (id) do update set ended_at = coalesce(workout_sessions.ended_at, excluded.ended_at), deleted = 0;

  insert into workout_sets (id, user_id, updated_at, deleted, session_id, exercise_id, set_no, reps, weight, done_at, skipped)
  select p_session_id || ':' || (e->>'exercise_id') || ':' || (e->>'set_no'), v_user, v_now, 0, p_session_id,
         e->>'exercise_id', (e->>'set_no')::bigint, (e->>'reps')::bigint, (e->>'weight')::double precision,
         (e->>'done_at')::bigint, case when coalesce((e->>'skipped')::boolean, false) then 1 else 0 end
  from jsonb_array_elements(p_sets) e
  on conflict (id) do nothing;

  update active_workout set deleted = 1 where id = p_session_id and user_id = v_user;
  return true;
end $$;

revoke all on function public.watch_active_get(text) from public, authenticated;
revoke all on function public.watch_active_put(text, jsonb, jsonb, bigint) from public, authenticated;
revoke all on function public.watch_active_end(text, text, bigint) from public, authenticated;
revoke all on function public.watch_save_session(text, text, text, bigint, bigint, jsonb) from public, authenticated;
grant execute on function public.watch_active_get(text) to anon;
grant execute on function public.watch_active_put(text, jsonb, jsonb, bigint) to anon;
grant execute on function public.watch_active_end(text, text, bigint) to anon;
grant execute on function public.watch_save_session(text, text, text, bigint, bigint, jsonb) to anon;
