# Data fix round 2 (supervisor-data N1 to N5, research corrections 1 to 3, SQL header)

Owner: Data Engineer. Date: 2026-12-15. Not committed. Files changed: `scripts/extract_reference.mjs`, `scripts/build_seed.mjs`, `scripts/seed_to_sql.mjs`, `data/seed/reference_extract.json`, `data/seed/seed.json`, `supabase/seed.sql`, `tests/expected_counts.env`, this report. `0001`, `0002`, `0003`, `index.html`, `tests/test_db.sh`, `tests/e2e` were not touched.
Rebuild, from the repo root:
`node scripts/extract_reference.mjs reference/index.html data/seed/reference_extract.json && node scripts/build_seed.mjs data/seed/reference_extract.json data/seed/seed.json && node scripts/seed_to_sql.mjs data/seed/seed.json supabase/seed.sql`

## Per task: change, evidence, assertion

| Task | Change | Evidence | Assertion in `build_seed.mjs` |
|---|---|---|---|
| 1 (N1, N1b) extractor | `extract_reference.mjs` now evaluates, in the same `node:vm` context, the later top-level data statements in file order: `Object.assign(D,...)` (x5), `var B`, `for(k in B)`, `var H`, the generic fallback loop, `const secOf`. A small bracket and string aware scanner splits statements. The sandbox is empty (no DOM, fetch or timers). A statement that throws would be skipped and listed in `_meta.skipped`; none was. The 31 `D` entries the page itself synthesises as placeholders (section name or "الخطوات غير متوفرة") are listed in `_meta.fallbackKeys` and ignored by the builder. | Verification below: final D equals the page's D exactly. | D has 634 keys; `_meta.skipped` is empty. |
| 1 build | `det()` now reads the final D for every kind. New: trophies (42 of 55 now have location and steps), cards (all 50 have location and steps), linked watches (31: steps in `how_to_start`, the old tracker's place in `extra.reference_location`; `location_text` stays as in the md file), secrets (123 of 124 now have steps and location; before, 54 had steps), vehicles (40 reference cars). The 27 stale entries now carry the final values. | See "Updated entries". | Secrets without steps equals exactly the listed stepless set; secrets with steps 123; secrets without location 0; trophies without steps equal exactly `st1..st12` and `plat` (the page has only placeholders for them); 50 cards with location and steps; 31 watches with steps; every vehicle with a `legacy_id` has steps; whale, sea monsters, kraken, thrax, scarface and the ghostbusters car equal the final text. |
| 1 codes | `CODE_RE` also accepts "كود كراج" / "كود الكراج" (the prison tunnel text is "كود كراج 120113"). Six lost codes recovered: see below. | Final D texts b9, b20, b21, b27, b40, t5. | Each of the 6 has `code` and `extra.codes` set. |
| 2 (N2) | Confidence is derived from the final text (name, note, location and steps) with `/Unconfirmed\|غير مؤكد\|إشاعة\|ما تأكدت\|غير معروف/`. `unverified` now: exploding-whale, sea-monsters-leviathan-sos, sahara-crash, mount-chiliad-bar-talk, wilson-cemetery, in-the-tall-grass, max-manhours (plus max-payne-grave, which was already). Marker kept in `extra.unconfirmed_marker`. `secret.gliding-man` goes back to `community_report` with `extra.unsolved = true` and a note ("غير محلول" means nobody has found it; the place is not in doubt). | Final texts, e.g. whale "(غير مؤكد)", sea monsters "(إشاعة)", chiliad "ما تأكدت منه المصادر", max-manhours "طريقة التفعيل غير معروفة". | 7 named secrets are `unverified`; gliding-man is `community_report` with `unsolved`; 8 unverified secrets in total. |
| 3 (N3) | `character_req`: Tyrone's Gift = jason, Free Private Jet = lucia, "Bad Luck, I Guess" = lucia. Extra, same rule (explicit text in the final reference): trophy "Spin On This!" = jason (final text "Vice City، بـ Jason فقط"). Jason's Floor Stash stays null: "غرفة Jason" is only the place (Jason's room), no restriction. The matched phrase is stored in `extra.character_req_evidence`. | Final D / notes: tyr "(Jason Only)" and "بدّل على Jason"; jet "خلصها بـ Lucia"; t2 "Lucia وحدها". | The phrase must match the final text or the build throws; the 4 values and the null are asserted. |
| 4 (N4) | `veh.1010-cheetah`: `location_text` keeps the old tracker value (Southside Storage); `extra.alt_location` keeps the md text (Snapmatic puzzle reward); new `extra.location_conflict` with both and a note. Confidence is now `unverified`. It was `community_report`, not `single_source` as the review said. | md #15 vs final cr19. | confidence, conflict object, `alt_location`. |
| 5 (N5) | The 29 remaining trophies: evidence `derived`, note "Derived: the 26 ticks from the previous tracker are assumed accurate; counter Trophies 26/55 (the 29 not ticked are remaining)". | | 29 rows with that note. |
| 6 research | Frank's Waffles: `single_source` (unchanged), `extra.unconfirmed = true`, `extra.region_conflict`, a note that it is a candidate, only allthings.how lists it as a stick-up (Tequesta), gtaboss lists it as a Cafe in Vice-Dale County with no robbery claim, and that 91 is inferred (87 + 4 candidates). New source link `map.gtaboss`. The `cat.stick_ups` note says the same. Both big-bank Lombank - Ocean Beach rows have a note about a third Lombank in Ocean Beach, a small bank (`rob.bank.lombank-ocean-beach`, same `name_en`): distinguish by subtype and id. | supervisor-research.md corrections 2 and 3. | Frank flag and "91 is inferred"; both big-bank notes; the small bank has subtype `bank`. |
| 7 SQL | `seed.sql` starts with `set standard_conforming_strings = on;` (before `begin`). The header uses the input path relative to the repo root (an absolute input is converted; a path outside the repo is refused). Usage line says to run from the repo root. `seed.sql` has no absolute path. | | `tests/test_db.sh` freshness check passes. |
| 7 counts | `tests/expected_counts.env` updated. | recomputed from the new seed | see Counts. |

## Extractor verification

Method: Playwright (chromium, only `file://` allowed, network aborted) loads `reference/index.html`, reads the page's own global `D` with `page.evaluate`, and compares it with `reference_extract.json` `D` by key set and by `JSON.stringify` of every value. Script: `/tmp/verify_D.cjs` (not in the repo).
Result: page 634 keys, extract 634 keys, missing in extract 0, extra in extract 0, value differences 0, page errors none. The old extract had 343 keys. The page's `all` list also has 634 items. `_meta.applied` = 9 statements, `_meta.skipped` = 0. The extract also holds `B` and `H`.

## Counts by kind (544 objectives, unchanged ids)

robbery 64 (8 big bank, 14 bank, 7 payday, 35 smash), gang_operation 39, stick_up 91, randy_car 22, secret 124, trophy 55, watch 34, vehicle 47, card_set 18, card 50. `objective_categories` 552, `map_locations` 87, `baseline_objective_progress` 544, `baseline_category_progress` 42, `baseline_conflicts` 3, `sources` 31, categories 45, `is_duplicate_of` 0. No id was added or removed (diff of ids old vs new: none); no baseline status or evidence changed except the N5 note text.

## Updated entries

- Recovered codes: `secret.fire-tower-cabin` 69185, `secret.prison-escape-tunnel` 120113, `secret.party-house-garage` 092319, `secret.black-eagle-warehouse` 789987, `secret.red-apple-orchard-garage` 360782, `trophy.lets-go-bowling` 0300.
- Secrets: location or steps changed on 55 and 90 entries (e.g. UFO 1 to 3, Bring Out the Chimp, Tornado Mission, the 13 `r_*` and `b1..b55` items). Stale 27 now final: exploding-whale (near Gellhorn Raceway, unconfirmed), sea-monsters-leviathan-sos (west Bobcat Key, rumour), kraken (south-east Gloriana Key docks), thrax-andrew-node (3 steps, Starfish Island), scarface (3 steps), free-private-jet, kalaga-reservoir, the other keys of the 27.
- `veh.ghostbusters-car`: location now "بيت مزين بالهالوين، Capri" (matches md #5). 40 reference vehicles got final location and steps.
- Confidence changes: 7 secrets to `unverified`, `secret.gliding-man` to `community_report`, `veh.1010-cheetah` to `unverified`.
- `character_req` newly set: `secret.tyrones-gift-jason-only`, `secret.free-private-jet`, `trophy.bad-luck-i-guess`, `trophy.spin-on-this`.
- Stepless on purpose: `secret.cursed-knife` (steps are on `secret.ghost-ship-cursed-knife`); 13 trophies (story `st1..st12`, platinum `plat`) because the old page has only placeholders for them; 7 md-only vehicles and the 3 unlinked watches have no old-tracker text. Card sets (18) have only generic text in the page, so they keep none.
- New ids: none.

## Validation

- `PGPORT_TEST=54369 bash tests/test_db.sh`: exit 0, 148 PASS lines, 0 FAIL, "== summary: 148 passed, 0 failed" (total 148). It includes generating `seed.sql` from the repo root and comparing it with the committed file.
- Own PG 16 (port 54349, stopped and deleted afterwards): schema 0001, 0002, 0003 then `seed.sql` twice: identical content hash after run 1 and run 2 (objectives, baseline rows, links), 544 objectives. Upgrade path (the previous commit's seed loaded first, then the new seed twice): same hash as the fresh DB. The previous seed only loads after 0003 (it needs the nullable columns).

## Notes for the lead

- `secret.the-final-flush` text mentions Frank's Waffles in Tequesta (another unconfirmed claim); not changed.
- Trophy name "T**s Ass Drug Money" and its id are still the censored source name (N6, id freeze decision open).
- `docs/reports/data-audit.md` m6 and m16 still say the source lacks this data; that file is not mine to edit.
