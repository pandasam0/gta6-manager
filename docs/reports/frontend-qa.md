# Frontend + QA report: Phase 1 read-only data browser

Date: 2026-12-15 · Scope: `index.html`, `tests/e2e/phase1.mjs`, `package.json` (dev scripts only), `docs/screens/*.png`

## What was built
- **`index.html`**: one file, vanilla HTML/CSS/JS, `lang="ar" dir="rtl"`. It loads no external resources: no CDN, no web fonts, and the favicon is `data:`. The look is dark navy/purple with pink/orange accents. It is mobile-first at 390px and moves to 2–3 column grids at 720px and 1040px. Bottom navigation has 3 tabs, with hash routing (`#overview`, `#catalog`, `#sources`) so the back button works.
- **Data layer kept in one place**: `loadData()` fetches `data/seed/seed.json` (relative path), and `normalize()` builds the lookup maps. Phase 2 only needs to replace the body of `loadData()` with Supabase queries that return the same shape. If the data fails to load, the page shows an Arabic error card, for example when it is opened via `file://`.
- **Overview (نظرة عامة)**
  - Hero ring shows the 100% value from the game (74.9%) with its evidence, plus a colour legend for the four statuses.
  - A conflicts panel shows both values side by side with their evidence and the note: Bank Jobs **15 vs 12**, Smash 'n' Grabs 25 vs 23.
  - Counters are grouped by section (مهام القصة، الاستكشاف، الاكتشاف، الكؤوس، قوائم جانبية، إحصائيات الشخصيات). Each one shows value/required, a progress bar, an evidence label, the in-game total when it differs from the requirement (e.g. 35, 91), a "لا يُحتسب في 100%" tag, and a conflict tag with both values.
  - Units: `$` for usd, `%` for percent, en-US digits.
  - Categories that have objectives also show **مُدرجة / منجزة معروفة / متبقية / غير معروفة**, plus an "عرض العناصر" button that opens the catalog filtered to that category. The page computes no personal %. Example: Gang Ops shows the counter 19/39, and separately "listed 39, known done 2, unknown 37".
- **Catalog (الكتالوج)**
  - Banner: statuses shown are "آخر حالة مؤكدة", read-only, and «غير معروف» ≠ «متبقي».
  - Search covers name, location, region, code, steps and details.
  - 11 kind chips (with counts) and 5 status chips. Active category filters appear as a removable chip.
  - The list loads 40 items at a time with "عرض المزيد".
  - Each item is a `<details>` that works with the keyboard. When expanded it shows: last confirmed status + evidence, duplicate info, **كيف تروح**, **كيف تبدأ** (numbered steps), code, required character, details (gang/brand/collection…), confidence badge, and sources.
  - Duplicates get a «مكرر» badge, or «مكرر محتمل» when listed in `extra.possible_duplicate_of`.
- **Status colours** follow the game: متبقي/Remaining = **green**, سبق ضربه/Previously Hit = **white**, مكتمل/Completed = gold, غير معروف/Unknown = dashed grey outline.
- **Bidi handling**: English names sit in `<bdi dir="auto">`. Mixed Arabic/English paths are split on `←` and each segment is isolated, so "خريطة اللعبة ← Robberies ← Big Bank Jobs" keeps its order in RTL. Numbers are LTR-isolated, so "100%" no longer renders as "%100".
- **Sources (المصادر)**: totals (539 objectives, 45 counters, 23 sources) and the `generated_from` note. Sources are grouped by kind; each shows its notes, URL and how many records cite it.

## Test command
```
node tests/e2e/phase1.mjs        # or: npm run test:e2e
```
The script starts `python3 -m http.server` on a free port bound to 127.0.0.1 and stops it at the end; I confirmed no server process was left running. It runs Playwright Chromium at 390x844 (DSF 2) and 1280x800. It exits 1 if any check fails.

## Results (last run, all executed): 73/73 PASS
Key numbers, at both viewports: **console errors = 0**, **page errors = 0**, **duplicate ids = 0**, failed requests = 0, external network requests = 0. **Horizontal overflow at 390px**: `scrollWidth = 390` on overview, catalog, the expanded item, and sources.

Full output:
```
PASS  [390] html lang=ar dir=rtl  — {"lang":"ar","dir":"rtl"}
PASS  [390] Gang Operations counter 19/39  — 19 / 39
PASS  [390] Bank Jobs baseline counter 15/22  — 15 / 22
PASS  [390] Bank Jobs conflict shows 15 vs 12  — 15 vs 12
PASS  [390] Bank Jobs card shows both values  — قيمتان متعارضتان (الاثنتان محفوظتان):
PASS  [390] USD formatting  — $250,000 / $250,000
PASS  [390] percent formatting  — 100% / 100%
PASS  [390] Gang Ops item stats (listed 39 / unknown 37)  — مُدرجة 39 منجزة معروفة 2 (سبق ضربه) متبقية 0 غير معروفة 37 عرض العناصر
PASS  [390] every counter has an evidence label  — 40/40
PASS  [390] no horizontal overflow (overview)  — scrollWidth=390
PASS  [390] all 3 nav tabs work (3 rounds)
PASS  [390] no horizontal overflow (catalog)  — scrollWidth=390
PASS  [390] all 16 filter chips toggle and filter (3 rounds)  — 16 chips
PASS  [390] kind chip counts match result counts
PASS  [390] status filter counts match seed  — {"remaining":89,"previously_hit":42,"completed":41,"unknown":367}
PASS  [390] Remaining badge is green  — rgb(61, 220, 132)
PASS  [390] Previously Hit badge is white  — rgb(245, 245, 247)
PASS  [390] search "Fleeca" returns results  — 8 results
PASS  [390] expanded item shows steps (3), location, confidence, status evidence
PASS  [390] no horizontal overflow (expanded item)  — scrollWidth=390
PASS  [390] item collapses with keyboard
PASS  [390] search "Ghost Ship" returns the secret  — secret.ghost-ship-cursed-knife
PASS  [390] Ghost Ship steps render  — 3
PASS  [390] search by code 6769 and code renders  — 6769
PASS  [390] duplicate item marked  — 1 badge(s)
PASS  [390] empty search shows empty state
PASS  [390] "show more" button loads more (3 clicks)
PASS  [390] all 13 "عرض العناصر" buttons open filtered catalog
PASS  [390] clear-category chip works (3 clicks)
PASS  [390] sources listed (23)  — 23
PASS  [390] no horizontal overflow (sources)  — scrollWidth=390
PASS  [390] controls have accessible names and are focusable  — 0 issues
PASS  [390] nav tabs keyboard-focusable
PASS  [390] duplicate ids = 0  — 0
PASS  [390] console errors = 0  — 0
PASS  [390] page errors = 0  — 0
PASS  [390] failed requests = 0  — 0
PASS  [390] external network requests = 0  — 0
PASS  [1280] html lang=ar dir=rtl  — {"lang":"ar","dir":"rtl"}
PASS  [1280] Gang Operations counter 19/39  — 19 / 39
PASS  [1280] Bank Jobs baseline counter 15/22  — 15 / 22
PASS  [1280] Bank Jobs conflict shows 15 vs 12  — 15 vs 12
PASS  [1280] Bank Jobs card shows both values  — قيمتان متعارضتان (الاثنتان محفوظتان):
PASS  [1280] USD formatting  — $250,000 / $250,000
PASS  [1280] percent formatting  — 100% / 100%
PASS  [1280] Gang Ops item stats (listed 39 / unknown 37)  — مُدرجة 39 منجزة معروفة 2 (سبق ضربه) متبقية 0 غير معروفة 37 عرض العناصر
PASS  [1280] every counter has an evidence label  — 40/40
PASS  [1280] all 3 nav tabs work (3 rounds)
PASS  [1280] all 16 filter chips toggle and filter (3 rounds)  — 16 chips
PASS  [1280] kind chip counts match result counts
PASS  [1280] status filter counts match seed  — {"remaining":89,"previously_hit":42,"completed":41,"unknown":367}
PASS  [1280] Remaining badge is green  — rgb(61, 220, 132)
PASS  [1280] Previously Hit badge is white  — rgb(245, 245, 247)
PASS  [1280] search "Fleeca" returns results  — 8 results
PASS  [1280] expanded item shows steps (3), location, confidence, status evidence
PASS  [1280] item collapses with keyboard
PASS  [1280] search "Ghost Ship" returns the secret  — secret.ghost-ship-cursed-knife
PASS  [1280] Ghost Ship steps render  — 3
PASS  [1280] search by code 6769 and code renders  — 6769
PASS  [1280] duplicate item marked  — 1 badge(s)
PASS  [1280] empty search shows empty state
PASS  [1280] "show more" button loads more (3 clicks)
PASS  [1280] all 13 "عرض العناصر" buttons open filtered catalog
PASS  [1280] clear-category chip works (3 clicks)
PASS  [1280] sources listed (23)  — 23
PASS  [1280] controls have accessible names and are focusable  — 0 issues
PASS  [1280] nav tabs keyboard-focusable
PASS  [1280] duplicate ids = 0  — 0
PASS  [1280] console errors = 0  — 0
PASS  [1280] page errors = 0  — 0
PASS  [1280] failed requests = 0  — 0
PASS  [1280] external network requests = 0  — 0
PASS  [390] missing data shows error state, no page errors
73/73 checks passed
```
Notes on what the checks do:
- Every nav tab and every filter chip (16) is clicked 3 rounds. After each chip click the test checks `aria-pressed`, the result count, and that every visible row matches the status filter.
- The "show more" button and the clear-category chip are each clicked 3 times.
- All 13 "عرض العناصر" buttons are clicked and the filtered count must equal the "listed" number on the card.
- Status filter totals must match the seed: remaining 89, previously hit 42, completed 41, unknown 367.

## Screenshots (`docs/screens/`)
I opened and reviewed each one.
- `390-overview.png`, `390-overview-full.png` (full page), `390-catalog.png`, `390-catalog-expanded.png` (Fleeca - Tequesta expanded), `390-sources.png`: 390px, DSF 2
- `1280-overview.png`, `1280-catalog.png`, `1280-sources.png`: desktop, DSF 1

Visual fixes made after reviewing the screenshots:
- The brand "GTA VI" wrapped onto two lines.
- Chip counts were glued to their labels.
- "100%" rendered as "%100".
- Location arrows came out in the wrong order in RTL.
- The inline conflict text was scrambled by bidi; it is now a two-line list with Arabic evidence labels.
- Chips overflowed sideways on desktop; they now wrap.

## Known gaps / notes
- Read-only. Nothing is saved, and there is no Supabase, map view, login or sync. The 87 `map_locations` are counted but not shown.
- On mobile the chip rows scroll sideways and have no scroll hint. The full overview page is long, about 7,600 CSS px, because all 44 counters are shown expanded.
- The accessibility check is a heuristic: every button, input, summary and link has a name and is focusable. No axe or screen-reader audit was run. Evidence notes and source notes are shown in English as they appear in the seed; evidence *types* are translated.
- Data quirks shown as-is, not fixed:
  - `rob.bigbank.lombank-ocean-beach-2` (duplicate) has "Previously Hit" as its only step.
  - Trophies and the 5 `side` categories have no in-game 100% counter: required = 0, or they are outside the 100% screen.
  - Watches, Hidden Vehicles, Secrets and Collectible Cards show "لا يوجد عدّاد" because there is no baseline counter.
- Item details are filled in when an item is first opened (on the `toggle` event, which fires asynchronously). The tests wait for the content to appear.
