-- Migration 0009: the Zepp OS watch app (Amazfit Bip 6).
--
-- The watch can't sign in with Google, and sharing the phone's refresh token would log the phone out
-- (refresh tokens rotate). So the signed-in phone creates a "watch code": a random token whose hash is
-- stored here. The watch app sends the code to the functions below (through the Zepp phone app's side
-- service, with the public anon key); each function looks the code up and only ever touches that
-- user's rows. Unlinking on the phone deletes the code and cuts the watch off.
--
-- Safe to run more than once. Run after 0008.

create table if not exists public.watch_tokens (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null unique references auth.users (id) on delete cascade,
  token_hash text not null unique,
  created_at bigint not null,
  last_used_at bigint
);
-- No policies on purpose: nobody reads or writes the table directly; the functions below own it.
alter table public.watch_tokens enable row level security;

-- ---------------------------------------------------------------------------------------------
-- Phone side (signed in): link, check and unlink the watch.
-- ---------------------------------------------------------------------------------------------

-- Creates the watch code (32 random hex characters, 128 bits), replacing any earlier one. The code is
-- returned once; only its SHA-256 is stored.
create or replace function public.create_watch_token() returns text
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := auth.uid();
  v_token text;
begin
  if v_user is null then
    raise exception 'not signed in' using errcode = '28000';
  end if;
  -- Eight leading hex characters of four random UUIDs (the first 8 are random in a v4 UUID).
  v_token := left(replace(gen_random_uuid()::text, '-', ''), 8) || left(replace(gen_random_uuid()::text, '-', ''), 8)
          || left(replace(gen_random_uuid()::text, '-', ''), 8) || left(replace(gen_random_uuid()::text, '-', ''), 8);
  delete from watch_tokens where user_id = v_user;
  insert into watch_tokens (user_id, token_hash, created_at)
  values (v_user, encode(sha256(convert_to(v_token, 'UTF8')), 'hex'), (extract(epoch from clock_timestamp()) * 1000)::bigint);
  return v_token;
end $$;

create or replace function public.revoke_watch_token() returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then
    raise exception 'not signed in' using errcode = '28000';
  end if;
  delete from watch_tokens where user_id = auth.uid();
end $$;

-- {linked, created_at, last_used_at} for the phone's Settings row.
create or replace function public.watch_link_status() returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  v_row watch_tokens;
begin
  if auth.uid() is null then
    raise exception 'not signed in' using errcode = '28000';
  end if;
  select * into v_row from watch_tokens where user_id = auth.uid();
  if not found then
    return jsonb_build_object('linked', false);
  end if;
  return jsonb_build_object('linked', true, 'created_at', v_row.created_at, 'last_used_at', v_row.last_used_at);
end $$;

revoke all on function public.create_watch_token() from public, anon;
revoke all on function public.revoke_watch_token() from public, anon;
revoke all on function public.watch_link_status() from public, anon;
grant execute on function public.create_watch_token() to authenticated;
grant execute on function public.revoke_watch_token() to authenticated;
grant execute on function public.watch_link_status() to authenticated;

-- ---------------------------------------------------------------------------------------------
-- Watch side (anon key + watch code). Every function resolves the user from the code first.
-- ---------------------------------------------------------------------------------------------

-- Internal: the user a watch code belongs to; raises for an unknown or revoked code. Not callable
-- from the API, only by the functions below.
create or replace function public.watch_uid(p_token text) returns uuid
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid;
  v_now bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
begin
  select user_id into v_user from watch_tokens
  where token_hash = encode(sha256(convert_to(coalesce(p_token, ''), 'UTF8')), 'hex');
  if v_user is null then
    raise exception 'invalid watch code' using errcode = '28000';
  end if;
  update watch_tokens set last_used_at = v_now
  where user_id = v_user and (last_used_at is null or last_used_at < v_now - 60000);
  return v_user;
end $$;

-- Open todos with the fields the watch needs to work out "due today" and recurrence itself (the same
-- rules as the phone and website). Ticked one-off todos are left out; recurring ones come with
-- last_done_at, and the watch hides those that are done for now.
create or replace function public.watch_todos(p_token text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := public.watch_uid(p_token);
begin
  return (
    select coalesce(jsonb_agg(t), '[]'::jsonb) from (
      select td.id, td.title, td.due_at, td.has_time, td.done_at, td.recur_interval_days, td.recur_days,
             td.last_done_at, c.name as commitment, c.color
      from todos td
      join commitments c on c.id = td.commitment_id and c.user_id = v_user
      where td.user_id = v_user and td.deleted = 0 and td.done_at is null
        and c.deleted = 0 and c.archived = 0 and c.type = 'standard'
      order by td.due_at nulls last, td.title
      limit 200
    ) t
  );
end $$;

-- Tick or untick a todo: the same steps as toggle_todo (0005), for the code's user.
create or replace function public.watch_tick_todo(p_token text, p_todo_id text, p_done boolean) returns boolean
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := public.watch_uid(p_token);
  v_recurring boolean;
  v_now bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
  v_latest text;
begin
  select coalesce(recur_interval_days, 0) > 0 or coalesce(recur_days, 0) > 0 into v_recurring
  from todos where id = p_todo_id and user_id = v_user and deleted = 0;
  if not found then
    return false;
  end if;

  if p_done then
    insert into completions (id, user_id, todo_id, done_at, deleted, updated_at)
    values (gen_random_uuid()::text, v_user, p_todo_id, v_now, 0, v_now);
    if v_recurring then
      update todos set last_done_at = v_now where id = p_todo_id and user_id = v_user;
    else
      update todos set done_at = v_now where id = p_todo_id and user_id = v_user;
    end if;
  else
    select id into v_latest from completions
    where todo_id = p_todo_id and user_id = v_user and deleted = 0
    order by done_at desc limit 1;
    if v_latest is not null then
      update completions set deleted = 1 where id = v_latest and user_id = v_user;
    end if;
    if v_recurring then
      update todos set last_done_at = (
        select max(done_at) from completions where todo_id = p_todo_id and user_id = v_user and deleted = 0
      ) where id = p_todo_id and user_id = v_user;
    else
      update todos set done_at = null where id = p_todo_id and user_id = v_user;
    end if;
  end if;
  return true;
end $$;

-- Lists with their open entries: [{id, name, color, items: [{id, title, description}]}].
create or replace function public.watch_lists(p_token text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := public.watch_uid(p_token);
begin
  return (
    select coalesce(jsonb_agg(l order by l.sort_order, l.name), '[]'::jsonb) from (
      select c.id, c.name, c.color, c.sort_order,
        coalesce((
          select jsonb_agg(i order by i.sort_order, i.title) from (
            select li.id, li.title, left(li.description, 200) as description, li.sort_order
            from list_items li
            where li.user_id = v_user and li.commitment_id = c.id and li.deleted = 0 and li.done_at is null
            order by li.sort_order, li.title
            limit 60
          ) i
        ), '[]'::jsonb) as items
      from commitments c
      where c.user_id = v_user and c.type = 'list' and c.deleted = 0 and c.archived = 0
    ) l
  );
end $$;

create or replace function public.watch_tick_item(p_token text, p_item_id text, p_done boolean) returns boolean
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := public.watch_uid(p_token);
  v_now bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
begin
  update list_items set done_at = case when p_done then v_now else null end
  where id = p_item_id and user_id = v_user and deleted = 0;
  return found;
end $$;

-- Workout routines with their exercises:
-- [{id, name, rest_between_exercises_s, commitment, exercises: [{id, name, sets, reps, weight, rest_seconds, duration_seconds}]}].
create or replace function public.watch_routines(p_token text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := public.watch_uid(p_token);
begin
  return (
    select coalesce(jsonb_agg(r order by r.sort_order, r.name), '[]'::jsonb) from (
      select ro.id, ro.name, ro.rest_between_exercises_s, ro.sort_order, c.name as commitment,
        coalesce((
          select jsonb_agg(e order by e.sort_order) from (
            select ex.id, ex.name, ex.sets, ex.reps, ex.weight, ex.rest_seconds, ex.duration_seconds, ex.sort_order
            from exercises ex
            where ex.user_id = v_user and ex.routine_id = ro.id and ex.deleted = 0
          ) e
        ), '[]'::jsonb) as exercises
      from routines ro
      join commitments c on c.id = ro.commitment_id and c.user_id = v_user
      where ro.user_id = v_user and ro.deleted = 0 and c.deleted = 0 and c.archived = 0 and c.type = 'workout'
    ) r
  );
end $$;

-- Saves a finished workout to History. The watch makes p_session_id, so sending the same session
-- again (a retry after a dropped connection) changes nothing. p_sets is
-- [{exercise_id, set_no, reps, weight, done_at, skipped}]. Returns false when there was nothing to save.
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
  on conflict (id) do nothing;

  insert into workout_sets (id, user_id, updated_at, deleted, session_id, exercise_id, set_no, reps, weight, done_at, skipped)
  select p_session_id || ':' || (e->>'exercise_id') || ':' || (e->>'set_no'), v_user, v_now, 0, p_session_id,
         e->>'exercise_id', (e->>'set_no')::bigint, (e->>'reps')::bigint, (e->>'weight')::double precision,
         (e->>'done_at')::bigint, case when coalesce((e->>'skipped')::boolean, false) then 1 else 0 end
  from jsonb_array_elements(p_sets) e
  on conflict (id) do nothing;
  return true;
end $$;

-- The helper is internal; the rest are open to the anon key but locked to a valid watch code.
revoke all on function public.watch_uid(text) from public, anon, authenticated;
revoke all on function public.watch_todos(text) from public, authenticated;
revoke all on function public.watch_tick_todo(text, text, boolean) from public, authenticated;
revoke all on function public.watch_lists(text) from public, authenticated;
revoke all on function public.watch_tick_item(text, text, boolean) from public, authenticated;
revoke all on function public.watch_routines(text) from public, authenticated;
revoke all on function public.watch_save_session(text, text, text, bigint, bigint, jsonb) from public, authenticated;
grant execute on function public.watch_todos(text) to anon;
grant execute on function public.watch_tick_todo(text, text, boolean) to anon;
grant execute on function public.watch_lists(text) to anon;
grant execute on function public.watch_tick_item(text, text, boolean) to anon;
grant execute on function public.watch_routines(text) to anon;
grant execute on function public.watch_save_session(text, text, text, bigint, bigint, jsonb) to anon;
