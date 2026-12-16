# Supervisor review: database (round 1)

Date: 2026-12-15. Reviewer: supervisor (senior database reviewer).
Reviewed: the read-only snapshot `/tmp/review-r1` (commit `a4e0f45`). Tests ran on a copy at `/tmp/review-db-sup`.
Under review: `docs/reports/db-engineer.md`, `supabase/migrations/0001_schema.sql`, `scripts/seed_to_sql.mjs`, `supabase/seed.sql`, `tests/auth_stub.sql`, `tests/test_db.sh`.

## Verdict: APPROVED WITH FIXES

The worker's claims are accurate. I re-ran everything and got the same results. The schema is sound in its fundamentals:
- RLS is enabled on all 28 tables.
- Catalog tables are read-only for clients.
- Personal tables are restricted to the owner.
- `bootstrap_user` is locked down correctly.
- The view uses `security_invoker`.
- The seed escaping is correct and the seed is truly idempotent.

I found no Critical or High defects. I did find three Medium defects and several Low ones. The required fixes are listed at the end. None of them changes the design; together they come to about 30 lines of SQL plus a few tests.

## 1. Verified claims vs report

| Claim in report | Result | How verified |
|---|---|---|
| `tests/test_db.sh`: 71/71, exit 0 | **Confirmed.** 71 passed, 0 failed, exit 0 | `PGPORT_TEST=54349 bash tests/test_db.sh` on the copy. The env var is supported, so no file edit was needed. |
| Row counts (539 objectives, 45 categories, 151/39/55/34 detail, 87 map, 539/41/2 baseline, 1 duplicate) | Confirmed | Test output |
| Re-seed is a no-op | **Confirmed, and stronger than the test shows.** A 3rd run of `seed.sql` printed `INSERT 0 0` ×23 and `UPDATE 0` ×1 | psql output on the kept cluster |
| Escaping: Arabic, apostrophes, emoji | Confirmed, plus extra cases (below) | My own edge-case seed |
| `bootstrap_user` hole fixed by revoke | Confirmed. ACL is `{postgres=X, service_role=X}`, `authenticated` gets "permission denied", `service_role` can still call it | `pg_proc.proacl`, direct calls |
| Trigger functions are safe even though EXECUTE is granted | Confirmed. A direct call fails with "trigger functions can only be called as triggers" | Direct call as `authenticated` |
| Open issue 1: about 580 activity_log rows per user at sign-up | Confirmed: A has 581 (580 + 1 test update), B has 580 | Query on the kept cluster |
| Tests run as `authenticated` with the JWT sub set, not as superuser | Confirmed. `as_user` runs `set_config('request.jwt.claim.sub', …, true)` and `set local role authenticated` inside a transaction. `denied()` requires a non-zero rc **and** a permission/RLS error text | Read `tests/test_db.sh:94-116` |
| Any failure gives a non-zero exit | Confirmed. A failing `step` exits 1, and the final line is `[ "$FAIL" -eq 0 ]`. There is no `set -e`, but none is needed | `tests/test_db.sh:84-88, 217` |
| "No other changes were needed" / "nothing left running" | Confirmed. No cluster was left running after my runs; I stopped my `KEEP_DB` probe cluster and removed it | `pg_ctl stop` |

Small inaccuracy in the report: it calls `seed.sql` regenerable "at any time". The output is not byte-stable, because the header embeds the absolute input path (see D10).

Escaping cases I added, all of which round-trip byte-for-byte through the generator, psql load and a JSON read-back:
- `O'Brien`
- lone `\`, `\n` as text, `\\`
- `$$`, `$tag$`, `$1`
- `:psqlvar`
- `;`, `--` and `/* */` inside strings
- emoji (`🚗🔥👀`)
- Arabic with a RLM mark
- tab and newline characters
- jsonb containing `'`, `\"` and a literal `A`

Loading the file twice also succeeded.

## 2. Defects found

| # | Sev | Where | Defect | Fix |
|---|---|---|---|---|
| D1 | **Medium** | `0001_schema.sql:423-428` (missing revoke) | Supabase default privileges (`grant all`, mirrored in the stub) give `anon` and `authenticated` the **TRUNCATE**, TRIGGER and REFERENCES privileges on every table. **RLS does not apply to TRUNCATE.** I verified that `authenticated` and even `anon` can run `truncate objectives cascade` / `truncate sources cascade`, which wipes the catalog and every user's progress. PostgREST has no TRUNCATE verb, so this cannot be reached through the API today. It is still a latent full-wipe if any future invoker-rights SQL path appears. The test "A cannot delete objectives" gives false confidence here. | `revoke truncate, references, trigger on all tables in schema public from anon, authenticated;` plus `alter default privileges in schema public revoke truncate, references, trigger on tables from anon, authenticated;`. Add a test that TRUNCATE as `authenticated` is denied. |
| D2 | **Medium** | `0001_schema.sql:407, 425` | `users_own` is `FOR ALL` and line 425 grants DELETE on `users`. A signed-in client can run `delete from users`. I verified that this removes the profile and **cascades** to user_settings, all progress, activity_log and **backups**. The user cannot then re-bootstrap, because `bootstrap_user` is revoked. One client bug or XSS would destroy all personal data, including its backups. | Replace `users_own` with separate `select` and `update` policies. Revoke insert and delete on `users` from `authenticated`. Rows are created by the trigger and deleted by the `auth.users` cascade. Optionally do the same for `user_settings`. Add a test that the delete is denied. |
| D3 | **Medium** (performance) | `0001_schema.sql:207-287` | There is no index on the RLS or FK columns that are not covered by a PK. The worst case is `activity_log(user_id)`: 580+ rows per user from day one and growing, and every client read filters on `user_id`, which means a sequential scan of all users' logs. Also missing: `personal_pins(user_id)`, `backups(user_id)`, `sync_history(user_id)`, and FK indexes `objective_progress(objective_id)`, `psn_trophy_state(objective_id)`, `game_progress(category_id)`, `personal_pins(objective_id)`, `verification_history(objective_id)`, `objective_sources(source_id)`. Without the FK indexes, a cascade delete of one objective scans every user's progress, and the Supabase "unindexed foreign keys" advisor will flag them. | `create index on activity_log(user_id, at desc);` and add plain indexes for the rest. |
| D4 | Low-Medium | `0001_schema.sql:407, 413, 418` | Policies call `auth.uid()` once per row (report open issue 4). The Supabase advisor `auth_rls_initplan` warns on this. It matters for `objective_progress` (539 rows per user) and `activity_log`. | Use `user_id = (select auth.uid())` in both `using` and `with check`. This is a 3-line change. |
| D5 | Low | `0001_schema.sql:308, 318, 329, 346` | The SECURITY DEFINER functions use `set search_path = public`. Postgres still searches `pg_temp` **first** for relations when it is not listed. Current Supabase guidance is `set search_path = ''` with schema-qualified names. This is not exploitable through PostgREST (no temp tables), so it is hardening only. | `set search_path = ''` and qualify names as `public.users`, `public.activity_log`, and so on. At minimum use `public, pg_temp`. |
| D6 | Low | `0001_schema.sql:308-349` | `log_objective_progress`, `log_game_progress` and `on_auth_user_created` keep EXECUTE for PUBLIC, `anon` and `authenticated`. A direct call fails, so they are harmless (verified). Revoking is still cleaner and avoids advisor and auditor noise. | `revoke execute on function log_objective_progress(), log_game_progress(), on_auth_user_created() from public, anon, authenticated;`. Triggers still fire. |
| D7 | Low | `0001_schema.sql:428` | `revoke all on psn_links from authenticated` leaves `anon` with ALL via default privileges (verified `has_table_privilege('anon','psn_links','SELECT') = t`). RLS with no policy still blocks access, but the stated intent ("clients cannot read this table") should hold even if RLS is ever disabled. | `revoke all on psn_links from anon, authenticated;` |
| D8 | Low | `0001_schema.sql:10` | `create extension if not exists pgcrypto` is unnecessary, because `gen_random_uuid()` is in core since PG13. On Supabase it is a no-op (already in `extensions`). Locally, and on any plain Postgres, it installs about 35 pgcrypto functions into `public` with EXECUTE for `anon`, which PostgREST then exposes as RPCs (verified in the ACL dump). | Delete the line, or use `create extension if not exists pgcrypto with schema extensions;`. |
| D9 | Low | `scripts/seed_to_sql.mjs:96-97` | The escaping relies on `standard_conforming_strings = on` but never sets it. That is the default on PG 9.1+ and on Supabase, but if it were off, backslashes would corrupt data silently. | Emit `set local standard_conforming_strings = on;` after `begin;`. |
| D10 | Low | `scripts/seed_to_sql.mjs:94`, `tests/test_db.sh:121` | (a) The generated header embeds `inPath` verbatim, an absolute local path (`/home/claude/...`), so the output depends on the machine. (b) The test harness regenerates the **tracked** `supabase/seed.sql` in place, so a test run dirties the working tree. Verified: `git diff` showed only the header line changed. | (a) Write `path.basename(inPath)` or a repo-relative path. (b) Generate into `$DATA/seed.sql`, load that, and `diff` it against the committed file as an extra assertion ("committed seed.sql is up to date"). |
| D11 | Low | `0001_schema.sql:207-225, 305` | `updated_at` on `objective_progress` and `game_progress` is only correct if the client sets it. Only `objectives` has the touch trigger, and the test sets `updated_at=now()` itself. | Add `before update ... execute function touch_updated_at()` on both tables. |
| D12 | Info | `0001_schema.sql:329-339` | Bootstrap copies the baseline only once. If a later re-seed adds objectives, existing users have no `objective_progress` rows for them. There is also no path for a user to backfill. The view does not inflate counts, so this is safe, but the frontend must treat a missing row as `unknown`. | Document this for the frontend now. Later, add a service-role `backfill_progress()`, or have the seed insert `unknown` rows for existing users. |
| D13 | Low (test gaps) | `tests/test_db.sh` | Not covered: TRUNCATE (D1); deleting own `users` row (D2); cross-user UPDATE/DELETE on `user_settings`, `backups` and `personal_pins`; client writes to `psn_trophy_state` and `sync_history`; anon INSERT on catalog tables; `service_role` can still call `bootstrap_user`. I checked the cross-user `user_settings` update (0 rows), the anon insert (RLS error) and the `service_role` call (ok) by hand, and they behave correctly. | Add these as assertions so regressions are caught. |

The following were checked and are **correct**:
- RLS is on all 28 tables.
- Catalog tables have SELECT-only policies for `authenticated`. `anon` has none and sees 0 rows, including through the view.
- `baseline_*` tables and `psn_links` have no client policies.
- `psn_trophy_state`, `sync_history` and `activity_log` are SELECT-only for their owner.
- `with check` blocks moving rows to another user.
- The activity_log triggers are AFTER triggers, so they run after the RLS `with check` and cannot log for another user.
- The view is `security_invoker = true`, so the per-user RLS applies through it. That needs PG15+, which Supabase provides.
- Enums are used for all fixed vocabularies.
- FK cascades are consistent: personal data cascades from `users`, detail tables cascade from `objectives`, and `personal_pins.objective_id` uses set null.
- The trigger on `auth.users` with a SECURITY DEFINER function in `public` is the pattern Supabase documents, and Supabase still permits it after the 2025 auth-schema restrictions. It runs as the function owner (`postgres`), which keeps EXECUTE on `bootstrap_user` after the revoke.

## 3. Open issues from the worker's report

| # | Issue | Recommendation | Reason |
|---|---|---|---|
| 1 | activity_log floods at sign-up (580 rows) | **Fix now** | Every user starts with 580 fake "changes". An undo or history UI would show them, and the table grows 580 rows per sign-up with no index (D3). Fix: in `bootstrap_user`, call `perform set_config('app.bootstrapping','on',true)`, and in both log triggers `if current_setting('app.bootstrapping', true) = 'on' then return new; end if;`. Alternatively, log only `UPDATE`. Add a test: a new user has 0 activity_log rows. |
| 2 | Data gaps (gang ops 2/37 unknown, stick-ups 0/87, bank jobs 14 of 22, smash 35 of 34) | **Defer to data/research** | These are data, not schema. The schema handles them correctly: the view separates the game counter from items listed, done and unknown, and never inflates. |
| 3 | `map_locations.extra_region` dropped | **Fix (cheap)** | Given the zero-errors requirement, silent data loss should not ship. Add `region text` to `map_locations` and to `TABLES.map_locations.cols`, then drop the special-case delete. Five minutes of work. |
| 4 | `auth.uid()` per row | **Fix now** (= D4) | Trivial, and the Supabase advisor will flag it otherwise. |
| 5 | Stub must never run on real Supabase | **Accept; small guard recommended** | Already documented. Optional guard at the top of `auth_stub.sql`: raise an exception if the role `supabase_auth_admin` exists. |
| 6 | Re-seed overwrites catalog edits from the research engine | **Defer, with a decision required before the research engine writes to the catalog** | Today the seed is the only writer, so upsert is correct. Before the engine goes live, choose one: (a) the seed becomes insert-only (`do nothing`) for catalog rows, or (b) the engine records edits in `verification_history` and the seed skips rows that have a newer verification. Note also that the seed never deletes rows removed from `seed.json`, which is acceptable but should be documented. |

## 4. Required fixes before final approval

1. **D1**: revoke TRUNCATE, TRIGGER and REFERENCES from `anon` and `authenticated` (tables and default privileges), plus a test.
2. **D2**: no client DELETE or INSERT on `users`; split the policy into select and update; plus a test.
3. **D3**: indexes on `activity_log(user_id, at desc)` and on the other user_id and FK columns listed.
4. **D4 / issue 4**: `(select auth.uid())` in all policies.
5. **Issue 1**: no activity_log rows from bootstrap, plus a test.
6. **D7**: revoke `psn_links` from `anon` too.
7. **D10**: deterministic seed header; the test must not overwrite the tracked `seed.sql` and must check that it is up to date.
8. **Issue 3**: keep `region` (add the column).

Recommended in the same pass, but not blocking: D5, D6, D8, D9, D11, D13, and the guard from issue 5.

After the fixes, re-run `tests/test_db.sh`. The expected result is all existing 71 assertions plus the new ones passing, exit 0. Then send it back to me for a short re-check.
