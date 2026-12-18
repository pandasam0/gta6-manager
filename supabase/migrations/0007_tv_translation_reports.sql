-- 0007_tv_translation_reports.sql: "wrong translation" reports from the TV companion app (Leonida Companion).
-- The player corrects a subtitle line on the TV or phone; a linked TV sends it here so corrections can be reviewed and shared.
-- Same security model as 0006: the TV calls one SECURITY DEFINER function with its link token (only sha256(token) is stored).
-- Nothing is shown to other players automatically: reports land with status 'new' for review.

create table if not exists public.tv_translation_reports (
  id          bigserial primary key,
  user_id     uuid not null references public.users(id) on delete cascade,
  link_id     uuid not null references public.tv_links(id) on delete cascade,
  en          text not null check (length(en) between 1 and 500),
  machine_ar  text not null default '' check (length(machine_ar) <= 600),
  fixed_ar    text not null check (length(fixed_ar) between 1 and 600),
  created_at  timestamptz not null default now(),
  status      text not null default 'new' check (status in ('new','accepted','rejected')),
  unique (link_id, en)
);
create index if not exists tv_translation_reports_status_idx on public.tv_translation_reports (status, created_at desc);
create index if not exists tv_translation_reports_user_idx on public.tv_translation_reports (user_id);
alter table public.tv_translation_reports enable row level security;
drop policy if exists tv_translation_reports_own_select on public.tv_translation_reports;
create policy tv_translation_reports_own_select on public.tv_translation_reports for select to authenticated using (user_id = (select auth.uid()));
revoke all on public.tv_translation_reports from anon, authenticated;
grant select on public.tv_translation_reports to authenticated;

-- TV: one report. A newer fix of the same line from the same TV replaces the older one. At most 300 reports per TV per day.
create or replace function public.tv_report_translation(p_token text, p_en text, p_machine_ar text, p_fixed_ar text) returns boolean
language plpgsql security definer set search_path = '' as $$
declare l record; n int;
begin
  select * into l from public.tv_links
   where token_hash = encode(sha256(convert_to(coalesce(p_token, ''), 'utf8')), 'hex') and approved_at is not null and revoked_at is null;
  if not found then raise exception 'unauthorized'; end if;
  if coalesce(btrim(p_en), '') = '' or coalesce(btrim(p_fixed_ar), '') = '' then return false; end if;
  select count(*) into n from public.tv_translation_reports where link_id = l.id and created_at > now() - interval '1 day';
  if n >= 300 then return false; end if;
  insert into public.tv_translation_reports (user_id, link_id, en, machine_ar, fixed_ar)
  values (l.user_id, l.id, left(btrim(p_en), 500), left(coalesce(p_machine_ar, ''), 600), left(btrim(p_fixed_ar), 600))
  on conflict (link_id, en) do update set fixed_ar = excluded.fixed_ar, machine_ar = excluded.machine_ar, created_at = now(), status = 'new';
  update public.tv_links set last_seen_at = now() where id = l.id;
  return true;
end $$;

revoke execute on function public.tv_report_translation(text, text, text, text) from public;
grant execute on function public.tv_report_translation(text, text, text, text) to anon, authenticated;
