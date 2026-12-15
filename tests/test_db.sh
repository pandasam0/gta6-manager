#!/usr/bin/env bash
# Local database test: throwaway Postgres 16 cluster + Supabase auth stub + migration + seed,
# then assertions. Exit 0 only if every assertion passes.
#
# Usage: tests/test_db.sh            (from anywhere; run as root or as a normal user)
# Env:   PGBIN (default /usr/lib/postgresql/16/bin), PGPORT_TEST (default 54329),
#        KEEP_DB=1 to leave the cluster running for inspection.
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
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
step "load supabase/migrations/0001_schema.sql" "${PSQL[@]}" -f "$ROOT/supabase/migrations/0001_schema.sql"
step "generate supabase/seed.sql"               node "$ROOT/scripts/seed_to_sql.mjs" "$ROOT/data/seed/seed.json" "$ROOT/supabase/seed.sql"
step "load supabase/seed.sql (1st run)"         "${PSQL[@]}" -f "$ROOT/supabase/seed.sql"

echo "== row counts"
eq "objectives total"            "$(q "select count(*) from objectives")" 539
eq "objectives kind=robbery"     "$(q "select count(*) from objectives where kind='robbery'")" 64
eq "objectives kind=gang_operation" "$(q "select count(*) from objectives where kind='gang_operation'")" 39
eq "objectives kind=stick_up"    "$(q "select count(*) from objectives where kind='stick_up'")" 87
eq "objectives kind=trophy"      "$(q "select count(*) from objectives where kind='trophy'")" 55
eq "objectives kind=watch"       "$(q "select count(*) from objectives where kind='watch'")" 34
eq "objectives kind=card_set"    "$(q "select count(*) from objectives where kind='card_set'")" 18
eq "completion_categories"       "$(q "select count(*) from completion_categories")" 45
eq "robberies detail rows (robbery+stick_up)" "$(q "select count(*) from robberies")" 151
eq "gang_operations detail rows" "$(q "select count(*) from gang_operations")" 39
eq "trophies detail rows"        "$(q "select count(*) from trophies")" 55
eq "watches detail rows"         "$(q "select count(*) from watches")" 34
eq "objectives without detail row" "$(q "select count(*) from objectives o where not exists (select 1 from robberies d where d.objective_id=o.id) and not exists (select 1 from gang_operations d where d.objective_id=o.id) and not exists (select 1 from trophies d where d.objective_id=o.id) and not exists (select 1 from secrets d where d.objective_id=o.id) and not exists (select 1 from watches d where d.objective_id=o.id) and not exists (select 1 from vehicles d where d.objective_id=o.id) and not exists (select 1 from collectibles d where d.objective_id=o.id)")" 0
eq "map_locations"               "$(q "select count(*) from map_locations")" 87
eq "baseline_objective_progress" "$(q "select count(*) from baseline_objective_progress")" 539
eq "baseline_category_progress"  "$(q "select count(*) from baseline_category_progress")" 41
eq "baseline_conflicts"          "$(q "select count(*) from baseline_conflicts")" 2
eq "is_duplicate_of set (pass 2)" "$(q "select count(*) from objectives where is_duplicate_of is not null")" 1
eq "unicode/apostrophe round-trip" \
   "$(q "select count(*) from completion_categories where name_en = 'Smash ''n'' Grabs Fully Completed'")" 1
eq "Arabic text stored"          "$(q "select count(*) > 0 from objectives where location_text ~ '[ء-ي]'")" t
eq "how_to_start is jsonb array" "$(q "select count(*) from objectives where jsonb_typeof(how_to_start) <> 'array'")" 0

echo "== idempotency"
before="$(q "select count(*), max(updated_at) from objectives")"
before_all="$(q "select (select count(*) from objective_sources)+(select count(*) from map_locations)+(select count(*) from baseline_conflicts)")"
step "load supabase/seed.sql (2nd run)" "${PSQL[@]}" -f "$ROOT/supabase/seed.sql"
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
  eq "user $U: objective_progress rows"    "$(q "select count(*) from objective_progress where user_id='$id'")" 539
  eq "user $U: game_progress rows"         "$(q "select count(*) from game_progress where user_id='$id'")" 41
  eq "user $U: cat.gang_operations"        "$(q "select value from game_progress where user_id='$id' and category_id='cat.gang_operations'")" 19
  eq "user $U: cat.bank_jobs"              "$(q "select value from game_progress where user_id='$id' and category_id='cat.bank_jobs'")" 15
done
eq "objective_progress matches baseline statuses (user A)" \
   "$(q "select count(*) from objective_progress op join baseline_objective_progress b using (objective_id) where op.user_id='$A' and op.status=b.status")" 539

echo "== RLS as authenticated user A"
step "superuser adds a pin for B" "${PSQL[@]}" -c "insert into personal_pins(user_id,label,x,y) values ('$B','B pin',1,1)"
eq "A sees only own objective_progress" "$(as_user $A "select count(*), count(*) filter (where user_id<>'$A') from objective_progress;")" "539|0"
eq "A sees only own game_progress"      "$(as_user $A "select count(*), count(*) filter (where user_id<>'$A') from game_progress;")" "41|0"
eq "A inserts own pin"                  "$(as_user $A "insert into personal_pins(user_id,label,x,y) values ('$A','A pin',2,2) returning label;")" "A pin"
eq "A sees only own personal_pins"      "$(as_user $A "select string_agg(label, ',') from personal_pins;")" "A pin"
eq "A sees only own users/user_settings" "$(as_user $A "select (select count(*) from users), (select count(*) from user_settings);")" "1|1"
eq "A can read game catalog"            "$(as_user $A "select count(*) from objectives;")" 539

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
if [ "$(q "select count(*) from objectives")" = 539 ]; then ok "A cannot delete objectives"; else bad "A cannot delete objectives: $out"; fi
out="$(as_user $A "insert into activity_log(user_id,entity,entity_id) values ('$A','x','y');")"; denied "A cannot write activity_log directly" "$out" $?
out="$(as_user $A "select bootstrap_user('$B');")"; denied "A cannot call bootstrap_user()" "$out" $?
eq "A cannot read baseline_objective_progress (no policy)" "$(as_user $A "select count(*) from baseline_objective_progress;")" 0
eq "anon sees no objectives"            "$("${PSQL[@]}" -At -c "set role anon; select count(*) from objectives;" 2>&1)" 0

echo "== activity_log on status update"
OBJ="$(q "select objective_id from objective_progress where user_id='$A' and status='remaining' order by objective_id limit 1")"
n0="$(q "select count(*) from activity_log where user_id='$A' and entity='objective_progress' and entity_id='$OBJ'")"
eq "A updates own status" "$(as_user $A "update objective_progress set status='completed', evidence='user_manual', updated_at=now() where objective_id='$OBJ' returning status;")" completed
eq "activity_log row created by update" "$(q "select count(*) - $n0 from activity_log where user_id='$A' and entity='objective_progress' and entity_id='$OBJ'")" 1
eq "activity_log old/new values" "$(q "select old_value->>'status', new_value->>'status' from activity_log where user_id='$A' and entity_id='$OBJ' and old_value is not null order by id desc limit 1")" "remaining|completed"
eq "A can read own activity_log entry" "$(as_user $A "select count(*) from activity_log where entity_id='$OBJ' and old_value is not null;")" 1
eq "A cannot read B's activity_log" "$(as_user $A "select count(*) from activity_log where user_id<>'$A';")" 0

echo "== v_category_summary as A"
eq "one row per category, only A's counters" "$(as_user $A "select count(*), count(distinct category_id), count(*) filter (where user_id is not null and user_id<>'$A') from v_category_summary;")" "45|45|0"
eq "cat.gang_operations summary" "$(as_user $A "select game_counter, items_listed from v_category_summary where category_id='cat.gang_operations';")" "19|39"
exp_done="$(q "select count(*) from objectives o join objective_progress op on op.objective_id=o.id where op.user_id='$A' and o.category_id='cat.gang_operations' and op.status in ('completed','previously_hit')")"
eq "cat.gang_operations items_done matches A's progress" "$(as_user $A "select items_done from v_category_summary where category_id='cat.gang_operations';")" "$exp_done"
eq "items_done reflects A's update" "$(as_user $A "select items_done from v_category_summary v join objectives o on o.category_id=v.category_id where o.id='$OBJ';")" \
   "$(q "select count(*) from objectives o join objective_progress op on op.objective_id=o.id where op.user_id='$A' and o.category_id=(select category_id from objectives where id='$OBJ') and op.status in ('completed','previously_hit')")"

echo
echo "== summary: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
