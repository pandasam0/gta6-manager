-- 0006_tv_link.sql: link an Android TV companion app to a tracker account, and receive its detected events.
-- Security model: the TV holds a random 256-bit token (stored encrypted on the TV). The DB stores only sha256(token).
-- The TV can only call the SECURITY DEFINER functions below (anon role); it never gets a user session or any service key.
-- Events land in an inbox (tv_events). Progress is NOT changed until the user presses "apply" in the tracker (SPEC: manual progress).

create table if not exists public.tv_links (
  id           uuid primary key default gen_random_uuid(),
  code         text unique,
  token_hash   text not null unique,
  user_id      uuid references public.users(id) on delete cascade,
  label        text,
  created_at   timestamptz not null default now(),
  expires_at   timestamptz not null default (now() + interval '15 minutes'),
  approved_at  timestamptz,
  last_seen_at timestamptz,
  revoked_at   timestamptz
);
create index if not exists tv_links_user_idx on public.tv_links (user_id);
alter table public.tv_links enable row level security;
drop policy if exists tv_links_own_select on public.tv_links;
create policy tv_links_own_select on public.tv_links for select to authenticated using (user_id = (select auth.uid()));
revoke all on public.tv_links from anon, authenticated;
grant select on public.tv_links to authenticated;

create table if not exists public.tv_events (
  id          bigserial primary key,
  user_id     uuid not null references public.users(id) on delete cascade,
  link_id     uuid not null references public.tv_links(id) on delete cascade,
  event_id    text not null,
  type        text not null check (type in ('mission_passed','counter','money')),
  payload     jsonb not null default '{}'::jsonb,
  created_at  timestamptz not null default now(),
  status      text not null default 'pending' check (status in ('pending','applied','dismissed')),
  unique (link_id, event_id)
);
create index if not exists tv_events_user_idx on public.tv_events (user_id, created_at desc);
alter table public.tv_events enable row level security;
drop policy if exists tv_events_own_select on public.tv_events;
create policy tv_events_own_select on public.tv_events for select to authenticated using (user_id = (select auth.uid()));
revoke all on public.tv_events from anon, authenticated;
grant select on public.tv_events to authenticated;

-- TV: ask for a pairing code. p_token is a random string made on the TV (>= 32 chars).
create or replace function public.tv_link_start(p_token text) returns text
language plpgsql security definer set search_path = '' as $$
declare c text;
begin
  if p_token is null or length(p_token) < 32 or length(p_token) > 200 then raise exception 'bad token'; end if;
  delete from public.tv_links where approved_at is null and expires_at < now();
  delete from public.tv_links where token_hash = encode(sha256(convert_to(p_token, 'utf8')), 'hex') and approved_at is null;
  c := upper(substr(md5(gen_random_uuid()::text || clock_timestamp()::text), 1, 8));
  insert into public.tv_links (code, token_hash) values (c, encode(sha256(convert_to(p_token, 'utf8')), 'hex'));
  return c;
end $$;

create or replace function public.tv_link_status(p_token text) returns text
language plpgsql security definer set search_path = '' as $$
declare r record;
begin
  select * into r from public.tv_links where token_hash = encode(sha256(convert_to(coalesce(p_token, ''), 'utf8')), 'hex');
  if not found then return 'none'; end if;
  if r.revoked_at is not null then return 'revoked'; end if;
  if r.approved_at is not null then return 'approved'; end if;
  if r.expires_at < now() then return 'expired'; end if;
  return 'pending';
end $$;

-- Phone (signed in): approve a code shown on the TV.
create or replace function public.tv_link_approve(p_code text, p_label text default null) returns boolean
language plpgsql security definer set search_path = '' as $$
declare uid uuid := (select auth.uid()); n int;
begin
  if uid is null then raise exception 'not authenticated'; end if;
  update public.tv_links set user_id = uid, approved_at = now(), code = null, expires_at = 'infinity',
         label = left(coalesce(nullif(p_label, ''), 'TV'), 60)
   where code = upper(trim(coalesce(p_code, ''))) and approved_at is null and expires_at > now();
  get diagnostics n = row_count;
  return n = 1;
end $$;

create or replace function public.tv_link_revoke(p_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  update public.tv_links set revoked_at = now() where id = p_id and user_id = (select auth.uid());
end $$;

-- TV: push detected events (max 50 per call). Duplicates (same event_id) are ignored.
create or replace function public.tv_push(p_token text, p_events jsonb) returns integer
language plpgsql security definer set search_path = '' as $$
declare l record; e jsonb; n int := 0; k int;
begin
  select * into l from public.tv_links
   where token_hash = encode(sha256(convert_to(coalesce(p_token, ''), 'utf8')), 'hex') and approved_at is not null and revoked_at is null;
  if not found then raise exception 'unauthorized'; end if;
  if jsonb_typeof(p_events) <> 'array' or jsonb_array_length(p_events) > 50 then raise exception 'bad events'; end if;
  for e in select * from jsonb_array_elements(p_events) loop
    continue when length(e::text) > 2000 or (e->>'type') not in ('mission_passed','counter','money') or coalesce(e->>'id','') = '';
    insert into public.tv_events (user_id, link_id, event_id, type, payload)
    values (l.user_id, l.id, left(e->>'id', 80), e->>'type', e - 'id' - 'type')
    on conflict (link_id, event_id) do nothing;
    get diagnostics k = row_count; n := n + k;
  end loop;
  update public.tv_links set last_seen_at = now() where id = l.id;
  return n;
end $$;

-- TV: category list + what is left (for matching counters and the "remaining for you" panel).
create or replace function public.tv_overview(p_token text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare l record; r jsonb;
begin
  select * into l from public.tv_links
   where token_hash = encode(sha256(convert_to(coalesce(p_token, ''), 'utf8')), 'hex') and approved_at is not null and revoked_at is null;
  if not found then raise exception 'unauthorized'; end if;
  select coalesce(jsonb_agg(jsonb_build_object(
      'id', c.id, 'name_en', c.name_en, 'name_ar', c.name_ar, 'required', c.required, 'unit', c.unit,
      'current', coalesce(g.value, 0)) order by c.sort_order), '[]'::jsonb)
    into r
    from public.completion_categories c
    left join public.game_progress g on g.category_id = c.id and g.user_id = l.user_id
   where c.required is not null and c.counts_for_100 and c.unit = 'count' and c.id not in ('cat.total','cat.story','cat.optional_tasks');
  update public.tv_links set last_seen_at = now() where id = l.id;
  return r;
end $$;

-- Phone (signed in): apply or dismiss an inbox event. Counters become manual progress (evidence user_manual).
create or replace function public.tv_event_apply(p_id bigint) returns boolean
language plpgsql security definer set search_path = '' as $$
declare uid uuid := (select auth.uid()); e record;
begin
  if uid is null then raise exception 'not authenticated'; end if;
  select * into e from public.tv_events where id = p_id and user_id = uid and status = 'pending';
  if not found then return false; end if;
  if e.type = 'counter' and exists (select 1 from public.completion_categories where id = e.payload->>'category_id') then
    insert into public.game_progress (user_id, category_id, value, evidence, evidence_note, updated_at)
    values (uid, e.payload->>'category_id', (e.payload->>'current')::numeric, 'user_manual', 'من التلفزيون (قراءة الشاشة)', now())
    on conflict (user_id, category_id) do update set value = excluded.value, evidence = excluded.evidence, evidence_note = excluded.evidence_note, updated_at = now();
  end if;
  update public.tv_events set status = 'applied' where id = p_id;
  return true;
end $$;

create or replace function public.tv_event_dismiss(p_id bigint) returns void
language plpgsql security definer set search_path = '' as $$
begin
  update public.tv_events set status = 'dismissed' where id = p_id and user_id = (select auth.uid()) and status = 'pending';
end $$;

revoke execute on function public.tv_link_start(text), public.tv_link_status(text), public.tv_push(text, jsonb), public.tv_overview(text),
  public.tv_link_approve(text, text), public.tv_link_revoke(uuid), public.tv_event_apply(bigint), public.tv_event_dismiss(bigint) from public;
grant execute on function public.tv_link_start(text), public.tv_link_status(text), public.tv_push(text, jsonb), public.tv_overview(text) to anon, authenticated;
grant execute on function public.tv_link_approve(text, text), public.tv_link_revoke(uuid), public.tv_event_apply(bigint), public.tv_event_dismiss(bigint) to authenticated;
