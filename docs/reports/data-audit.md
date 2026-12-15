# Data Audit: data/seed/seed.json

Auditor: Game Data Auditor. Date: 2026-12-15.
Inputs checked: `data/package/PROMPT.txt`, `data/package/01..04*.md`, `SPEC.md` §9-§19, `data/seed/reference_extract.json`, `scripts/build_seed.mjs`, `supabase/migrations/0001_schema.sql` (to see how the seed is consumed).
Method: Node scripts (kept outside the repo, in /tmp/audit) that parse each source and compare it item by item with the seed. `node scripts/build_seed.mjs data/seed/reference_extract.json /tmp/x.json` rebuilds a file that is byte-identical to the committed `seed.json`.

## Summary verdict

**Pass with major fixes. No blockers.** All item lists are complete and spelled exactly as in the package:

- 8 big banks, 14 banks, 7 payday loans, 35 Smash 'n' Grabs, 39 gang operations and 87 stick ups match `PROMPT.txt` name for name and in order.
- All 39 gang operations match on gang, location text and the 17 codes.
- 34 watches, 16 package cars (merged into 47 vehicles), 55 trophies (26 completed, platinum in its own grade), 18 card sets and 123 secrets are present.
- Every one of the 17 named secrets is present with a location and at least one step.
- All 8 SPEC §9 baseline counters are stored correctly. The two baseline conflicts (Bank Jobs 15 vs 12, Smash 'n' Grabs 25 vs 23) are kept as intended.
- All 539 ids are unique, and every objective has exactly one baseline status.

The problems are in how items link together and in how evidence is labelled, not in missing data:

- Bank Jobs cannot add up to 22 in the database view.
- 3 inferred bank statuses are labelled as screenshot evidence.
- Watches are linked to the old tracker by list order, and the order differs.
- The user's watch counter (10/34) was dropped.
- Unknown "required" values were stored as 0.
- Cards are not linked to their sets.
- Map markers are not linked to objectives, and one "?" marker was turned into "not done".

| Severity | Count |
|---|---|
| Blocker | 0 |
| Major | 8 |
| Minor | 17 |

## Section counts (PROMPT.txt vs seed)

| Section | PROMPT | Seed | Status split in seed | Matches PROMPT |
|---|---|---|---|---|
| Big Bank Jobs | 8 | 8 | 3 remaining / 5 previously_hit | yes |
| Bank Jobs | 14 | 14 | 4 remaining / 10 previously_hit | yes |
| Payday Loans | 7 | 7 | 7 **completed** | names yes, status label differs (m1) |
| Smash 'n' Grabs | 35 | 35 | 10 remaining / 25 previously_hit | yes |
| Gang Operations | 39 | 39 | 37 unknown / 2 previously_hit | yes (gang, location, code all match) |
| Stick Ups | 87 | 87 | 87 unknown | yes (md file == PROMPT) |
| Randy's Cars | (0/22) | 22 | 22 remaining (derived from 0/22) | ok |
| Trophies | 26/55 | 55 | 26 completed / 29 remaining (1 platinum) | ok |
| Watches | 34 | 34 | 34 unknown | ok (see M3, M4) |
| Hidden vehicles | 16 md + 40 ref | 47 (9 merged) | 47 unknown | ok (see m8) |
| Card sets | 18 | 18 | 18 remaining | ok (sizes sum 480) |
| Cards | top 50 | 50 | 3 completed / 47 unknown | ok |
| Secrets | 17 named + more | 123 | 5 completed / 3 remaining / 115 unknown | all 17 present |

The codes asked about are parsed correctly:

- Watches: #3 = 1819, #9 = 731997, #10 = 0300 (leading zero kept), #24 = 955214, #26 = 1965, #28 = 1122, #30 = 9256.
- Cars: `veh.vanessas-pink-growler` = 92665, `veh.hauners-ridgway` = 085355.
- The watch codes agree with the gang operation codes for the same places (Watson Bay Safehouse 1819, Kingpin 0300, Casa Guardia 1965, Saber Facility 1122, Leonida Carrier 9256).

---

## Major findings

### M1. Bank Jobs category cannot reach 22: the big banks are only in `cat.vaults`
- **Evidence:** every `rob.bigbank.*` has `category_id: 'cat.vaults'`. `cat.bank_jobs` has 14 objectives, but `required` is 22 and `total_known` is 22.
- **Effect:** `v_category_summary` (schema line ~352) counts by `o.category_id`. It shows items_listed 14 and items_done 10, while the game counter is 15/22. SPEC §9 says Bank Jobs 15/22 covers small and big banks.
- **Why it was missed:** the build check `bank jobs hit (15 incl. big)` adds the two subtypes by hand, so it passes.
- **Fix:** let one objective count toward more than one category (for example an `objective_categories` link table), so that big banks count for both `cat.bank_jobs` and `cat.vaults`. The quick alternative is a view rule for that one case.

### M2. Three bank statuses are inferences but are labelled `user_screenshot`
- **Ids:** `rob.bank.gibson-brothers-bank`, `rob.bank.fleeca-ocean-beach`, `rob.bank.shorefront-ambrosia`.
- **Evidence:**
  - The reference note says "Previously Hit (استنتاج: قسم الباقي في لعبتك 4 فقط)", meaning it was inferred because only 4 are left in the game.
  - `ref.NOTE['Bank Jobs']` says "3 منها من دليل على النت (ما ظهرت في صورتك)": 3 of them come from a web guide and did not appear in the user's screenshot.
  - The seed stores `evidence: 'user_screenshot'`. The inference is only mentioned inside evidence_note, and the objective confidence was lowered to `single_source`.
- **Assessment:** the conclusion is logically sound (4 green in the screenshot plus 15 hit in total), but it was not observed.
- **Fix:** set `evidence: 'derived'` for these 3 and keep the note.

### M3. Watches are linked to the old tracker (`wt1..wt34`) by list order, and the orders differ
The build assumes the md order matches the reference order. It does not:

| legacy | Reference (old tracker) name | Seed object it is attached to |
|---|---|---|
| wt11 | Ambassador Sprunk · Jason | `watch.11-bandg-ark-royal-ashore-rose-gold-and-black` (wrong) |
| wt12 | Haute Grandeur Blue · Jason | `watch.12-crowex-ambassador-sprunk-white-gold-and-green` (wrong) |
| wt13 | Ashore Pink & Black · Lucia | `watch.13-novak-laurent-haute-grandeur-platinum-and-lacquered-blue` (wrong) |
| wt4 | Octane Elite (Bobby Ambrose) · **Jason** | `watch.04-...` md says **Lucia** (conflict) |
| wt33 | Argonaut **Platinum Diamond** · Lucia | `watch.33-novak-laurent-argonaut-platinum-and-sapphire` (name conflict) |

- **Related evidence:**
  - md #33 has the same name as md #18 ("Novak Laurent Argonaut (Platinum & Sapphire)"), which suggests #33 is a typo in the md file.
  - The md header says "18 لـ Jason و16 لـ Lucia" (18 Jason, 16 Lucia), but the list has 17 and 17. If wt4 is Jason as the reference says, the split becomes 18/16, which points to an error in md #4.
- **Effect today:** none on status, because every wt `h` is 0. Any import of previous-tracker state keyed by legacy_id would tick the wrong watch.
- **Fix:**
  - Match watches by model and colour, not by order (wt11 to md #12, wt12 to md #13, wt13 to md #11).
  - Record the wt4 character conflict and the wt33 name conflict (as `baseline_conflicts`-style rows or `extra.conflict`).
  - Set `is_duplicate_of`/`extra.possible_typo` on watch.33.

### M4. The user's watch counter 10/34 was dropped
- **Evidence:** `01_watches_34.md` line 2 says "اللعبة تقول عندي 10 من 34" ("the game says I have 10 of 34"). `cat.watches` has no row in `baseline_category_progress`. It is one of the 4 categories with no baseline.
- **Fix:** add `{category_id:'cat.watches', value:10, evidence:'user_baseline', evidence_note:'01_watches_34.md header'}`.
- **Caveat:** if the lead thinks this "10" is really Discovered Styles 10/70, record it as a conflict instead of dropping it.
- **Also dropped:** "10 تفتح تقديم الوقت، 20 تفتح إيقافه" (watch milestones: 10 unlock time skip, 20 unlock time stop). See m16.

### M5. Unknown `required` stored as 0
- **Evidence:** `EXTRA_CATS` maps a null `required` to 0 (`required: required ?? 0`). This affects `cat.hidden_vehicles`, `cat.secrets` and `cat.collectible_cards`, all of which have `required: 0`. The cause is that the schema declares `required numeric not null`.
- **Effect:** this breaks "unknown stays unknown". The UI could show 0/0, 100%, or divide by zero.
- **Fix:** make `completion_categories.required` nullable (and `total_known` already is), then emit null.
- **Related:** `counts_for_100: false` is asserted for watches, hidden vehicles, Randy's cars, secrets and cards, but this is not established (see m12).

### M6. Card-set personal counts carry evidence that is too strong
- **Evidence:**
  - The script comment says IMG_1915 confirms only Narcos 5/24 and Club de Fútbol 1/30.
  - `cardset.liberty-city-penetrators` (2/24) is also stored as `evidence: 'user_video'`.
  - The 15 sets with h = 0 store `extra.cards_found: 0` with `user_previous_tracker` and the note "Cards found 0/24". A 0 in the old tracker is the unticked default, not an observed count.
- **What is valid:** status `remaining` for all 18 sets follows from video counter "Collectible Card Sets Found 0/15".
- **Fix:**
  - Penetrators: use evidence `user_previous_tracker`, unless someone confirms it from IMG_1915.
  - The 15 zero sets: status `remaining` with evidence `derived` (from 0/15), and `cards_found: null`.

### M7. Cards are not linked to their sets
- **Evidence:** `detail.collection` on the 50 `card.*` items uses short names: "Narcos", "LC Penetrators", "VC Club", "LS Corkers", "ED Comics", "Ratface", and so on. 14 of the 18 values match no `cardset.*` name; only America's Next Top Hooker, Right Wing, Backyard Wrestling and Delights Dancers match.
- **Root cause:** `setIdByShort` is built in the script but never used.
- **Fix:** map each short name to its set id and store `detail.set_id` (or `extra.set_id`).

### M8. Map markers are unlinked, and one "?" marker became "not done"
- **Evidence:**
  - All 87 `map_locations` have `objective_id: null`.
  - The OPS 7th field is a marker state (0 = not done, 1 = done, 2 = "?"). It is dropped: `map.gangmarker.op21` (Butterfly Gang · Watson Bay 1) has state 2, and `D.op21` says "عليها ؟" (it has a ? on it). The seed stores `observed_done: false`.
  - The 71 unused `D` entries (`op0..op24`, `jb_*`) are exactly the marker how-to texts, and all of them are dropped.
- **Value lost:**
  - 17 of the 25 gang markers are done on the user's own map, against a counter of 19/39.
  - Robbery markers: 5 of 8 big banks done (matches Vaults 5/8) and 7 of 7 payday done.
  - This is the only per-location gang evidence available.
- **Fix:**
  - Store `observed_done: null` (or a `marker_state` field) for state 2.
  - Carry the `D` text into `map_locations.extra`.
  - Add `objective_id` where a marker can be matched without guessing. For example, the 5 done big-bank markers are in VCIA, Vice Beach and Vice City, consistent with Fleeca-VCIA, Fleeca-Downtown, Lombank/ShoreFront-Ocean Beach. Leave a marker null where the match is ambiguous.
  - Do not change any objective status from markers without a review.

---

## Minor findings

**m1. Payday Loans use status `completed`, while PROMPT says "خلصان (Previously Hit)".** Ids: all 7 `rob.payday.*`. The `completed` value is defensible from the video's "Payday Loan Jobs Fully Completed 7/7", but the evidence says `user_screenshot` with the note "Payday Loans 7/7", and that counter comes from the video and SPEC. Fix: either use `previously_hit` (white in the list), or keep `completed` and label it `user_video`.

**m2. The baseline conflict notes are misleading.** Both conflict rows use the same note, citing "Fleeca - Ocean Beach: vault not taken". But `rob.bigbank.fleeca-ocean-beach` is green (remaining), so it is not among the 15 hit and does not explain 15 vs 12. The example is also irrelevant to the Smash 'n' Grabs conflict. Fix: write a separate neutral note for each conflict.

**m3. The duplicate big bank is handled correctly, but the vault count depends on it.** `rob.bigbank.lombank-ocean-beach-2` has `is_duplicate_of: rob.bigbank.lombank-ocean-beach` and is the only id with a collision suffix. Both entries are previously_hit, so "Vaults 5/8" counts this pair as 2. If the duplicate is an input error, the distinct big banks hit drop to 4. This is kept per SPEC §10 and should be left as is, but flagged in the UI. The same names also appear in both the big-bank and bank lists (Fleeca, Lombank and ShoreFront at Ocean Beach). The ids stay distinct thanks to the prefixes, but the UI must show the section.

**m4. Robberies and stick ups have placeholder locations.**
- `location_text` is a menu path ("خريطة اللعبة ← Robberies ← Big Bank Jobs", meaning game map → Robberies → Big Bank Jobs) for all 64 robberies.
- It is "خريطة اللعبة (الأسماء من دليل على النت)" (game map, names from a web guide) for all 87 stick ups.
- `region` is null for all 35 Smash 'n' Grabs and for `rob.bank.druthers-state-bank`, `rob.bank.gibson-brothers-bank`, `rob.payday.payline-loans-247` and `rob.payday.cash-flow`.
- Fix: put the placeholder into `how_to_start` and set `location_text: null`, so missing locations are visible.

**m5. Stick-up regions are coarse and sometimes contradict the name.** They are the md section headings. Examples:
- `stick.247-belville` → Ambrosia, but `stick.alpha-convenience-store-belville` → Waning Sands.
- `stick.xero-food-mart-grassrivers-1` → Capri, but `-grassrivers-2` → Watson Bay.
- `stick.xero-food-mart-buckskin-swamp-1` → Vice City.

Fix: mark `region` as unverified, or move it to `extra.guide_section`.

**m6. Secrets.** All 17 named secrets are present, with location and steps. Weak spots:
- Ghost Ship and Cursed Knife are one objective (`secret.ghost-ship-cursed-knife`), but SPEC §14 lists them separately.
- `secret.free-private-jet` has location "مهمات Andy" (Andy's missions), which is not a place.
- `secret.thrax-andrew-node` says "Vice Beach", while `veh.thrax-andrew-node` says "Sabal Circle, Starfish Island".
- These have a single vague step: `secret.scarface`, `secret.exploding-whale`, `secret.kalaga-reservoir`, `secret.sea-monsters-leviathan-sos` ("غوص وجزيرة SOS", i.e. diving plus "SOS island").
- 18 secrets have no location: `ufo-1-abduction`, `ufo-2-the-dream`, `ufo-3-the-facility`, `bring-out-the-chimp`, `tornado-mission-freddie`, and the 13 `r_*` references (`dexters-apartment` … `edge-of-the-map`).
- 69 of 123 have no steps: 34 in "أماكن ومخابئ" (places and hideouts), 14 in "لقطات ومراجع" (scenes and references), 13 references, 5 done and 3 in "cars and weapons". The source has none of this data, so nothing was lost in the build.
- `secret.max-payne-grave-unconfirmed` keeps "(Unconfirmed)" in its name and id. Cars strip that marker.

**m7. Possible duplicates across kinds** (none flagged in the seed). Add `extra.possible_duplicate_of` or `related_ids`:
- `veh.thrax-andrew-node` ↔ `secret.thrax-andrew-node` (↔ maybe `randy.truffade-thrax`)
- `veh.green-penumbra-paul-walker` ↔ `secret.fast-and-furious-penumbra` (both a Vespucci Island villa)
- `veh.banshee-showroom-smash` ↔ `randy.bravado-banshee` (showroom, "exit through the glass")
- `veh.police-garage-infernus` ↔ `randy.pegassi-infernus` (Crosstown Police parking)
- `veh.mamba-gt-dale` ↔ `randy.declasse-64-mamba-gt` (needs checking)
- `veh.bonnie-and-clyde-car-and-gun` ↔ `secret.bonnie-and-clyde-pistol-case`
- `secret.capsized-yacht` (safe 731997) ↔ `watch.09-…-steel-blue` (same safe)
- `secret.domestobot` ↔ `watch.29-crowex-submerge-yellow-gold-and-green`
- `secret.presidents-bunker` (hatch 085355) ↔ `veh.hauners-ridgway` (same hatch code)
- `secret.mermaid-humanatee` ↔ `secret.sisters-of-the-sea` (both at the Oceanarium)

**m8. Car merge mapping.**
- All 9 `MD_MATCH` entries are sound: 1→cr1 Penumbra, 3→cr5 Growler, 4→cr2 Youga, 5→ghostcar, 6→cr3, 7→cr4, 9→cr13, 10→cr14, 15→cr19. For 5→ghostcar the names differ ("Ghostbusters Car" vs "Ghosts Exposed Parkland"), but the reference steps say to take the car from Ghosts Exposed Parkland in Capri, which is consistent.
- Both `MD_MAYBE` entries are very likely the same car: `veh.driveshaft-gauntlet-dom` ↔ `veh.doms-charger` (both behind a house in Grayson), and `veh.drifter-elegy` ↔ `veh.skyline` (both Gellhorn Raceway). Keeping them separate with `possible_duplicate_of` is correct until verified.
- No wrong merges were found.
- However, a merge raises `unverified` to `single_source` for `veh.firebug-dominator`, `veh.thrax-andrew-node` and `veh.vanessas-pink-growler`. The md source itself says "تأكد منها" (verify it), so this is two unverified sources, not a confirmation. Suggest keeping `unverified`.
- `veh.hauners-ridgway` has Arabic in `name_en`: "Hauners Ridgway (مدرعة)" (armoured). Move "(مدرعة)" to `name_ar` or `extra`.

**m9. Codes missed by `codeOf`.**
- `secret.brainwashing` has "كود الباب 090607" (door code) in its steps, but `code` is null because the regex does not cover "كود الباب".
- `secret.presidents-bunker` has 3 codes (010317, safe 2975, hatch 085355); only the first is stored.
- `secret.capsized-yacht` has an alternative code 4242 that is only in the text.

Fix: add `الباب` to the regex, and store all codes in `extra.codes[]`.

**m10. Card-set names follow the old tracker, not the package md.**

| Seed | md |
|---|---|
| `Ed Comics Universe` | `ED Comics Universe` |
| `Right Wing` | `Right Wing: America's Hero` |
| `Vice City Club De Fútbol` | `Vice City Club de Futbol` |

Pick the in-game spelling, using the IMG_1915 frames if possible.

**m11. Card totals.** The set sizes sum to **480**: 24×10 (America's Next Top Hooker, Penetrators, Swingers, Wrath, Corkers, Panic, Pounders, Flamingos, Manatees, Narcos) + 36×5 (ED Comics, Jack of Hearts, Ratface, Nine1Nine, Right Wing) + 30 (Club de Fútbol) + 18 (Delights) + 12 (Backyard Wrestling). This matches SPEC §17 (480); the md says ~484. Cards found: 8 (Narcos 5, Penetrators 2, Club 1). No category baseline stores 8, which is fine given M6. The 50 `card.*` items are the "50 most valuable" cards, not all cards, but `cat.collectible_cards` does not say so. Add a note.

**m12. `counts_for_100: false` is a guess** for the extra categories (`cat.watches`, `cat.randy_cars`, `cat.hidden_vehicles`, `cat.secrets`, `cat.collectible_cards`). Use null where it is unknown, which needs a nullable column. Trophies `false` is correct, since platinum and 100% are separate.

**m13. Secrets in "تكملتها" (started) are stored as `remaining`.** Ids: `secret.sisters-of-the-sea`, `secret.twin-flames`, `secret.dodo-rise`. The "started" state survives only in evidence_note. This is acceptable within the status enum; consider `extra.started: true`.

**m14. ID stability.**
- Ids are derived from display names, so a spelling fix changes the id.
- Watch ids embed the md ordinal (`watch.03-…`), which ties them to that file's order. This is risky given M3.
- The only collision suffix is `rob.bigbank.lombank-ocean-beach-2` (a true duplicate). Stick-up `-1`/`-2` endings come from the names (Balsero 1/2, Buckskin Swamp 1/2, Grassrivers 1/2), not from collisions.
- Same slug in different kinds: thrax (secret and vehicle), and fleeca/lombank/shorefront-ocean-beach (bigbank and bank). These are unique only through the prefixes, which is fine.
- `&` becomes `and` (`bandg-…`). This is stable but looks odd.
- Recommendation: freeze ids once published, and never regenerate them from renamed names.

**m15. Source names have the wrong path.** `sources` names say `data/01_watches_34.md` and similar, but the files are in `data/package/`. Cosmetic.

**m16. Small items dropped from the reference.**
- Tips in the 100% tab: smash "انهب خزنة الخلف" (loot the back safe), stunts "ابدأ بالمرور تحت الجسور" (start by passing under bridges), vault "تُدمج مع البنوك الكبيرة" (merged with the big banks).
- The watch milestone note (10 unlock time skip, 20 unlock time stop).
- `EN.fenced` is unused, which is fine because the four fencing categories come from the video.
- SPEC §10 "Towable ATMs" has no category.
- All 100% tab counters equal the VIDEO values, except Bank Jobs and Smash 'n' Grabs, which are the known conflicts.

**m17. Trophies are fine.** There are 55, with 26 `completed` (`user_previous_tracker`) and 29 `remaining` (`derived`). The derivation is valid because 26 ticked equals the counter of 26. Platinum `trophy.vice-got-a-price` has grade `platinum` and is remaining. The only nit: platinum has `counts_for_platinum: true` on itself. Bronze, silver and gold grades are null, which is correct because they are unknown.

---

## Status-evidence check (rule 7)

| status / evidence | n | Assessment |
|---|---|---|
| remaining / user_screenshot | 17 | ok (green in the list) |
| previously_hit / user_screenshot | 40 | ok, except 3 bank jobs that should be derived (M2) |
| completed / user_screenshot | 7 | payday: label (m1) |
| previously_hit / user_video | 2 | `gang.irons-building-supply`, `gang.la-perle-trap-house`: ok (PROMPT agrees) |
| remaining / derived | 51 | 22 Randy (0/22) and 29 trophies (26/55 fully identified): valid |
| completed / user_previous_tracker | 34 | 26 trophies, 5 secrets ("سويتها", done), 3 cards: ok |
| remaining / user_previous_tracker | 18 | 3 started secrets (m13) and 15 zero card sets: should be derived (M6) |
| remaining / user_video | 3 | Narcos and Club ok; Penetrators not confirmed by video (M6) |
| unknown / * | 367 | ok |

No status was invented outright. Gang ops (37), stick ups (87), watches, vehicles and unticked secrets are correctly `unknown`.

## Suggested fix order
1. M1 (category linkage), M5 (nullable required), M3 (watch legacy mapping by name).
2. M2 and M6 (evidence labels), M4 (watch counter).
3. M7 (card → set link), M8 (marker state and links).
4. Minor items as convenient.
