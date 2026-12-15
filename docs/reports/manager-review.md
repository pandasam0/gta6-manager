# Quality manager review: Phase 1 (database + data import)

Date: 2026-12-15. Reviewer: Quality Manager. Snapshot: commit `b145b6b` (worktree `/tmp/review-r5`, read-only). All runs were done on a copy in `/tmp/qm`; no other repo file was changed. Chain reviewed: workers, supervisors, auditors (19 reports in `docs/reports/`).

## 1. Verdict: READY WITH KNOWN GAPS

There are no blocking defects in the database, the data import or the data browser. I re-ran both suites, rebuilt the seed from the sources, probed RLS and grants myself, and ran a hostile seed. All of it agrees with the final reports.

Three known gaps are not defects in the delivered code, but the lead must carry them forward and must not describe them as done:
1. **The map embed has NOT been tested.** The network was blocked. SPEC amendment 3 requires an actual test, and the report it names, `docs/reports/map-embed-test.md`, does not exist. Nothing in the app embeds a map, so nothing relies on it today.
2. **PSN sync is not built.** Only the schema and the SPEC warning text exist. The database does not enforce "risk acknowledged before enabling" (see O2).
3. **Data completeness gaps** are documented and marked in the data, not hidden. See section 5 (backlog).

Blocking items: **none**.

## 2. Test results (my own runs)

| Check | Command | Total | Pass | Fail | Exit |
|---|---|---|---|---|---|
| Database | `PGPORT_TEST=54429 bash tests/test_db.sh` (copy in `/tmp/qm/r`) | 148 | 148 | 0 | 0 |
| Database, second run with KEEP_DB for probes (port 54431) | same | 148 | 148 | 0 | 0 |
| Browser | `node tests/e2e/phase1.mjs` (390px and 1280px, real seed) | 143 | 143 | 0 | 0 |

- The e2e run left `git status` clean. Console errors and page errors were 0 on every run, including the error, hostile and synthetic seeds. This is the test's own reporting. I confirmed it independently with the hostile run in section 4.
- Test clusters I started were stopped and their directories removed. No Postgres process is left.

### Seed reproducibility
| Step | Result |
|---|---|
| `extract_reference.mjs reference/index.html` vs committed `data/seed/reference_extract.json` | byte-identical (`cmp`). 634 `D` keys, 9 blocks applied, 0 skipped. |
| `build_seed.mjs` on that extract vs committed `data/seed/seed.json` | byte-identical. 544 objectives, 45 categories, 87 map locations, 3 conflicts. |
| `seed_to_sql.mjs` on that seed vs committed `supabase/seed.sql` | identical except the header line. I used a different input filename, so the filename differs. The body (`tail -n +3`) is identical. The suite itself asserts "committed seed.sql is up to date" and passes. |
| `tests/expected_counts.env` | 544 / 64 / 39 / 91 / 55 / 34 / 18 / 45 / 155 / 87 / 42 / 3 / 0, consistent with the seed. |

## 3. SPEC.md amendments

`diff <(git show 301cc8d:SPEC.md) SPEC.md`: 28 diff lines. Exactly:
- Amendment (1), after the line at §1: progress updates are always manual. The old line "do not ask me to update task statuses manually" was edited accordingly (shortened to "...or enter names"). This is the intended change.
- Items 6 and 7 of the PlayStation list were reworded to "optional, disabled by default" and "if the user enables it" (intended).
- Amendment (2), §3: PSN sync fully optional, disabled by default, five-point npsso warning shown before enabling, acknowledgement recorded in `user_settings.psn_risk_acknowledged_at`, token only in `psn_links` server side, read-only trophy sync.
- Amendment (3): no map embed is relied on before a real test (headers, Playwright iframe at 390px, console, screenshot). If it fails, use an external link plus the local `reference/map.jpg`.

Nothing else in SPEC.md changed. All three amendments are present and match what the user required.

Observation: amendment 3 says the result "is saved in docs/reports/map-embed-test.md". That file does not exist, so the amendment is currently an open obligation.

## 4. Security sweep

| Area | Result |
|---|---|
| Secrets in repo | Grep for JWTs, `sk-`, AWS and GitHub tokens, private keys, `password=`, `npsso=`, service-role keys: no hits. No `.env` or credential files tracked. Only `tests/expected_counts.env` matches the filename filter, and it holds counts. `GTA6_core.zip` is the user's package and has no key-like entries. The only absolute local path in tracked code is in reports. |
| RLS | RLS is on every `public` table (0 tables without it). |
| Grants and probes (own run, as `authenticated` and `anon` on the kept cluster) | `psn_links`: no SELECT for `anon` or `authenticated`, no policies, query as `authenticated` returns "permission denied for table psn_links". The table holds `token_ciphertext` and `token_nonce` (no plaintext column). `TRUNCATE objectives` as `authenticated`: permission denied. `delete from users`: privilege false. INSERT into `objectives` as `authenticated`: RLS violation. UPDATE and DELETE on `objectives`: 0 rows. `anon`: 0 rows from `objectives` and from `v_category_summary`. SECURITY DEFINER functions executable by clients: 0. |
| Policies | Catalog tables are SELECT-only for `authenticated`. Personal tables are owner-only. `psn_trophy_state` is SELECT-only for its owner. `user_settings` is `FOR ALL` (the user can edit or delete only their own row; accepted by the supervisor as L4). |
| XSS and link safety | `innerHTML` is used only with `esc()`/`en()`/`mixed()` or constants. No `eval`, `Function`, `document.write`, `srcdoc` or `insertAdjacent`. The only runtime `href` goes through `safeUrl()` (http/https only; normalized). I ran my own hostile seed at 390px (payload `<img onerror>` and `<script>` in names, codes, steps, extras; `javascript:` and tab-split `JaVa\tScRiPt:` URLs in sources, 200 objectives and all sources). Result: `window.__pwn` unset, 0 img or script elements injected in the page, 0 javascript links, 0 console or page errors, 0 dialogs, scrollWidth 390. Supervisor frontend round 2 ran a much larger payload set with the same result, and mutation-tested `safeUrl`. |
| PSN token handling | No PSN code exists in the client. `psn_links` is unreachable from clients and service-role only. Research text says the token is stored server side; `research-fix.md` flags that `research.md` section 4 recommends a stricter local-first design than SPEC §3 (open decision, O3). |

## 5. Traceability: every required fix or defect

Legend: FIXED = I verified it in the snapshot (code, data or my own run). Where I rely on a supervisor's re-verification only, I say so.

### Database (supervisor-db, supervisor-db-2)
| Id | Required fix / defect | Status in final snapshot | Evidence |
|---|---|---|---|
| D1 | TRUNCATE/TRIGGER/REFERENCES revoked | FIXED | My probe: `authenticated` TRUNCATE denied; suite asserts per-table privileges. Supervisor-2 mutation M1 detected. |
| D2 | No client INSERT/DELETE on `users` | FIXED | My probe `has_table_privilege(...,'delete')` false; suite covers it. |
| D3 | Indexes on user_id and FK columns | FIXED | Supervisor-2 catalog query (no unindexed FK); not re-queried by me, covered in suite. |
| D4 | `(select auth.uid())` in policies | FIXED | Supervisor-2 read `qual` of all 14 policies; suite passes. |
| D5 | `search_path=''` on definer functions | FIXED | Suite asserts it (mutation M2 detected). |
| D6 | Revoke EXECUTE on trigger functions | FIXED | My probe: 0 client-executable definer functions. |
| D7 | `psn_links` revoked from anon | FIXED | My probe. |
| D8 | pgcrypto in `public` | NOT FIXED, accepted | Still `create extension if not exists pgcrypto` in 0001. Supabase: no-op. Non-blocking. |
| D9 | `standard_conforming_strings` in seed | FIXED | First SQL line of `supabase/seed.sql` sets it (this was open in supervisor-db-2 as L2). |
| D10 | Deterministic seed header; test must not rewrite tracked seed | FIXED | Header has no absolute path; suite asserts up-to-date file. |
| D11 | `updated_at` touch triggers | FIXED | Supervisor-2. |
| D12 | Backfill path for later objectives | FIXED | `backfill_user_progress`, tested (suite includes "late objectives"). |
| D13 | Test gaps | FIXED | Suite 148. |
| I1 | No activity_log flood at sign-up | FIXED | Suite: user C bootstrap = 0 log rows, 1 after one update. |
| I3 | `map_locations.region` kept | FIXED | Column in 0002/0003, seed loads 87 rows. |
| T1 | **Blocking**: stale `expected_counts.env` (19 failures) | FIXED | File now 544 etc.; my run 148/148, exit 0. |
| L3 | Revoke write grants on `v_category_summary` | NOT FIXED, non-blocking | 0003 only grants SELECT; default write grants stay but the view is not updatable (supervisor-2 verified). |
| L1/L4/L5/L6 | Accepted by the supervisor | Accepted | Not re-opened. |
| I6 | Re-seed overwrites catalog edits from a future research engine | OPEN decision (Phase 2) | See recommendations. |

### Data (supervisor-data, audit-independent, supervisor-data-2, data-fix 1-3)
| Id | Defect | Status | Evidence |
|---|---|---|---|
| M1-M8, N1-N5 | Supervisor-data round 1 | FIXED | Supervisor-data-2 verified all 14 against rebuilt seed and the page's own `D`. I rebuilt the whole chain byte-identically and spot-checked below. |
| N6 | Censored trophy id `trophy.t-s-ass-drug-money` | OPEN decision (lead) | Still present in the seed. Ids are not frozen. Non-blocking. |
| D1 | Trophy sources: meowdb, ggrecon attached, second-Gold caveat | FIXED | Seed: `trophy.ten-pin` has 6 sources; `you-gotta-know...` has `grade_caveat`. |
| D2 | `trophy.ten-pin` confidence | FIXED | `single_source`. |
| D3 | cr3, cr4, cr5 unverified | FIXED | All three `unverified`. |
| D4 | `cat.stick_ups` note wording, Frank's | FIXED | `stick.franks-waffles` is `single_source`, `counts_for_100` null. |
| Audit M1 | Trophy metadata (description, unlock condition, PSN id) missing | OPEN, backlog | Documented in data-fix-3 backlog. Phase 2 research. Non-blocking for the import. |
| Audit M2 | Smash 'n' Grab locations; map links (1 of 87) | OPEN, backlog | Documented and marked `data_gap`. |
| Audit M3 | 430 of 480 cards not seeded | OPEN, backlog | Sets (18) and the 480 total are present. |
| Audit M4 | Dangling "see the report" steps | FIXED | Wording now "details not available in the package" plus `data_gap`. The actual 12-station order is still missing (backlog). |
| Audit M5, M6 | Frank's `counts_for_100`; inferred bank status | FIXED | Frank's null; 3 banks `derived`. |
| Audit L3, L4, L5 | RLM char; "???"; internal paths in data | FIXED | Seed has 0 U+200F, 0 `docs/reports` or `supervisor-` strings. One "???" remains, inside a note that quotes the old tracker (intended). |
| Audit L6 | Display names differ from package | FIXED | Per data-fix-3, names follow the package; old names in `extra.alt_name`. Lead note: SPEC calls the starter "Green Penumbra"; the display name is now the package string. |
| Audit L7 | Lombank note overstated | FIXED | Wording reduced; `is_duplicate_of` null on both. |
| Audit L8 | 25 gang markers not linked | OPEN, backlog | Non-blocking; items are unaffected. |
| Ids | No id removed or renamed since commit 8d4685d | Per data-fix-3 and supervisor-data-2 (not re-diffed by me). |

### Frontend (supervisor-frontend, supervisor-frontend-2)
| Id | Defect | Status | Evidence |
|---|---|---|---|
| 1 | `javascript:` source URLs | FIXED | `safeUrl()`; e2e plus my hostile run; mutation detected by supervisor-2. |
| 2, 3 | Empty seed accepted; no retry on error | FIXED | e2e covers `{}`, `[]`, 404, 500, retry (143 pass). |
| 4 | Label "منجزة معروفة" | Open info, wording only | Non-blocking. |
| 5 | Hostile-seed tests absent; screenshots rewritten tracked files | FIXED | Hostile tests in the suite; my run left `git status` clean. |
| R2-1 | **"[object Object]" in object-form sources** | FIXED | `normalize()` maps to `{id, note}`; e2e checks cite counts and no "[object Object]" on all 544 expanded items. |
| R2-1b | "[object Object]" in `extra` values (found by the worker) | FIXED | `valText()`. |
| R2-2, 2-3 | Weak Gang Ops and ring assertions | FIXED | Mutations caught per frontend-fix-2. |
| R2-4, R2-5 | Duplicate-badge path; null elements in all arrays | FIXED | Synthetic seeds in e2e. |

### Research (supervisor-research, research-fix)
All 7 corrections are applied in `research.md` per `research-fix.md` (row-by-row table). Open: the local-first vs server-side PSN token design conflict (O3). I checked the wording changes against the table but did not re-fetch any web source.

## 6. Open items

### Blocking
None.

### Non-blocking but must stay open
| # | Item | Notes |
|---|---|---|
| O1 | **Map embed not tested (network blocked).** `docs/reports/map-embed-test.md` does not exist. | The research only records that `vice-map.com/embed` documents an iframe and that frame-ability is untested. Do not report this as done. Phase 2 must run the headers check and the Playwright 390px iframe test before any map UI. |
| O2 | The database does not enforce "risk acknowledged before enabling PSN sync". `user_settings` has `psn_sync_enabled` and `psn_risk_acknowledged_at` with no CHECK. | Suggest `check (not psn_sync_enabled or psn_risk_acknowledged_at is not null)`. No PSN code exists yet, so no exposure today. |
| O3 | PSN token design: SPEC §3 stores the token encrypted server-side, research section 4 recommends local-first. | Lead decision before any PSN work. |
| O4 | N6 censored trophy id. | Decide before freezing ids. |
| O5 | Data backlog (data-fix-3): trophy descriptions and unlock conditions, 35 smash locations, 430 cards, 12-station order, steps for watches 4/27/33 and 7 vehicles, 4 stick-up candidates, gang marker links. | Marked in the data (`data_gap`, unknown statuses); nothing invented. |
| O6 | D8 (pgcrypto in `public` off Supabase), L3 (default write grants on the view), user_settings delete. | Hygiene only. |
| O7 | Media evidence (`user_video` / `user_screenshot` labels) could not be checked by anyone: the videos and photos are not in the repo. | Statuses trace to PROMPT.txt and the old tracker; the media itself was not re-viewed. |

### Honesty and documentation notes
- Worker reports that are superseded by later rounds and not marked as such: `db-hardening.md` (147/146/1, 539 objectives; supervisor-db-2 asked for a correction), `db-engineer.md` (71 assertions, 539), `frontend-qa.md` (73 checks, 539 objectives, 23 sources), `frontend-fix.md` (121 checks), `data-audit.md` (stale findings, e.g. m6 and m16 claims that supervisor-data proved wrong). The final truth is 148 database and 143 e2e checks, 544 objectives. This does not affect the product, but a reader of the individual reports will see old numbers. I did not edit them (scope).
- No report claims the map embed was tested. The only embed statements say "untested". The supervisors' and workers' claims that I could check (148, 143, byte-identical rebuilds, grants, hostile seed, SPEC diff) were all true.
- No tests were found that are described but absent. The mutation results quoted by the supervisors are consistent with the tests present (I did not re-run the mutations).
- Data-fix-3 says it did not re-fetch web sources, and none of the web claims were re-verified by me.

## 7. Recommendations for Phase 2
1. Run the map embed test as the first task (HTTP headers, Playwright iframe at 390px, console, screenshot) and write `docs/reports/map-embed-test.md`. Choose the fallback (external link plus local `reference/map.jpg`) if the test fails.
2. Add the PSN CHECK constraint (O2) and decide the token architecture (O3) before any PSN code. Show the five-point warning and record the acknowledgement.
3. Before the research engine writes to the catalog, choose the seed policy (insert-only vs verification-aware), per supervisor-db issue 6. Today the seed overwrites catalog rows.
4. Decide N6 and freeze ids. Then add a test that no id disappears from the seed.
5. Work the data backlog in the order: trophy details, smash locations, cards, steps for stepless items. Keep the rule that unknown stays unknown.
6. Implement the Supabase data layer behind `loadData()/normalize()` and handle a missing `objective_progress` row as `unknown` (D12), with backfill on login.
7. Keep tests honest: keep both suites in CI, keep the committed-seed-up-to-date check, and mark old reports as superseded.
