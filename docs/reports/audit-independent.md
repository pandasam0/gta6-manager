# Independent data audit (second opinion), seed.json at commit 8d4685d

Auditor: independent. Did not read docs/reports/* of earlier audits. Scripts in /tmp/audit (python3 -I, node). Ground truth: SPEC.md, data/package/PROMPT.txt and 01..04 md files. The 3 game videos and photos are not in the repo, so every `user_video` / `user_screenshot` evidence label could only be checked against PROMPT.txt and reference/index.html, not against the media.

## Verdict: PASS WITH ISSUES

No fake data, no invented personal progress, no unknown item counted as done, no broken references or corruption was found. Every robbery, gang, stick-up, watch and hidden-car name, status, location and code from the package is present and correct. The issues are completeness gaps and labelling or wording defects (0 High, 6 Medium, 8 Low). None blocks use of the seed. Items M1 to M4 should be fixed or explicitly documented before it is called complete.

## 1. Robberies, gangs, stick-ups vs PROMPT.txt

PROMPT parsed per section and compared to the seed by name multiset, status and (for gang ops) location, gang and code.

| Section | PROMPT | Seed | Missing | Extra | Status diffs |
|---|---|---|---|---|---|
| Big Bank | 8 (3 Rem / 5 PH) | 8 (3 / 5) | 0 | 0 | 0 |
| Bank Jobs | 14 (4 / 10) | 14 (4 / 10) | 0 | 0 | 0 |
| Payday | 7 (0 / 7) | 7 (0 / 7) | 0 | 0 | 0 |
| Smash 'n' Grabs | 35 (10 / 25) | 35 (10 / 25) | 0 | 0 | 0 |
| Gang Ops | 39 (2 PH / 37 unknown) | 39 (2 / 37) | 0 | 0 | 0 |
| Stick Ups | 87 (87 unknown) | 91 (91 unknown) | 0 | 4 (see M5) | 0 |

- Spelling is byte-identical for all 87 stick-up names, and the 87 regions match 04_stickups_87.md exactly.
- Gang ops: location text, gang and code match PROMPT for all 39. This includes the leading-zero code 0300.
- Mapping is Green = remaining and White = previously_hit, with no inversion.
- Duplicates are kept. "Lombank - Ocean Beach" appears twice in Big Bank and once in Bank Jobs. Fleeca and ShoreFront Ocean Beach appear in both lists. All have distinct ids, and none has `is_duplicate_of` set.

### Baseline counters (SPEC §9), computed from item statuses

| Counter | SPEC | Derived from items | Verdict |
|---|---|---|---|
| Bank Jobs (14 small + 8 big) | 15/22 | 10 + 5 = 15 PH of 22 | OK, but 3 small banks are `derived` (M6) |
| Vaults | 5/8 | 5 big-bank PH of 8 | OK |
| Payday | 7/7 | 7 | OK |
| Smash 'n' Grabs | 25/34 | 25 PH of 35 names, 34 required | OK |
| Randy's Cars | 0/22 | 22 remaining, 0 done | OK (derived from the 0 counter) |
| Trophies | 26/55 | 26 completed, 29 remaining | OK. The 26 match the reference `h` flags exactly (26/26, 0 mismatches). |
| Gang Ops | 19/39 | only 2 PH are knowable | Cannot be derived; 37 are unknown and not counted. The category value 19 is stored from the baseline. |
| Stick Ups | 11/50 | 0 knowable | Cannot be derived; 91 unknown and not counted. The category value 11 is stored from the baseline. |

- The `baseline_category_progress` values for all 42 rows were compared with reference/index.html `C(id,name,h,t)`. For the 30 categories present there, 0 value or required-count differences were found.
- The remaining 12 cannot be checked in the repo. These are cat.total 74.9, cat.story 100, the 3 stats (27, 20, 3) and the 4 fenced amounts (the three video-sourced $ values are consistent with the reference "fenced 4/4").
- Conflicts kept (3): Bank 15 vs 12 (Previously Hit vs Fully Completed), Smash 25 vs 23, and Watches 10/34 vs Styles 10/70. Both values are kept in each.

## 2. SPEC rules

- **No invented progress.** The 544 baseline rows carry these statuses and evidence kinds:

| Status | Evidence | Rows |
|---|---|---|
| unknown | user_previous_tracker | 203 |
| unknown | user_baseline | 169 |
| completed | user_previous_tracker | 34 (26 trophies, 5 secrets, 3 cards) |
| previously_hit | user_screenshot | 44 |
| previously_hit | user_video | 2 |
| previously_hit | derived | 3 |
| remaining | derived | 51 (22 Randy, 29 trophies) |
| remaining | user_screenshot | 17 |
| remaining | user_video | 17 |
| remaining | user_previous_tracker | 4 |

  - Every one of the 34 `completed` rows was cross-checked against the reference `h` flags: trophies 26/26, secrets 5/5 (UFO 1-3, Chimp, Tornado), cards 3/3. There are no mismatches either way.
  - The 17 `remaining` card sets come from "0 sets found". The 4 `user_previous_tracker` remaining rows are 3 secrets marked "started" in the previous tracker (not completed) and 1 card set.
- **Unknown is never counted.** There are 372 unknown items (37 gang, 91 stick-up, 34 watch, 47 vehicle, 47 card, 116 secret) and none is turned into completed or remaining.
- **100% vs Platinum separated.** Only the 55 trophies have `counts_for_platinum=true`, and their `counts_for_100` is null. cat.trophies has `counts_for_100=false`. cat.total is not counted as an item.
- **Counts vs requirements are not mixed.**
  - Smash: 35 names, required 34, total_known 35.
  - Stick Ups: 91 items, required 50, total_known 91.
  - Bank: 14 small + 8 big = 22, big banks also mapped to cat.vaults (8) through `objective_categories`.
  - Card sets: 18 sets, required 15, set sizes sum to 480, which matches the 480 cards.
- **Duplicates and conflicts kept.** `is_duplicate_of` is all null (consistent with EXP_DUPLICATES=0). `possible_duplicate_of` (Dom's Charger, Skyline) is a soft flag, and both items are kept.

## 3. Watches (34) and hidden cars (16)

- **Watches.** All 34 match 01_watches_34.md on name, character, location and code. The checks were name, `character_req`, location substring and the code in the code field. Leading zeros are preserved ('0300' appears on watch 10, gang Kingpin Bowling and trophy Let's Go Bowling). The seed splits 17 Jason / 17 Lucia, which matches the md lines. The md header's "18 Jason / 16 Lucia" is wrong against its own lines, and the seed follows the lines.
  - Watch #33 duplicates the name of #18 ("Argonaut (Platinum & Sapphire)"), but with Lucia and a different location. It is kept and flagged as a possible typo, with `legacy_id` null.
  - Watches 4, 27 and 33 have no steps (L2).
- **Hidden cars.** All 16 package cars are present, 16/16 (9 via reference+package ids, 7 package-only). The original package name is preserved in `extra.alt_name` or `extra.alt_location` (alt_location verified for the 9 renamed ones).
  - Codes in the md (92665 Vanessa, 085355 Ridgway) are both present in the `code` field and the text.
  - The 5 SPEC-named starters are all present: Green Penumbra, Dom's Charger, Dom's Chevelle, Skyline and Love Fist Youga.
  - The seed holds 47 vehicles in total (31 extras from the previous tracker). All 47 are `unknown`.

## 4. Secrets (§14) and trophies

- All 17 SPEC §14 secrets are present with location text, and all have steps except Cursed Knife (L1). The entries are Ghost Ship, Cursed Knife, Bigfoot/Kirk, Tommy Vercetti Portal, Scarface, Evergreen Cabin (code 7304), Red Hulk/Kyle, Giant Crab, Killer Karen, By Invitation Only, Tootsie, Washington Beach Sniper Rifles, Exploding Whale, Free Private Jet, Kalaga Reservoir, Sea Monsters and Thrax.
- 124 secrets in total. Of the 124, 116 are `community_report` and 8 are `unverified`. The PROMPT time and place details were spot-checked: Ghost Ship after 10PM, Scarface after 12 noon, Killer Karen after midnight.
- Trophies: 55 in total, with grades platinum 1 / gold 2 / silver 6 / bronze 46, which matches exactly. The platinum is "Vice Got a Price!", and the groups are 12 story / 15 one_time / 20 grind / 7 side / 1 platinum.

## 5. Integrity

- **Ids.** 544 objectives, 45 categories, 31 sources and 87 map locations, all with 0 duplicate ids. Ids are lower-case slugs `kind.slug`, with `-2` for same-name entries.
- **Foreign keys.** 0 failures across: `category_id` (544), source ids including the object-form `{source_id, note}` (31 sources), `objective_categories` (552, no duplicate pairs and every primary category is present), `is_duplicate_of`, `possible_duplicate_of`, the map_locations source and objective ids, and the baseline tables.
- **Counts by kind.** secret 124, stick_up 91, trophy 55, card 50, vehicle 47, gang 39, smash 35, watch 34, randy 22, card_set 18, bank 14, big_bank 8, payday 7. `seed.sql` regenerated from seed.json with scripts/seed_to_sql.mjs is byte-identical to the committed supabase/seed.sql. Row counts: robberies 155, vehicles 69, collectibles 68, objective_sources 1062.
- **Text corruption.** 0 U+FFFD, 0 mojibake patterns, 0 C0/C1 control characters, 0 non-NFC strings. There is 1 stray bidi mark (L3) and 1 "???" (L4).
- **Steps belonging to another item.** A random sample of 40 items across all kinds, plus an automated cross-name scan (secret, vehicle, watch, trophy, gang, randy), found 0 misattributed steps. The three cross-mentions are legitimate chain references: Bring Out the Chimp mentions Sisters of the Sea and Twin Flames, and Burg Underwater Labs mentions Evergreen Cabin. Watch legacy mapping (md #11, #12 and #13 reordered against the previous tracker) was checked against `reference_location`, with 0 mistakes.
- **Map layer.** 87 markers, all `refmap_pct` and all within 0-100, with only 1 linked to an objective.

## 6. Findings

### Medium

- **M1. Trophy metadata missing (SPEC §19).** All 55 trophies have only `grade` and `group_name`. There is no description, no unlock condition, no `missable`, no `requires_online` and no `psn_trophy_id`. The 12 story trophies and the platinum have 0 steps (13 in total). Not fake, but incomplete. Fix: add the fields from the cited web sources (`web.powerpyx`, `web.gameleap`, `web.ofzen`) or mark them as "not collected".
- **M2. Robbery locations and map links missing (SPEC §10, §13).** The 35 Smash 'n' Grabs have no region or location (only the list path), 2 of 14 Bank Jobs and 2 of 7 Payday have no region, and there is no map-link field anywhere in the seed. The "steps" for 64 robberies are generic templates ("اختر ... من القائمة") and for PH items are just "Previously Hit". Fix: add per-store locations from the sources, or record the gap explicitly.
- **M3. Cards incomplete.** Only the top-50 cards by value are seeded (e.g. cat.collectible_cards total_known 480). 430 cards are missing, though the 18 set sizes sum to 480, so the set counter is sound. Fix: import the full list or state that 50/480 is intentional.
- **M4. Dangling cross-references.** Steps point to a report that is not in the data. secret.tommy-vercetti-portal says "12 power stations in order (table in the report)", and secret.brainwashing says "long steps in the report". The actual 12-station order is absent, so this named SPEC §14 secret is incomplete. Fix: put the sequence in the steps.
- **M5. Stick-up candidates.** The 4 extras (Hank's Waffles, Righto Cash & Carry, Marbles - Key Lento, Frank's Waffles) are labelled `cross_checked` for 3 of them. Their web sources could not be fetched here (proxy 403), so this is unverifiable from the audit. Frank's Waffles is explicitly unconfirmed (only a cafe listing, with a region conflict), yet all four have `counts_for_100=true` and sit inside the 91 count. The cat.stick_ups note says both "91 = game counter" and "91 is inferred by arithmetic". Fix: set `counts_for_100` to null for Frank's Waffles, and make the note consistent (the package itself says the game counts 91).
- **M6. Inferred personal status on 3 banks.** Gibson Brothers Bank, Fleeca - Ocean Beach (small) and ShoreFront - Ambrosia are PH by inference ("only 4 remaining shown, with 15 hit"). PROMPT.txt lists them as plain Previously Hit. The seed correctly labels them `derived` and says so in the evidence note, so there is no violation. But the 15/22 Bank counter depends on these 3, and the UI should show them as inferred.

### Low

- **L1.** secret.cursed-knife has no steps of its own (they live on secret.ghost-ship-cursed-knife, which covers both). Same location, no `how_to_start`.
- **L2.** Watches 4, 27 and 33 and 7 package vehicles (DriveShaft Gauntlet, Drifter Elegy, Black Moth Kamacho, Brimstone Golfer, Martha's Vamos, Axanthic Transgressor, Hauners Ridgway) have an empty `how_to_start`. Location is present.
- **L3.** One stray U+200F (RLM) before "7304" in secret.manifest-canyon-monument (`how_to_start[1]`). It is probably deliberate bidi handling, but it is an invisible control character.
- **L4.** secret.backrooms step 2 ends with "???" (inherited from the previous tracker, an unknown item).
- **L5.** Internal report paths ("docs/reports/research.md", "supervisor-research.md") appear in 7 objectives' `extra` text (the two Big Bank Lombank entries, rob.smash.ayoka-jewelers and the 4 candidate stick-ups) plus category and source notes. These are internal references in data a user can see.
- **L6.** Display names differ from package spelling in places: "Ghostbusters Car" (package: "Ghosts Exposed Parkland"), "Vanessa's Pink Growler", "Thrax, Andrew Node", and card set casing ("Ed Comics Universe" vs "ED Comics Universe", "Club De Fútbol" vs "Club de Futbol"). The original is kept in `extra.alt_name` for the cars, but "Ghostbusters Car" is not an in-game name in the package.
- **L7.** The Lombank - Ocean Beach note says "two real branches, not a duplicate" on the strength of a FinalBoss page that could not be fetched here. SPEC says keep duplicates until verified. Both entries are kept, so there is no data loss, but the note overstates certainty.
- **L8.** The 25 `gang` map markers (KX / Mask / Hood / Rooster / S / Butterfly / Gator / M7 gang names) are not linked to the 39 operation names. 17 are `observed_done=true` against 19 on the counter and 2 known items, and they cannot be reconciled. They are unlinked, so they do not affect item progress. Likewise `observed_done` on robbery markers (e.g. 11 of 20 smash/jewel markers) is partial (20 of 35 stores).

## 7. "No fake data" check

No violation found. Every personal status traces to an evidence class (`user_screenshot`, `user_baseline`, `user_previous_tracker`, `user_video`, `derived`), and the only inferred ones (3 banks, 22 Randy, 29 trophies) are labelled `derived`. The only items with unverifiable provenance are:

- the 12 video-only category values and the video-evidence rows above;
- the web-sourced candidates and `cross_checked` trophy rows, which were not fetchable here.

## 8. What I did not check

Media (photos, videos) and the live web sources; the front end (index.html) and database behaviour (psql installed but no DB run); whether the app counts markers or inferred rows correctly.
