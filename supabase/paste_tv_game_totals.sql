-- 0008_tv_game_totals.sql: the game's own overall figures for a linked TV (Leonida Companion).
-- tv_overview (0006) lists only count categories, so the phone page showed a ratio of counters (e.g. 25.4%)
-- while the tracker already held the game's own "100% Completion" figure (cat.total). This returns that figure.
-- Same security model as 0006/0007: SECURITY DEFINER, the TV authenticates with its link token (only sha256 stored).

create or replace function public.tv_game_totals(p_token text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare l record; t record; s record;
begin
  select * into l from public.tv_links
   where token_hash = encode(sha256(convert_to(coalesce(p_token, ''), 'utf8')), 'hex') and approved_at is not null and revoked_at is null;
  if not found then raise exception 'unauthorized'; end if;
  select g.value, g.updated_at into t from public.game_progress g where g.user_id = l.user_id and g.category_id = 'cat.total';
  select g.value into s from public.game_progress g where g.user_id = l.user_id and g.category_id = 'cat.story';
  update public.tv_links set last_seen_at = now() where id = l.id;
  return jsonb_build_object(
    'total', case when t.value is not null and t.value > 0 then t.value end,
    'total_at', case when t.value is not null and t.value > 0 then t.updated_at end,
    'story', s.value);
end $$;

revoke all on function public.tv_game_totals(text) from public;
grant execute on function public.tv_game_totals(text) to anon, authenticated;
