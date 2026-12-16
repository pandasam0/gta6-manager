-- OPTIONAL. Lets the static site (publishable/anon key) read the public game catalog directly.
-- Game data only (no personal progress, no PSN data). Not in migrations/ because tests assert anon sees nothing by default.
-- Revert: drop the policies below and `revoke select on ... from anon`.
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
