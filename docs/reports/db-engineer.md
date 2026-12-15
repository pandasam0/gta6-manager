# Database Engineer report

Date: 2026-12-15. Branch `claude/project-thread-4jkisn`. Nothing committed or pushed.

## Result

`tests/test_db.sh` passes: **71 assertions, 71 passed, 0 failed, exit 0.** It runs on a throwaway Postgres 16.

The tests found one real bug in the schema, a privilege hole in `bootstrap_user()`. It is fixed with a single `revoke` statement (see "Schema changes").

## Files

| File | Purpose |
|---|---|
| `tests/auth_stub.sql` | A minimal stand-in for Supabase. It creates roles `anon`, `authenticated` and `service_role` (nologin; `service_role` gets bypassrls), but only if they are missing. It also creates schema `auth`, table `auth.users(id uuid pk, email text)` and `auth.uid()`, which reads `request.jwt.claim.sub` (an empty value becomes null). It grants usage and execute on these to the API roles. It also **copies Supabase's default privileges** on `public`: `grant all` on tables, sequences and functions to anon, authenticated and service_role. As on Supabase, RLS policies are then what protect the data, not missing GRANTs. This makes the tests stricter. |
| `scripts/seed_to_sql.mjs` | `node scripts/seed_to_sql.mjs data/seed/seed.json supabase/seed.sql`. Details below. |
| `supabase/seed.sql` | The generated output (about 356 KB). You can regenerate it at any time. |
| `tests/test_db.sh` | The test harness. Run it as `tests/test_db.sh`. Optional env vars: `PGBIN`, `PGPORT_TEST` (default 54329), and `KEEP_DB=1` to leave the cluster running. |
| `supabase/migrations/0001_schema.sql` | One fix (see below). |

### seed_to_sql.mjs
- Everything runs in **one transaction** (`begin` … `commit`). Tables load in this order: sources → completion_categories → objectives (pass 1) → objectives.is_duplicate_of (pass 2) → objective_sources → robberies, gang_operations, trophies, secrets, watches, vehicles, collectibles (from `detail.table`; animals and weapons are supported but have no rows) → map_locations → baseline_category_progress → baseline_objective_progress → baseline_conflicts.
- Inserts are multi-row and sent in chunks of 200. Each one ends with `on conflict (pk) do update set … where (cols) is distinct from (excluded.cols)`. So a re-run writes nothing: no churn, and the `updated_at` trigger does not fire. `objective_sources` uses `do nothing`.
- **Self-FK:** pass 1 inserts objectives without `is_duplicate_of`. Pass 2 is a single `update … from (values …)` that covers every objective, including null values, so a re-seed also clears links that were removed.
- **Escaping:** text is written as standard literals with `'` doubled (`standard_conforming_strings` is on, so backslashes stay literal). A NUL byte stops the script with an error. Arabic, emoji and apostrophes round-trip correctly (tested). jsonb columns (`how_to_start`, `extra`) are written as `'<json>'::jsonb`.
- A column is written only if at least one row has that key, so column defaults such as `trophies.requires_online` are kept.
- Keys with no matching column are dropped and reported on stderr. The only one is **`map_locations.extra_region`** (87 rows). The region already appears in `label`.
- `baseline_conflicts` has no natural key. Each row gets id = its position in the array, and the sequence is then moved forward with `setval`.

## Commands run
```
node scripts/seed_to_sql.mjs data/seed/seed.json supabase/seed.sql
  # stderr: dropped key map_locations.extra_region (87 rows, no column)
  # wrote supabase/seed.sql (539 objectives, 879 objective_sources, robberies=151 gang_operations=39
  #   vehicles=69 trophies=55 secrets=123 watches=34 collectibles=68)
tests/test_db.sh            # as root -> initdb/pg_ctl run via `runuser -u postgres`
KEEP_DB=1 tests/test_db.sh  # once, to inspect v_category_summary; cluster then stopped and /tmp dir removed
```
The harness does the following:
1. `initdb` (trust auth, UTF8) in `mktemp -d /tmp/gta6-pgtest.XXXXXX`, on port 54329 with a socket only (no TCP).
2. Creates database `gta6` and loads auth_stub → migration → seed.sql.
3. Runs the assertions.
4. On exit (trap), runs `pg_ctl stop` and deletes the temp directory.

No Postgres process was left running.

## Test results (all PASS)
**Load (5):** auth_stub; migration; generating seed.sql; seed.sql 1st run; seed.sql 2nd run.

**Row counts (18):**
- Objectives: total 539; robbery 64; gang_operation 39; stick_up 87; trophy 55; watch 34; card_set 18.
- Categories: 45.
- Detail tables: robberies 151 (robbery + stick_up); gang_operations 39; trophies 55; watches 34. Objectives with no detail row: 0.
- Other tables: map_locations 87; baseline_objective_progress 539; baseline_category_progress 41; baseline_conflicts 2.
- `is_duplicate_of` set on 1 row.

**Encoding (3):** the apostrophe in `Smash 'n' Grabs…` round-trips; Arabic text is stored; `how_to_start` is always a jsonb array.

**Idempotency (2):** after the 2nd load, the objectives count and `max(updated_at)` are unchanged, and the objective_sources + map_locations + baseline_conflicts total is unchanged (968).

**Bootstrap trigger (14):**
- Inserting users A and B into `auth.users` works.
- For each user: 1 `users` row, 1 `user_settings` row, 539 `objective_progress` rows, 41 `game_progress` rows, `cat.gang_operations` = 19, `cat.bank_jobs` = 15.
- A's 539 statuses match the baseline.

**RLS, as `authenticated` with sub = A (21):**
- **Reads:**
  - A sees only their own rows: objective_progress (539 rows, 0 belonging to others), game_progress (41/0), personal_pins (only "A pin"; B's pin, inserted by the superuser, is hidden), users/user_settings (1/1).
  - A can read the catalog (539).
  - A sees 0 rows in baseline_objective_progress (no policy).
  - `anon` sees 0 objectives.
- **Denied writes and calls:**
  - Inserting personal_pins or game_progress for B fails with an RLS violation.
  - Changing the user_id of A's own objective_progress row to B fails with an RLS violation.
  - Updating B's objective_progress changes 0 rows, and B's rows stay untouched.
  - `select` on psn_links fails: permission denied.
  - Inserting into objectives fails with an RLS violation. Update and delete on objectives change 0 rows.
  - Inserting into activity_log directly fails with an RLS violation.
  - Calling `bootstrap_user(B)` fails: permission denied. *(This one failed before the fix.)*
- **Allowed write:** A can insert their own pin.

**activity_log (5):** A's status update from remaining to completed succeeds and creates exactly 1 new activity_log row. Its old/new values are `remaining|completed`. A can read that row and cannot read B's log.

**v_category_summary as A (4):** 45 rows, 45 distinct categories, 0 rows from other users. `cat.gang_operations` shows counter 19 and 39 items listed. `items_done` matches A's progress and reflects A's update.

## Schema changes (supabase/migrations/0001_schema.sql)
1. **Added `revoke execute on function bootstrap_user(uuid) from public, anon, authenticated;`**
   - **Why:** `bootstrap_user` is `SECURITY DEFINER`. Postgres grants EXECUTE to PUBLIC by default, and Supabase also grants it to anon and authenticated. So any signed-in client could call `rpc('bootstrap_user', {p_user: <other uuid>})` and write `users`, `user_settings` and progress rows for another existing user, bypassing RLS. Before the fix the test showed the call succeeding.
   - **Effect:** the `auth.users` trigger still works, because `on_auth_user_created` is SECURITY DEFINER and owned by the migration owner. `service_role` keeps execute through the stub's and Supabase's default privileges.

No other changes were needed; every other assertion passed against the original schema.

## Open issues and observations
1. **activity_log floods at sign-up.** The log triggers also fire on the bootstrap inserts, so each new user starts with 580 activity_log rows (539 + 41) with `old_value = null`. An undo or history UI would show the baseline import as "user changes". Possible fixes: log only on `UPDATE`, or skip rows whose `evidence` is a baseline kind. This is a design choice, so I left it unchanged.
2. **Data gaps visible in v_category_summary (user baseline):**
   - `cat.gang_operations`: counter 19, but only 2 items done and 37 unknown.
   - `cat.stick_ups`: counter 11, 87 items listed, 0 done and 87 unknown (the game requires 50).
   - `cat.bank_jobs`: only 14 items listed against 22 required (counter 15, 10 done).
   - `cat.smash_n_grabs`: 35 items listed against 34 required.

   These belong to the data and research side, not the schema. The view correctly does not inflate counts from unknown items.
3. **Dropped field.** `map_locations.extra_region` is dropped. If the map needs to filter by region, add a `region text` column to `map_locations`.
4. **Performance (Supabase advisor).** The policies call `auth.uid()` once per row. For large tables, `(select auth.uid())` is the recommended form.
5. **Local stub only.** `tests/auth_stub.sql` must never be applied to a real Supabase project, because Supabase already provides all of it. The migration still assumes the roles `anon` and `authenticated` exist, which is true on Supabase.
6. **Re-seeding overwrites catalog edits.** The seed upserts catalog rows, so re-running it overwrites catalog edits made by the research engine to the same columns. The guard is `is distinct from`, so rows the seed has not changed are left untouched.
