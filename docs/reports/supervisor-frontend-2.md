# Supervisor review 2: frontend fix round (commit 8d4685d)

Snapshot: /tmp/review-r3 (read-only). Own scripts and screenshots: /tmp/sup-fe3/ (real.js, full.js, hostile.js, mut/).
Report under review: docs/reports/frontend-fix.md. Earlier review: docs/reports/supervisor-frontend.md.

## Verdict: APPROVED WITH FIXES

Security, error/retry handling, layout and the test suite are verified. One real user-visible data-rendering defect on the REAL seed ("[object Object]" source tag and wrong source citation counts) must be fixed, and three test-coverage gaps should be closed. None is a security issue.

## Verified claims

1. Test run: `node tests/e2e/phase1.mjs` in the snapshot gives 121 total / 121 pass / 0 fail, exit 0, about 26 s. `git status --short` afterwards is clean (no tracked file modified, docs/screens untouched). Matches the report.
2. Real seed (544 objectives), 390x844 and 1280x800 (also 320x640): 0 console errors/warnings, 0 pageerrors, 0 failed requests, 0 external requests, 0 duplicate ids, `html lang=ar dir=rtl`. Three clicks on every button (overview 13, catalog 18, with force-click) produced no errors. After loading all 544 items (clicking "show more" to the end) and expanding every one: scrollWidth equals the viewport (320/390/1280), 0 elements outside the viewport, 544/544 bodies filled. Overview and sources also 390. The longest item (long note + code) wraps correctly (screenshot /tmp/sup-fe3/s390-longest.png).
3. Status colours (computed style): Remaining = rgb(61,220,132) green on green tint; Previously Hit = dark text on rgb(245,245,247) white; Completed gold; Unknown muted dashed.
4. Error handling: 404, 500, `{}`, `[]`, `null`, garbage JSON each show the Arabic error card (role=alert), a retry button, nav hidden, tabs disabled, 0 visible views, no pageerrors, no dialogs. 500 then unroute then retry loads the overview (scrollWidth 390, no retry button). Screenshot /tmp/sup-fe3/err404.png is correct, RTL, no overflow.
5. Security, own hostile seed (svg `animate onbegin`, math/mglyph/style, `foreignObject`+iframe srcdoc, `img srcset`, bidi overrides U+202E/202D/2066/2069, `</script><script>`, quote-breaking `"><img`, template/`${}`/`{{constructor...}}`, `<base>`, meta refresh, form formaction, `@import //evil.example`; ids with `"'<>`; `__proto__`/`constructor` keys in objects, ids, categories, detail/extra; 40 to 60 levels of nesting; urls `JaVaScRiPt:`, space/newline/tab-split `java\tscript:`, `\n\tjavascript:`, `//evil.example/x`, `data:text/html`, `file:`, `blob:`, `http://[::1`, URL with embedded quote and newline-javascript). Result at both widths: `window.__pwn` undefined, 0 dialogs, 0 pageerrors, 0 external requests, no Object.prototype pollution, no injected script/iframe/img/object/form/base/meta/style in #main (only the app's own chevron/nav svg icons), no `javascript:`/`data:`/`file:`/`blob:`/`//` href/src/srcdoc/action anywhere. The only anchors are normalized https URLs (`HTTPS://OK.example/` became `https://ok.example/`, quote in query is percent-encoded, no attribute breakout). Grep of index.html: the only `href` generated at runtime is line 841 via `safeUrl()`; `setAttribute` only for aria-pressed/aria-current/role with constants; no eval/Function/insertAdjacent/outerHTML/document.write/srcdoc/on* attributes; every `innerHTML` interpolation goes through esc/en/mixed or numbers. `<link rel=icon href="data:,">` is static.
6. Mutation testing (copies in /tmp/sup-fe3/mut):
   - Remaining colour changed to red: FAIL (2 checks, exit 1). Detected.
   - `safeUrl` returns the raw string (javascript: links let through): FAIL (6 checks, exit 1). Detected.
   - Gang Ops "listed" count +1: FAIL (4 checks). Detected.
   - Bank Jobs conflict value hardcoded to 99: FAIL (2 checks). Detected.
   - NOT detected, see defects 2 and 3: hardcoding the "completed or Previously Hit" number to 999; hardcoding "remaining" in the stats line to 7; hardcoding the overview ring percentage to "50%".
   Expected values come from the seed with non-zero values (counts 39/37 etc.), so the converted checks are not vacuous (they would not pass on 0/undefined). The one vacuous branch is the duplicate marker (below).

## Defects

1. MEDIUM, real data, index.html `objBody()` (line 801-803) and `renderSources()` (line 813-814). 6 objectives in the real seed (e.g. `rob.bigbank.lombank-ocean-beach`, `rob.smash.ayoka-jewelers`) have `sources` entries of the form `{"source_id": "...", "note": "..."}` instead of a string id. The expanded item shows a tag reading "[object Object]" (visible in /tmp/sup-fe3/s390-longest.png), the source note is lost, and the sources view counts "cited in N" with the object as Map key, so `web.finalboss` and `web.gtawiki` are under-counted (3 object refs to web.finalboss alone). The earlier tests and the 121 checks do not catch this. Fix: normalize in `normalize()` to `{id, note}` (accept string or object with `source_id`), use `id` for lookup and cite counts, show the note (escaped) next to the source name; add an e2e check that no `[object Object]` text exists in the page after expanding every item, and that cite counts equal the seed.
2. LOW, test coverage, tests/e2e/phase1.mjs line 113. The Gang Ops stats check asserts only listed and unknown plus the label; the "completed or Previously Hit" and "remaining" numbers are unverified (mutation survived). Fix: assert all four numbers (and the breakdown text) from the seed.
3. LOW, test coverage. The overview ring percentage (`cat.total`, 74.9%) and the ring `aria-label` are never asserted (mutation to "50%" survived). Fix: assert against `fmtU(progOf("cat.total").value,"percent")`.
4. LOW, test coverage. The duplicate-marker check passes unconditionally on the real seed ("skipped by data"), as the worker disclosed. Acceptable, but the duplicate badge path is untested on real data; add a synthetic seed case (route-fulfilled) so it is exercised.
5. LOW, robustness, index.html `normalize()` / `loadData()`. Only `categories` and `objectives` elements are validated. A `null` element in `sources` (also `baseline_*`, `map_locations`, `baseline_conflicts`) makes the whole app show the error card ("Cannot read properties of null (reading 'id')"). It fails closed and safely, with retry, so not a security issue, but the normalizer could filter non-object entries from every array.
6. INFO. With wrong-typed `sources` elements in objectives (null) the item body also relies on `DB.sourceById.get`; no crash seen after fix of defect 5 is not required for approval. Catalog chip rows remain horizontally scrollable by design (disclosed by the worker).

## Required fixes before final approval

- Defect 1 (mandatory), with its e2e check.
- Defects 2 and 3 (strengthen assertions; small).
- Defects 4 and 5 recommended, not blocking.

Report accuracy: every number in docs/reports/frontend-fix.md that I re-measured (121/121, scrollWidth 390, 0 errors, 0 duplicate ids, retry behaviour, href audit) is correct. The report does not mention defect 1, which exists in the committed seed.
