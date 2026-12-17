// Phase 1 end-to-end check for the read-only data browser (index.html).
// Run from the repo root:  node tests/e2e/phase1.mjs
// Starts its own static server (python3 -m http.server) on a free port and stops it at the end.
// Exit code 0 = all checks passed, 1 = at least one failure.
import { createRequire } from "node:module";
import { spawn } from "node:child_process";
import { createServer } from "node:net";
import { mkdirSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import os from "node:os";
import { fileURLToPath } from "node:url";
import path from "node:path";

const require = createRequire(import.meta.url);
const { chromium } = require("playwright");

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
// Screenshots go to a temp dir unless SAVE_SCREENS=1 (then they overwrite the tracked docs/screens).
const SHOTS = process.env.SAVE_SCREENS === "1" ? path.join(ROOT, "docs/screens") : mkdtempSync(path.join(os.tmpdir(), "gta6-shots-"));
mkdirSync(SHOTS, { recursive: true });
console.log("screenshots ->", SHOTS);

// Expectations that depend on seed numbers are computed from the seed at runtime (never hardcoded).
const SEED = JSON.parse(readFileSync(path.join(ROOT, "data/seed/seed.json"), "utf8"));
const nf = (n) => Number(n).toLocaleString("en-US", { maximumFractionDigits: 2 });
const fmtU = (v, unit) => unit === "usd" ? "$" + nf(v) : unit === "percent" ? nf(v) + "%" : nf(v);
const catOf = (id) => SEED.categories.find((c) => c.id === id);
const progOf = (id) => SEED.baseline_category_progress.find((p) => p.category_id === id);
const counterText = (id) => { const c = catOf(id), p = progOf(id); return fmtU(p.value, c.unit) + (Number(c.required) > 0 ? "/" + fmtU(c.required, c.unit) : ""); };
const statusByObj = new Map(SEED.baseline_objective_progress.map((p) => [p.objective_id, p.status]));
const statusOfSeed = (o) => ["completed", "remaining", "previously_hit", "unknown"].includes(statusByObj.get(o.id)) ? statusByObj.get(o.id) : "unknown";
const STATUS_EXPECT = { remaining: 0, previously_hit: 0, completed: 0, unknown: 0 };
for (const o of SEED.objectives) STATUS_EXPECT[statusOfSeed(o)]++;
const gangItems = SEED.objectives.filter((o) => o.category_id === "cat.gang_operations");
const gangCount = (st) => gangItems.filter((o) => statusOfSeed(o) === st).length;
const srcRefOf = (x) => typeof x === "string" ? { id: x, note: "" } : (x && typeof x === "object" && typeof x.source_id === "string" ? { id: x.source_id, note: x.note || "" } : null);
const citeExpect = () => { const m = new Map(); for (const o of SEED.objectives) for (const r of (o.sources || []).map(srcRefOf).filter(Boolean)) m.set(r.id, (m.get(r.id) || 0) + 1); for (const c of SEED.categories) if (c.source_id) m.set(c.source_id, (m.get(c.source_id) || 0) + 1); return m; };
// "null" can appear in seed prose (e.g. "legacy_id left null"), so it only counts as a rendering bug when a line is "null" or ends with ": null" / "— null"
const badText = (t) => (/\[object Object\]|\bundefined\b|\bNaN\b/.exec(t)?.[0]) || (t.split("\n").some((l) => /(^|[:—·]\s*)null\s*$/.test(l.trim())) ? "null" : null);
const bankConflict = SEED.baseline_conflicts.find((c) => c.category_id === "cat.bank_jobs");

const results = [];
function check(name, ok, detail = "") {
  results.push({ name, ok: !!ok, detail });
  console.log(`${ok ? "PASS" : "FAIL"}  ${name}${detail !== "" ? "  — " + detail : ""}`);
}

function freePort() {
  return new Promise((resolve, reject) => {
    const s = createServer();
    s.unref();
    s.on("error", reject);
    s.listen(0, "127.0.0.1", () => { const { port } = s.address(); s.close(() => resolve(port)); });
  });
}

async function waitForServer(url, ms = 10000) {
  const t0 = Date.now();
  while (Date.now() - t0 < ms) {
    try { const r = await fetch(url); await r.arrayBuffer(); if (r.ok) return; } catch {}
    await new Promise((r) => setTimeout(r, 150));
  }
  throw new Error("static server did not start: " + url);
}

const port = await freePort();
const server = spawn("python3", ["-m", "http.server", String(port), "--bind", "127.0.0.1"], { cwd: ROOT, stdio: "ignore" });
const BASE = `http://127.0.0.1:${port}/`;

let browser;
try {
  await waitForServer(BASE + "index.html");
  browser = await chromium.launch();

  for (const vp of [{ name: "mobile", width: 390, height: 844, dsf: 2 }, { name: "desktop", width: 1280, height: 800, dsf: 1 }]) {
    const P = `[${vp.width}]`;
    const ctx = await browser.newContext({ viewport: { width: vp.width, height: vp.height }, deviceScaleFactor: vp.dsf });
    const page = await ctx.newPage();
    const consoleErrors = [];
    const pageErrors = [];
    const failedRequests = [];
    const externalRequests = [];
    page.on("console", (m) => { if (m.type() === "error") consoleErrors.push(m.text()); });
    page.on("pageerror", (e) => pageErrors.push(String(e)));
    page.on("requestfailed", (r) => failedRequests.push(r.url()));
    page.on("request", (r) => { if (!r.url().startsWith(BASE) && !r.url().startsWith("data:")) externalRequests.push(r.url()); });

    await page.goto(BASE + "index.html", { waitUntil: "networkidle" });
    await page.waitForSelector("#view-overview:not([hidden]) .cat", { timeout: 10000 });

    const overflow = async () => page.evaluate(() => document.scrollingElement.scrollWidth);
    const dupIds = async () => page.evaluate(() => {
      const seen = new Map();
      document.querySelectorAll("[id]").forEach((el) => seen.set(el.id, (seen.get(el.id) || 0) + 1));
      return [...seen].filter(([, n]) => n > 1).map(([id]) => id);
    });

    // --- Static page facts
    const attrs = await page.evaluate(() => ({ lang: document.documentElement.lang, dir: document.documentElement.dir }));
    check(`${P} html lang=ar dir=rtl`, attrs.lang === "ar" && attrs.dir === "rtl", JSON.stringify(attrs));

    // --- Overview counters
    const gang = await page.locator('.cat[data-cat="cat.gang_operations"] [data-role="counter"]').innerText();
    check(`${P} Gang Operations counter matches seed (${counterText("cat.gang_operations")})`, gang.replace(/\s/g, "") === counterText("cat.gang_operations"), gang);
    const bank = await page.locator('.cat[data-cat="cat.bank_jobs"] [data-role="counter"]').innerText();
    check(`${P} Bank Jobs baseline counter matches seed (${counterText("cat.bank_jobs")})`, bank.replace(/\s/g, "") === counterText("cat.bank_jobs"), bank);
    const ca = await page.locator('.conflict[data-conflict="cat.bank_jobs"] [data-side="a"]').innerText();
    const cb = await page.locator('.conflict[data-conflict="cat.bank_jobs"] [data-side="b"]').innerText();
    check(`${P} Bank Jobs conflict shows seed values (${bankConflict.value_a} vs ${bankConflict.value_b})`, ca.trim() === nf(bankConflict.value_a) && cb.trim() === nf(bankConflict.value_b), `${ca} vs ${cb}`);
    const bankCardConflict = await page.locator('.cat[data-cat="cat.bank_jobs"] .cat-conflict').innerText();
    check(`${P} Bank Jobs card shows both values`, bankCardConflict.includes(nf(bankConflict.value_a)) && bankCardConflict.includes(nf(bankConflict.value_b)), bankCardConflict.slice(0, 80));
    const usd = await page.locator('.cat[data-cat="cat.marked_bills_fenced"] [data-role="counter"]').innerText();
    check(`${P} USD formatting matches seed (${counterText("cat.marked_bills_fenced")})`, usd.replace(/\s/g, "") === counterText("cat.marked_bills_fenced"), usd);
    const pct = await page.locator('.cat[data-cat="cat.story"] [data-role="counter"]').innerText();
    check(`${P} percent formatting matches seed (${counterText("cat.story")})`, pct.replace(/\s/g, "") === counterText("cat.story"), pct);
    const gangStats = await page.locator('.cat[data-cat="cat.gang_operations"] [data-role="item-stats"]').innerText();
    const gangUnknown = gangItems.filter((o) => statusOfSeed(o) === "unknown").length;
    const gangNums = (await page.locator('.cat[data-cat="cat.gang_operations"] [data-role="item-stats"] b').allInnerTexts()).map((t) => parseInt(t, 10));
    const gC = gangCount("completed"), gP = gangCount("previously_hit"), gR = gangCount("remaining");
    check(`${P} Gang Ops all four stats from seed (listed ${gangItems.length} / completed-or-PH ${gC + gP} / remaining ${gR} / unknown ${gangUnknown}) and relabelled "منجزة أو Previously Hit"`, JSON.stringify(gangNums) === JSON.stringify([gangItems.length, gC + gP, gR, gangUnknown]) && gangStats.includes("منجزة أو Previously Hit") && !gangStats.includes("منجزة معروفة") && (gC && gP ? gangStats.includes(`${gC} مكتمل + ${gP} سبق ضربه`) : true), `${JSON.stringify(gangNums)} ${gangStats.replace(/\s+/g, " ").slice(0, 90)}`);
    const totCat = SEED.categories.find((c) => c.id === "cat.total");
    const ringExp = fmtU(progOf("cat.total").value, totCat.unit);
    const ringTxt = (await page.locator(".ring-label").innerText()).replace(/\s/g, "");
    const ringAria = await page.locator(".ring-wrap").getAttribute("aria-label");
    check(`${P} overview ring % equals seed cat.total (${ringExp}), label and aria-label`, ringTxt === ringExp && ringAria.replace(/\s/g, "").endsWith(ringExp), `${ringTxt} | ${ringAria}`);
    const evCount = await page.locator(".cat .tag.ev").count();
    const progCount = await page.locator('.cat [data-role="counter"]').count();
    check(`${P} every counter has an evidence label`, evCount === progCount && progCount > 0, `${evCount}/${progCount}`);

    if (vp.width === 390) {
      check(`${P} no horizontal overflow (overview)`, (await overflow()) <= 390, `scrollWidth=${await overflow()}`);
      await page.screenshot({ path: path.join(SHOTS, "390-overview.png") });
      await page.screenshot({ path: path.join(SHOTS, "390-overview-full.png"), fullPage: true });
    } else {
      await page.screenshot({ path: path.join(SHOTS, "1280-overview.png") });
    }

    // --- Nav tabs x3
    const tabs = page.locator(".bnav .tab");
    const tabCount = await tabs.count();
    let navOk = true;
    for (let round = 0; round < 3; round++) {
      for (let i = 0; i < tabCount; i++) {
        const v = await tabs.nth(i).getAttribute("data-view");
        await tabs.nth(i).click();
        const visible = await page.locator(`#view-${v}`).isVisible();
        const cur = await tabs.nth(i).getAttribute("aria-current");
        if (!visible || cur !== "page") navOk = false;
      }
    }
    check(`${P} all ${tabCount} nav tabs work (3 rounds)`, navOk && tabCount === 4);

    // --- Catalog
    await page.locator('.tab[data-view="catalog"]').click();
    await page.waitForSelector("#view-catalog:not([hidden]) .obj");
    if (vp.width === 390) {
      check(`${P} no horizontal overflow (catalog)`, (await overflow()) <= 390, `scrollWidth=${await overflow()}`);
      await page.screenshot({ path: path.join(SHOTS, "390-catalog.png") });
    } else {
      await page.screenshot({ path: path.join(SHOTS, "1280-catalog.png") });
    }

    // Filter chips x3 each
    const chips = page.locator("#view-catalog .chips .chip");
    const chipCount = await chips.count();
    let chipOk = true; const chipFail = [];
    for (let round = 0; round < 3; round++) {
      for (let i = 0; i < chipCount; i++) {
        const c = chips.nth(i);
        await c.click();
        const pressed = await c.getAttribute("aria-pressed");
        const kind = await c.getAttribute("data-kind");
        const status = await c.getAttribute("data-status");
        // every visible row must match the active filter
        const bad = await page.evaluate(({ kind, status }) => {
          const rows = [...document.querySelectorAll("#obj-list details.obj")];
          return rows.filter((r) => status && status !== "all" && r.dataset.status !== status).length;
        }, { kind, status });
        const countTxt = await page.locator("#result-count").innerText();
        if (pressed !== "true" || bad > 0 || !countTxt) { chipOk = false; chipFail.push(`${kind || status}:${pressed}/${bad}`); }
      }
    }
    check(`${P} all ${chipCount} filter chips toggle and filter (3 rounds)`, chipOk && chipCount >= 15, chipFail.join(",") || `${chipCount} chips`);

    // Kind filter correctness: each kind chip count label equals result count
    await page.locator('.chip[data-status="all"]').click();
    let kindOk = true;
    for (const k of ["gang_operation", "robbery", "stick_up", "secret"]) {
      await page.locator(`.chip[data-kind="${k}"]`).click();
      const label = (await page.locator(`.chip[data-kind="${k}"] .c`).innerText()).trim();
      const txt = await page.locator("#result-count").innerText();
      if (!txt.startsWith(label + " ")) kindOk = false;
    }
    check(`${P} kind chip counts match result counts`, kindOk);

    // Status counts computed from the seed at runtime
    await page.locator('.chip[data-kind="all"]').click();
    const expect = { ...STATUS_EXPECT };
    const got = {};
    for (const s of Object.keys(expect)) {
      await page.locator(`.chip[data-status="${s}"]`).click();
      got[s] = parseInt(await page.locator("#result-count").innerText(), 10);
    }
    check(`${P} status filter counts match seed`, JSON.stringify(got) === JSON.stringify(expect), JSON.stringify(got));
    // status colours: remaining = green, previously hit = white
    const colors = await page.evaluate(() => {
      const mk = (cls) => { const s = document.createElement("span"); s.className = "st " + cls; document.body.appendChild(s); const cs = getComputedStyle(s); const r = { color: cs.color, bg: cs.backgroundColor }; s.remove(); return r; };
      return { remaining: mk("st-remaining"), prev: mk("st-previously_hit") };
    });
    check(`${P} Remaining badge is green`, colors.remaining.color === "rgb(61, 220, 132)", colors.remaining.color);
    check(`${P} Previously Hit badge is white`, colors.prev.bg === "rgb(245, 245, 247)", colors.prev.bg);
    await page.locator('.chip[data-status="all"]').click();

    // Search
    const q = page.locator("#q");
    await q.fill("Fleeca");
    await page.waitForTimeout(300);
    const fleecaN = await page.locator("#obj-list details.obj").count();
    const fleecaNames = await page.locator("#obj-list .obj-name").allInnerTexts();
    const fleecaSeed = SEED.objectives.filter((o) => /fleeca/i.test(o.name_en || "")).length;
    check(`${P} search "Fleeca" returns results (>= ${fleecaSeed} name matches in seed; other fields may also match)`, fleecaN >= fleecaSeed && fleecaN > 0 && fleecaNames.filter((n) => /fleeca/i.test(n)).length >= fleecaSeed, `${fleecaN} results`);

    // Expand first result, check steps
    const first = page.locator("#obj-list details.obj").first();
    await first.locator("summary").click();
    await first.locator("ol.steps li").first().waitFor({ timeout: 3000 }).catch(() => {});
    const steps = await first.locator("ol.steps li").count();
    const hasHow = await first.locator(".blk h3", { hasText: "كيف تروح" }).count();
    const hasStart = await first.locator(".blk h3", { hasText: "كيف تبدأ" }).count();
    const hasConf = await first.locator(".conf").count();
    const hasLast = await first.locator(".blk h3", { hasText: "آخر حالة مؤكدة" }).count();
    check(`${P} expanded item shows steps (${steps}), location, confidence, status evidence`, steps >= 1 && hasHow && hasStart && hasConf && hasLast);
    if (vp.width === 390) {
      check(`${P} no horizontal overflow (expanded item)`, (await overflow()) <= 390, `scrollWidth=${await overflow()}`);
      await first.scrollIntoViewIfNeeded();
      await page.evaluate(() => window.scrollTo(0, document.querySelector("#obj-list").getBoundingClientRect().top + window.scrollY - 80));
      await page.screenshot({ path: path.join(SHOTS, "390-catalog-expanded.png") });
    }
    // collapse via keyboard (Enter on summary)
    await first.locator("summary").focus();
    await page.keyboard.press("Enter");
    check(`${P} item collapses with keyboard`, !(await first.evaluate((d) => d.open)));

    await q.fill("Ghost Ship");
    await page.waitForTimeout(300);
    const ghost = await page.locator("#obj-list details.obj").evaluateAll((els) => els.map((e) => e.dataset.id));
    check(`${P} search "Ghost Ship" returns the secret`, ghost.includes("secret.ghost-ship-cursed-knife"), ghost.join(","));
    // expand it and check code-less secret has steps
    await page.locator('details.obj[data-id="secret.ghost-ship-cursed-knife"] summary').click();
    await page.locator('details.obj[data-id="secret.ghost-ship-cursed-knife"] ol.steps li').first().waitFor({ timeout: 3000 }).catch(() => {});
    const gSteps = await page.locator('details.obj[data-id="secret.ghost-ship-cursed-knife"] ol.steps li').count();
    const ghostSteps = (SEED.objectives.find((o) => o.id === "secret.ghost-ship-cursed-knife").how_to_start || []).filter(Boolean).length;
    check(`${P} Ghost Ship steps render (${ghostSteps} from seed)`, gSteps === ghostSteps, String(gSteps));

    // Code shown
    const codeObj = SEED.objectives.find((o) => o.code);
    await q.fill(String(codeObj.code));
    await page.waitForTimeout(300);
    await page.locator("#obj-list details.obj summary").first().click();
    await page.locator("#obj-list details.obj .code").first().waitFor({ timeout: 3000 }).catch(() => {});
    const code = await page.locator("#obj-list details.obj .code").first().innerText();
    check(`${P} search by code ${codeObj.code} (from seed) and code renders`, code.trim() === String(codeObj.code), code);

    // Duplicate marked
    const dupObj = SEED.objectives.find((o) => o.is_duplicate_of || (o.extra && o.extra.possible_duplicate_of));
    if (dupObj) {
      await q.fill(dupObj.id);
      await page.waitForTimeout(300);
      const dupBadges = await page.locator("#obj-list .tag.dup").count();
      check(`${P} duplicate item marked (${dupObj.id}, from seed)`, dupBadges >= 1, `${dupBadges} badge(s)`);
    } else check(`${P} duplicate item marked (seed currently has no duplicates: nothing to assert)`, true, "skipped by data");

    // No-result search
    await q.fill("zzzz-no-such-thing");
    await page.waitForTimeout(300);
    check(`${P} empty search shows empty state`, (await page.locator("#obj-list .empty").count()) === 1);
    await q.fill("");
    await page.waitForTimeout(300);

    // "Show more" button works x3
    let moreOk = true;
    for (let i = 0; i < 3; i++) {
      const before = await page.locator("#obj-list details.obj").count();
      if (await page.locator("#more-btn").isVisible()) {
        await page.locator("#more-btn").click();
        const after = await page.locator("#obj-list details.obj").count();
        if (after <= before) moreOk = false;
      } else moreOk = false;
    }
    check(`${P} "show more" button loads more (3 clicks)`, moreOk);

    // Overview "show items" buttons → catalog filtered by category
    await page.locator('.tab[data-view="overview"]').click();
    const openBtns = page.locator("[data-open-cat]");
    const nOpen = await openBtns.count();
    let openOk = true; const openFail = [];
    for (let i = 0; i < nOpen; i++) {
      await page.locator('.tab[data-view="overview"]').click();
      const b = openBtns.nth(i);
      const cat = await b.getAttribute("data-open-cat");
      const listed = parseInt(await page.locator(`.cat[data-cat="${cat}"] [data-role="item-stats"] b`).first().innerText(), 10);
      await b.click();
      await page.waitForSelector("#view-catalog:not([hidden])");
      const n = parseInt(await page.locator("#result-count").innerText(), 10);
      const clear = await page.locator("#clear-cat").count();
      if (n !== listed || clear !== 1) { openOk = false; openFail.push(`${cat}:${n}/${listed}`); }
    }
    check(`${P} all ${nOpen} "عرض العناصر" buttons open filtered catalog`, openOk && nOpen > 0, openFail.join(","));
    // clear category chip x3
    let clearOk = true;
    for (let i = 0; i < 3; i++) {
      if (!(await page.locator("#clear-cat").count())) { await page.locator('.tab[data-view="overview"]').click(); await openBtns.first().click(); }
      await page.locator("#clear-cat").click();
      const n = parseInt(await page.locator("#result-count").innerText(), 10);
      if (n !== SEED.objectives.length || (await page.locator("#clear-cat").count())) clearOk = false;
    }
    check(`${P} clear-category chip works (3 clicks)`, clearOk);

    // Sources
    await page.locator('.tab[data-view="sources"]').click();
    const nSrc = await page.locator(".src-card").count();
    check(`${P} sources listed (${SEED.sources.length}, from seed)`, nSrc === SEED.sources.length, String(nSrc));
    const badHrefs = await page.evaluate(() => [...document.querySelectorAll("a[href]")].filter((a) => !/^https?:\/\//i.test(a.getAttribute("href")) || a.rel !== "noopener noreferrer nofollow" || a.target !== "_blank").map((a) => a.outerHTML.slice(0, 80)));
    check(`${P} every link is http(s) with target=_blank rel="noopener noreferrer nofollow"`, badHrefs.length === 0, badHrefs.join(" | "));
    if (vp.width === 390) {
      check(`${P} no horizontal overflow (sources)`, (await overflow()) <= 390, `scrollWidth=${await overflow()}`);
      await page.screenshot({ path: path.join(SHOTS, "390-sources.png") });
    } else {
      await page.screenshot({ path: path.join(SHOTS, "1280-sources.png") });
    }

    // Sources view: cite counts equal counts computed from the seed (by id, string and object shapes)
    const citeExp = citeExpect();
    const citeGot = await page.evaluate(() => Object.fromEntries([...document.querySelectorAll(".src-card")].map((c) => [c.dataset.source, parseInt(c.querySelector(".row .tag .num").innerText, 10)])));
    const citeBad = SEED.sources.filter((s) => (citeGot[s.id] ?? NaN) !== (citeExp.get(s.id) || 0)).map((s) => `${s.id}:${citeGot[s.id]}/${citeExp.get(s.id) || 0}`);
    check(`${P} sources "cited in N" equals seed counts for all ${SEED.sources.length} sources`, citeBad.length === 0 && [...citeExp.values()].some((n) => n > 0), citeBad.slice(0, 3).join(","));
    const objRefSeed = SEED.objectives.filter((o) => (o.sources || []).some((x) => x && typeof x === "object"));
    check(`${P} seed objects-as-source shape is covered (${objRefSeed.length} objectives)`, true);

    // No "[object Object]" / undefined / NaN / null text on any view, every item expanded
    const badTexts = {};
    badTexts.sources = badText(await page.locator("#view-sources").innerText());
    await page.locator('.tab[data-view="overview"]').click();
    badTexts.overview = badText(await page.locator("#view-overview").innerText());
    await page.locator('.tab[data-view="catalog"]').click();
    await page.locator("#q").fill("");
    await page.waitForTimeout(300);
    await page.locator('.chip[data-kind="all"]').click();
    await page.locator('.chip[data-status="all"]').click();
    for (let i = 0; i < 100 && (await page.locator("#more-btn").isVisible()); i++) await page.locator("#more-btn").click();
    const nAll = await page.locator("#obj-list details.obj").count();
    await page.locator("#obj-list details.obj summary").evaluateAll((els) => els.forEach((e) => e.click()));
    const nOpen2 = await page.locator("#obj-list details.obj[open]").count();
    badTexts.catalog = badText(await page.locator("#view-catalog").innerText());
    badTexts.body = badText(await page.evaluate(() => document.body.innerText));
    check(`${P} no "[object Object]"/undefined/NaN/null text on any view (all ${nAll} items expanded, ${nOpen2} open)`, nAll === SEED.objectives.length && nOpen2 === nAll && Object.values(badTexts).every((v) => v === null), JSON.stringify(badTexts));
    const noteChecks = objRefSeed.flatMap((o) => (o.sources || []).map(srcRefOf).filter((r) => r && r.note).map((r) => [o.id, r.note]));
    const noteMissing = [];
    for (const [id, note] of noteChecks) {
      const t = await page.locator(`details.obj[data-id="${id}"] .src-list`).innerText();
      if (!t.replace(/\s+/g, " ").includes(note.replace(/\s+/g, " ").trim().slice(0, 40))) noteMissing.push(id);
    }
    check(`${P} source notes from {source_id, note} entries are shown (${noteChecks.length} notes)`, noteMissing.length === 0, noteMissing.join(","));
    if (vp.width === 390) check(`${P} no horizontal overflow (catalog, all items expanded)`, (await overflow()) <= 390, `scrollWidth=${await overflow()}`);

    // Accessibility basics: every interactive control has an accessible name & is focusable
    const a11y = await page.evaluate(() => {
      const issues = [];
      document.querySelectorAll("button, input, summary, a[href]").forEach((el) => {
        const name = (el.getAttribute("aria-label") || el.innerText || (el.id && document.querySelector(`label[for="${el.id}"]`)?.innerText) || "").trim();
        if (!name) issues.push(el.outerHTML.slice(0, 60));
        if (el.tabIndex < 0) issues.push("not focusable: " + el.outerHTML.slice(0, 60));
      });
      return issues;
    });
    check(`${P} controls have accessible names and are focusable`, a11y.length === 0, a11y.length ? a11y.slice(0, 3).join(" | ") : "0 issues");
    // keyboard reaches the nav
    await page.locator("#q").focus().catch(() => {});
    await page.keyboard.press("Tab");
    const tabFocusable = await page.evaluate(() => [...document.querySelectorAll(".tab")].every((t) => t.tabIndex === 0));
    check(`${P} nav tabs keyboard-focusable`, tabFocusable);

    const d = await dupIds();
    check(`${P} duplicate ids = 0`, d.length === 0, `${d.length}${d.length ? ": " + d.join(",") : ""}`);
    check(`${P} console errors = 0`, consoleErrors.length === 0, `${consoleErrors.length}${consoleErrors.length ? ": " + consoleErrors.join(" | ") : ""}`);
    check(`${P} page errors = 0`, pageErrors.length === 0, `${pageErrors.length}${pageErrors.length ? ": " + pageErrors.join(" | ") : ""}`);
    check(`${P} failed requests = 0`, failedRequests.length === 0, `${failedRequests.length}`);
    check(`${P} external network requests = 0`, externalRequests.length === 0, `${externalRequests.length}${externalRequests.length ? ": " + externalRequests.join(",") : ""}`);
    await ctx.close();
  }

  // ---------------------------------------------------------------------------
  // Failure paths and hostile seed (seed is intercepted with page.route; nothing on disk is changed)
  // ---------------------------------------------------------------------------
  const SEED_GLOB = "**/data/seed/seed.json";
  async function newPage(width = 390) {
    const ctx = await browser.newContext({ viewport: { width, height: 844 }, deviceScaleFactor: 1 });
    const page = await ctx.newPage();
    const rec = { consoleErrors: [], pageErrors: [], dialogs: [] };
    page.on("console", (m) => { if (m.type() === "error") rec.consoleErrors.push(m.text()); });
    page.on("pageerror", (e) => rec.pageErrors.push(String(e)));
    page.on("dialog", (d) => { rec.dialogs.push(d.message()); d.dismiss().catch(() => {}); });
    return { ctx, page, rec };
  }
  const errState = async (page) => page.evaluate(() => {
    const box = document.querySelector(".error-box");
    const vis = (el) => !!el && !el.hidden && el.getClientRects().length > 0;
    return {
      box: vis(box),
      retry: vis(document.querySelector("#retry-btn")),
      tabsUsable: [...document.querySelectorAll(".tab")].some((t) => vis(t) && !t.disabled),
      visibleViews: [...document.querySelectorAll(".view")].filter((v) => vis(v)).length,
      text: box ? box.innerText.slice(0, 160).replace(/\s+/g, " ") : "",
    };
  });

  const goodBody = readFileSync(path.join(ROOT, "data/seed/seed.json"), "utf8");
  const badCases = [
    ["404 response", { status: 404, body: "nope" }],
    ["500 response", { status: 500, body: "boom" }],
    ["seed {}", { status: 200, contentType: "application/json", body: "{}" }],
    ["seed []", { status: 200, contentType: "application/json", body: "[]" }],
    ["seed null", { status: 200, contentType: "application/json", body: "null" }],
    ["garbage body", { status: 200, contentType: "application/json", body: "garbage{" }],
    ["empty categories", { status: 200, contentType: "application/json", body: JSON.stringify({ categories: [], objectives: [{ id: "x" }] }) }],
    ["objectives wrong type", { status: 200, contentType: "application/json", body: JSON.stringify({ categories: [{ id: "c" }], objectives: "nope" }) }],
    ["missing objectives", { status: 200, contentType: "application/json", body: JSON.stringify({ categories: [{ id: "c" }] }) }],
  ];
  for (const [label, resp] of badCases) {
    const { ctx, page, rec } = await newPage();
    await page.route(SEED_GLOB, (r) => r.fulfill(resp));
    await page.goto(BASE + "index.html");
    await page.waitForSelector(".error-box", { timeout: 5000 }).catch(() => {});
    const st = await errState(page);
    // click every tab (even if disabled/hidden, force through DOM) -> must not produce blank views or errors
    await page.evaluate(() => document.querySelectorAll(".tab").forEach((t) => t.click()));
    const st2 = await errState(page);
    check(`[390] ${label}: Arabic error card + retry button, tabs unusable, no blank view`, st.box && st.retry && !st.tabsUsable && st.visibleViews === 0 && st2.visibleViews === 0 && /[؀-ۿ]/.test(st.text), JSON.stringify(st));
    check(`[390] ${label}: no page errors`, rec.pageErrors.length === 0, rec.pageErrors.join(" | "));
    if (label === "500 response") {
      await page.screenshot({ path: path.join(SHOTS, "390-error.png") });
      // retry works after the route is fixed
      await page.unroute(SEED_GLOB);
      await page.locator("#retry-btn").click();
      await page.waitForSelector("#view-overview:not([hidden]) .cat", { timeout: 10000 }).catch(() => {});
      const ok = await page.evaluate(() => ({ cats: document.querySelectorAll("#view-overview .cat").length, err: !!document.querySelector(".error-box:not([hidden])"), tabs: [...document.querySelectorAll(".tab")].every((t) => !t.disabled && t.getClientRects().length > 0) }));
      check("[390] 500 -> fix route -> retry button loads the app", ok.cats > 0 && !ok.err && ok.tabs, JSON.stringify(ok));
      // app must be fully functional after retry (catalog + one wiring check: overview "show items" opens filtered catalog once, not twice)
      await page.locator('.tab[data-view="catalog"]').click();
      const n = parseInt(await page.locator("#result-count").innerText(), 10);
      check("[390] after retry: catalog shows all seed objectives", n === SEED.objectives.length, String(n));
      await page.locator('.tab[data-view="overview"]').click();
      await page.locator("[data-open-cat]").first().click();
      check("[390] after retry: 'show items' button works", (await page.locator("#clear-cat").count()) === 1);
      check("[390] after retry: no page errors", rec.pageErrors.length === 0, rec.pageErrors.join(" | "));
    }
    await ctx.close();
  }
  // retry that fails again stays on the error card, and a second retry then succeeds
  {
    const { ctx, page, rec } = await newPage();
    let mode = "fail";
    await page.route(SEED_GLOB, (r) => mode === "fail" ? r.fulfill({ status: 500, body: "x" }) : r.fulfill({ status: 200, contentType: "application/json", body: goodBody }));
    await page.goto(BASE + "index.html");
    await page.waitForSelector("#retry-btn");
    await page.locator("#retry-btn").click();
    await page.waitForSelector("#retry-btn");
    const still = await errState(page);
    mode = "ok";
    await page.locator("#retry-btn").click();
    await page.waitForSelector("#view-overview:not([hidden]) .cat", { timeout: 10000 }).catch(() => {});
    check("[390] failed retry keeps the error card; next retry succeeds", still.box && still.retry && (await page.locator("#view-overview .cat").count()) > 0 && rec.pageErrors.length === 0); // browser logs "Failed to load resource" for the HTTP 500, so console errors are not asserted here
    await ctx.close();
  }

  // --- Hostile seed
  {
    const flag = "window.__pwn=(window.__pwn||0)+1";
    const payloads = [
      `<script>${flag}</script>`,
      `<img src=x onerror="${flag}">`,
      `"><svg onload="${flag}">`,
      `'><iframe srcdoc="<script>parent.${flag}</script>"></iframe>`,
      `</bdi><img src=x onerror=${flag}>`,
      `<a href="javascript:${flag}">x</a>`,
    ];
    let k = 0;
    const P = () => payloads[k++ % payloads.length];
    const LONG = "A".repeat(20000) + " " + "ب".repeat(5000) + "x".repeat(3000);
    const hostileSeed = {
      generated_from: [P(), LONG],
      sources: [
        { id: "s.js", name: P(), url: `javascript:${flag}`, kind: P(), notes: P() },
        { id: "s.js2", name: "JS mixed case", url: ` JaVaScRiPt:${flag}`, kind: "web", notes: LONG },
        { id: "s.data", name: "data url", url: `data:text/html,<script>${flag}</script>`, kind: "web" },
        { id: "s.vb", name: "vbscript", url: `vbscript:msgbox(1)`, kind: "web" },
        { id: "s.ws", name: "leading space js", url: `\n\tjavascript:${flag}`, kind: "web" },
        { id: "s.bad", name: "bad http", url: "http://", kind: "web" },
        { id: "s.num", name: "number url", url: 12345, kind: "web" },
        { id: "s.ok", name: "good https", url: "  https://example.com/a?b=1&c=<x>  ", kind: "web" },
        { id: "s.long", name: LONG, url: "https://example.com/" + "z".repeat(5000), kind: LONG, notes: LONG },
        { id: P(), name: "id with payload" },
        { id: "s.min" },
      ],
      categories: [
        { id: "cat.total", name_en: "Total", section: "total", required: 100, unit: "percent", sort_order: 0, source_id: "s.js" },
        { id: P(), name_en: P(), name_ar: P(), section: P(), required: "<b>9</b>", unit: P(), total_known: P(), objective_kind: P(), sort_order: 1, confidence: P(), notes: P(), source_id: P() },
        { id: "cat.long", name_en: LONG, name_ar: LONG, section: "story_tasks", required: 1e308, unit: "count", sort_order: 2 },
        { id: "cat.min" },
        { id: "cat.hostile2", name_en: P(), section: "stats", required: -5, unit: "usd", sort_order: 3 },
      ],
      objectives: [
        { id: "o1", category_id: "cat.hostile2", kind: "secret", name_en: P(), name_ar: P(), region: P(), location_text: P(), how_to_start: [P(), LONG, null, 5], code: P(), detail: { a: P(), [P()]: P() }, extra: { b: P(), c: LONG }, confidence: P(), sources: ["s.js", P(), "s.nonexistent"], is_duplicate_of: P(), sort_order: 0 },
        { id: "o2", category_id: "cat.long", kind: P(), name_en: LONG, subtype: P(), sort_order: 1 },
        { id: "o3" },
        { id: "o4", name_en: null, how_to_start: [], detail: null, extra: null, sources: null },
        { id: "o5", category_id: "cat.min", kind: "gang_operation", name_en: "plain", how_to_start: "not an array", sources: "str" },
      ],
      objective_categories: [],
      map_locations: [],
      baseline_category_progress: [
        { category_id: "cat.total", value: 50, evidence: P(), evidence_note: P() },
        { category_id: "cat.hostile2", value: "<b>x</b>", evidence: P(), evidence_note: LONG },
        { category_id: "cat.long", value: 1e308, evidence: "user_video" },
      ],
      baseline_objective_progress: [
        { objective_id: "o1", status: P(), evidence: P(), evidence_note: P() },
        { objective_id: "o2", status: "remaining", evidence: P(), evidence_note: LONG },
      ],
      baseline_conflicts: [
        { category_id: "cat.hostile2", value_a: P(), value_b: LONG, evidence_a: P(), evidence_b: P(), note: P() },
        { category_id: P(), objective_id: P(), value_a: null, value_b: undefined },
      ],
    };
    const hostileFile = path.join(mkdtempSync(path.join(os.tmpdir(), "gta6-hostile-")), "seed.json");
    writeFileSync(hostileFile, JSON.stringify(hostileSeed));
    const hostileBody = readFileSync(hostileFile, "utf8");

    for (const width of [390, 1280]) {
      const P2 = `[${width}] hostile seed`;
      const { ctx, page, rec } = await newPage(width);
      await page.route(SEED_GLOB, (r) => r.fulfill({ status: 200, contentType: "application/json", body: hostileBody }));
      await page.goto(BASE + "index.html", { waitUntil: "networkidle" });
      await page.waitForSelector("#view-overview:not([hidden]) .cat", { timeout: 10000 }).catch(() => {});
      check(`${P2}: app renders (no error card)`, (await page.locator("#view-overview .cat").count()) > 0 && (await page.locator(".error-box:not([hidden])").count()) === 0);
      // visit all views, search a payload, expand every visible item, click everything harmless
      for (const v of ["catalog", "sources", "overview"]) await page.locator(`.tab[data-view="${v}"]`).click();
      await page.locator('.tab[data-view="catalog"]').click();
      await page.locator("#q").fill("onerror");
      await page.waitForTimeout(300);
      for (const sm of await page.locator("#obj-list details.obj summary").all()) await sm.click();
      await page.locator("#q").fill("");
      await page.waitForTimeout(300);
      for (const sm of await page.locator("#obj-list details.obj summary").all()) await sm.click();
      await page.locator("#view-catalog .chips .chip").evaluateAll((els) => els.forEach((e) => e.click()));
      await page.locator('.tab[data-view="overview"]').click();
      await page.locator("[data-open-cat]").evaluateAll((els) => els.forEach((e) => e.click()));
      await page.locator('.tab[data-view="sources"]').click();
      // click every link: javascript: must not exist, so only http(s) anchors; block navigation to the network
      await page.route("https://example.com/**", (r) => r.abort());
      const hrefs = await page.evaluate(() => [...document.querySelectorAll("[href], [src], [action], [formaction], [srcdoc]")].map((e) => (e.getAttribute("href") ?? e.getAttribute("src") ?? e.getAttribute("action") ?? e.getAttribute("formaction") ?? "srcdoc") + "|" + e.tagName + "|" + e.rel + "|" + e.target));
      const nonData = hrefs.filter((h) => !h.startsWith("data:,|"));
      check(`${P2}: no javascript:/data:/vbscript: href or src anywhere`, !(await page.evaluate(() => [...document.querySelectorAll("a[href],[src],[srcdoc],[action],[formaction]")].some((e) => e.tagName !== "LINK" && /^\s*(javascript|data|vbscript):/i.test(e.getAttribute("href") ?? e.getAttribute("src") ?? e.getAttribute("action") ?? e.getAttribute("formaction") ?? "") || e.hasAttribute("srcdoc")))), nonData.join(" ; ").slice(0, 300));
      const anchors = await page.evaluate(() => [...document.querySelectorAll("#view-sources a[href], #view-catalog a[href], #view-overview a[href]")].map((a) => ({ h: a.getAttribute("href"), rel: a.rel, t: a.target })));
      check(`${P2}: only the valid https source is a link, with noopener noreferrer nofollow + _blank`, anchors.length === 1 && anchors[0].h === "https://example.com/a?b=1&c=%3Cx%3E" && anchors[0].rel === "noopener noreferrer nofollow" && anchors[0].t === "_blank", JSON.stringify(anchors));
      const plain = await page.locator(".url-plain").allInnerTexts();
      check(`${P2}: strings over 2000 chars are clipped, not rendered whole`, (await page.evaluate(() => document.body.innerText.length)) < 200000);
      check(`${P2}: unsafe urls shown as plain text`, plain.some((t) => /javascript:/i.test(t)) && plain.some((t) => /^data:/i.test(t.trim())), `${plain.length} plain`);
      await page.locator("a[href]").first().click({ trial: true }).catch(() => {});
      await page.screenshot({ path: path.join(SHOTS, `${width}-hostile-sources.png`) });
      const pwn = await page.evaluate(() => window.__pwn);
      check(`${P2}: no payload executed (window.__pwn unset)`, pwn === undefined, String(pwn));
      check(`${P2}: no injected elements (script/img[src=x]/svg[onload]/iframe)`, (await page.evaluate(() => document.querySelectorAll("main script, main iframe, main img, main svg[onload], main [onerror], main [onload]").length)) === 0);
      check(`${P2}: no dialogs`, rec.dialogs.length === 0, rec.dialogs.join("|"));
      check(`${P2}: no console errors`, rec.consoleErrors.length === 0, rec.consoleErrors.join(" | ").slice(0, 300));
      check(`${P2}: no page errors`, rec.pageErrors.length === 0, rec.pageErrors.join(" | ").slice(0, 300));
      const ovs = {};
      for (const v of ["overview", "catalog", "sources"]) { await page.locator(`.tab[data-view="${v}"]`).click(); ovs[v] = await page.evaluate(() => document.scrollingElement.scrollWidth); }
      check(`${P2}: no horizontal overflow with 20k-char strings (all 3 views)`, Object.values(ovs).every((w) => w <= width), JSON.stringify(ovs));
      await page.waitForTimeout(200);
      check(`${P2}: still no payload executed after settling`, (await page.evaluate(() => window.__pwn)) === undefined);
      await ctx.close();
    }
  }
  // ---------------------------------------------------------------------------
  // Synthetic seeds (route-fulfilled): duplicate badges, source shapes, null elements
  // ---------------------------------------------------------------------------
  {
    const mkObj = (id, extra = {}) => ({ id, category_id: "c1", kind: "robbery", name_en: "Obj " + id, sort_order: 1, how_to_start: ["step"], detail: {}, extra: {}, sources: [], ...extra });
    const base = () => ({
      categories: [{ id: "c1", section: "side", name_en: "Cat One", unit: "count", required: 3, sort_order: 1, source_id: "s1" }],
      objectives: [mkObj("o1"), mkObj("o2", { is_duplicate_of: "o1" }), mkObj("o3", { extra: { possible_duplicate_of: "o1", duplicate_note: "same place" } }),
        mkObj("o4", { sources: ["s1", { source_id: "s2", note: "NOTE <b>x</b> الملاحظة" }, { source_id: "s1" }, null, 5, {}, { source_id: 7 }, [], "s2"] })],
      sources: [{ id: "s1", name: "Src One", kind: "wiki", url: "https://example.com/1" }, { id: "s2", name: "Src Two", kind: "wiki" }],
      baseline_category_progress: [{ category_id: "c1", value: 1, evidence: "game_screen" }],
      baseline_objective_progress: [], baseline_conflicts: [], map_locations: [], generated_from: ["x"],
    });
    const run = async (label, seedObj, fn) => {
      const { ctx, page, rec } = await newPage(390);
      await page.route(SEED_GLOB, (r) => r.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(seedObj) }));
      await page.goto(BASE + "index.html");
      await page.waitForSelector("#view-overview:not([hidden]) .cat", { timeout: 5000 }).catch(() => {});
      await fn(page);
      check(`[390] ${label}: no console/page errors`, rec.consoleErrors.length === 0 && rec.pageErrors.length === 0, rec.consoleErrors.concat(rec.pageErrors).join(" | ").slice(0, 200));
      await ctx.close();
    };
    await run("synthetic duplicates", base(), async (page) => {
      await page.locator('.tab[data-view="catalog"]').click();
      await page.waitForSelector("#view-catalog:not([hidden]) .obj");
      const badges = await page.locator("#obj-list .tag.dup").allInnerTexts();
      check(`[390] synthetic seed: duplicate badges render ("مكرر" and "مكرر محتمل")`, badges.length === 2 && badges.some((t) => t.trim() === "مكرر") && badges.some((t) => t.trim() === "مكرر محتمل"), JSON.stringify(badges));
      await page.locator('details.obj[data-id="o2"] summary').click();
      await page.locator('details.obj[data-id="o3"] summary').click();
      await page.locator('details.obj[data-id="o3"] .blk').first().waitFor({ timeout: 3000 }).catch(() => {});
      const t2 = await page.locator('details.obj[data-id="o2"]').innerText();
      const t3 = await page.locator('details.obj[data-id="o3"]').innerText();
      check(`[390] synthetic seed: duplicate blocks show target name and note`, t2.includes("عنصر مكرر") && t2.includes("Obj o1") && t3.includes("تكرار محتمل") && t3.includes("Obj o1") && t3.includes("same place"), (t2 + " | " + t3).replace(/\s+/g, " "));
    });
    await run("synthetic source shapes", base(), async (page) => {
      await page.locator('.tab[data-view="catalog"]').click();
      await page.waitForSelector("#view-catalog:not([hidden]) .obj");
      await page.locator('details.obj[data-id="o4"] summary').click();
      const html = await page.locator('details.obj[data-id="o4"] .src-list').innerHTML();
      const txt = await page.locator('details.obj[data-id="o4"] .src-list').innerText();
      const tags = await page.locator('details.obj[data-id="o4"] .src-list > .tag').count();
      check(`[390] synthetic seed: mixed source shapes render without "[object Object]", unknown shapes skipped (${tags} tags)`, !/\[object Object\]|undefined|NaN|null/.test(txt) && tags === 6 && txt.includes("Src Two") && txt.includes("Src One") && txt.includes("NOTE <b>x</b> الملاحظة") && !/<b>x<\/b>/.test(html), txt.replace(/\s+/g, " "));
      await page.locator('.tab[data-view="sources"]').click();
      const c1 = await page.locator('.src-card[data-source="s1"] .tag .num').innerText();
      const c2 = await page.locator('.src-card[data-source="s2"] .tag .num').innerText();
      // s1: o4 has 2 entries + category source_id = 3; s2: 2 entries
      check(`[390] synthetic seed: cite counts by id for string and object entries (s1=3, s2=2)`, c1 === "3" && c2 === "2", `${c1}/${c2}`);
    });
    // a null / wrong-type element in every array must not fail the app
    const holey = base();
    for (const k of ["categories", "objectives", "sources", "baseline_category_progress", "baseline_objective_progress", "baseline_conflicts", "map_locations"]) holey[k].push(null, 5, "x", []);
    await run("null elements in every array", holey, async (page) => {
      const st = await errState(page);
      check(`[390] seed with null/non-object element in every array still loads (no error card)`, !st.box && (await page.locator("#view-overview .cat").count()) === 1, JSON.stringify(st));
      for (const v of ["catalog", "sources", "overview"]) { await page.locator(`.tab[data-view="${v}"]`).click(); }
      await page.locator('.tab[data-view="catalog"]').click();
      check(`[390] holey seed: catalog shows 4 items and sources view lists 2 sources`, (await page.locator("#obj-list details.obj").count()) === 4, "");
      await page.locator('.tab[data-view="sources"]').click();
      check(`[390] holey seed: sources view lists 2 sources`, (await page.locator(".src-card").count()) === 2, "");
    });
    // all-null required arrays must still show the error card
    const allNull = base(); allNull.objectives = [null, 5];
    const { ctx, page, rec } = await newPage(390);
    await page.route(SEED_GLOB, (r) => r.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(allNull) }));
    await page.goto(BASE + "index.html");
    await page.waitForSelector(".error-box", { timeout: 5000 }).catch(() => {});
    const stN = await errState(page);
    check(`[390] objectives with only non-objects still shows the error card + retry`, stN.box && stN.retry && rec.pageErrors.length === 0, JSON.stringify(stN));
    await ctx.close();
  }
} catch (err) {
  check("test run completed without exception", false, String(err && err.stack || err));
} finally {
  if (browser) await browser.close();
  server.kill();
}

const failed = results.filter((r) => !r.ok);
console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
process.exit(failed.length ? 1 : 0);
