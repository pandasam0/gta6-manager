# Supervisor review: frontend + QA (Phase 1 round 1)

Snapshot: commit a4e0f45 at /tmp/review-r1 (read-only; I restored docs/screens after the worker's test run rewrote the PNGs).
Independent checks: /tmp/sup-fe/check.mjs (own server, 34 checks, screenshots at 390px DSF 1 in /tmp/sup-fe/).

## Verdict: APPROVED WITH FIXES

The deliverable is functionally sound and the worker's claims hold. One real security defect (javascript: URL in source links) must be fixed before seed text comes from web research. Two minor robustness items are recommended.

## Verified claims
- `node tests/e2e/phase1.mjs` from the snapshot: exit 0, 73/73 PASS. Matches the report.
- The test genuinely fails on errors. Mutation 1 (injected console.error plus an uncaught throw in a copy): 4 FAIL, exit 1. Mutation 2 (Remaining CSS changed to red): FAIL on both viewports, exit 1. The script ends with `process.exit(failed.length ? 1 : 0)`, and an exception in the try block records a failing check. The server is killed in `finally`; no http.server was left running.
- My independent run, 390x844 and 1280x800:
  - Console errors and warnings 0, pageerrors 0, failed requests 0, HTTP >= 400 responses 0.
  - Duplicate ids 0.
  - Every visible button clicked 3 times on all three views (89 buttons per viewport), no errors.
  - Horizontal overflow: scrollWidth equals the viewport on all views.
  - RTL: `dir=rtl`, nav order is mirrored (first tab rightmost), titles are start-aligned, and the ring shows "74.9%" and not "%74.9".
  - Status colours: Remaining is green (rgb 61,220,132). Previously Hit has a white background (245,245,247) with dark text. Completed is gold and Unknown is a dashed grey outline.
  - No computed personal %: the only percentages in the overview are 100% and 74.9%, both from the seed. Item stats (listed/known done/remaining/unknown) are raw counts; Gang Ops shows listed 39, done 2, unknown 37 and keeps the 19/39 counter. Unknown items are never counted as remaining.
  - Status totals in the seed match the report: remaining 89, previously_hit 42, completed 41, unknown 367 (539 objectives).
  - Offline (seed fetch aborted): the Arabic error card shows, with no pageerror, and tab clicks do not crash. Seed bodies `null` and `garbage` also give the error card with no pageerror.
  - Text-injection XSS: payloads (`<img onerror>`, `<script>`) in name_en, name_ar, location_text, how_to_start, code, region, detail, extra, source name/notes, evidence_note and conflict text were all escaped. Nothing executed. Every interpolation goes through `esc()`/`en()`/`mixed()`, and numeric values are clamped.
  - Performance with 3,234 items: boot 193 ms, search 213 ms, only 40 rows are rendered (pagination plus lazy `<details>` bodies). Fine for 600+.
  - Data-layer isolation: `loadData()` and `normalize()` are the only places that know the seed URL. The UI reads only the normalized `DB` object. A rewrite for Supabase is clean.
  - Visual review of my own 390px screenshots (overview, catalog, sources, offline): correct RTL order, no clipping or overlap, and legible. Chip rows are intentionally horizontally scrollable, and their edge items are partly cut with no scroll hint (as the worker disclosed).

## Defects

| # | Severity | Location | Issue | Fix |
|---|---|---|---|---|
| 1 | High (given untrusted research data) | index.html:813, `renderSources`: `<a href="${esc(s.url)}">` | `esc()` escapes HTML but not the URL scheme. A source `url` of `javascript:...` is rendered as a live link. I confirmed that clicking it executes script (window.__xss=3). Seed text will later come from web research, so this is exploitable. | Allow only http(s): `const safeUrl = (u) => /^https?:\/\//i.test(u) ? u : null;` and render as plain text when null. Also add a test that injects a `javascript:` url and asserts no such href exists. |
| 2 | Low | index.html `normalize()`/`boot()` | A seed of `{}` or `[]` loads without an error card and shows an empty app (the overview has no hero or counters). Only null/garbage reach the error path. | In `loadData()`, throw if `categories` or `objectives` is not a non-empty array. |
| 3 | Low | Error card (`boot`) | After a load failure the tabs stay active and switch to blank views, and there is no retry button. | Hide the nav or add a "إعادة المحاولة" button that calls `boot()`. |
| 4 | Info | catCard stats label | "منجزة معروفة" is completed + previously_hit. The seed itself notes that Previously Hit differs from Fully Completed (the Bank Jobs 15 vs 12 conflict). The breakdown in parentheses is shown, so it is not wrong, but the label could be misread as completed. | Optional: rename to "سبق ضربه أو مكتمل". |
| 5 | Info | tests/e2e/phase1.mjs | The suite has no hostile-seed test (XSS or malformed JSON). It also rewrites docs/screens in the working tree on every run (those files are tracked). | Add the XSS and bad-seed checks from /tmp/sup-fe/check.mjs. Optionally write screenshots to a temp dir by default. |

## Required fixes before approval is final
1. Fix defect 1 (URL scheme allowlist) and add a regression test.
2. Recommended in the same pass: defects 2 and 3 (they are small).

No other claim in docs/reports/frontend-qa.md was found to be false.
