-- 0002_hardening.sql : security + performance hardening on top of 0001_schema.sql.
-- Runs after 0001, before 0003 and the seed. Safe to run once; the policy/trigger
-- drops below make it re-runnable on an already hardened database.

-- ------------------------------------------------------------------ D1
-- RLS does not apply to TRUNCATE; REFERENCES/TRIGGER are never needed by clients.
revoke truncate, trigger, references on all tables in schema public from anon, authenticated;
alter default privileges in schema public revoke truncate, trigger, references on tables from anon, authenticated;

-- ------------------------------------------------------------------ D7
revoke all on public.psn_links from anon, authenticated;

-- ------------------------------------------------------------------ D2 + D4
-- users: select + update only. Rows are created by bootstrap and removed by the auth.users cascade.
revoke insert, delete on public.users from anon, authenticated;
drop policy if exists users_own    on public.users;
drop policy if exists users_select on public.users;
drop policy if exists users_update on public.users;
create policy users_select on public.users for select to authenticated
  using (id = (select auth.uid()));
create policy users_update on public.users for update to authenticated
  using (id = (select auth.uid())) with check (id = (select auth.uid()));

-- Other personal tables: same semantics as 0001, but auth.uid() evaluated once per statement.
do $$
declare t text;
begin
  foreach t in array array['user_settings','game_progress','objective_progress','personal_pins','backups']
  loop
    execute format('drop policy if exists %I on public.%I', t || '_own', t);
    execute format('create policy %I on public.%I for all to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()))', t || '_own', t);
  end loop;
  foreach t in array array['psn_trophy_state','sync_history','activity_log']
  loop
    execute format('drop policy if exists %I on public.%I', t || '_own_read', t);
    execute format('create policy %I on public.%I for select to authenticated using (user_id = (select auth.uid()))', t || '_own_read', t);
  end loop;
end $$;

-- ------------------------------------------------------------------ D3
create index if not exists activity_log_user_at_idx          on public.activity_log (user_id, at desc);
create index if not exists objective_progress_objective_idx  on public.objective_progress (objective_id);
create index if not exists game_progress_category_idx        on public.game_progress (category_id);
create index if not exists personal_pins_user_idx            on public.personal_pins (user_id);
create index if not exists personal_pins_objective_idx       on public.personal_pins (objective_id);
create index if not exists backups_user_idx                  on public.backups (user_id);
create index if not exists psn_trophy_state_objective_idx    on public.psn_trophy_state (objective_id);
create index if not exists sync_history_user_idx             on public.sync_history (user_id);
create index if not exists verification_history_objective_idx on public.verification_history (objective_id);
create index if not exists objective_sources_source_idx      on public.objective_sources (source_id);
create index if not exists verification_history_source_idx   on public.verification_history (source_id);
create index if not exists completion_categories_source_idx on public.completion_categories (source_id);
create index if not exists objectives_duplicate_of_idx       on public.objectives (is_duplicate_of);
create index if not exists map_locations_source_idx          on public.map_locations (source_id);
create index if not exists baseline_conflicts_category_idx   on public.baseline_conflicts (category_id);
create index if not exists baseline_conflicts_objective_idx  on public.baseline_conflicts (objective_id);

-- ------------------------------------------------------------------ D11
-- user_settings had no updated_at column; add it so the touch trigger has something to maintain.
alter table public.user_settings add column if not exists updated_at timestamptz not null default now();
alter function public.touch_updated_at() set search_path = '';
drop trigger if exists objective_progress_touch on public.objective_progress;
create trigger objective_progress_touch before update on public.objective_progress
  for each row execute function public.touch_updated_at();
drop trigger if exists game_progress_touch on public.game_progress;
create trigger game_progress_touch before update on public.game_progress
  for each row execute function public.touch_updated_at();
drop trigger if exists user_settings_touch on public.user_settings;
create trigger user_settings_touch before update on public.user_settings
  for each row execute function public.touch_updated_at();

-- ------------------------------------------------------------------ Issue 3 (supervisor)
-- Keep the region the seed used to drop silently.
alter table public.map_locations add column if not exists region text;

-- ------------------------------------------------------------------ D5 / Issue 1 : log triggers
-- search_path = '' with fully qualified names. Rows written by bootstrap/backfill (transaction-local
-- setting app.bootstrap = 'on') are not logged; normal client inserts/updates still are.
create or replace function public.log_objective_progress() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if coalesce(current_setting('app.bootstrap', true), '') = 'on' then return new; end if;
  insert into public.activity_log(user_id, entity, entity_id, old_value, new_value)
  values (new.user_id, 'objective_progress', new.objective_id,
          case when tg_op = 'UPDATE' then to_jsonb(old) end, to_jsonb(new));
  return new;
end $$;

create or replace function public.log_game_progress() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if coalesce(current_setting('app.bootstrap', true), '') = 'on' then return new; end if;
  insert into public.activity_log(user_id, entity, entity_id, old_value, new_value)
  values (new.user_id, 'game_progress', new.category_id,
          case when tg_op = 'UPDATE' then to_jsonb(old) end, to_jsonb(new));
  return new;
end $$;

-- ------------------------------------------------------------------ D12 : backfill
-- Inserts the progress rows a user is missing: baseline value when one exists, otherwise
-- 'unknown' (evidence 'derived') for objectives added after sign-up. Never overwrites. Idempotent.
create or replace function public.backfill_user_progress(p_user uuid) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  prev text := coalesce(current_setting('app.bootstrap', true), '');
  n_obj int; n_game int;
begin
  perform set_config('app.bootstrap', 'on', true);
  insert into public.game_progress(user_id, category_id, value, evidence, evidence_note)
    select p_user, b.category_id, b.value, b.evidence, b.evidence_note
    from public.baseline_category_progress b
    where exists (select 1 from public.users u where u.id = p_user)
    on conflict do nothing;
  get diagnostics n_game = row_count;
  insert into public.objective_progress(user_id, objective_id, status, evidence, evidence_note)
    select p_user, o.id,
           coalesce(b.status, 'unknown'::public.progress_status),
           coalesce(b.evidence, 'derived'::public.evidence_kind),
           b.evidence_note
    from public.objectives o
    left join public.baseline_objective_progress b on b.objective_id = o.id
    where exists (select 1 from public.users u where u.id = p_user)
    on conflict do nothing;
  get diagnostics n_obj = row_count;
  perform set_config('app.bootstrap', prev, true);
  return jsonb_build_object('objective_progress', n_obj, 'game_progress', n_game);
end $$;

create or replace function public.bootstrap_user(p_user uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare prev text := coalesce(current_setting('app.bootstrap', true), '');
begin
  perform set_config('app.bootstrap', 'on', true);
  insert into public.users(id) values (p_user) on conflict do nothing;
  insert into public.user_settings(user_id) values (p_user) on conflict do nothing;
  perform public.backfill_user_progress(p_user);
  perform set_config('app.bootstrap', prev, true);
end $$;

create or replace function public.on_auth_user_created() returns trigger
language plpgsql security definer set search_path = '' as $$
begin perform public.bootstrap_user(new.id); return new; end $$;

-- ------------------------------------------------------------------ D5 / D6 : execute privileges
-- Trigger functions: never callable directly. Bootstrap/backfill: service role (and owner) only.
revoke execute on function public.log_objective_progress()  from public, anon, authenticated;
revoke execute on function public.log_game_progress()       from public, anon, authenticated;
revoke execute on function public.on_auth_user_created()    from public, anon, authenticated;
revoke execute on function public.touch_updated_at()        from public, anon, authenticated;
revoke execute on function public.bootstrap_user(uuid)      from public, anon, authenticated;
revoke execute on function public.backfill_user_progress(uuid) from public, anon, authenticated;
grant  execute on function public.bootstrap_user(uuid)      to service_role;
grant  execute on function public.backfill_user_progress(uuid) to service_role;

-- ------------------------------------------------------------------ D8
-- 0001 runs `create extension if not exists pgcrypto`. gen_random_uuid() is built into
-- PostgreSQL 13+ (pg_catalog), so the extension is not required on the target (Supabase = PG15+).
-- It is not dropped here: on Supabase it already lives in schema `extensions` and may be used elsewhere.
