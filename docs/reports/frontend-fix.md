# Frontend fix round (supervisor defects 1-5)

Files changed: `index.html`, `tests/e2e/phase1.mjs`. `package.json` and `docs/screens/*` are unchanged (`git status` shows docs/screens clean after the run). Nothing was committed. `data/` was not edited.

## Defects

| # | Change in index.html | Test |
|---|---|---|
| 1 | New `safeUrl(u)`: must be a string, trimmed, match `^https?:\/\/` (case-insensitive), be at most 2000 chars, parse with `new URL()` and have protocol http/https. Only then is an `<a>` rendered, with the normalized `href`, `target="_blank"` and `rel="noopener noreferrer nofollow"`. Otherwise the raw text is shown as a plain `<span class="url-plain">` (or "ملف محلي" when there is no url). | Hostile seed: `javascript:`, mixed-case/whitespace/newline-prefixed `javascript:`, `data:text/html`, `vbscript:`, `http://`, a numeric url, a 5000-char url. Asserts no `javascript:`/`data:`/`vbscript:` href/src/srcdoc exists, exactly one anchor exists (the valid https one) with the right rel/target, unsafe urls appear as plain text. Also, on the real seed, every `a[href]` is http(s) with the required rel/target. |
| 2 | `loadData()` throws an Arabic error unless the seed is an object, `categories` and `objectives` are non-empty arrays, and their elements are objects. `normalize()` additionally coerces optional objective fields of wrong type (`how_to_start`, `sources` to arrays; `detail`, `extra` to objects), because the hostile seed crashed rendering (`how_to_start.filter is not a function`). | `{}`, `[]`, `null`, garbage JSON, empty `categories`, `objectives` of wrong type, missing `objectives`: each shows the error card with Arabic text, no page errors. |
| 3 | `boot()` is re-runnable. On failure: views cleared and hidden, nav hidden and tabs disabled, error card with an "إعادة المحاولة" button (`#retry-btn`) that calls `boot()` again. Listener wiring is guarded so retry does not double-bind. State shown as loading again on retry. | For each bad case: error card, retry visible, no tab usable, 0 visible views (also after force-clicking every tab through the DOM). 500 -> unroute -> click retry -> app loads, tabs enabled, catalog count = seed objective count, "show items" works, no page errors. Retry that fails again keeps the card; the next retry succeeds. |
| 4 | Label "منجزة معروفة" is now "منجزة أو Previously Hit"; the "(N مكتمل + M سبق ضربه)" breakdown is kept. | Gang Ops stats check asserts the new label is present and the old one absent. |
| 5 | n/a (test work) | `tests/e2e/phase1.mjs`: hostile seed generated in `os.tmpdir()` (`<script>`, `<img onerror>`, `<svg onload>`, iframe srcdoc payloads in every text field and ids, 28k-char strings, missing optional fields, empty arrays, wrong types, 1e308 numbers), served via `page.route` at 390 and 1280. Every item expanded, every chip/button clicked. Asserts `window.__pwn` unset (also after settling), no injected script/iframe/img/onerror elements, no dialogs, no console errors, no page errors, no overflow on all 3 views. Screenshots go to a temp dir unless `SAVE_SCREENS=1` (then docs/screens). |

### Extra robustness bugs found by the hostile seed (fixed)
- Display clip: `esc()` now clips strings over 2000 chars with an ellipsis. With 28k-char strings the browser took about 73 s to lay out the page (quadratic layout); now about 1 s.
- Overflow: `body{overflow-wrap:anywhere}`, `.tag` no longer `nowrap`, grids use `minmax(0,1fr)`, `.cat` `min-width:0`, `.cat-val` wraps (max 60%), the active-category chip wraps. Before the fix the real (new) seed already overflowed at 390px (scrollWidth 792) because a long evidence-note tag was `nowrap`; this is fixed and the overview is 390.

## Seed-dependent checks (now computed from data/seed/seed.json at runtime)
The seed changed under me (544 objectives; statuses 89 remaining / 49 previously_hit / 34 completed / 372 unknown at the time), so these hardcoded values were replaced:
- Gang Ops, Bank Jobs, USD, percent counters: from `baseline_category_progress` + category `required`/`unit`.
- Bank Jobs conflict values (15 vs 12): from `baseline_conflicts`.
- Gang Ops listed/unknown: counted from objectives + `baseline_objective_progress`.
- Status filter counts, "clear category" total (was 539), sources count (was 23), Ghost Ship step count (was 3), search by code (was 6769: first objective with a code).
- "Fleeca" search: previously required every result name to match; the new seed has an objective matching via another field (Christmas House), so it now requires at least as many name matches as the seed has and at least that many results.
- Duplicate marker: previously searched "Lombank - Ocean Beach" (no longer a duplicate); now uses the first seed objective with `is_duplicate_of`/`possible_duplicate_of`. If the seed has none, the check passes as "skipped by data" (current seed: none; the badge code path is therefore not exercised on the real seed).
Structural expectations (>= 15 chips, 3 tabs, 40-row page) are unchanged.

## href / src / innerHTML audit (index.html)
- `<link rel="icon" href="data:,">` (line 9): static, harmless.
- `<a href>`: exactly one, in `renderSources`, via `safeUrl()` (see defect 1). No other `href`, `src`, `srcdoc`, `action`, `formaction`, `on*` attributes are generated. No `eval`, `document.write`, `insertAdjacent*`, `outerHTML`.
- `innerHTML` assignments: overview root; catalog shell; lazy `.obj-body` (`objBody`); category-filter chip; `#obj-list`; sources root; error/loading state in `boot`/`showLoadError`; clearing views/state. Every dynamic value inside these templates goes through `esc()`, `en()` or `mixed()` (all call `esc`), or is a number clamped/formatted by `fmt`. The only unescaped interpolations are constants from the code (labels, `pct100`, counts computed with `.length`/numbers). Error message text goes through `esc(err.message)`.
- Attribute interpolations (`data-*`, `aria-label`, `id="sec-..."`) use `esc()`, which escapes `& < > " '`.

## Full run
`node tests/e2e/phase1.mjs` (self-served, about 27 s): total 121, pass 121, fail 0, exit code 0.
- Original 73 checks: all still pass (some now seed-driven, see above); 48 new checks.
- Console errors 0, page errors 0, failed requests 0, external requests 0, duplicate ids 0 (both viewports, real seed).
- Horizontal overflow: scrollWidth 390 on all 390px views (overview, catalog, expanded item, sources), also on hostile seed in all 3 views at both widths.
- `docs/screens` untouched by the run.
Screenshots reviewed (Read tool) at 390px: error card (Arabic text, retry button visible, no tabs, RTL correct), sources view (real seed; local files shown as "ملف محلي", links fine), hostile sources view (javascript:/data: shown as plain gray text, the https one is the only cyan link, long strings wrap).

## Known gaps
- The catalog's chip rows are still horizontally scrollable without a scroll hint (pre-existing, by design).
- Display clipping at 2000 chars is silent apart from the ellipsis.
- The "failed to load resource" console message for HTTP 4xx/5xx is a browser message, so the failure tests assert page errors but not console errors for the 500/404 cases.
- `file://` still cannot load the seed (fetch), as before; the error card explains it.
- Retry reuses the same `SEED_URL` with `cache: no-cache`; there is no backoff or offline detection.
- Duplicate-marker coverage depends on the seed containing a duplicate (see above).
- `tests/expected_counts.env` is modified in the tree by the data agent, not by me.
