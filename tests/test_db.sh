#!/usr/bin/env bash
# Local database test: throwaway Postgres 16 cluster + Supabase auth stub + migration + seed,
# then assertions. Exit 0 only if every assertion passes.
#
# Usage: tests/test_db.sh            (from anywhere; run as root or as a normal user)
# Env:   PGBIN (default /usr/lib/postgresql/16/bin), PGPORT_TEST (default 54329),
#        KEEP_DB=1 to leave the cluster running for inspection.
# Seed-dependent counts come from tests/expected_counts.env.
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck disable=SC1091
. "$ROOT/tests/expected_counts.env"
PGBIN="${PGBIN:-/usr/lib/postgresql/16/bin}"
PORT="${PGPORT_TEST:-54329}"
DATA="$(mktemp -d /tmp/gta6-pgtest.XXXXXX)"
SOCK="$DATA/sock"
mkdir -p "$SOCK"

# Postgres refuses to run as root: use the postgres OS user when we are root.
if [ "$(id -u)" = 0 ]; then
  PGUSER_OS="${PGUSER_OS:-postgres}"
  id "$PGUSER_OS" >/dev/null 2>&1 || useradd -r -M -s /usr/sbin/nologin "$PGUSER_OS"
  chown -R "$PGUSER_OS" "$DATA"
  as_pg() { runuser -u "$PGUSER_OS" -- "$@"; }
else
  as_pg() { "$@"; }
fi

cleanup() {
  if [ "${KEEP_DB:-0}" = 1 ]; then
    echo "KEEP_DB=1: cluster left running: psql -h $SOCK -p $PORT -U postgres gta6"
  else
    as_pg "$PGBIN/pg_ctl" -D "$DATA/pg" -m fast stop >/dev/null 2>&1 || true
    rm -rf "$DATA"
  fi
}
trap cleanup EXIT

echo "== init cluster in $DATA (port $PORT)"
as_pg "$PGBIN/initdb" -D "$DATA/pg" -U postgres --auth=trust -E UTF8 --locale=C.UTF-8 >"$DATA/initdb.log" 2>&1 \
  || { cat "$DATA/initdb.log"; exit 1; }
as_pg "$PGBIN/pg_ctl" -D "$DATA/pg" -l "$DATA/server.log" -w \
  -o "-p $PORT -k $SOCK -c listen_addresses=''" start >/dev/null \
  || { cat "$DATA/server.log"; exit 1; }

PSQL=("$PGBIN/psql" -h "$SOCK" -p "$PORT" -U postgres -X -q -v ON_ERROR_STOP=1)
"${PSQL[@]}" -d postgres -c "create database gta6" || exit 1
PSQL+=(-d gta6)

PASS=0; FAIL=0; RESULTS=()
ok()   { PASS=$((PASS+1)); RESULTS+=("PASS  $1"); echo "PASS  $1"; }
bad()  { FAIL=$((FAIL+1)); RESULTS+=("FAIL  $1"); echo "FAIL  $1"; }

# step NAME CMD... : setup step, abort everything if it fails
step() {
  local name="$1"; shift
  local out; out="$("$@" 2>&1)"; local rc=$?
  if [ $rc -eq 0 ]; then ok "$name"; else bad "$name"; echo "$out" | tail -20; exit 1; fi
}

# q SQL : scalar query as superuser
q() { "${PSQL[@]}" -At -c "$1" 2>&1; }

# as_user UUID SQL : run SQL as role authenticated with the given JWT sub (in a transaction)
as_user() {
  "${PSQL[@]}" -At <<SQL 2>&1
begin;
select set_config('request.jwt.claim.sub', '$1', true) \\g /dev/null
set local role authenticated;
$2
commit;
SQL
}

# eq NAME ACTUAL EXPECTED
eq() {
  if [ "$2" = "$3" ]; then ok "$1 (= $3)"; else bad "$1: expected [$3], got [$2]"; fi
}

# denied NAME OUTPUT RC : expects the statement to have failed with a permission/RLS error
denied() {
  if [ "$3" -ne 0 ] && echo "$2" | grep -qiE 'permission denied|row-level security'; then
    ok "$1 (denied: $(echo "$2" | grep -oiE '(permission denied|new row violates row-level security).*' | head -1))"
  else
    bad "$1: expected denial, rc=$3 out=[$2]"
  fi
}

echo "== load"
step "load tests/auth_stub.sql"                 "${PSQL[@]}" -f "$ROOT/tests/auth_stub.sql"
for mig in "$ROOT"/supabase/migrations/*.sql; do   # sorted: 0001, 0002, 0003, ...
  step "load supabase/migrations/$(basename "$mig")" "${PSQL[@]}" -f "$mig"
done
# Generate into the temp dir (never overwrite the committed supabase/seed.sql), with repo-relative paths.
SEEDTMP="$DATA/seed.sql"
step "generate seed.sql (temp path)" bash -c "cd '$ROOT' && node scripts/seed_to_sql.mjs data/seed/seed.json '$SEEDTMP'"
step "load generated seed.sql (1st run)" "${PSQL[@]}" -f "$SEEDTMP"
# D10: committed seed.sql must be portable and current (header line ignored for the freshness diff).
if head -3 "$ROOT/supabase/seed.sql" | grep -qE '(^|[ "])/(home|tmp|Users|root)/'; then
  bad "committed supabase/seed.sql embeds an absolute path in its header"; else ok "committed supabase/seed.sql has no absolute path"; fi
if diff <(tail -n +2 "$ROOT/supabase/seed.sql") <(tail -n +2 "$SEEDTMP") >/dev/null; then
  ok "committed supabase/seed.sql is up to date with data/seed/seed.json"; else bad "committed supabase/seed.sql differs from a fresh generation (regenerate it)"; fi

echo "== row counts"
eq "objectives total"            "$(q "select count(*) from objectives")" $EXP_OBJECTIVES
eq "objectives kind=robbery"     "$(q "select count(*) from objectives where kind='robbery'")" $EXP_KIND_ROBBERY
eq "objectives kind=gang_operation" "$(q "select count(*) from objectives where kind='gang_operation'")" $EXP_KIND_GANG_OPERATION
eq "objectives kind=stick_up"    "$(q "select count(*) from objectives where kind='stick_up'")" $EXP_KIND_STICK_UP
eq "objectives kind=trophy"      "$(q "select count(*) from objectives where kind='trophy'")" $EXP_KIND_TROPHY
eq "objectives kind=watch"       "$(q "select count(*) from objectives where kind='watch'")" $EXP_KIND_WATCH
eq "objectives kind=card_set"    "$(q "select count(*) from objectives where kind='card_set'")" $EXP_KIND_CARD_SET
eq "completion_categories"       "$(q "select count(*) from completion_categories")" $EXP_CATEGORIES
eq "robberies detail rows (robbery+stick_up)" "$(q "select count(*) from robberies")" $EXP_ROBBERIES_DETAIL
eq "gang_operations detail rows" "$(q "select count(*) from gang_operations")" $EXP_GANG_DETAIL
eq "trophies detail rows"        "$(q "select count(*) from trophies")" $EXP_TROPHIES_DETAIL
eq "watches detail rows"         "$(q "select count(*) from watches")" $EXP_WATCHES_DETAIL
eq "objectives without detail row" "$(q "select count(*) from objectives o where not exists (select 1 from robberies d where d.objective_id=o.id) and not exists (select 1 from gang_operations d where d.objective_id=o.id) and not exists (select 1 from trophies d where d.objective_id=o.id) and not exists (select 1 from secrets d where d.objective_id=o.id) and not exists (select 1 from watches d where d.objective_id=o.id) and not exists (select 1 from vehicles d where d.objective_id=o.id) and not exists (select 1 from collectibles d where d.objective_id=o.id)")" 0
eq "map_locations"               "$(q "select count(*) from map_locations")" $EXP_MAP_LOCATIONS
eq "baseline_objective_progress" "$(q "select count(*) from baseline_objective_progress")" $EXP_BASELINE_OBJECTIVES
eq "baseline_category_progress"  "$(q "select count(*) from baseline_category_progress")" $EXP_BASELINE_CATEGORIES
eq "baseline_conflicts"          "$(q "select count(*) from baseline_conflicts")" $EXP_BASELINE_CONFLICTS
eq "is_duplicate_of set (pass 2)" "$(q "select count(*) from objectives where is_duplicate_of is not null")" $EXP_DUPLICATES
eq "unicode/apostrophe round-trip" \
   "$(q "select count(*) from completion_categories where name_en = 'Smash ''n'' Grabs Fully Completed'")" 1
eq "Arabic text stored"          "$(q "select count(*) > 0 from objectives where location_text ~ '[ء-ي]'")" t
eq "how_to_start is jsonb array" "$(q "select count(*) from objectives where jsonb_typeof(how_to_start) <> 'array'")" 0

echo "== idempotency"
before="$(q "select count(*), max(updated_at) from objectives")"
before_all="$(q "select (select count(*) from objective_sources)+(select count(*) from map_locations)+(select count(*) from baseline_conflicts)")"
step "load generated seed.sql (2nd run)" "${PSQL[@]}" -f "$SEEDTMP"
eq "objectives unchanged after re-seed (count, max updated_at)" "$(q "select count(*), max(updated_at) from objectives")" "$before"
eq "link/map/conflict rows unchanged after re-seed" "$(q "select (select count(*) from objective_sources)+(select count(*) from map_locations)+(select count(*) from baseline_conflicts)")" "$before_all"

echo "== bootstrap trigger"
A=11111111-1111-1111-1111-111111111111
B=22222222-2222-2222-2222-222222222222
step "create auth users A and B" "${PSQL[@]}" -c "insert into auth.users(id,email) values ('$A','a@test.local'),('$B','b@test.local')"
for U in A B; do
  id="${!U}"
  eq "user $U: public.users row"           "$(q "select count(*) from users where id='$id'")" 1
  eq "user $U: user_settings row"          "$(q "select count(*) from user_settings where user_id='$id'")" 1
  eq "user $U: objective_progress rows"    "$(q "select count(*) from objective_progress where user_id='$id'")" $EXP_OBJECTIVES
  eq "user $U: game_progress rows"         "$(q "select count(*) from game_progress where user_id='$id'")" $EXP_BASELINE_CATEGORIES
  eq "user $U: cat.gang_operations"        "$(q "select value from game_progress where user_id='$id' and category_id='cat.gang_operations'")" 19
  eq "user $U: bootstrap wrote 0 activity_log rows" "$(q "select count(*) from activity_log where user_id='$id'")" 0
  eq "user $U: cat.bank_jobs"              "$(q "select value from game_progress where user_id='$id' and category_id='cat.bank_jobs'")" 15
done
eq "objective_progress matches baseline statuses (user A)" \
   "$(q "select count(*) from objective_progress op join baseline_objective_progress b using (objective_id) where op.user_id='$A' and op.status=b.status")" $EXP_BASELINE_OBJECTIVES

echo "== RLS as authenticated user A"
step "superuser adds a pin for B" "${PSQL[@]}" -c "insert into personal_pins(user_id,label,x,y) values ('$B','B pin',1,1)"
eq "A sees only own objective_progress" "$(as_user $A "select count(*), count(*) filter (where user_id<>'$A') from objective_progress;")" "$EXP_OBJECTIVES|0"
eq "A sees only own game_progress"      "$(as_user $A "select count(*), count(*) filter (where user_id<>'$A') from game_progress;")" "$EXP_BASELINE_CATEGORIES|0"
eq "A inserts own pin"                  "$(as_user $A "insert into personal_pins(user_id,label,x,y) values ('$A','A pin',2,2) returning label;")" "A pin"
eq "A sees only own personal_pins"      "$(as_user $A "select string_agg(label, ',') from personal_pins;")" "A pin"
eq "A sees only own users/user_settings" "$(as_user $A "select (select count(*) from users), (select count(*) from user_settings);")" "1|1"
eq "A can read game catalog"            "$(as_user $A "select count(*) from objectives;")" $EXP_OBJECTIVES

out="$(as_user $A "insert into personal_pins(user_id,label,x,y) values ('$B','evil',0,0);")"; denied "A cannot insert personal_pins for B" "$out" $?
out="$(as_user $A "insert into game_progress(user_id,category_id,value,evidence) values ('$B','cat.total',1,'user_manual') on conflict do nothing;")"; denied "A cannot insert game_progress for B" "$out" $?
out="$(as_user $A "update objective_progress set user_id='$B' where objective_id=(select min(objective_id) from objective_progress);")"; denied "A cannot move own objective_progress row to B" "$out" $?
eq "A update of B's objective_progress touches 0 rows" "$(as_user $A "with u as (update objective_progress set status='completed' where user_id='$B' returning 1) select count(*) from u;")" 0
eq "B's rows untouched"                 "$(q "select count(*) from objective_progress where user_id='$B' and evidence='user_manual'")" 0
out="$(as_user $A "select * from psn_links;")"; denied "A cannot select psn_links" "$out" $?
out="$(as_user $A "insert into objectives(id,kind,name_en) values ('x.evil','secret','evil');")"; denied "A cannot insert objectives" "$out" $?
out="$(as_user $A "update objectives set name_en='evil' where id=(select min(id) from objectives);")"
if [ $? -ne 0 ] && echo "$out" | grep -qiE 'permission denied|row-level security'; then ok "A cannot update objectives (denied)";
elif [ "$(q "select count(*) from objectives where name_en='evil'")" = 0 ]; then ok "A cannot update objectives (0 rows visible to update)";
else bad "A cannot update objectives: $out"; fi
out="$(as_user $A "delete from objectives;")"
if [ "$(q "select count(*) from objectives")" = "$EXP_OBJECTIVES" ]; then ok "A cannot delete objectives"; else bad "A cannot delete objectives: $out"; fi
out="$(as_user $A "insert into activity_log(user_id,entity,entity_id) values ('$A','x','y');")"; denied "A cannot write activity_log directly" "$out" $?
out="$(as_user $A "select bootstrap_user('$B');")"; denied "A cannot call bootstrap_user()" "$out" $?
out="$(as_user $A "update user_settings set psn_sync_enabled=true where user_id='$A';")"
if echo "$out" | grep -q 'user_settings_psn_ack_chk'; then ok "PSN sync cannot be enabled without risk acknowledgement"; else bad "PSN sync cannot be enabled without risk acknowledgement: $out"; fi
eq "PSN sync can be enabled after acknowledgement" "$(as_user $A "update user_settings set psn_sync_enabled=true, psn_risk_acknowledged_at=now() where user_id='$A' returning psn_sync_enabled;")" "t"
eq "PSN default is off for new users"  "$(q "select psn_sync_enabled from user_settings where user_id='$B'")" "f"
as_user $A "update user_settings set psn_sync_enabled=false where user_id='$A';" >/dev/null
# sync_psn_trophies (0005): opt-in enforced, only trophy objectives accepted, own rows only, anon cannot call
out="$(as_user $A "select public.sync_psn_trophies('[{\"objective_id\":\"trophy.t-s-ass-drug-money\",\"earned\":true}]'::jsonb);")"
if echo "$out" | grep -q 'psn sync not enabled'; then ok "sync_psn_trophies refuses when PSN sync is not enabled"; else bad "sync_psn_trophies refuses when not enabled: $out"; fi
as_user $A "update user_settings set psn_sync_enabled=true, psn_risk_acknowledged_at=now() where user_id='$A';" >/dev/null
eq "sync_psn_trophies accepts a trophy, ignores a non-trophy id" "$(as_user $A "select public.sync_psn_trophies('[{\"objective_id\":\"trophy.t-s-ass-drug-money\",\"earned\":true,\"earned_at\":\"2026-12-15T10:00:00Z\"},{\"objective_id\":\"rob.bigbank.fleeca-tequesta\",\"earned\":true}]'::jsonb);" | head -1)" "1"
eq "A sees own psn_trophy_state" "$(as_user $A "select count(*) from psn_trophy_state;" | head -1)" "1"
eq "B sees no psn_trophy_state of A" "$(as_user $B "select count(*) from psn_trophy_state;" | head -1)" "0"
out="$("${PSQL[@]}" -At -c "set role anon; select public.sync_psn_trophies('[]'::jsonb);" 2>&1)"; denied "anon cannot call sync_psn_trophies" "$out" $?
out="$(as_user $A "insert into psn_trophy_state(user_id,objective_id,earned) values ('$A','trophy.t-s-ass-drug-money',true);")"; denied "client cannot write psn_trophy_state directly" "$out" $?
eq "A cannot read baseline_objective_progress (no policy)" "$(as_user $A "select count(*) from baseline_objective_progress;")" 0
eq "anon sees no objectives"            "$("${PSQL[@]}" -At -c "set role anon; select count(*) from objectives;" 2>&1)" 0

echo "== activity_log on status update"
OBJ="$(q "select objective_id from objective_progress where user_id='$A' and status='remaining' order by objective_id limit 1")"
n0="$(q "select count(*) from activity_log where user_id='$A' and entity='objective_progress' and entity_id='$OBJ'")"
eq "A updates own status" "$(as_user $A "update objective_progress set status='completed', evidence='user_manual', updated_at=now() where objective_id='$OBJ' returning status;")" completed
eq "A has exactly 1 activity_log row after one status update (bootstrap added none)" "$(q "select count(*) from activity_log where user_id='$A'")" 1
eq "activity_log row created by update" "$(q "select count(*) - $n0 from activity_log where user_id='$A' and entity='objective_progress' and entity_id='$OBJ'")" 1
eq "activity_log old/new values" "$(q "select old_value->>'status', new_value->>'status' from activity_log where user_id='$A' and entity_id='$OBJ' and old_value is not null order by id desc limit 1")" "remaining|completed"
eq "A can read own activity_log entry" "$(as_user $A "select count(*) from activity_log where entity_id='$OBJ' and old_value is not null;")" 1
eq "A cannot read B's activity_log" "$(as_user $A "select count(*) from activity_log where user_id<>'$A';")" 0

echo "== v_category_summary as A"
eq "one row per category, only A's counters" "$(as_user $A "select count(*), count(distinct category_id), count(*) filter (where user_id is not null and user_id<>'$A') from v_category_summary;")" "$EXP_CATEGORIES|$EXP_CATEGORIES|0"
eq "cat.gang_operations summary" "$(as_user $A "select game_counter, items_listed from v_category_summary where category_id='cat.gang_operations';")" "19|$EXP_GANG_DETAIL"
exp_done="$(q "select count(*) from objectives o join objective_progress op on op.objective_id=o.id where op.user_id='$A' and o.category_id='cat.gang_operations' and op.status in ('completed','previously_hit')")"
eq "cat.gang_operations items_done matches A's progress" "$(as_user $A "select items_done from v_category_summary where category_id='cat.gang_operations';")" "$exp_done"
eq "items_done reflects A's update" "$(as_user $A "select items_done from v_category_summary v join objectives o on o.category_id=v.category_id where o.id='$OBJ';")" \
   "$(q "select count(*) from objectives o join objective_progress op on op.objective_id=o.id where op.user_id='$A' and o.category_id=(select category_id from objectives where id='$OBJ') and op.status in ('completed','previously_hit')")"

echo "== hardening (0002): privileges"
out="$(as_user $A "truncate objectives cascade;")";           denied "authenticated cannot TRUNCATE objectives" "$out" $?
out="$(as_user $A "truncate objective_progress;")";           denied "authenticated cannot TRUNCATE objective_progress" "$out" $?
out="$("${PSQL[@]}" -At -c "set role anon; truncate objectives cascade;" 2>&1)"; denied "anon cannot TRUNCATE objectives" "$out" $?
out="$("${PSQL[@]}" -At -c "set role anon; truncate sources cascade;" 2>&1)";    denied "anon cannot TRUNCATE sources" "$out" $?
eq "catalog and progress intact after TRUNCATE attempts" "$(q "select (select count(*) from objectives), (select count(*) from objective_progress where user_id='$A')")" "$EXP_OBJECTIVES|$EXP_OBJECTIVES"
eq "no TRUNCATE/TRIGGER/REFERENCES privilege left for anon/authenticated on any public table" \
   "$(q "select count(*) from pg_class c cross join (values ('anon'),('authenticated')) r(role) cross join (values ('TRUNCATE'),('TRIGGER'),('REFERENCES')) p(priv) where c.relnamespace='public'::regnamespace and c.relkind in ('r','p') and has_table_privilege(r.role, c.oid, p.priv)")" 0
step "create a new table as owner (default-privilege check)" "${PSQL[@]}" -c "create table public.zz_default_priv_probe(id int)"
eq "new table does not regain TRUNCATE for authenticated/anon (default privileges)" \
   "$(q "select has_table_privilege('authenticated','public.zz_default_priv_probe','TRUNCATE') or has_table_privilege('anon','public.zz_default_priv_probe','TRUNCATE') or has_table_privilege('authenticated','public.zz_default_priv_probe','TRIGGER') or has_table_privilege('anon','public.zz_default_priv_probe','REFERENCES')")" f
step "drop probe table" "${PSQL[@]}" -c "drop table public.zz_default_priv_probe"
out="$(as_user $A "delete from users where id='$A';")";      denied "authenticated cannot DELETE own users row" "$out" $?
out="$(as_user $A "delete from users;")";                    denied "authenticated cannot DELETE FROM users" "$out" $?
out="$(as_user $A "insert into users(id) values ('33333333-3333-3333-3333-333333333333');")"; denied "authenticated cannot INSERT into users" "$out" $?
eq "users rows intact (A and B still exist, settings cascade intact)" "$(q "select (select count(*) from users), (select count(*) from user_settings)")" "2|2"
eq "A can still SELECT own users row"   "$(as_user $A "select count(*) from users;")" 1
eq "A can UPDATE own users row"         "$(as_user $A "with u as (update users set display_name='A' where id='$A' returning 1) select count(*) from u;" 2>&1)" 1
eq "A update of B's users row touches 0 rows" "$(as_user $A "with u as (update users set display_name='x' where id='$B' returning 1) select count(*) from u;")" 0
eq "anon has no privilege on psn_links" "$(q "select has_table_privilege('anon','public.psn_links','SELECT') or has_table_privilege('anon','public.psn_links','INSERT') or has_table_privilege('authenticated','public.psn_links','SELECT')")" f
out="$(as_user $A "update user_settings set locale='en' where user_id='$B';")"
eq "A cannot update B's user_settings" "$(q "select locale from user_settings where user_id='$B'")" ar
eq "A cannot read B's backups/pins via own policies" "$(as_user $A "select count(*) from personal_pins where user_id='$B';")" 0
eq "service_role keeps EXECUTE on bootstrap_user and backfill_user_progress" \
   "$(q "select has_function_privilege('service_role','public.bootstrap_user(uuid)','EXECUTE') and has_function_privilege('service_role','public.backfill_user_progress(uuid)','EXECUTE')")" t
eq "no client role can EXECUTE the trigger/bootstrap/backfill functions" \
   "$(q "select count(*) from pg_proc p cross join (values ('anon'),('authenticated')) r(role) where p.pronamespace='public'::regnamespace and p.proname in ('log_objective_progress','log_game_progress','on_auth_user_created','touch_updated_at','bootstrap_user','backfill_user_progress') and has_function_privilege(r.role, p.oid, 'EXECUTE')")" 0
out="$(as_user $A "select public.backfill_user_progress('$A');")"; denied "authenticated cannot call backfill_user_progress" "$out" $?
out="$("${PSQL[@]}" -At -c "set role anon; select public.bootstrap_user('$A');" 2>&1)"; denied "anon cannot call bootstrap_user" "$out" $?
out="$("${PSQL[@]}" -At -c "set role service_role; select public.bootstrap_user('$A');" 2>&1)"; rc=$?
if [ $rc -eq 0 ]; then ok "service_role can call bootstrap_user"; else bad "service_role can call bootstrap_user: $out"; fi
eq "re-running bootstrap_user adds no objective_progress/activity_log rows for A" \
   "$(q "select (select count(*) from objective_progress where user_id='$A'), (select count(*) from activity_log where user_id='$A')")" "$EXP_OBJECTIVES|1"

echo "== hardening (0002): indexes, policies, functions"
eq "no foreign key in public lacks a covering index" \
   "$(q "select count(*) from pg_constraint c where c.contype='f' and c.connamespace='public'::regnamespace and not exists (select 1 from pg_index i where i.indrelid=c.conrelid and (string_to_array(i.indkey::text,' ')::int[])[1:cardinality(c.conkey)] = c.conkey::int[])")" 0
eq "index activity_log (user_id, at DESC)" "$(q "select count(*) from pg_indexes where schemaname='public' and tablename='activity_log' and indexdef ilike '%(user_id, at desc)%'")" 1
for spec in objective_progress:objective_id game_progress:category_id personal_pins:user_id backups:user_id psn_trophy_state:objective_id sync_history:user_id; do
  tb="${spec%%:*}"; col="${spec##*:}"
  eq "index on $tb($col)" "$(q "select count(*) >= 1 from pg_index i join pg_attribute a on a.attrelid=i.indrelid and a.attnum=i.indkey[0] where i.indrelid='public.$tb'::regclass and a.attname='$col'")" t
done
eq "policies referencing auth.uid() exist (>= 10)" "$(q "select count(*) >= 10 from pg_policies where schemaname='public' and (qual ilike '%auth.uid()%' or with_check ilike '%auth.uid()%')")" t
eq "every policy uses the (select auth.uid()) form" \
   "$(q "select count(*) from pg_policies where schemaname='public' and ((qual ~* 'auth\\.uid\\(\\)' and qual !~* 'select auth\\.uid\\(\\)') or (with_check ~* 'auth\\.uid\\(\\)' and with_check !~* 'select auth\\.uid\\(\\)'))")" 0
eq "users has exactly select+update policies (no ALL/INSERT/DELETE)" "$(q "select string_agg(cmd, ',' order by cmd) from pg_policies where schemaname='public' and tablename='users'")" "SELECT,UPDATE"
eq "every SECURITY DEFINER function in public has search_path=''" \
   "$(q "select count(*) from pg_proc where pronamespace='public'::regnamespace and prosecdef and not coalesce(proconfig @> array['search_path=\"\"'], false)")" 0
eq "SECURITY DEFINER functions present (>= 5)" "$(q "select count(*) >= 5 from pg_proc where pronamespace='public'::regnamespace and prosecdef")" t
eq "touch_updated_at has search_path=''" "$(q "select proconfig @> array['search_path=\"\"'] from pg_proc where oid='public.touch_updated_at()'::regprocedure")" t
eq "gen_random_uuid() is built into pg_catalog (D8: pgcrypto not needed)" "$(q "select pronamespace::regnamespace from pg_proc where proname='gen_random_uuid' order by oid limit 1")" pg_catalog
eq "map_locations.region column exists" "$(q "select count(*) from information_schema.columns where table_schema='public' and table_name='map_locations' and column_name='region'")" 1

echo "== hardening (0002): updated_at touch triggers"
for spec in "objective_progress|set evidence_note='t'|objective_id='$OBJ'" "game_progress|set evidence_note='t'|category_id='cat.bank_jobs'" "user_settings|set locale='en'|true"; do
  IFS='|' read -r tb setc whc <<<"$spec"
  step "backdate $tb.updated_at" "${PSQL[@]}" -c "update $tb set updated_at='2000-01-01' where user_id='$A' and $whc"
  as_user $A "update $tb $setc where user_id='$A' and $whc;" >/dev/null
  eq "$tb.updated_at touched by trigger without client setting it" "$(q "select updated_at > now() - interval '1 hour' from $tb where user_id='$A' and $whc")" t
done

echo "== backfill_user_progress (D12) and bootstrap/activity_log (Issue 1)"
step "superuser adds two objectives after sign-up" "${PSQL[@]}" -c "insert into objectives(id,kind,name_en) values ('x.late1','secret','late one'),('x.late2','secret','late two')"
eq "A has no row for the late objective yet" "$(q "select count(*) from objective_progress where user_id='$A' and objective_id like 'x.late%'")" 0
al0="$(q "select count(*) from activity_log where user_id='$A'")"
eq "backfill adds the 2 missing rows (as service_role)" "$("${PSQL[@]}" -At -c "set role service_role; select (public.backfill_user_progress('$A')->>'objective_progress');" 2>&1 | tail -1)" 2
eq "backfilled rows are unknown/derived" "$(q "select string_agg(distinct status::text||'/'||evidence::text, ',') from objective_progress where user_id='$A' and objective_id like 'x.late%'")" "unknown/derived"
eq "backfill is idempotent (2nd call inserts 0)" "$(q "select public.backfill_user_progress('$A')->>'objective_progress'")" 0
eq "backfill wrote no activity_log rows" "$(q "select count(*) - $al0 from activity_log where user_id='$A'")" 0
step "delete one baseline row of A" "${PSQL[@]}" -c "delete from objective_progress where user_id='$A' and objective_id='$OBJ'"
eq "backfill restores a deleted baseline row" "$(q "select public.backfill_user_progress('$A')->>'objective_progress'")" 1
eq "restored row carries the baseline status" "$(q "select status::text from objective_progress where user_id='$A' and objective_id='$OBJ'")" "$(q "select status::text from baseline_objective_progress where objective_id='$OBJ'")"
KEEPOBJ="$(q "select min(objective_id) from objective_progress where user_id='$A'")"
step "superuser sets a user_manual value on A's $KEEPOBJ" "${PSQL[@]}" -c "update objective_progress set status='previously_hit', evidence='user_manual' where user_id='$A' and objective_id='$KEEPOBJ'"
eq "backfill does not overwrite existing progress" "$(q "select public.backfill_user_progress('$A')->>'objective_progress'; select status::text||'/'||evidence::text from objective_progress where user_id='$A' and objective_id='$KEEPOBJ'")" "0
previously_hit/user_manual"
eq "backfill for a non-existent user inserts nothing" "$(q "select public.backfill_user_progress('99999999-9999-9999-9999-999999999999')::text")" '{"game_progress": 0, "objective_progress": 0}'
eq "bootstrap_user flag is transaction-local (reset to off afterwards)" "$(q "select coalesce(current_setting('app.bootstrap', true),'')")" ""
# Normal client writes are still logged.
eq "A inserts own progress row for late objective, via RLS (deleting first)" "$(as_user $A "delete from objective_progress where objective_id='x.late2' returning 1;" | head -1)" 1
al1="$(q "select count(*) from activity_log where user_id='$A'")"
eq "client INSERT into objective_progress returns row" "$(as_user $A "insert into objective_progress(user_id,objective_id,status,evidence) values ('$A','x.late2','completed','user_manual') returning status;" | head -1)" completed
eq "client INSERT is logged (+1 activity_log)" "$(q "select count(*) - $al1 from activity_log where user_id='$A'")" 1
gp0="$(q "select count(*) from activity_log where user_id='$A' and entity='game_progress'")"
as_user $A "update game_progress set value=value+1 where category_id='cat.bank_jobs';" >/dev/null
eq "client UPDATE of game_progress is logged (+1 game_progress entry)" "$(q "select count(*) - $gp0 from activity_log where user_id='$A' and entity='game_progress'")" 1
# A brand-new user created after all of this still gets a silent bootstrap.
C=44444444-4444-4444-4444-444444444444
step "create auth user C" "${PSQL[@]}" -c "insert into auth.users(id,email) values ('$C','c@test.local')"
eq "user C: bootstrap produced 0 activity_log rows" "$(q "select count(*) from activity_log where user_id='$C'")" 0
eq "user C: objective_progress incl. late objectives (catalog size)" "$(q "select count(*) from objective_progress where user_id='$C'")" "$(q "select count(*) from objectives")"
eq "user C: game_progress rows" "$(q "select count(*) from game_progress where user_id='$C'")" "$EXP_BASELINE_CATEGORIES"
eq "user C: exactly 1 activity_log row after one status update" "$(as_user $C "update objective_progress set status='completed', evidence='user_manual' where objective_id='x.late1';" >/dev/null; q "select count(*) from activity_log where user_id='$C'")" 1
echo "== 0007: wrong-translation reports from a linked TV"
TVTOK="tvtok-$(printf 'a%.0s' $(seq 1 40))"
as_anon() { "${PSQL[@]}" -At -c "set role anon; $1" 2>&1; }
TVCODE="$(as_anon "select public.tv_link_start('$TVTOK');")"
eq "TV link approved by A" "$(as_user $A "select public.tv_link_approve('$TVCODE', 'TV');" | head -1)" t
eq "report accepted (anon + token)" "$(as_anon "select public.tv_report_translation('$TVTOK', 'Get in the car', 'ادخل السيارة', 'اركب السيارة');")" t
eq "report stored with status new" "$(q "select status from tv_translation_reports where user_id='$A' and en='Get in the car'")" new
eq "same line again replaces the fix (still one row)" "$(as_anon "select public.tv_report_translation('$TVTOK', 'Get in the car', 'x', 'اركب العربية');" >/dev/null; q "select count(*)||':'||max(fixed_ar) from tv_translation_reports where user_id='$A'")" "1:اركب العربية"
eq "blank fix refused" "$(as_anon "select public.tv_report_translation('$TVTOK', 'Hello', '', '  ');")" f
out="$(as_anon "select public.tv_report_translation('wrong-token-wrong-token-wrong-token-xx', 'a', 'b', 'c');")"; rc=$?
if echo "$out" | grep -q unauthorized; then ok "wrong token refused (unauthorized)"; else bad "wrong token: got [$out]"; fi
out="$(as_anon "select count(*) from public.tv_translation_reports;")"; denied "anon cannot read reports" "$out" "$(echo "$out" | grep -q 'permission denied' && echo 1 || echo 0)"
eq "A reads own reports" "$(as_user $A "select count(*) from public.tv_translation_reports;" | head -1)" 1
eq "user C sees none of A's reports" "$(as_user $C "select count(*) from public.tv_translation_reports;" | head -1)" 0
echo "== 0008: the game's own overall figures for a linked TV"
eq "total equals the stored game figure" "$(as_anon "select public.tv_game_totals('$TVTOK')->>'total';")" "$(q "select value from game_progress where user_id='$A' and category_id='cat.total'")"
step "A clears the total" "${PSQL[@]}" -c "update game_progress set value=0 where user_id='$A' and category_id='cat.total'"
eq "total 0 counts as unknown (null)" "$(as_anon "select coalesce(public.tv_game_totals('$TVTOK')->>'total','null');")" null
step "A records the game's own total" "${PSQL[@]}" -c "update game_progress set value=77.4 where user_id='$A' and category_id='cat.total'"
eq "total from the game (anon + token)" "$(as_anon "select public.tv_game_totals('$TVTOK')->>'total';")" 77.4
eq "total carries its update time" "$(as_anon "select (public.tv_game_totals('$TVTOK')->>'total_at') is not null;")" t
out="$(as_anon "select public.tv_game_totals('wrong-token-wrong-token-wrong-token-xx');")"
if echo "$out" | grep -q unauthorized; then ok "tv_game_totals: wrong token refused"; else bad "tv_game_totals wrong token: got [$out]"; fi
out="$(as_anon "select public.tv_game_totals(null);")"
if echo "$out" | grep -q unauthorized; then ok "tv_game_totals: null token refused"; else bad "tv_game_totals null token: got [$out]"; fi
eq "heartbeat accepted" "$(as_anon "select public.tv_heartbeat('$TVTOK', 'الـ PS5 غير ظاهر على الشبكة', 0, '0.1.42');")" t
eq "heartbeat stored on the link" "$(q "select tv_status||'/'||tv_frames||'/'||tv_version from tv_links where user_id='$A' and approved_at is not null")" "الـ PS5 غير ظاهر على الشبكة/0/0.1.42"
eq "heartbeat clamps negatives and long text" "$(as_anon "select public.tv_heartbeat('$TVTOK', repeat('x', 500), -5, repeat('v', 99));" >/dev/null; q "select length(tv_status)||'/'||tv_frames||'/'||length(tv_version) from tv_links where user_id='$A' and approved_at is not null")" "200/0/40"
out="$(as_anon "select public.tv_heartbeat('wrong-token-wrong-token-wrong-token-xx', 's', 1, 'v');")"
if echo "$out" | grep -q unauthorized; then ok "heartbeat: wrong token refused"; else bad "heartbeat wrong token: got [$out]"; fi
out="$(as_anon "select tv_status from public.tv_links;")"; denied "anon cannot read link status" "$out" "$(echo "$out" | grep -q 'permission denied' && echo 1 || echo 0)"
step "remove late objectives" "${PSQL[@]}" -c "delete from objectives where id like 'x.late%'"

echo
echo "== summary: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
