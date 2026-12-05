-- Migration 0008: lists, a fourth commitment type (commitments.type = 'list').
-- A list holds entries with a title, optional notes and an optional place; no dates.
-- Mirrors Room v9 (list_items) minus the phone-only `dirty`. Safe to run more than once.

create table if not exists public.list_items (
  id text primary key,
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  updated_at bigint not null,
  deleted bigint not null default 0,
  commitment_id text not null,
  title text not null,
  description text,
  done_at bigint,
  sort_order bigint not null,
  location_name text,
  location_address text,
  location_lat double precision,
  location_lng double precision
);
alter table public.list_items enable row level security;
drop policy if exists "list_items: own rows" on public.list_items;
create policy "list_items: own rows" on public.list_items for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());
drop trigger if exists list_items_row_meta on public.list_items;
create trigger list_items_row_meta before insert or update on public.list_items
  for each row execute function public.commit_row_meta();
create index if not exists idx_list_items_user_id_updated_at on public.list_items (user_id, updated_at);

-- Realtime, as for the other synced tables (RLS still applies to the events).
do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'list_items'
  ) then
    alter publication supabase_realtime add table public.list_items;
  end if;
end $$;
