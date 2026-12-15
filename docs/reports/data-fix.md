# Data fix round (data-audit M1-M8 + research corrections)

Owner: Data Engineer. Date: 2026-12-15. Not committed.
Files changed: `scripts/build_seed.mjs`, `scripts/seed_to_sql.mjs`, `data/seed/seed.json`, `supabase/seed.sql`, new `supabase/migrations/0003_data_model.sql`, this report. `0001`, `0002`, `index.html`, `tests/` were not touched.
Rebuild: `node scripts/build_seed.mjs data/seed/reference_extract.json data/seed/seed.json && node scripts/seed_to_sql.mjs data/seed/seed.json supabase/seed.sql`.
The earlier WIP patch (`wip-build_seed-partial.patch`) was applied with `git apply` and then reviewed and completed. I changed these parts of it: the extra stick ups no longer list FinalBoss as a source (it does not name those stores), the Lombank note is applied to both entries, and the evidence note for the watch counter now uses the path `data/package/...`. I kept its CODE_RE, source list, conflict notes and EXTRA_CATS.

## Per decision

| # | What changed | Assertion added in build_seed.mjs |
|---|---|---|
| 1 (M1) | 0003 creates `objective_categories(objective_id, category_id)` with a composite pk, an index on category_id, RLS on, policy `objective_categories_read` (authenticated select) and `grant select` (insert/update/delete revoked from anon and authenticated). 0003 replaces `v_category_summary` (still `security_invoker`, same columns and order). It counts the union of the link table and `objectives.category_id`, so a row without a link row is still counted once. The seed has 552 links: every objective gets its primary category, and the 8 big banks also get `cat.bank_jobs`. | `cat.bank_jobs` has 22 items, 15 `previously_hit`; `cat.vaults` has 8 items, 5 hit; `cat.stick_ups` has 91; `cat.payday_loans` has 7; pairs are unique; every objective has its primary link. |
| 2 (M2) | Gibson Brothers Bank, Fleeca - Ocean Beach (bank) and ShoreFront - Ambrosia: evidence `derived`, note starts "Inferred, not observed ...", objective confidence `single_source` (unchanged). | The three have evidence `derived` and "Inferred" in the note. 19 bank and big-bank statuses stay `user_screenshot`. |
| 3 (M3) | Watches are linked to `wt*` by content, with a hand-checked map. md #11, #12, #13 now carry wt13, wt11, wt12. Not linked, with `legacy_id` null and `extra.reference_mismatch`: md #4 (character: md Lucia vs old tracker Jason), md #27 (variant: md "Yellow Gold & Opaline White" vs old "White Gold"), md #33 (name: md "Platinum & Sapphire", same as #18, vs old "Platinum Diamond"). Names are as in the md file, and ids are unchanged. | Character equal, model tokens contained and Chrono equal for every linked pair; 31 linked, 3 mismatched; each watch is linked xor mismatched; no `wt` id is used twice. |
| 4 (M4) | `baseline_category_progress` row `cat.watches` = 10, evidence `user_baseline`, with the note (md says 10/34 in the game, unverified, may be Discovered Styles 10/70). `baseline_conflicts` row 3 pairs `cat.watches` 10/34 with `cat.styles` 10/70 ("possible mix-up, unverified"). | Watch baseline = 10; the conflict row exists. |
| 5 (M5) | 0003 drops NOT NULL on `completion_categories.required` and `counts_for_100`. The seed emits `required` null for hidden_vehicles, secrets and collectible_cards. `counts_for_100` is null for watches, hidden vehicles, secrets, cards and randy cars. It stays false for trophies and the 3 stats rows. The column default (true) is unchanged. | Exactly those values. |
| 6 (M6) | Card sets: Narcos 5/24 and Club de Fútbol 1/30 are `user_video`; Penetrators 2/24 is `user_previous_tracker`. The 15 sets with none found have status `remaining`, evidence `user_video`, `extra.cards_found` null and note "Collectible Card Sets Found 0/15". All 18 stay `remaining`. | 17 sets are `user_video`; 3 have a numeric `cards_found`; Penetrators is `user_previous_tracker`; 15 zero-found notes; 18 `remaining`. |
| 7 (M7) | 50 cards: `collectibles.collection` = full set name, via an explicit 18-entry short-name map. `extra.set_id` and `extra.collection_short` are also stored on each card. | All 50 cards resolve to a set, by name and by `set_id`. The build throws if a short name is unknown. |
| 8 (M8) | op21 (state 2 = "?") has `observed_done` null. 0003 adds nullable `map_locations.note` and `region` (0002 already adds `region`, and 0003 uses `if not exists`, so either order works). `note` = the old how-to steps joined with " \| " (71 markers); `region` = the old extra_region (87). The seed no longer emits `extra_region` (nothing is dropped now). The seed-to-SQL script writes both columns. | op21 is null; 71 notes; 87 regions. |
| 8 cont. | `objective_id` is linked only when: same robbery type, one marker and one objective in the region, and the marker state agrees with the list status. That gives exactly one link: `map.robmarker.jb_bank_2` (Key Lento) to `rob.bank.fleeca-key-lento`. Everything else stays null. Gang markers are named "gang · area N", not after an operation. Big-bank and payday markers have several markers per region (VCIA 3, Hamlet 2 ...) against one objective, or no objective in that region. The Watson Bay bank marker (not done) would match ShoreFront - Watson Bay (previously_hit), but the states disagree, so it was left unlinked. No status was changed from markers. | Link logic is code, not a hand list. |
| 9 | Payday: status `previously_hit`, evidence `user_screenshot`, note "White in Robberies list (Previously Hit); 100% screen IMG_1906: Payday Loan Jobs Fully Completed 7/7". | 7 payday = `previously_hit`. |
| 10 | Both conflict notes now say the difference is "Previously Hit" (robbery list screenshot) vs "Fully Completed" (100% screen). No example is given; which items differ is stated as unknown. | `conflict without note` throws. |
| 11 | "Ghost Ship + Cursed Knife" is now `secret.ghost-ship-cursed-knife` (name "Ghost Ship", legacy_id `ghost`, steps kept) plus new `secret.cursed-knife` (legacy_id null, same location, no steps). Each has `extra.related_ids` and `extra.split_from`. Status for both is `unknown` (same section as before). | Names and legacy_id checked; secrets = 124. |
| 12 | All codes go to `extra.codes` and `code` = first. Regex covers الكود, كود [الخزنة/الفتحة/الباب], bare الخزنة / الفتحة, and keyboard "...:". brainwashing = 090607. President's Bunker = 010317, 2975, 085355. Capsized Yacht's "rare source says 4242" is not a keyword code, so it goes to `extra.alt_codes` with an unverified note. Watch and vehicle codes use the same path. Gang ops still have the same 17 codes. | brainwashing code, bunker list, 17 gang codes, and `code` equals `codes[0]` on every row. |
| 13 | Trophy grades: 1 platinum, 2 gold, 6 silver, 46 bronze. The 55 trophies are now `cross_checked` (names and grades agree across PowerPyx, Gameleap and OfZen) and cite those three sources. Exceptions are "Bad Luck, I Guess" and "Let's Go Bowling": they stay `single_source` with `extra.trigger_caveat`. (This confidence change was my choice, based on research.md §1.) 4 stick ups added with names and regions exactly as research.md gives. Hank's, Righto and Marbles are `cross_checked`; Frank's is `single_source`; all are `unknown`. Sources added (see below). `cat.stick_ups` lists 91. "Ayoka Jewelers" is kept, with `extra.alt_spelling` = "Akoya" and a source note (gta.wiki, FinalBoss). Lombank - Ocean Beach x2: `is_duplicate_of` is null on the second, both are `cross_checked`, both have `extra.note` citing FinalBoss, and both ids are kept (the first also got the note and confidence; which entry is which branch is unknown). Card set "Right Wing" is now "Right Wing: America's Hero" with the id `cardset.right-wing` unchanged (`extra.previous_name` is kept). `cat.collectible_cards.total_known` = 480. | Grade counts and names; the 4 stick ups' status and confidence; Ayoka kept; Lombank is not a duplicate and no `is_duplicate_of` remains; Right Wing name; total_known 480 and 91. |
| 14 | No id removed or renamed (checked by diffing old and new seed: removed = none). | Ids unique; the build compares nothing against the old file, the diff was run by hand. |
| 15 | Strict counts updated: stick ups 91, secrets 124, cards 50, vehicles 47, payday hit 7, and so on (see the assertion block at the end of `build_seed.mjs`). | n/a |

New sources (8): `web.allthingshow`, `web.meowdb`, `web.metaforge`, `web.libertycity` (note: lists Frank's Waffles as fast food only, not counted as confirming), `web.gtawiki`, `web.gameleap`, `web.ofzen`, `web.thedroidguy`. The `pkg.*` source names now use the `data/package/` path.

## Counts

Objectives: 539 -> **544**.

| kind | count | | kind | count |
|---|---|---|---|---|
| robbery | 64 | | trophy | 55 |
| gang_operation | 39 | | watch | 34 |
| stick_up | **91** (was 87) | | vehicle | 47 |
| randy_car | 22 | | card_set | 18 |
| secret | **124** (was 123) | | card | 50 |

Other tables: `objective_categories` 552, `objective_sources` 1061, `map_locations` 87, `baseline_objective_progress` 544, `baseline_category_progress` 42 (was 41), `baseline_conflicts` 3 (was 2), `sources` 31 (was 23), `completion_categories` 45. Robbery detail rows are 155 (was 151), because stick ups are stored there. `is_duplicate_of` is now set on 0 rows (was 1).

Baseline status changes versus the old seed: 3 banks `user_screenshot` -> `derived`; 7 payday `completed` -> `previously_hit`; 15 card sets `user_previous_tracker` -> `user_video`; Penetrators `user_video` -> `user_previous_tracker`; 5 new rows (4 stick ups, 1 secret). No status value changed other than payday.

## New or changed ids

- New ids (5): `stick.hanks-waffles`, `stick.righto-cash-and-carry`, `stick.marbles-key-lento`, `stick.franks-waffles`, `secret.cursed-knife`.
- Ids unchanged but with a changed name or fields:
  - `secret.ghost-ship-cursed-knife` (name now "Ghost Ship")
  - `cardset.right-wing` (name)
  - `rob.bigbank.lombank-ocean-beach-2` (no longer a duplicate)
- `legacy_id` changes on watches (ids unchanged):
  - `watch.11-...rose-gold-and-black`: wt11 -> wt13
  - `watch.12-...sprunk...`: wt12 -> wt11
  - `watch.13-...lacquered-blue`: wt13 -> wt12
  - `watch.04`, `watch.27`, `watch.33`: now null (wt4, wt27, wt33 are unused)
- Codes newly set: `secret.brainwashing` (090607). `extra.alt_codes` is new on `secret.capsized-yacht`.
- `sort_order` shifts for about 349 rows, because the 4 stick ups and the split secret are inserted before the later kinds. This changes display order only.

## Postgres validation (PG 16, port 54339, run as `postgres`, data dir /tmp/pg-datafix, now stopped and deleted)

Loaded: `tests/auth_stub.sql`, 0001, 0002 (it loads), 0003, `supabase/seed.sql`, with `ON_ERROR_STOP`. I did not run `tests/test_db.sh`.

- DB `fresh`: the stub, 0001, 0002 and 0003 loaded cleanly, then the seed was loaded twice with no error. A content hash of objectives (without timestamps), categories, map_locations, objective_categories, baselines, conflicts, collectibles, trophies and objective_sources was identical after run 1 and run 2.
- DB `upg` (upgrade path): the stub, 0001 and 0002 loaded, then the **old** seed, then 0003, then the new seed twice with no error. Its hash equals the `fresh` hash. This path exposed a real problem: moving `legacy_id` values between watches violated the unique index `objectives_legacy_uq`. `seed_to_sql.mjs` now first clears the legacy ids that change (no-op on an empty DB or a re-run).
- DB `no0002`: the stub, 0001, 0003 and the seed twice, with no error. So 0003 does not depend on 0002.
- Key output (view as a bootstrapped user, the user inserted in `auth.users`):

| category | game_counter | items_listed | items_done | items_unknown |
|---|---|---|---|---|
| cat.bank_jobs | 15 | **22** | **15** | 0 |
| cat.vaults | 5 | 8 | 5 | 0 |
| cat.payday_loans | 7 | 7 | 7 | 0 |
| cat.smash_n_grabs | 25 | 35 | 25 | 0 |
| cat.stick_ups | 11 | **91** | 0 | 91 |
| cat.gang_operations | 19 | 39 | 2 | 37 |
| cat.trophies | 26 | 55 | 26 | 0 |
| cat.watches | 10 | 34 | 0 | 34 |
| cat.card_sets | 0 | 18 | 0 | 0 |

- `completion_categories`: `cat.collectible_cards` (required null, total_known 480, counts_for_100 null); `cat.hidden_vehicles` and `cat.secrets` (required null, counts_for_100 null); `cat.stick_ups` (50, 91, true); `cat.trophies` (55, false).
- Trophy grades: bronze 46, gold 2, platinum 1, silver 6.
- All 50 cards link to their set by name and by `set_id`.
- Map: op21 `observed_done` is null; 71 notes, 87 regions, 1 linked marker.
- `objective_categories`: RLS on, `authenticated` has select but not insert, `anon` has no select, and the policy is `objective_categories_read`.

## Notes for the lead and tests

- `tests/expected_counts.env` needs these new values (I did not edit it): `EXP_OBJECTIVES=544`, `EXP_KIND_STICK_UP=91`, `EXP_ROBBERIES_DETAIL=155`, `EXP_BASELINE_OBJECTIVES=544`, `EXP_BASELINE_CATEGORIES=42`, `EXP_BASELINE_CONFLICTS=3`, `EXP_DUPLICATES=0`. The other values are unchanged (robbery 64, gang 39, trophy 55, watch 34, card_set 18, categories 45, map 87).
- Open points: whether to link watch #27 to wt27 (kept unlinked because "Yellow Gold & Opaline White" is not "White Gold"); the Hauners "(مدرعة)" name and the m10 spellings of the card sets were not in scope and were not changed.
- `objective_categories` rows are never deleted by the seed; if a primary category changes later, a stale link needs a manual delete.
