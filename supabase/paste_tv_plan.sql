-- 0007_tv_plan.sql: "path to 100% and platinum" summary, for the TV panel and the tracker page. Read-only, no progress changes.
-- Internal builder (not callable by clients) + two wrappers: token-based for the TV (anon), session-based for the phone (authenticated).

create or replace function public.tv_plan_for(p_uid uuid) returns jsonb
language sql stable security definer set search_path = '' as $$
  with done as (
    select o.id,
           (coalesce(p.status::text, '') = 'completed' or coalesce(t.earned, false)) as is_done,
           (coalesce(p.status::text, '') = 'not_applicable') as na
      from public.objectives o
      left join public.objective_progress p on p.objective_id = o.id and p.user_id = p_uid
      left join public.psn_trophy_state t on t.objective_id = o.id and t.user_id = p_uid
     where o.is_duplicate_of is null
  )
  select jsonb_build_object(
    'categories', coalesce((
      select jsonb_agg(jsonb_build_object('id', c.id, 'name_en', c.name_en, 'name_ar', c.name_ar, 'required', c.required,
                                          'current', coalesce(g.value, 0), 'remaining', greatest(c.required - coalesce(g.value, 0), 0))
                       order by (greatest(c.required - coalesce(g.value, 0), 0)) asc, c.sort_order)
        from public.completion_categories c
        left join public.game_progress g on g.category_id = c.id and g.user_id = p_uid
       where c.required is not null and c.unit = 'count' and c.counts_for_100
         and c.id not in ('cat.total','cat.story','cat.optional_tasks')
         and greatest(c.required - coalesce(g.value, 0), 0) > 0), '[]'::jsonb),
    'trophies', (select jsonb_build_object('total', count(*), 'done', count(*) filter (where d.is_done))
                   from public.objectives o join done d on d.id = o.id where o.kind = 'trophy'),
    'secrets',  (select jsonb_build_object('total', count(*), 'done', count(*) filter (where d.is_done))
                   from public.objectives o join done d on d.id = o.id where o.kind = 'secret' and not d.na),
    'next', coalesce((
      select jsonb_agg(x) from (
        select jsonb_build_object('id', o.id, 'kind', o.kind, 'name_en', o.name_en, 'name_ar', o.name_ar,
                                  'where', o.location_text, 'missable', coalesce(o.missable, false)) as x
          from public.objectives o join done d on d.id = o.id
         where o.kind in ('trophy','secret') and not d.is_done and not d.na
         order by coalesce(o.missable, false) desc, o.sort_order
         limit 12) q), '[]'::jsonb)
  );
$$;
revoke execute on function public.tv_plan_for(uuid) from public, anon, authenticated;

create or replace function public.tv_plan(p_token text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare l record;
begin
  select * into l from public.tv_links
   where token_hash = encode(sha256(convert_to(coalesce(p_token, ''), 'utf8')), 'hex') and approved_at is not null and revoked_at is null;
  if not found then raise exception 'unauthorized'; end if;
  update public.tv_links set last_seen_at = now() where id = l.id;
  return public.tv_plan_for(l.user_id);
end $$;

create or replace function public.tv_plan_me() returns jsonb
language plpgsql security definer set search_path = '' as $$
declare uid uuid := (select auth.uid());
begin
  if uid is null then raise exception 'not authenticated'; end if;
  return public.tv_plan_for(uid);
end $$;

revoke execute on function public.tv_plan(text), public.tv_plan_me() from public;
grant execute on function public.tv_plan(text) to anon, authenticated;
grant execute on function public.tv_plan_me() to authenticated;
