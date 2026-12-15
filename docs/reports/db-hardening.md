# Database hardening round (0002_hardening.sql)

Date: 2026-12-15. Role: Database Engineer. Nothing was committed.

Files: `supabase/migrations/0002_hardening.sql` (new), `tests/test_db.sh`, `tests/auth_stub.sql`, `tests/expected_counts.env` (new), this report. 0001, 0003, the seed script, `data/seed/*` and `supabase/seed.sql` were not touched.

## Defect -> change -> test

| Defect | Change in 0002 | Test(s) in test_db.sh |
|---|---|---|
| D1 TRUNCATE/TRIGGER/REFERENCES | `revoke truncate, trigger, references on all tables` from anon, authenticated; `alter default privileges ... revoke` for new tables | TRUNCATE denied for authenticated (2 tables) and anon (2 tables); catalog intact afterwards; zero such privileges on any public table; a fresh probe table does not regain them |
| D2 users DELETE/INSERT | `revoke insert, delete on users`; `users_own` (ALL) replaced by `users_select` and `users_update` | DELETE own row, DELETE all, INSERT denied; users/user_settings counts intact; A can select/update own row, updates of B's row touch 0 rows; policy cmds are exactly SELECT,UPDATE |
| D3 indexes | `activity_log(user_id, at desc)`, objective_progress(objective_id), game_progress(category_id), personal_pins(user_id, objective_id), backups(user_id), psn_trophy_state(objective_id), sync_history(user_id), verification_history(objective_id, source_id), objective_sources(source_id), plus the 5 other FKs found uncovered (completion_categories.source_id, objectives.is_duplicate_of, map_locations.source_id, baseline_conflicts.category_id/objective_id) | Generic check: no FK in `public` lacks a covering index; activity_log index definition; one check per listed column |
| D4 initplan | All 10 per-user policies dropped and recreated with `(select auth.uid())` in using and with check | Every policy mentioning auth.uid() uses the select form (pg_policies text); at least 10 such policies exist |
| D5 search_path | log_objective_progress, log_game_progress, on_auth_user_created, bootstrap_user, backfill_user_progress rewritten with `set search_path = ''` and qualified names; touch_updated_at also set to '' | Every SECURITY DEFINER function in public has `search_path=""` in pg_proc.proconfig (and at least 5 exist); touch_updated_at checked |
| D6 trigger function EXECUTE | revoked from public, anon, authenticated on the 3 trigger functions and touch_updated_at | No client role has EXECUTE on any of them; triggers still fire (the whole activity_log suite runs as `authenticated`) |
| D7 psn_links | `revoke all ... from anon, authenticated` | has_table_privilege false for anon/authenticated; A cannot select |
| D8 pgcrypto | Not dropped (0001 cannot be edited; on Supabase the extension lives in `extensions` and may be shared). Comment only, after verification | gen_random_uuid() resolves to pg_catalog (built in, PG16 here; Supabase is PG15+) |
| D11 updated_at | Touch triggers on objective_progress, game_progress, user_settings. user_settings had no `updated_at` column, so it is added (`add column if not exists`) | Each table: backdate to 2000-01-01, client update without setting updated_at, value is refreshed |
| D12 backfill | `public.backfill_user_progress(uuid) returns jsonb` (service_role only): baseline value if present, otherwise `unknown`/`derived`; never overwrites; no-op for unknown users; bootstrap_user now calls it | Adds the 2 missing rows; 2nd call inserts 0; restores a deleted baseline row with the baseline status; does not overwrite edited rows; non-existent user inserts nothing; authenticated and anon are denied; service_role can call both functions |
| Issue 1 activity flood | Log triggers return early when `app.bootstrap = 'on'` (set with `set_config(..., true)` in bootstrap and backfill, restored afterwards) | Users A, B, C: 0 activity_log rows after bootstrap; exactly 1 after one status update; client INSERT into objective_progress is logged (+1); client UPDATE of game_progress is logged (+1); backfill logs 0; re-running bootstrap_user as service_role adds nothing; the flag is not left set |
| Issue 3 region | `map_locations.region text` added (`if not exists`) | Column exists. The seed script still drops `extra_region`; it is outside my ownership (see deferred) |
| Issue 5 stub guard | `auth_stub.sql` raises if role `supabase_auth_admin` exists | Not exercised (cannot create that role in the test cluster without breaking it) |
| D10 seed.sql | test_db.sh generates into the temp dir with repo-relative paths and never writes `supabase/seed.sql` | Two checks: committed seed.sql has no absolute path in its header; committed seed.sql equals a fresh generation (header line ignored) |
| D13 test gaps | Added: cross-user update on user_settings, B's pins invisible to A, service_role can call bootstrap_user, anon cannot call it | see above |

Tests changed from the original 71: the seed count literals now come from `tests/expected_counts.env` (same values today); migrations are loaded by glob in order (so 0003 loads when it lands); the seed is generated to a temp file and that file is loaded (original loaded the in-place regenerated tracked file). No assertion was removed or weakened.

## Test run

Command: `PGPORT_TEST=54359 bash tests/test_db.sh` (Postgres 16 throwaway cluster).

Result: **147 total, 146 passed, 1 failed, exit code 1.**

The single failure is a real defect outside my files: "committed supabase/seed.sql embeds an absolute path in its header" (line 1 still reads `from /home/claude/gta6-manager/data/seed/seed.json`). It is fixed by regenerating `supabase/seed.sql` after `scripts/seed_to_sql.mjs` emits a relative path. Running test_db.sh with the relative-path invocation already produces a portable header. Everything else passed, including the 71 original assertions.

Mutation check: with 0002 removed from a copy, 39 assertions failed (TRUNCATE succeeded, 580 activity rows per user, etc.), so the new tests do detect the defects. The run left no cluster behind; `git status` showed no change to `supabase/seed.sql`.

## Deferred / not done

- `scripts/seed_to_sql.mjs` still drops `extra_region` and emits an absolute path in the header; `supabase/seed.sql` must be regenerated. Not mine to edit. Once done, the failing assertion turns green and the freshness diff will also need the new seed (it passes today).
- D9 (`set local standard_conforming_strings = on` in the generated seed) is a seed script change; not done.
- D8: pgcrypto is still created by 0001; dropping it is a decision for the lead.
- `expected_counts.env` holds today's values; update after the data fix lands.
- Issue 6 (re-seed overwriting research-engine edits) stays a decision before the engine writes the catalog.
- Possible interaction: 0003 must not recreate the old unqualified trigger functions or `users_own` policy.
