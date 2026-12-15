-- 0003_data_model.sql : data-model fixes found by the data audit (docs/reports/data-audit.md M1, M5, M8).
-- Runs after 0001 and 0002, before supabase/seed.sql. Re-runnable (if not exists / drop ... if exists).
--
--   M1  objective_categories: an objective may count in more than one category (big banks count in
--       cat.bank_jobs AND cat.vaults). v_category_summary counts through it.
--   M5  completion_categories.required and counts_for_100 may be NULL = "not established" (unknown stays unknown).
--   M8  map_locations.note / map_locations.region (old marker how-to text and map region).

-- ------------------------------------------------------------------ M1
create table if not exists public.objective_categories (
  objective_id text not null references public.objectives(id) on delete cascade,
  category_id  text not null references public.completion_categories(id),
  primary key (objective_id, category_id)
);
create index if not exists objective_categories_category_idx on public.objective_categories (category_id);

alter table public.objective_categories enable row level security;
drop policy if exists objective_categories_read on public.objective_categories;
create policy objective_categories_read on public.objective_categories
  for select to authenticated using (true);

-- Game data: read-only for clients (writes only through the service role / seed).
revoke all on public.objective_categories from anon, authenticated;
grant select on public.objective_categories to authenticated;

-- Same columns, same order and types as 0001; only the counting changed. An objective counts in a category when
-- it is linked in objective_categories OR when it names the category as its primary category_id (so a row that
-- lacks its link row is still counted once, never twice).
create or replace view public.v_category_summary with (security_invoker = true) as
select c.id as category_id, c.name_en, c.section, c.required, c.total_known, c.unit,
       gp.user_id, gp.value as game_counter, gp.evidence,
       (select count(*) from (
          select oc.objective_id from public.objective_categories oc where oc.category_id = c.id
          union
          select o.id from public.objectives o where o.category_id = c.id) m) as items_listed,
       (select count(*) from (
          select oc.objective_id from public.objective_categories oc where oc.category_id = c.id
          union
          select o.id from public.objectives o where o.category_id = c.id) m
          join public.objective_progress op on op.objective_id = m.objective_id
          where op.user_id = gp.user_id and op.status in ('completed','previously_hit')) as items_done,
       (select count(*) from (
          select oc.objective_id from public.objective_categories oc where oc.category_id = c.id
          union
          select o.id from public.objectives o where o.category_id = c.id) m
          join public.objective_progress op on op.objective_id = m.objective_id
          where op.user_id = gp.user_id and op.status = 'unknown') as items_unknown
from public.completion_categories c
left join public.game_progress gp on gp.category_id = c.id;

grant select on public.v_category_summary to authenticated;

-- ------------------------------------------------------------------ M5
-- NULL = not established. (Column defaults are left as in 0001.)
alter table public.completion_categories alter column required drop not null;
alter table public.completion_categories alter column counts_for_100 drop not null;

-- ------------------------------------------------------------------ M8
-- 0002 also adds region; "if not exists" keeps either order working.
alter table public.map_locations add column if not exists note text;
alter table public.map_locations add column if not exists region text;
