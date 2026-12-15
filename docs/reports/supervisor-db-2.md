# Supervisor review: database (round 2)

Date: 2026-12-15. Reviewer: supervisor (senior database reviewer).
Reviewed: read-only snapshot `/tmp/review-r2` (commit `dbaa843`). All runs were done on a copy, `/tmp/sup-db2`.
Under review: `docs/reports/db-hardening.md`, `0001_schema.sql`, `0002_hardening.sql`, `0003_data_model.sql`, `tests/test_db.sh`, `tests/auth_stub.sql`, `tests/expected_counts.env`, `scripts/seed_to_sql.mjs`, `supabase/seed.sql`. Earlier review: `docs/reports/supervisor-db.md` (D1-D13).

## Verdict: APPROVED WITH FIXES

The hardening itself (0002) is correct. Every defect D1-D13 that was supposed to be fixed is fixed, and I confirmed each with my own SQL probes as `authenticated` and `anon`. I found no new Critical, High or Medium defect in 0002 or 0003.

There is one blocking item: **the committed test suite does not pass at this commit.** `tests/expected_counts.env` still holds the pre-data-fix counts (539 objectives), but the committed `supabase/seed.sql` now has 544. The suite gives 19 failures and exit 1. The worker's report numbers (147 total, 1 fail) describe a tree state that no longer matches this commit. With the env file updated to the real counts, I got 148/148 and exit 0. The fix is 7 lines of config.

## 1. Test run (step 1)

Command: `PGPORT_TEST=54379 bash tests/test_db.sh` on the unmodified copy.

| | Report | My run on the snapshot |
|---|---|---|
| Total / pass / fail | 147 / 146 / 1 | **148 / 129 / 19** |
| Exit code | 1 | **1** |
| The 1 known failure (absolute path in seed.sql) | present | **gone**: both "no absolute path" and "seed.sql is up to date" pass, so the committed seed was regenerated |
| 0003 loaded | not yet | **yes** (`load supabase/migrations/0003_data_model.sql` passes) |
| Seed | 539 objectives | **544 objectives** (91 stick_up, 155 robbery detail, 552 `objective_categories` rows) |

The 19 failures are all `expected_counts.env` drift and their knock-on effects. They are not DB defects. Real values in the loaded DB versus the env file:

| Variable | env file | actual |
|---|---|---|
| EXP_OBJECTIVES | 539 | 544 |
| EXP_KIND_STICK_UP | 87 | 91 |
| EXP_ROBBERIES_DETAIL | 151 | 155 |
| EXP_BASELINE_OBJECTIVES | 539 | 544 |
| EXP_BASELINE_CATEGORIES | 41 | 42 |
| EXP_BASELINE_CONFLICTS | 2 | 3 |
| EXP_DUPLICATES | 1 | 0 |

The other values (64 robbery, 39 gang, 55 trophy, 34 watch, 18 card_set, 45 categories, 39/55/34 detail, 87 map) match.

After I edited only those 7 lines in my copy: **148 total, 148 passed, 0 failed, exit 0.**

Note that `EXP_OBJECTIVES=539` also fails the check "A cannot delete objectives", which compares against the same variable. Its failure message is empty, so it looks like a real RLS failure at first glance. It is not one.

## 2. Verification of D1-D13 and issues 1/3 (step 2)

Probes were run as `set local role authenticated` / `anon` with `request.jwt.claim.sub` set, on a fresh DB (0001, 0002, 0003, seed twice).

| Item | Result |
|---|---|
| D1 TRUNCATE | **Fixed.** `truncate objectives`, `users`, `activity_log` as `authenticated` and `truncate objectives` as `anon`: "permission denied". Zero TRUNCATE/TRIGGER/REFERENCES privileges for anon/authenticated on any public table or view. A new table does not regain them (default privileges revoked). |
| D2 users | **Fixed.** `delete from users` and `insert into users`: permission denied. Policies are exactly SELECT and UPDATE, both `id = (select auth.uid())`. `users` has no role or admin column, so UPDATE exposes only `display_name`. |
| D3 indexes | **Fixed.** `activity_log(user_id, at desc)` and 15 more. Catalog query: no FK in `public` lacks a covering index. |
| D4 initplan | **Fixed.** All 14 per-user policies read `( SELECT auth.uid() AS uid)` in `qual` and `with_check`. RLS is enabled on every public table. |
| D5 search_path | **Fixed.** All 6 SECURITY DEFINER functions (log_objective_progress, log_game_progress, on_auth_user_created, bootstrap_user, backfill_user_progress; plus touch_updated_at which is invoker) have `search_path=""`. I read every body. All table and type references are qualified (`public.users`, `public.activity_log`, `public.progress_status`, `public.evidence_kind`). Only pg_catalog built-ins are unqualified (`coalesce`, `current_setting`, `set_config`, `to_jsonb`, `now`, `jsonb_build_object`), which resolve without a search_path. Triggers fire and bootstrap works, so nothing fails at runtime. |
| D6 trigger EXECUTE | **Fixed.** ACL of all 6 functions is `{postgres=X, service_role=X}`. Direct call of `log_objective_progress`, `touch_updated_at`, `on_auth_user_created`, `bootstrap_user`, `backfill_user_progress` as authenticated: "permission denied for function". `service_role` keeps EXECUTE on bootstrap and backfill. |
| D7 psn_links | **Fixed.** anon and authenticated: permission denied (privilege level, not only RLS). |
| D8 pgcrypto | **Not fixed, documented (accepted).** On a plain DB 0001 still installs about 35 pgcrypto functions into `public` with EXECUTE for anon/authenticated/service_role (seen in `pg_proc` ACLs). On Supabase this is a no-op (extension already in `extensions`). See L1. |
| D9 standard_conforming_strings | **Not done**, openly deferred. See L2. |
| D10 seed header | **Fixed.** Header has no absolute path. The test generates into a temp file, never rewrites `supabase/seed.sql`, and asserts the committed file is current (passes). |
| D11 updated_at | **Fixed.** Touch triggers on objective_progress, game_progress, user_settings (new `updated_at` column). Backdated rows are refreshed by a client update. |
| D12 backfill | **Fixed.** `backfill_user_progress` inserts missing rows as `unknown/derived` or baseline, never overwrites, returns 0 on a second call, inserts nothing for an unknown user, and is denied to clients. |
| D13 test gaps | **Fixed.** Cross-user user_settings update, B's pins hidden, service_role and anon on bootstrap, and TRUNCATE are all asserted. |
| Issue 1 flood | **Fixed.** New users A and B: 0 `activity_log` rows after bootstrap (544 progress rows and 42 game rows each). A later client UPDATE logs exactly one row with old `remaining` and new `completed`. Client INSERT and game_progress UPDATE are logged. Backfill logs 0. `app.bootstrap` is restored afterwards (empty). |
| Issue 3 region | **Fixed in schema.** `map_locations.region` exists (0002 and 0003, both `if not exists`). The seed script's handling of `extra_region` was not re-audited in this round; the seed loads with 87 map rows. |
| Issue 5 stub guard | **Present.** `auth_stub.sql` raises if `supabase_auth_admin` exists. Not exercised by a test (reasonable). |

Additional probes:
- `objective_categories`: authenticated can SELECT (552 rows). INSERT, UPDATE, DELETE and TRUNCATE: permission denied. anon: no access.
- `v_category_summary`: `reloptions = {security_invoker=true}`. As authenticated: 45 rows, 0 foreign `user_id`. As anon: 0 rows. Counts are plausible and not double-counted (bank_jobs listed 22, done 15; vaults 8; gang_operations 39 listed, 2 done, 37 unknown).
- No policy-less hole: `baseline_*` tables have RLS on and no client policy (0 rows visible).

## 3. Migration order and re-runnability (step 3)

| Scenario | Result |
|---|---|
| 0001, 0002, 0003, seed twice | Clean. 544 objectives, 552 `objective_categories`. |
| 0001, 0003, 0002, seed twice | Clean. `pg_dump -s` (including grants and policies) of this DB versus the 0001/0002/0003 DB differs **only** in the column order of `map_locations` (`region`/`note`). So 0003 does not depend on 0002, and 0002 applied after 0003 still revokes TRUNCATE on `objective_categories`. |
| 0003 undoes hardening? | **No.** 0003 recreates no function and no `users_own` policy. `create or replace view` keeps `security_invoker`. |
| Re-run 0002 then 0003 on an already migrated DB | Clean (only "already exists, skipping" notices). |
| Re-run of 0001 | Errors at `create type confidence_level` ("already exists"). This is pre-existing 0001 behaviour (no `if not exists` on types) and nobody claimed 0001 is re-runnable. Information only. |
| Seed run twice | Clean. The test also asserts that `objectives` count and `max(updated_at)` are unchanged after the second run. |

## 4. New-defect hunt in 0002 / 0003 (step 4)

Legitimate access still works after the revokes:
- authenticated INSERT into `personal_pins` and `backups`: works (returns id). Their keys are uuid, so there are no sequence grants to lose. The only sequences are on `activity_log`, `sync_history`, `verification_history` and `baseline_conflicts`; the first two are written by definer triggers or the service role.
- authenticated can read all catalog tables, all own personal tables, own `activity_log`, and `v_category_summary`.
- Own-row UPDATE on `users`, `user_settings` still works.

No grant was dropped too widely. Minor findings:

| # | Sev | Where | Finding | Fix |
|---|---|---|---|---|
| T1 | **High (process)** | `tests/expected_counts.env:3-17` | Stale counts, 19 failures, exit 1 at the committed commit (section 1). The report's "147 total, 1 fail" no longer describes this tree. | Set EXP_OBJECTIVES=544, EXP_KIND_STICK_UP=91, EXP_ROBBERIES_DETAIL=155, EXP_BASELINE_OBJECTIVES=544, EXP_BASELINE_CATEGORIES=42, EXP_BASELINE_CONFLICTS=3, EXP_DUPLICATES=0. Update the header comment ("seed v1", "539"). Re-run: expect 148/148, exit 0. |
| L1 | Low | `0001_schema.sql:10` (accepted in report) | On non-Supabase Postgres, pgcrypto puts about 35 functions in `public` that anon can EXECUTE. No impact on Supabase. | Optional: in 0002 `revoke execute on all functions in schema public from anon, authenticated` is NOT advisable (breaks nothing today but would be broad); prefer `create extension ... with schema extensions` in 0001 next time 0001 may be edited. |
| L2 | Low | `scripts/seed_to_sql.mjs` | D9 (`set local standard_conforming_strings = on`) still not emitted. Default on PG 9.1+ and Supabase, so no runtime risk. | Add one line after `begin;` when convenient. |
| L3 | Low | `0003_data_model.sql:44` | `grant select on v_category_summary to authenticated` does not remove default INSERT/UPDATE/DELETE grants that anon and authenticated hold on the view (confirmed in `role_table_grants`). The view is not auto-updatable (subqueries, left join), so writes cannot succeed; this is only grant hygiene. | `revoke insert, update, delete on public.v_category_summary from anon, authenticated;` (anon needs no grant at all). |
| L4 | Low (info) | `0002:~34` `user_settings_own` is `for all` | A client can `delete from user_settings` for itself. It can re-insert under the same policy, so there is no lockout, and it is not the cascade issue D2 described. | Optional: split like `users` if deletion should never be allowed. |
| L5 | Info | `app.bootstrap` flag | It is a plain custom GUC. A session that can run `set app.bootstrap='on'` would skip its own history logging. PostgREST does not let clients run `SET` or call `set_config`, and the log is history/undo, not an audit control. | None needed. Do not use `activity_log` as a security audit. |
| L6 | Low (test quality) | `tests/test_db.sh` TRUNCATE checks | In my mutation M1 (below), "authenticated cannot TRUNCATE objectives" did not fail even though the privilege was present (cascade probably reached a table it could not truncate). Other assertions did catch the mutation, so coverage is intact. | Optional: assert `has_table_privilege` per table (already done by the catalog-wide check) and keep the plain `truncate objective_progress` probe. |

## 5. Mutation sanity check (step 5)

Each mutation was applied to `0002_hardening.sql` in my copy (with the corrected env file) and then reverted (diff confirmed identical).

| Mutation | Result |
|---|---|
| M1 remove the TRUNCATE revoke and the default-privilege revoke | 4 failures (TRUNCATE on objective_progress succeeds, progress wiped 544 to 0, 162 forbidden privileges, new table regains TRUNCATE). Exit 1. |
| M2 `log_objective_progress` back to `search_path = public` | 1 failure ("every SECURITY DEFINER function has search_path=''"). Exit 1. |
| M3 remove the bootstrap skip in `log_game_progress` | 6 failures (42 log rows per new user, and so on). Exit 1. |
| M4 remove the EXECUTE revoke on `log_objective_progress` | 1 failure (client EXECUTE count 2). Exit 1. |
| M5 remove the `psn_links` revoke | 1 failure. Exit 1. |
| M6 remove the `revoke insert, delete on users` | 2 failures (own-row and mass delete succeed). Exit 1. |

Every mutation is detected. The tests are real.

## 6. Required fixes

1. **T1 (blocking):** update `tests/expected_counts.env` to the 7 values above and the header comment; re-run `tests/test_db.sh` and send the new total to the lead (expected 148 pass, 0 fail, exit 0). This is a config change only; the worker's `docs/reports/db-hardening.md` numbers (147/146/1, 539) should then be corrected or marked as superseded.
2. Recommended, not blocking: L3 (revoke write grants on the view), L2 (D9 line in the seed script).
3. Accepted as documented: D8/L1, L4, L5, L6.

## 7. Housekeeping

I started and stopped my own throwaway clusters (ports 54379, 54380, 54381, 54382). No Postgres process or `/tmp/gta6-pgtest.*` directory is left. The snapshot `/tmp/review-r2` and every repo file other than this report are unchanged.
