# Supervisor review: Data fix rounds 1 and 2 (round 3 of the data review)

Reviewer: Supervisor (data). Snapshot: git worktree `/tmp/review-r3` at `8d4685d`. Reports under review: `docs/reports/data-fix.md`, `docs/reports/data-fix-2.md`. Earlier findings checked: `supervisor-data.md` (N1 to N6) and `data-audit.md` (M1 to M8).
My scripts are in `/tmp/sup-d3/` (v.mjs, v2.mjs to v5.mjs, pw.cjs). Nothing in the repo was modified except this file.

## Verdict: APPROVED WITH FIXES

All 14 earlier findings are fixed in the data, except N6 (an open decision on the censored trophy id, not a defect). The seed is a faithful, reproducible function of the old page. I found no id changes, no Arabic damage, no status stronger than its evidence, and no wrong cross-links. The three new defects are Low (confidence and citation labelling). None blocks the DB phase. The fixes are listed in section 5.

## 1. Rebuild and fidelity

| Check | Result |
|---|---|
| `extract_reference.mjs reference/index.html` to a fresh file vs `data/seed/reference_extract.json` | byte-identical (cmp) |
| `build_seed.mjs` on that extract vs `data/seed/seed.json` | byte-identical (cmp) |
| `seed_to_sql.mjs data/seed/seed.json` vs `supabase/seed.sql` | byte-identical; header starts with `set standard_conforming_strings = on;` |
| Playwright (chromium, only `file://` allowed, no network): the page's own global `D` vs extract `D` | 634 keys in both; 0 missing, 0 extra, 0 value differences (JSON.stringify per key); no page errors. `_meta.applied` = 9, `skipped` = [] |
| Extractor sandbox | empty `vm` context; no DOM, fetch or timers; verified by the clean result above |

The page's `D` is read after the page scripts have run, so the equality also covers any runtime changes to `D`.

## 2. Findings table

| # | Finding | Verdict | Evidence from my scripts |
|---|---|---|---|
| M1 | Bank Jobs cannot reach 22 | FIXED | `objective_categories` has 552 rows. `cat.bank_jobs` links 22 objectives, 15 of them `previously_hit`; `cat.vaults` links 8, 5 hit. Category note explains it. 0003 view change reported tested on PG (data-fix.md); `tests/test_db.sh` 148 pass reported in data-fix-2.md (not re-run by me). |
| M2 | 3 inferred banks labelled `user_screenshot` | FIXED | Gibson Brothers, Fleeca Ocean Beach, ShoreFront Ambrosia: evidence `derived`, note starts "Inferred, not observed", confidence `single_source`. The other 19 bank statuses stay `user_screenshot`. |
| M3 | Watches linked to `wt*` by order | FIXED | md #11 to wt13, #12 to wt11, #13 to wt12. I checked all 31 linked watches by name, colour and character against the page's own `C('wtN', ...)` names (0 mismatches). md #4, #27, #33 are unlinked (`legacy_id` null) with `extra.reference_mismatch` giving reason and candidate. No `legacy_id` is used twice. |
| M4 | Watch counter 10/34 dropped | FIXED | `baseline_category_progress` has `cat.watches` = 10, `user_baseline`, note says unverified. `baseline_conflicts` row 3 pairs it with Discovered Styles 10/70 and does not merge them. |
| M5 | Unknown `required` stored as 0 | FIXED | `required` is null for `cat.hidden_vehicles`, `cat.secrets`, `cat.collectible_cards`. `counts_for_100` is null for the unestablished categories (watches, hidden vehicles, secrets, cards, Randy cars); trophies stay false. `cat.collectible_cards.total_known` = 480. |
| M6 | Card-set evidence too strong | FIXED | Narcos 5/24 and Club de Fútbol 1/30 are `user_video` (IMG_1915 note); Penetrators 2/24 is `user_previous_tracker` ("not confirmed" note); 15 zero sets are `remaining`, `cards_found` null, note "Collectible Card Sets Found 0/15" (`user_video`). The 0/15 counter does come from the video, so this is defensible. I could not view the frames (`videos/` is not in the worktree). |
| M7 | Cards not linked to sets | FIXED | 50 of 50 cards: `detail.collection` equals a card-set `name_en` and `extra.set_id` equals that set's id. The 18 short-to-set pairs I printed are all correct (for example LC Penetrators to Liberty City Penetrators, VC Club to Vice City Club De Fútbol). |
| M8 | Map markers unlinked, "?" became not done | FIXED | `map.gangmarker.op21` `observed_done` null. 71 markers carry `note` (old steps), 87 carry `region`. One link only: `map.robmarker.jb_bank_2` to `rob.bank.fleeca-key-lento` (one bank marker and one bank objective in Key Lento; both "not done"/`remaining`). That link is sound. The other 86 stay null, which is the safe choice. |
| N1 | Extractor truncated, 291 entries missing | FIXED | Page `D` = extract `D` (634 keys). For 317 non-list objectives with a `legacy_id` (secrets, trophies, cards, watches, vehicles), `how_to_start` and `location_text` (or `extra.reference_location` for watches) equal the final `D` entry: 0 mismatches. The 31 placeholder keys in `_meta.fallbackKeys` are not used (checked: no objective carries a placeholder step except the documented stepless ones). |
| N1b | 27 stale entries | FIXED | Whale "قرب Gellhorn Raceway (غير مؤكد)", sea monsters "غرب Bobcat Key (إشاعة)", kraken "جنوب شرق أرصفة Gloriana Key", Thrax 3 steps, Scarface 3 steps with 3C, jet, Kalaga reservoir, `veh.ghostbusters-car` "بيت مزين بالهالوين، Capri": all equal final `D`. |
| N1 codes | 6 lost codes | FIXED | fire-tower-cabin 69185, prison-escape-tunnel 120113, party-house-garage 092319, black-eagle-warehouse 789987, red-apple-orchard-garage 360782, trophy lets-go-bowling 0300: each in `code` and `extra.codes`. Also brainwashing 090607, bunker `010317, 2975, 085355`, capsized yacht 731997 with 4242 only as an unverified `alt_codes` note. |
| N2 | Confidence from final text | FIXED | whale, sea monsters, sahara-crash, chiliad bar talk, wilson-cemetery, in-the-tall-grass, max-manhours are `unverified` with `extra.unconfirmed_marker`. 8 unverified secrets in total (adds max-payne-grave). `secret.gliding-man` is `community_report` with `extra.unsolved`. |
| N3 | `character_req` missing | FIXED | Tyrone's Gift jason, Free Private Jet lucia, Bad Luck I Guess lucia, Spin On This! jason (extra). Each has `extra.character_req_evidence` equal to a phrase in the final text. Jason's Floor Stash stays null; the text "غرفة Jason" is a place, so this is correct. Note: the jet restriction rests on "خلصها بـ Lucia لين Puff Puff Pass", i.e. for the Puff Puff Pass step; acceptable, see D4. |
| N4 | cr19 location conflict | FIXED | `veh.1010-cheetah`: `location_text` Southside Storage, `extra.alt_location` Snapmatic, `extra.location_conflict` with both and a note; confidence `unverified`. |
| N5 | Derived trophy note | FIXED | All 29 `remaining` trophies: evidence `derived`, note "26 ticks ... assumed accurate". |
| N6 | Censored trophy name and id | OPEN, by design | Still `trophy.t-s-ass-drug-money` / "T**s Ass Drug Money". The worker lists it as an open id-freeze decision. No defect; the lead must decide before ids are frozen. |

Worker extras:

| Extra change | Verdict | Evidence |
|---|---|---|
| 55 trophies raised to `cross_checked` (2 stay `single_source`) | ACCEPTABLE with D1 and D2 | Names and grades are corroborated by research.md and by supervisor-research.md (meowdb and ggrecon). Counts: 53 cross_checked, `bad-luck-i-guess` and `lets-go-bowling` single_source with `extra.trigger_caveat`. Grades 1/2/6/46. See D1, D2. |
| "Spin On This!" `character_req` = jason | CORRECT | Final `D.s6`: "Vice City، بـ Jason فقط"; research.md cites Gameleap "Jason only". |
| Ghost Ship / Cursed Knife split | CORRECT | `secret.ghost-ship-cursed-knife` (name "Ghost Ship", `legacy_id` ghost, 3 steps equal `D.ghost`), new `secret.cursed-knife` (no `legacy_id`, same location, no steps, `related_ids` both ways, `split_from`). Id kept. No steps duplicated. |
| Codes | CORRECT | See N1 codes. `code` equals `codes[0]` wherever set. |
| 4 new stick ups, Lombank not a duplicate, Ayoka kept | CORRECT | 91 stick ups; 4 new are `unknown`/`user_baseline`; Frank's is `single_source` with `unconfirmed`, `region_conflict` and a note; `is_duplicate_of` is null everywhere; both big-bank Lombank rows are `cross_checked`. |
| Payday `previously_hit` | CORRECT | 7 rows: `previously_hit`, `user_screenshot`, note cites the 7/7 counter. Matches PROMPT. |

## 3. Integrity checks

- **Ids:** 539 ids from `a4e0f45` are all present; 0 removed, 0 renamed; 5 added (`stick.hanks-waffles`, `stick.righto-cash-and-carry`, `stick.marbles-key-lento`, `stick.franks-waffles`, `secret.cursed-knife`). No duplicate ids.
- **Diff against the old seed, by field:** the only baseline changes are the ones reported (3 banks to `derived`, 7 payday to `previously_hit`, 15 card sets `user_previous_tracker` to `user_video`, Penetrators the other way). No other status or evidence changed. Gang ops, stick ups (87), Randy cars and robbery names, order and statuses are unchanged. I re-checked all 64 robberies name by name and status against PROMPT: 0 mismatches.
- **Spot check, 40 items** (4 per kind, 10 kinds, fixed PRNG): every name, step string, location string and code is a verbatim substring of the reference or the package; every item has a baseline status with evidence. 0 failures. Full-population checks on top: 34 watches (name, character, location, codes) against `01_watches_34.md`: 0 mismatches; 87 stick up names in order against `04_stickups_87.md`: 0 mismatches.
- **Baseline:** 544 objectives, 544 baseline rows, none without evidence or note. Distribution: stick ups 91 unknown, gang 37 unknown + 2 previously_hit, trophies 26 completed + 29 derived remaining, secrets 5 completed + 3 remaining + 116 unknown, watches and vehicles unknown, cards 3 completed + 47 unknown. No `completed` status without a tick in the old tracker; nothing is claimed beyond its evidence.
- **Arabic:** 0 U+FFFD in `seed.json`, `seed.sql` and the package watch file; no mojibake patterns; no presentation forms; no unbalanced brackets (truncation check). One U+200F (RLM) occurs before "7304" in `secret.manifest-canyon-monument`; it is in `reference/index.html` itself, so it is source text, not damage.
- **Duplicated steps:** no list repeats an item inside itself. Identical step lists across objectives are only generic list text (robbery/gang/stick up templates, "خذ السيارة" for 30 vehicles, "رح للمكان وخذ البطاقة" for cards, the shared r_* "watch-only" text, watch #7 and #17 which share "طاولة التلفزيون فوق" in the page, gang "خلصانة" twice). Each is faithful to the source. Each one's `location_text` is distinct.
- **Mis-linking:** `legacy_id` is unique across objectives; for secrets, vehicles and trophies the page's name matches the seed `name_en` for every linked item (script compares Latin tokens; 0 mismatches). Watch steps relinked: correct (section 2, M3). Card steps: each of the 50 cards carries its own `cd` location, and `collection` and `set_id` agree.
- **Counts:** `tests/expected_counts.env` equals the seed (544 / 64 / 39 / 91 / 55 / 34 / 18 / 45 / 155 / 87 / 42 / 3 / 0 duplicates).

## 4. New defects

| # | Severity | Ids | Evidence | Fix |
|---|---|---|---|---|
| D1 | Low | all 55 `trophy.*` | `sources` is `pkg.reference, web.powerpyx, web.gameleap, web.ofzen`. The cross-check I can trace (supervisor-research.md, items 1 to 5) used meowdb and ggrecon, and research.md says the second Gold "You Gotta Know When to Get Off" is confirmed by meowdb only. Neither meowdb (trophies page) nor ggrecon is attached to the trophy rows, and the Gold caveat is not recorded. | Add a source entry for the meowdb trophy page and ggrecon, and put the "second Gold: meowdb only" caveat in `extra.note` of `trophy.you-gotta-know-when-to-get-off`. Or lower that one trophy to `single_source`. |
| D2 | Low | `trophy.ten-pin` (and in general the trophy rows) | Row `confidence` is `cross_checked`, which research.md scopes to names and grades. The row also carries the trigger steps ("ارفس 10 مشاة خلال 60 ثانية"), and the old tracker's own note says "الطريقة غير مؤكدة"; research.md says triggers are single_source to unverified. A reader of the row sees "cross_checked" next to an unconfirmed trigger. | Set `trophy.ten-pin` to `single_source` (or add `extra.trigger_caveat` like the two others). Optionally say in the category note that trophy confidence covers name and grade only. |
| D3 | Low | `veh.firebug-dominator` (cr3), `veh.thrax-andrew-node` (cr4), `veh.vanessas-pink-growler` (cr5) | The old tracker marks all three "(غير مؤكد)" / "(Unconfirmed)" in the name, but the seed says `single_source` (the md list from allthings.how names them). The 9 other tracker-"unconfirmed" cars are `unverified`, so the N2 rule is applied inconsistently. | Set these 3 to `unverified` with `extra.unconfirmed_marker`, or document why a listed car outranks the tracker's flag. |
| D4 | Info | `secret.free-private-jet`, `cat.stick_ups` | Jet: `character_req` lucia comes from "خلصها بـ Lucia لين Puff Puff Pass" (the Puff Puff Pass step only); evidence phrase is stored, so it is traceable. `cat.stick_ups` note says "91 = game counter ... 91 is inferred by arithmetic", which reads as contradictory (the game counter says 91; the inferred part is that the 4 candidates are the missing four). | Reword the note; keep jet as is, or null it. |

Not defects, for the record: the md-only fields for 7 vehicles and 3 unlinked watches have no tracker text; 13 story/platinum trophies and the 18 card sets have no steps because the page has only placeholders; `secret.manifest-canyon-monument` has no own code (cross-reference to 7304).

## 5. Required fixes

1. D3: set cr3, cr4, cr5 to `unverified` (or document the rule) and regenerate.
2. D2: `trophy.ten-pin` confidence to `single_source` or add a trigger caveat.
3. D1: attach meowdb/ggrecon to the trophy rows; record the second-Gold caveat.
4. D4 wording (optional).
5. Decision for the lead (N6): rename `trophy.t-s-ass-drug-money` or freeze the censored id. Freeze ids only after that.
6. After the changes: re-run the three build commands and check that `seed.json`, `seed.sql` and `tests/expected_counts.env` stay consistent (counts do not change).

None of these changes ids, statuses or counts.
