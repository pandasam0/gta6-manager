-- Minimal Supabase stand-in for local tests. NOT for production: Supabase provides all of this.
-- Load before supabase/migrations/*.sql.

do $$
begin
  -- Guard: this stub must never run against a real Supabase project.
  if exists (select 1 from pg_roles where rolname = 'supabase_auth_admin') then
    raise exception 'auth_stub.sql refused: role supabase_auth_admin exists, this looks like a real Supabase database';
  end if;
  if not exists (select 1 from pg_roles where rolname = 'anon')          then create role anon nologin noinherit; end if;
  if not exists (select 1 from pg_roles where rolname = 'authenticated') then create role authenticated nologin noinherit; end if;
  if not exists (select 1 from pg_roles where rolname = 'service_role')  then create role service_role nologin noinherit bypassrls; end if;
end $$;

create schema if not exists auth;

create table if not exists auth.users (
  id    uuid primary key,
  email text
);

-- Supabase reads the JWT "sub" claim; tests set it with set_config('request.jwt.claim.sub', ...).
create or replace function auth.uid() returns uuid
  language sql stable
as $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;

grant usage on schema auth to anon, authenticated, service_role;
grant execute on function auth.uid() to anon, authenticated, service_role;

-- Mirror Supabase's default privileges on schema public: every new table/sequence/function
-- is granted to the API roles, so RLS policies (not missing GRANTs) are what protect data.
alter default privileges in schema public grant all on tables    to anon, authenticated, service_role;
alter default privileges in schema public grant all on sequences to anon, authenticated, service_role;
alter default privileges in schema public grant all on functions to anon, authenticated, service_role;
grant usage on schema public to anon, authenticated, service_role;
