# Supervisor review: Data audit (round 1)

Reviewer: Supervisor (data). Snapshot: git worktree `/tmp/review-r1` at `a4e0f45`. Report under review: `docs/reports/data-audit.md`.
Scripts: `/tmp/sup-data/*.mjs` (node, read-only on the snapshot; nothing in the repo was modified except this file).
Re-run checks: `node scripts/build_seed.mjs` and `node scripts/extract_reference.mjs` both reproduce the committed `seed.json` and `reference_extract.json` byte for byte (cmp identical), so the seed is a pure function of the extract. Everything below follows from that.

## Verdict: APPROVED WITH CORRECTIONS

- All eight major findings M1 to M8 reproduce. The list-level claims (names, order, statuses, codes, counts for robberies, gang ops, stick ups, watches, 16 cars, card sets) are correct. I found no invented statuses and no Arabic text corruption.
- The audit missed one Major defect that makes two of its own claims false: the reference extractor stops at `const saved=` and drops everything the old page defines after that line. The seed therefore lacks data the user's old tracker holds (steps, locations, codes) and carries 27 stale entries that the old page overrides. The audit's statements "The source has none of this data, so nothing was lost" (m6) and "nothing lost" (m16) are wrong.
- Two more Minor-to-Medium misses (secret confidence flags, character_req). Details below.
- The seed should not be treated as final until N1 is fixed and the seed regenerated, together with M1, M3, M5 (the audit's own fix list).

## 1. Reproduction of M1 to M8

| # | Finding | Result | Evidence from my scripts |
|---|---|---|---|
| M1 | Bank Jobs cannot reach 22 (big banks only in `cat.vaults`) | CONFIRMED | `cat.bank_jobs` has 14 objectives, `cat.vaults` 8; category row `required` 22 and `total_known` 22. `v_category_summary` (0001_schema.sql line 352) counts `o.category_id = c.id`, so items_listed is 14. |
| M2 | 3 inferred bank statuses labelled `user_screenshot` | CONFIRMED | `rob.bank.gibson-brothers-bank`, `rob.bank.fleeca-ocean-beach`, `rob.bank.shorefront-ambrosia`: status `previously_hit`, evidence `user_screenshot`, confidence `single_source`; reference note text is "Previously Hit (استنتاج: قسم الباقي في لعبتك 4 فقط)". `ref.NOTE['Bank Jobs']` says 3 names come from a web guide. |
| M3 | Watches linked to `wt1..wt34` by list order, order differs | CONFIRMED (mapping correct) | wt11 "Ambassador Sprunk · Jason" sits on md #11 (Rose Gold & Black, Lucia); wt12 on md #12 is "Haute Grandeur Blue"; wt13 on md #13 is "Ashore Pink & Black". Correct map: wt11 to md12, wt12 to md13, wt13 to md11. wt4 reference Jason vs md Lucia confirmed. wt33 "Argonaut Platinum Diamond" vs md #33 "Argonaut (Platinum & Sapphire)", identical name to md #18, confirmed. Header "18 Jason / 16 Lucia" vs list 17/17 confirmed. All `wt` h=0, so no status impact today. The reference's own per-watch location text (see N1) independently proves the same mapping: wt13 text "Mamey Circle، Waning Sands" is md #11's place. |
| M4 | Watch counter 10/34 dropped | CONFIRMED | `01_watches_34.md` line 2 "اللعبة تقول عندي 10 من 34". No `baseline_category_progress` row for `cat.watches` (41 rows; none for watches). Caveat in the audit (could be confused with Discovered Styles 10/70, which is also 10) is fair: record with a note, do not merge into styles. |
| M5 | Unknown `required` stored as 0 | CONFIRMED | `cat.hidden_vehicles`, `cat.secrets`, `cat.collectible_cards` have `required: 0`, notes "required count not established"; schema line 49 `required numeric not null`. (`cat.watches` has 34, not 0, correctly.) |
| M6 | Card-set counts carry too-strong evidence | CONFIRMED (from code; video not in snapshot) | Narcos, Penetrators, Club are `user_video`; build script comment says IMG_1915 confirms only Narcos 5/24 and Club 1/30. 15 sets with h=0 are `user_previous_tracker` "Cards found 0/24". I cannot check the frames: `videos/` and `photos/` are not in the worktree. |
| M7 | Cards not linked to sets | CONFIRMED | 18 distinct `detail.collection` values; only 4 equal a set `name_en` (America's Next Top Hooker, Right Wing, Backyard Wrestling, Delights Dancers), 7 of the 50 cards match by exact name. `setIdByShort` is built and unused. |
| M8 | Map markers unlinked; "?" became "not done" | CONFIRMED | 0 of 87 `map_locations.objective_id` set. `map.gangmarker.op21`: reference field 7 = 2 (the page text says "عليها ؟"), seed `observed_done:false`. 71 `D` keys (`op0..24`, `jb_*`) unused. Marker counts check out: 17 of 25 gang markers done, 5 of 8 big-bank markers done, 7 of 7 payday markers done. |

## 2. Minor findings: false-positive check

| # | Result | Note |
|---|---|---|
| m1 payday `completed` label | Valid, severity low | PROMPT says "خلصان (Previously Hit)"; seed says `completed` with `user_screenshot`. Status is defensible (counter 7/7 from video). Only the evidence label is off. |
| m2 conflict notes | Valid | Both rows share a note about "Fleeca - Ocean Beach: vault not taken", irrelevant for smash. |
| m3, m4, m5 | Valid | m4: all 64 robberies have a menu-path `location_text`, all 87 stick ups "خريطة اللعبة (الأسماء من دليل على النت)", null region for 35 smash + 4 others. m5 examples reproduce (md section headings). |
| m6 | PARTLY WRONG | The count facts hold (69 secrets without steps, 18 without location, single-step Scarface, whale, reservoir, sea monsters; thrax Vice Beach vs veh Sabal Circle; jet "مهمات Andy"). The conclusion is wrong: the source does have the data (N1), and several of these weak spots are artefacts of stale data (N1b). |
| m7 to m15 | Valid | m8 merges: `ghostbusters-car` is also supported by the reference's final `D` text ("بيت مزين بالهالوين، Capri" = md #5 wording), see N1b. m9 reproduces (brainwashing 090607, bunker 3 codes, yacht 4242). m10 to m14 reproduce (480 total, names differ from md). |
| m16 | Incomplete | Misses the 291 dropped `D` entries (N1). |
| m17 trophies | Valid | 55 total; groups story 12, platinum 1, one_time 15, side 7, grind 20; completed 12+4+3+7 = 26, all with h=1 in the reference; no completed trophy without h. Grouping mapping is correct. |

Status x evidence table in the audit: reproduced exactly (e.g. completed/user_previous_tracker 34 = 26 trophies + 5 secrets + 3 cards; remaining/derived 51 = 22 Randy + 29 trophies; remaining/user_previous_tracker 18).

## 3. Spot-check (40 sampled items, plus full passes)

Sampled with a fixed PRNG across robbery, gang op, stick up, trophy, secret, watch, vehicle, card, card set, Randy car (4 per kind; `/tmp/sup-data/spot.mjs`): every name was found verbatim in the package or reference; statuses matched. Full-population passes (not samples) with zero mismatches:

- 8 + 14 + 7 + 35 robberies: name, order, status mapping (green = remaining, white = previously_hit) against PROMPT.txt.
- 39 gang ops: name, gang, location text, code (17 codes), status (2 previously_hit).
- 87 stick ups: name and region equal `04_stickups_87.md` and PROMPT.
- 34 watches: name, character, location text, code vs `01_watches_34.md` (codes 1819, 731997, 0300, 955214, 1965, 1122, 9256).
- 16 hidden cars: all present or merged, codes 92665 and 085355.
- 18 card sets: sizes sum to 480; 50 cards: name, rarity, price, set parse correct; completed cards (3) consistent with set counts.
- Every `h` flag across tabs: no ticked item is missing from baseline, no `completed` without a tick.
- Secrets: 17 named secrets present; "سويتها" 5 = completed (all h=1), "تكملتها" 3 = remaining with note; the other 115 unknown.
- Arabic integrity: no U+FFFD, no bidi control characters, no presentation forms, no mojibake in seed.json; every Arabic string occurs verbatim in the sources or is a documented template.

## 4. New findings (missed by the auditor)

### N1. MAJOR: extractor truncates the reference; 291 entries missing, 27 stale
- **Cause:** `scripts/extract_reference.mjs` evaluates only the text between `const C=` and `const saved=` (line 206 of `reference/index.html`). The old page keeps defining item data after that line: `Object.assign(D,{wt1..wt34, cr1..cr30, b*, ...})` (line 218), `var B={...}` with steps for secrets b1 to b55 (line 220), `H` tips and `t*` trophy steps (222 to 223), and `cd1..cd50`, `cs*` (226). The page applies these later definitions over earlier ones.
- **Reproduction:** `/tmp/sup-data/d2.mjs` evaluates the same data blocks. Full `D` has 634 keys; the extract has 343. 291 keys are missing.
- **Impact, by kind (seed vs reference final):**
  - 69 secrets have no steps in the seed but all 69 have location and steps in the reference. This includes the 5 "done" secrets (UFO 1 to 3, Bring Out the Chimp, Tornado Mission), the 13 `r_*` references and `b1..b55`. The 18 secrets without location (m6) all have a location in the reference.
  - 50 cards (`card.*`) have no location and no steps (reference gives a place for each, for example cd1 "Hamlet، خزنة الغرفة الخلفية بمستودع المخدرات"). PROMPT.txt asks for "50 بطاقة جمع مع أماكنها".
  - 18 card sets, 55 trophies (42 with real steps, e.g. `t3`), 34 watches (short location and hint per watch), 34 vehicles (steps) are empty or thinner.
  - Codes lost (not in `code`, not in text): `secret.fire-tower-cabin` 69185, `secret.prison-escape-tunnel` 120113, `secret.party-house-garage` 092319 (also in the old Arabic name "كراج بيت الحفلات 092319"), `secret.black-eagle-warehouse` 789987, `secret.red-apple-orchard-garage` 360782, `trophy.lets-go-bowling` 0300. (`secret.manifest-canyon-monument` refers to the Tallaloko code 7304, a cross-reference, not its own code.)
- **Fix:** extend the extractor to run the later `Object.assign(D,…)`, `var B`, the `for(k in B)` loop and `H` blocks (DOM-free lines 218 to 226), regenerate `reference_extract.json`, map into `how_to_start`, `location_text`, and `code`. Do not import by `legacy_id` for watches until M3 is fixed (wt11 to wt13 would attach the wrong text).
- **Correct the audit:** m6 and m16 claims that the source has no such data.

### N1b. MAJOR (part of N1): 27 entries use a stale earlier `D` value that the page overrides
`/tmp/sup-data/d3.mjs` and the diff against the full `D` show 27 keys whose extract value differs from the final value: `dom, jp, ghostcar, christine, pixel, hermes, cooldog, scarlet, sahara, monsters, whale, floor, dam, jet, thrax, scar, marb, space, egg, mario, parrot, tmnt, ff, coll, krak, hat, pet`. Examples that change content, not just wording:
- `secret.exploding-whale`: seed "شاطئ شمال Capri"; final "شاطئ قرب Gellhorn Raceway (غير مؤكد)". Contradictory place.
- `secret.sea-monsters-leviathan-sos`: seed "غرب Bobcat Key، وجنوب شرق Gloriana Key"; final "قاع البحر غرب Bobcat Key (إشاعة)", steps "غير مؤكد".
- `secret.kraken`: seed "سفينة غارقة جنوب Catalan Bay"; final "جنوب شرق أرصفة Gloriana Key".
- `secret.thrax-andrew-node`: seed 1 vague step; final 3 steps including "رح للمخبأ في Starfish Island". The audit's m6 "thrax Vice Beach vs Starfish Island" conflict is partly caused by this.
- `secret.scarface`: seed 1 step; final 3 steps with apartment 3C. Same for `free-private-jet`, `kalaga-reservoir`.
- `veh.ghostbusters-car`: seed "Fortuna Street، Capri"; final "بيت مزين بالهالوين، Capri", which matches md #5 ("بيت مزين بالهالوين في Capri"). That strengthens the merge and shows that the seed's location is wrong.
- Fix: same regeneration as N1; the final value wins.

### N2. MEDIUM: confidence overstated for secrets the reference marks unconfirmed
The builder flags `unverified` only when the name or `o` text contains "Unconfirmed|غير مؤكد|غير محلول". The markers sit in the final `D` text, so these items stay `community_report`:
`secret.exploding-whale`, `secret.sea-monsters-leviathan-sos` (rumour), `secret.sahara-crash`, `secret.mount-chiliad-bar-talk`, `secret.wilson-cemetery`, `secret.in-the-tall-grass`, and `secret.max-manhours` ("طريقة التفعيل غير معروفة"). Fix: after N1, derive confidence from the final text (`غير مؤكد|إشاعة|ما تأكدت`). Also `secret.gliding-man` is `unverified` only because "غير محلول" means unsolved; its place is not in doubt. Keep it `community_report` with a note, or tag it `extra.unsolved`.

### N3. MINOR: `character_req` is null where the source states a restriction
`secret.tyrones-gift-jason-only` (name says Jason only; final steps "بدّل على Jason"), `trophy.bad-luck-i-guess` (note "Lucia وحدها"), and arguably `secret.free-private-jet` (final text "خلصها بـ Lucia"), `secret.jasons-floor-stash` ("غرفة Jason"). Fix: set `character_req` ('jason'/'lucia') for the first two and consider the other two; strip "(Jason Only)" from `name_en` and `id` only if ids are not yet frozen (see m14).

### N4. MINOR: `cr19` location conflict between sources
`veh.1010-cheetah`: md #15 says "مكافأة حل ألغاز Snapmatic"; the final reference `D` says "Southside Storage" ("خذ السيارة"). The seed shows only the md text. Record the conflict in `extra` (the reference is dated against it). Not a status issue.

### N5. INFO: derived `remaining` for 29 trophies
`remaining / derived` rests on "the 26 ticked in the old tracker are exactly the user's 26". Count equality does not prove identity. It is acceptable (SPEC §9 treats 26/55 as confirmed and the tracker is the user's own), but the evidence note should say "assuming the old tracker ticks are accurate". The audit rated this valid in m17; I agree with a note.

### N6. INFO: `trophy.t-s-ass-drug-money`
Source name is already censored ("T**s Ass Drug Money" in `reference/index.html`); the id preserves the censoring. Replace both with the official name when the trophy list is verified; relevant to m14 id freezing.

## 5. Checks with no finding
- Secrets status logic: correct per reference sections ("سويتها" completed, "تكملتها" remaining with the start recorded only in `evidence_note`, as in m13; the `progress_status` enum has no "started").
- Trophies grouping and grades: correct (platinum separate, others null).
- Region parsing: `Brand - Area` split correct for all 29 robberies that have a hyphen; `Druthers State Bank`, `Gibson Brothers Bank`, `Payline Loans 247`, `Cash Flow` have no area (m4). Stick-up regions equal the md headings.
- No personal status stronger than its evidence found beyond M2, M6 and N5. Gang ops 37 and stick ups 87 are correctly `unknown`.

## 6. Required actions before sign-off
1. Fix the extractor and regenerate seed (N1, N1b); re-verify counts (should stay 539 objectives).
2. Apply the audit's M1, M3 (after mapping fix), M4, M5; consider M2, M6, M7, M8 as listed.
3. Rework confidence derivation (N2), set `character_req` (N3), record the cr19 conflict (N4).
4. Amend `data-audit.md` m6 and m16 so they no longer say the source lacks this data.
