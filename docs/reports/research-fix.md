# research.md fix round: corrections applied

Date: 2026-12-15. Edited in place: docs/reports/research.md. Source of corrections: docs/reports/supervisor-research.md.

| # | Before | After |
|---|---|---|
| 1 | "That is exactly the 4 missing" | "4 candidates that would make 91. 91 is inferred (87 + 4); no source lists all 91." Hank's and Righto regions noted as from allthings.how only (meowdb lists them without a region). Same wording added to seed proposal 2. |
| 2 | Frank's Waffles: Tequesta, single_source, proposed as a seed objective | Region marked disputed (Tequesta per allthings.how vs Vice-Dale County per gtaboss, which files it under "Cafes & Takeout" and does not call it robbable). Not on meowdb. Marked unproven / single_source (unconfirmed). Seed proposal: add only as unconfirmed or hold back. Added note that `secret.the-final-flush` already uses the unconfirmed "Frank's Waffles (Tequesta)". libertycity.net marked unverified. |
| 3 | Lombank Ocean Beach: duplicate name "legitimate", "No source names them separately: unverified" | cross_checked with 2 sources (FinalBoss, PowerPyx; vaults #19 and #21, payouts $135k-$205k and $75k-$135k). Seed row `rob.bigbank.lombank-ocean-beach-2` should not be flagged `is_duplicate_of`. Third Lombank (small bank #10) in Ocean Beach noted; rows must be distinguished by subtype and id, not name. PowerPyx URL added. |
| 4 | "PSNAWP and PlayStation-Stars docs both describe their access as unofficial/reverse-engineered" | Only PSNAWP says "unofficial and reverse-engineered API wrapper". PlayStation-Stars says only that it is not affiliated with Sony. |
| 5 | "psn-api ... maintained" | "Maintenance status unverified: README gives no date, no release date found." |
| 6 | "purchases and account settings included, per PlayStation-Stars" | Replaced with what the page lists: trophies, PlayStation Stars membership, purchase and entitlement history, possibly real name and date of birth. |
| 7 | gtamap.io: "Tiles/landmarks CC BY 4.0; some data Open GTA 6 Map CC BY 4.0"; takeaway "CC BY 4.0 parts allow reuse" | CC BY 4.0 limited to three named assets (GTADB.ORG tiles, GTADB.ORG landmarks, Open GTA 6 Map data). GTAVIMap data has no stated license. LeonidaPedia imagery credited "(c) Rockstar Games". No embed terms published; attribution required for any CC reuse; /disclaimer/ not read. Takeaway reworded accordingly. |
| 8 | gta.wiki/w/Hanks_Waffles listed among sources for the stick-up list | URL removed from the sources; note added that it confirms only existence and location in Port Gellhorn, not "Stick Up". Replaced by the gtaboss Frank's Waffles URL. |
| 9 | Unverified items presented without a flag | Marked unverified / not re-checked: Gameleap and OfZenAndComputing details and the "Let's Go Bowling" / "Bad Luck, I Guess" triggers; metaforge Hank's Waffles listing; gang breakdown (the 39 total stays cross_checked); small-bank name match detail; gta6.city, gtabase, thegta6map, gtaboss map rows. |
| 10 | Trophy confidence "3 sources agree" | Reworded to what was re-verified (meowdb, ggrecon citing GTABase); second Gold confirmed by meowdb only; censored "T**s" name unverifiable raw. meowdb and ggrecon URLs added. |
| 11 | Stick-up total "cross_checked with the video" | Clarified: effectively 1 web source (FinalBoss) plus the video. |
| 12 | NPSSO lifetime "unverified" only; ToS note "plausibly cover it" | Added: new npsso expires the previous one (PSNAWP); sign-out of all devices can invalidate it (PlayStation-Stars). ToS section numbers confirmed; §10.7 is scoped to "Content", so applying it to trophy reading is interpretation. Removed "consistent with community knowledge" for the 2-month refresh token (single_source only). |
| 13 | (absent) | New section 6 "PSN risk text for users": Arabic, 5 numbered points, consistent with SPEC.md section 3 amendment, with ToS basis (§3.3, §10.3, §10.6, §10.7 scoped to "Content") in English notes. |

## Open point for the lead

Section 4's recommendation (local-first, never stored server-side) is stricter than SPEC.md section 3, which stores the token encrypted server-side. Section 6 follows SPEC.md. If the stricter option is chosen, point 4 of the user text must change.

## Not done

No web re-checks were needed; no network calls were made. Seed not edited.
