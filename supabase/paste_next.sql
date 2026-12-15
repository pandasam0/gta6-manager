-- PASTE THIS WHOLE FILE in Supabase SQL Editor and run once (idempotent).
-- Part 1: public read of game catalog (all game tables)
do $$
declare t text;
begin
  foreach t in array array['sources','completion_categories','objectives','objective_sources','objective_categories','map_locations','robberies','gang_operations','trophies','secrets','watches','vehicles','collectibles','animals','weapons']
  loop
    execute format('drop policy if exists %I on public.%I', t || '_anon_read', t);
    execute format('create policy %I on public.%I for select to anon using (true)', t || '_anon_read', t);
    execute format('grant select on public.%I to anon', t);
  end loop;
end $$;

-- Part 2: PSN sync function (migration 0005_psn_sync_rpc)
create or replace function public.sync_psn_trophies(p_earned jsonb) returns integer
language plpgsql security definer set search_path = '' as $$
declare uid uuid := (select auth.uid()); n integer;
begin
  if uid is null then raise exception 'not authenticated'; end if;
  if jsonb_typeof(p_earned) <> 'array' then raise exception 'array expected'; end if;
  if not exists (select 1 from public.user_settings s where s.user_id = uid and s.psn_sync_enabled and s.psn_risk_acknowledged_at is not null)
    then raise exception 'psn sync not enabled'; end if;
  insert into public.psn_trophy_state (user_id, objective_id, earned, earned_at, synced_at)
  select uid, e->>'objective_id', coalesce((e->>'earned')::boolean, false), nullif(e->>'earned_at', '')::timestamptz, now()
  from jsonb_array_elements(p_earned) e
  where exists (select 1 from public.objectives o where o.id = e->>'objective_id' and o.kind = 'trophy')
  on conflict (user_id, objective_id) do update
    set earned = excluded.earned, earned_at = excluded.earned_at, synced_at = excluded.synced_at;
  get diagnostics n = row_count;
  return n;
end $$;
revoke execute on function public.sync_psn_trophies(jsonb) from public, anon;
grant  execute on function public.sync_psn_trophies(jsonb) to authenticated;
