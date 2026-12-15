-- Blinkit Rider Queue Leaderboard - Supabase Schema & Realtime Setup
-- Run this once in your Supabase Dashboard -> SQL Editor.

create table if not exists public.rider_queue (
    rider_id text primary key,
    store_id text not null,
    rider_name text not null,
    bike_tag text not null default '',
    status text not null check (status in ('WAITING', 'RETURNING', 'ON_DELIVERY', 'OFFLINE')),
    lat double precision not null,
    lng double precision not null,
    distance_meters double precision not null default 0,
    speed_ms double precision not null default 3.0,
    eta_seconds integer not null default 0,
    check_in_source text not null default 'GPS_GEOFENCE',
    joined_queue_at bigint not null default 0,
    returning_started_at bigint not null default 0,
    updated_at_ms bigint not null default 0,
    updated_at timestamptz not null default now()
);

create index if not exists idx_rider_queue_store_status_updated
    on public.rider_queue (store_id, status, updated_at desc);

-- Ensure filtered Supabase Realtime postgres_changes receive full row payloads
alter table public.rider_queue replica identity full;

-- Server-authoritative queue timestamps prevent phone clock skew from reordering riders
create or replace function public.handle_rider_queue_timestamps()
returns trigger
language plpgsql
as $$
declare
    now_ms bigint := (extract(epoch from now()) * 1000)::bigint;
begin
    new.updated_at := now();
    new.updated_at_ms := now_ms;

    if new.status = 'WAITING' then
        if tg_op = 'INSERT' or old.status is distinct from 'WAITING' or new.joined_queue_at <= 0 then
            new.joined_queue_at := now_ms;
        else
            new.joined_queue_at := old.joined_queue_at;
        end if;
        new.eta_seconds := 0;
    elsif new.status = 'RETURNING' then
        if tg_op = 'INSERT' or old.status is distinct from 'RETURNING' or new.returning_started_at <= 0 then
            new.returning_started_at := now_ms;
        else
            new.returning_started_at := old.returning_started_at;
        end if;
        new.joined_queue_at := 0;
    else
        new.joined_queue_at := 0;
        new.eta_seconds := 0;
    end if;

    return new;
end;
$$;

drop trigger if exists trg_rider_queue_timestamps on public.rider_queue;
create trigger trg_rider_queue_timestamps
before insert or update on public.rider_queue
for each row execute function public.handle_rider_queue_timestamps();

-- Enable Row Level Security
alter table public.rider_queue enable row level security;

-- Frictionless store-level policies for anon/authenticated rider clients.
-- Note: For production hardening, enable Supabase Anonymous Sign-Ins and restrict
-- insert/update/delete to `auth.uid()::text = rider_id`.
drop policy if exists "rider_queue_select_all" on public.rider_queue;
create policy "rider_queue_select_all"
    on public.rider_queue for select
    to anon, authenticated
    using (true);

drop policy if exists "rider_queue_insert_all" on public.rider_queue;
create policy "rider_queue_insert_all"
    on public.rider_queue for insert
    to anon, authenticated
    with check (
        length(trim(rider_id)) > 0
        and length(trim(store_id)) > 0
        and length(trim(rider_name)) > 0
    );

drop policy if exists "rider_queue_update_all" on public.rider_queue;
create policy "rider_queue_update_all"
    on public.rider_queue for update
    to anon, authenticated
    using (true)
    with check (
        length(trim(rider_id)) > 0
        and length(trim(store_id)) > 0
        and length(trim(rider_name)) > 0
    );

drop policy if exists "rider_queue_delete_all" on public.rider_queue;
create policy "rider_queue_delete_all"
    on public.rider_queue for delete
    to anon, authenticated
    using (true);

-- Add table to Supabase Realtime publication idempotently
do $$
begin
    if not exists (
        select 1
        from pg_publication_tables
        where pubname = 'supabase_realtime'
          and schemaname = 'public'
          and tablename = 'rider_queue'
    ) then
        alter publication supabase_realtime add table public.rider_queue;
    end if;
end $$;
