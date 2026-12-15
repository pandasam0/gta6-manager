-- GTA VI ULTIMATE TRACKER — schema v1 (Phase 1)
-- Target: Supabase Postgres 15+. Local tests stub the `auth` schema (see tests/auth_stub.sql).
--
-- Layers kept separate (SPEC §20):
--   1. Game data (what exists in the game)      -> objectives + typed detail tables, global, read-only for clients
--   2. Personal progress (what *I* did)         -> objective_progress / game_progress, per user, RLS
--   3. PlayStation data (trophies from PSN)     -> psn_trophy_state, per user, written only by server
--   4. Information reliability                  -> confidence on every game row + verification_history

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------- enums
create type confidence_level as enum (
  'official','confirmed','cross_checked','single_source','community_report','unverified','outdated');

create type progress_status as enum (
  'completed','remaining','unknown','previously_hit','unverified','not_applicable');

create type evidence_kind as enum (
  'user_baseline',     -- numbers the user gave in SPEC §9 / PROMPT.txt
  'user_screenshot',   -- user's in-game screenshot/photo (robbery lists)
  'user_video',        -- frames from the user's videos (videos/IMG_*.mp4)
  'user_previous_tracker', -- state saved in reference/index.html
  'user_manual',       -- user tapped a button in the app
  'psn',               -- PlayStation trophy sync
  'derived');          -- logically implied (e.g. counter 0/22 => all remaining)

create type objective_kind as enum (
  'robbery','gang_operation','stick_up','randy_car','secret','trophy','watch','vehicle',
  'card_set','card','animal','weapon','activity','mission','collectible');

-- ---------------------------------------------------------------- sources
create table sources (
  id            text primary key,              -- e.g. 'pkg.prompt', 'web.powerpyx'
  name          text not null,
  url           text,
  kind          text not null check (kind in ('user_package','web_guide','web_map','official','community')),
  reuse_terms   text,                          -- licence / embedding notes
  last_checked  timestamptz,
  notes         text
);

-- ---------------------------------------------------------------- completion categories (100% screen)
create table completion_categories (
  id              text primary key,            -- e.g. 'cat.gang_operations'
  name_en         text not null,               -- exact in-game label
  name_ar         text,
  section         text not null,               -- story_tasks | exploration | discovery | fencing
  required        numeric not null,            -- in-game denominator (what counts for 100%)
  total_known     numeric,                     -- number of items that exist (may exceed required)
  unit            text not null default 'count' check (unit in ('count','usd','percent')),
  counts_for_100  boolean not null default true,
  objective_kind  objective_kind,              -- items listed in objectives, if any
  sort_order      int not null default 0,
  confidence      confidence_level not null default 'unverified',
  source_id       text references sources(id),
  notes           text
);

-- ---------------------------------------------------------------- objectives (base catalog)
create table objectives (
  id              text primary key,            -- stable id, e.g. 'rob.bank.fleeca-key-lento'
  kind            objective_kind not null,
  subtype         text,                        -- e.g. big_bank | bank | payday | smash | story | ufo ...
  category_id     text references completion_categories(id),
  name_en         text not null,               -- official English name as in game
  name_ar         text,
  region          text,
  location_text   text,                        -- "كيف تروح" (Arabic)
  how_to_start    jsonb not null default '[]'::jsonb,  -- ordered steps (Arabic)
  code            text,                        -- door/safe code if any
  character_req   text check (character_req in ('jason','lucia','either') or character_req is null),
  missable        boolean,
  counts_for_100  boolean,
  counts_for_platinum boolean,
  confidence      confidence_level not null default 'unverified',
  is_duplicate_of text references objectives(id),     -- kept until verified (SPEC §10)
  legacy_id       text,                        -- id used in reference/index.html
  extra           jsonb not null default '{}'::jsonb,
  sort_order      int not null default 0,
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null default now()
);
create index on objectives(kind);
create index on objectives(category_id);
create unique index objectives_legacy_uq on objectives(legacy_id) where legacy_id is not null;

create table objective_sources (
  objective_id  text references objectives(id) on delete cascade,
  source_id     text references sources(id),
  note          text,
  primary key (objective_id, source_id)
);

-- ---------------------------------------------------------------- typed detail tables
create table robberies (
  objective_id  text primary key references objectives(id) on delete cascade,
  robbery_type  text not null check (robbery_type in ('big_bank','bank','payday','smash','stick_up')),
  brand         text                           -- Fleeca, Lombank, ShoreFront ...
);
create table gang_operations (
  objective_id  text primary key references objectives(id) on delete cascade,
  gang          text not null
);
create table trophies (
  objective_id  text primary key references objectives(id) on delete cascade,
  grade         text check (grade in ('bronze','silver','gold','platinum')),
  group_name    text,                          -- story | platinum | one_time | side | grind
  psn_trophy_id int,                           -- filled by PSN sync
  description   text,
  requires_online boolean default false
);
create table secrets (
  objective_id  text primary key references objectives(id) on delete cascade,
  group_name    text,
  time_window   text,
  reward        text,
  repeatable    boolean
);
create table watches (
  objective_id  text primary key references objectives(id) on delete cascade,
  brand         text,
  model         text,
  variant       text
);
create table vehicles (
  objective_id  text primary key references objectives(id) on delete cascade,
  vehicle_class text not null check (vehicle_class in ('hidden_rare','randy_list','purchasable','scan_required')),
  manufacturer  text,
  storable      boolean,
  modifiable    boolean,
  counts_for_waink boolean
);
create table collectibles (
  objective_id  text primary key references objectives(id) on delete cascade,
  collection    text not null,                 -- card set name
  set_size      int,                           -- for kind='card_set'
  rarity        text,
  value_usd     int
);
create table animals (
  objective_id  text primary key references objectives(id) on delete cascade,
  habitat       text
);
create table weapons (
  objective_id  text primary key references objectives(id) on delete cascade,
  weapon_class  text check (weapon_class in ('standard_issue','hidden','unlockable','mission','rare'))
);

-- ---------------------------------------------------------------- map
create table map_locations (
  id            text primary key,
  objective_id  text references objectives(id) on delete cascade,
  label         text not null,
  layer         text not null,                 -- robbery | gang | secret | vehicle | region | ...
  coord_system  text not null,                 -- 'refmap_pct' = % of reference/map.jpg, 'game_xy', 'external'
  x             numeric,
  y             numeric,
  external_url  text,
  observed_done boolean,                       -- tick seen on the user's in-game map
  source_id     text references sources(id),
  confidence    confidence_level not null default 'unverified'
);
create index on map_locations(objective_id);

-- ---------------------------------------------------------------- baseline snapshot (global, imported)
-- Personal facts from the package; copied into a user's rows on first sign-in.
create table baseline_category_progress (
  category_id   text primary key references completion_categories(id),
  value         numeric not null,
  evidence      evidence_kind not null,
  evidence_note text,
  observed_at   timestamptz
);
create table baseline_objective_progress (
  objective_id  text primary key references objectives(id),
  status        progress_status not null,
  evidence      evidence_kind not null,
  evidence_note text
);
-- Conflicting observations are kept, not resolved silently.
create table baseline_conflicts (
  id            bigserial primary key,
  category_id   text references completion_categories(id),
  objective_id  text references objectives(id),
  value_a       text not null, evidence_a text not null,
  value_b       text not null, evidence_b text not null,
  note          text
);

-- ---------------------------------------------------------------- per-user tables
create table users (
  id            uuid primary key references auth.users(id) on delete cascade,
  display_name  text,
  created_at    timestamptz not null default now()
);

create table user_settings (
  user_id       uuid primary key references users(id) on delete cascade,
  psn_sync_enabled boolean not null default false,   -- opt-in only (SPEC §3, amended)
  psn_risk_acknowledged_at timestamptz,
  locale        text not null default 'ar',
  prefs         jsonb not null default '{}'::jsonb
);

-- Counters from the in-game 100% screen (manual entry is the only reliable input).
create table game_progress (
  user_id       uuid references users(id) on delete cascade,
  category_id   text references completion_categories(id),
  value         numeric not null,
  evidence      evidence_kind not null,
  evidence_note text,
  updated_at    timestamptz not null default now(),
  primary key (user_id, category_id)
);

create table objective_progress (
  user_id       uuid references users(id) on delete cascade,
  objective_id  text references objectives(id) on delete cascade,
  status        progress_status not null default 'unknown',
  evidence      evidence_kind not null,
  evidence_note text,
  updated_at    timestamptz not null default now(),
  primary key (user_id, objective_id)
);

create table psn_trophy_state (
  user_id       uuid references users(id) on delete cascade,
  objective_id  text references objectives(id) on delete cascade,
  earned        boolean not null,
  earned_at     timestamptz,
  synced_at     timestamptz not null default now(),
  primary key (user_id, objective_id)
);

-- Tokens are encrypted server-side; no client policy => clients cannot read this table.
create table psn_links (
  user_id       uuid primary key references users(id) on delete cascade,
  token_ciphertext bytea not null,
  token_nonce   bytea not null,
  account_id    text,
  linked_at     timestamptz not null default now(),
  expires_at    timestamptz
);

create table personal_pins (
  id            uuid primary key default gen_random_uuid(),
  user_id       uuid not null references users(id) on delete cascade,
  objective_id  text references objectives(id) on delete set null,
  label         text not null,
  category      text,
  state         text check (state in ('favorite','to_visit','visited','completed')),
  note          text,
  coord_system  text not null default 'refmap_pct',
  x             numeric not null,
  y             numeric not null,
  created_at    timestamptz not null default now()
);

create table sync_history (
  id            bigserial primary key,
  user_id       uuid references users(id) on delete cascade,   -- null = global data sync
  sync_type     text not null check (sync_type in ('psn_trophies','game_database','map_data','secrets','collectibles','sources','user_progress')),
  started_at    timestamptz not null default now(),
  finished_at   timestamptz,
  ok            boolean,
  error         text,
  summary       jsonb not null default '{}'::jsonb
);

create table activity_log (
  id            bigserial primary key,
  user_id       uuid not null references users(id) on delete cascade,
  at            timestamptz not null default now(),
  entity        text not null,
  entity_id     text not null,
  old_value     jsonb,
  new_value     jsonb
);

create table backups (
  id            uuid primary key default gen_random_uuid(),
  user_id       uuid not null references users(id) on delete cascade,
  created_at    timestamptz not null default now(),
  label         text,
  payload       jsonb not null
);

-- Global: history of changes to game data made by the research engine.
create table verification_history (
  id            bigserial primary key,
  objective_id  text references objectives(id) on delete cascade,
  at            timestamptz not null default now(),
  field         text not null,
  old_value     jsonb,
  new_value     jsonb,
  confidence    confidence_level,
  source_id     text references sources(id),
  note          text
);

-- ---------------------------------------------------------------- triggers
create or replace function touch_updated_at() returns trigger language plpgsql as $$
begin new.updated_at := now(); return new; end $$;
create trigger objectives_touch before update on objectives for each row execute function touch_updated_at();

-- Log every personal status change (undo / history).
create or replace function log_objective_progress() returns trigger language plpgsql security definer set search_path = public as $$
begin
  insert into activity_log(user_id, entity, entity_id, old_value, new_value)
  values (new.user_id, 'objective_progress', new.objective_id,
          case when tg_op = 'UPDATE' then to_jsonb(old) end, to_jsonb(new));
  return new;
end $$;
create trigger objective_progress_log after insert or update on objective_progress
  for each row execute function log_objective_progress();

create or replace function log_game_progress() returns trigger language plpgsql security definer set search_path = public as $$
begin
  insert into activity_log(user_id, entity, entity_id, old_value, new_value)
  values (new.user_id, 'game_progress', new.category_id,
          case when tg_op = 'UPDATE' then to_jsonb(old) end, to_jsonb(new));
  return new;
end $$;
create trigger game_progress_log after insert or update on game_progress
  for each row execute function log_game_progress();

-- First sign-in: create profile + copy baseline snapshot.
create or replace function bootstrap_user(p_user uuid) returns void language plpgsql security definer set search_path = public as $$
begin
  insert into users(id) values (p_user) on conflict do nothing;
  insert into user_settings(user_id) values (p_user) on conflict do nothing;
  insert into game_progress(user_id, category_id, value, evidence, evidence_note)
    select p_user, category_id, value, evidence, evidence_note from baseline_category_progress
    on conflict do nothing;
  insert into objective_progress(user_id, objective_id, status, evidence, evidence_note)
    select p_user, objective_id, status, evidence, evidence_note from baseline_objective_progress
    on conflict do nothing;
end $$;

-- Only the auth trigger (and the service role) may bootstrap: Postgres grants EXECUTE to PUBLIC by default
-- and Supabase also grants it to anon/authenticated, which would let any client run this
-- SECURITY DEFINER function for another user's id.
revoke execute on function bootstrap_user(uuid) from public, anon, authenticated;

create or replace function on_auth_user_created() returns trigger language plpgsql security definer set search_path = public as $$
begin perform bootstrap_user(new.id); return new; end $$;
create trigger on_auth_user_created after insert on auth.users
  for each row execute function on_auth_user_created();

-- ---------------------------------------------------------------- views
-- Personal counter vs. what the item list can prove. Never inflates from unknown items (SPEC §20).
create or replace view v_category_summary with (security_invoker = true) as
select c.id as category_id, c.name_en, c.section, c.required, c.total_known, c.unit,
       gp.user_id, gp.value as game_counter, gp.evidence,
       (select count(*) from objectives o where o.category_id = c.id) as items_listed,
       (select count(*) from objectives o join objective_progress op on op.objective_id = o.id
          where o.category_id = c.id and op.user_id = gp.user_id and op.status in ('completed','previously_hit')) as items_done,
       (select count(*) from objectives o join objective_progress op on op.objective_id = o.id
          where o.category_id = c.id and op.user_id = gp.user_id and op.status = 'unknown') as items_unknown
from completion_categories c
left join game_progress gp on gp.category_id = c.id;

-- ---------------------------------------------------------------- RLS
alter table sources                     enable row level security;
alter table completion_categories       enable row level security;
alter table objectives                  enable row level security;
alter table objective_sources           enable row level security;
alter table robberies                   enable row level security;
alter table gang_operations             enable row level security;
alter table trophies                    enable row level security;
alter table secrets                     enable row level security;
alter table watches                     enable row level security;
alter table vehicles                    enable row level security;
alter table collectibles                enable row level security;
alter table animals                     enable row level security;
alter table weapons                     enable row level security;
alter table map_locations               enable row level security;
alter table baseline_category_progress  enable row level security;
alter table baseline_objective_progress enable row level security;
alter table baseline_conflicts          enable row level security;
alter table verification_history        enable row level security;
alter table users                       enable row level security;
alter table user_settings               enable row level security;
alter table game_progress               enable row level security;
alter table objective_progress          enable row level security;
alter table psn_trophy_state            enable row level security;
alter table psn_links                   enable row level security;
alter table personal_pins               enable row level security;
alter table sync_history                enable row level security;
alter table activity_log                enable row level security;
alter table backups                     enable row level security;

-- Game data: read for signed-in users; writes only via service role (research engine).
do $$
declare t text;
begin
  foreach t in array array['sources','completion_categories','objectives','objective_sources','robberies',
    'gang_operations','trophies','secrets','watches','vehicles','collectibles','animals','weapons',
    'map_locations','baseline_conflicts','verification_history']
  loop
    execute format('create policy %I on %I for select to authenticated using (true)', t || '_read', t);
  end loop;
end $$;

-- Own rows only.
create policy users_own on users for all to authenticated using (id = auth.uid()) with check (id = auth.uid());
do $$
declare t text;
begin
  foreach t in array array['user_settings','game_progress','objective_progress','personal_pins','backups']
  loop
    execute format('create policy %I on %I for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid())', t || '_own', t);
  end loop;
  -- read-only for the owner; written by server functions
  foreach t in array array['psn_trophy_state','sync_history','activity_log']
  loop
    execute format('create policy %I on %I for select to authenticated using (user_id = auth.uid())', t || '_own_read', t);
  end loop;
end $$;
-- psn_links and baseline_* : no client policies (service role / security definer only).

grant usage on schema public to authenticated;
grant select on all tables in schema public to authenticated;
grant insert, update, delete on user_settings, game_progress, objective_progress, personal_pins, backups, users to authenticated;
grant usage on all sequences in schema public to authenticated;
grant select on v_category_summary to authenticated;
revoke all on psn_links from authenticated;
