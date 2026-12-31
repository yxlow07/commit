-- Migration 0010: a routine icon, and ticked-off list entries for the watch.
--
-- 1. routines.icon: a short key ('dumbbell', 'run', ...) the phone app and the watch each draw their own
--    way. Empty means "no icon chosen"; the watch then shows a dumbbell.
-- 2. watch_routines also returns the icon.
-- 3. watch_lists also returns the ticked-off entries (the 20 most recent per list) after the open ones,
--    each with done_at, so the watch can show them and untick them.
--
-- Safe to run more than once. Run after 0009. Apply it before using a phone build that has the icon
-- picker: the phone pushes the new column on its next sync and the server must already have it.

alter table public.routines add column if not exists icon text not null default '';

create or replace function public.watch_routines(p_token text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  v_user uuid := public.watch_uid(p_token);
begin
  return (
    select coalesce(jsonb_agg(r order by r.sort_order, r.name), '[]'::jsonb) from (
      select ro.id, ro.name, ro.icon, ro.rest_between_exercises_s, ro.sort_order, c.name as commitment,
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

-- Lists with their entries: [{id, name, color, items: [{id, title, description, sort_order, done_at}]}].
-- Open entries come first (up to 60), then the most recently ticked ones (up to 20).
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
            select li.id, li.title, left(li.description, 200) as description, li.sort_order, li.done_at
            from list_items li
            where li.user_id = v_user and li.commitment_id = c.id and li.deleted = 0 and li.done_at is null
            order by li.sort_order, li.title
            limit 60
          ) i
        ), '[]'::jsonb)
        || coalesce((
          select jsonb_agg(d order by d.done_at desc) from (
            select li.id, li.title, left(li.description, 200) as description, li.sort_order, li.done_at
            from list_items li
            where li.user_id = v_user and li.commitment_id = c.id and li.deleted = 0 and li.done_at is not null
            order by li.done_at desc
            limit 20
          ) d
        ), '[]'::jsonb) as items
      from commitments c
      where c.user_id = v_user and c.type = 'list' and c.deleted = 0 and c.archived = 0
    ) l
  );
end $$;

-- create or replace keeps the existing grants, but say them again so this file stands on its own.
revoke all on function public.watch_routines(text) from public, authenticated;
revoke all on function public.watch_lists(text) from public, authenticated;
grant execute on function public.watch_routines(text) to anon;
grant execute on function public.watch_lists(text) to anon;
