// Phase 1 end-to-end check for the read-only data browser (index.html).
// Run from the repo root:  node tests/e2e/phase1.mjs
// Starts its own static server (python3 -m http.server) on a free port and stops it at the end.
// Exit code 0 = all checks passed, 1 = at least one failure.
import { createRequire } from "node:module";
import { spawn } from "node:child_process";
import { createServer } from "node:net";
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";
import path from "node:path";

const require = createRequire(import.meta.url);
const { chromium } = require("playwright");

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const SHOTS = path.join(ROOT, "docs/screens");
mkdirSync(SHOTS, { recursive: true });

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
    try { const r = await fetch(url); if (r.ok) return; } catch {}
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
    check(`${P} Gang Operations counter 19/39`, gang.replace(/\s/g, "") === "19/39", gang);
    const bank = await page.locator('.cat[data-cat="cat.bank_jobs"] [data-role="counter"]').innerText();
    check(`${P} Bank Jobs baseline counter 15/22`, bank.replace(/\s/g, "") === "15/22", bank);
    const ca = await page.locator('.conflict[data-conflict="cat.bank_jobs"] [data-side="a"]').innerText();
    const cb = await page.locator('.conflict[data-conflict="cat.bank_jobs"] [data-side="b"]').innerText();
    check(`${P} Bank Jobs conflict shows 15 vs 12`, ca.trim() === "15" && cb.trim() === "12", `${ca} vs ${cb}`);
    const bankCardConflict = await page.locator('.cat[data-cat="cat.bank_jobs"] .cat-conflict').innerText();
    check(`${P} Bank Jobs card shows both values`, /15/.test(bankCardConflict) && /12/.test(bankCardConflict), bankCardConflict.slice(0, 80));
    const usd = await page.locator('.cat[data-cat="cat.marked_bills_fenced"] [data-role="counter"]').innerText();
    check(`${P} USD formatting`, usd.replace(/\s/g, "") === "$250,000/$250,000", usd);
    const pct = await page.locator('.cat[data-cat="cat.story"] [data-role="counter"]').innerText();
    check(`${P} percent formatting`, pct.replace(/\s/g, "") === "100%/100%", pct);
    const gangStats = await page.locator('.cat[data-cat="cat.gang_operations"] [data-role="item-stats"]').innerText();
    check(`${P} Gang Ops item stats (listed 39 / unknown 37)`, /39/.test(gangStats) && /37/.test(gangStats), gangStats.replace(/\s+/g, " ").slice(0, 90));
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
    check(`${P} all ${tabCount} nav tabs work (3 rounds)`, navOk && tabCount === 3);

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

    // Status counts: remaining 89, previously hit 42, completed 41, unknown 367
    await page.locator('.chip[data-kind="all"]').click();
    const expect = { remaining: 89, previously_hit: 42, completed: 41, unknown: 367 };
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
    check(`${P} search "Fleeca" returns results`, fleecaN > 0 && fleecaNames.every((n) => /fleeca/i.test(n)), `${fleecaN} results`);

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
    check(`${P} Ghost Ship steps render`, gSteps === 3, String(gSteps));

    // Code shown
    await q.fill("6769");
    await page.waitForTimeout(300);
    await page.locator("#obj-list details.obj summary").first().click();
    await page.locator("#obj-list details.obj .code").first().waitFor({ timeout: 3000 }).catch(() => {});
    const code = await page.locator("#obj-list details.obj .code").first().innerText();
    check(`${P} search by code 6769 and code renders`, code.trim() === "6769", code);

    // Duplicate marked
    await q.fill("Lombank - Ocean Beach");
    await page.waitForTimeout(300);
    const dupBadges = await page.locator("#obj-list .tag.dup").count();
    check(`${P} duplicate item marked`, dupBadges >= 1, `${dupBadges} badge(s)`);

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
      if (n !== 539 || (await page.locator("#clear-cat").count())) clearOk = false;
    }
    check(`${P} clear-category chip works (3 clicks)`, clearOk);

    // Sources
    await page.locator('.tab[data-view="sources"]').click();
    const nSrc = await page.locator(".src-card").count();
    check(`${P} sources listed (23)`, nSrc === 23, String(nSrc));
    if (vp.width === 390) {
      check(`${P} no horizontal overflow (sources)`, (await overflow()) <= 390, `scrollWidth=${await overflow()}`);
      await page.screenshot({ path: path.join(SHOTS, "390-sources.png") });
    } else {
      await page.screenshot({ path: path.join(SHOTS, "1280-sources.png") });
    }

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

  // Load-failure path: data file missing → friendly error, no page errors
  {
    const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
    const page = await ctx.newPage();
    const pageErrors = [];
    page.on("pageerror", (e) => pageErrors.push(String(e)));
    await page.route("**/data/seed/seed.json", (r) => r.fulfill({ status: 404, body: "nope" }));
    await page.goto(BASE + "index.html");
    await page.waitForSelector(".error-box", { timeout: 5000 }).catch(() => {});
    check("[390] missing data shows error state, no page errors", (await page.locator(".error-box").count()) === 1 && pageErrors.length === 0);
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
