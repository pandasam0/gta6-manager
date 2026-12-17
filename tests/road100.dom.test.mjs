// Loads index.html in jsdom (served locally, network to anything else refused) and checks the "road to 100%" panel:
// numbers, 2-line summary, missable alert, mission checklist saving and the trophy list.
// Needs jsdom: NODE_PATH=/path/to/node_modules node tests/road100.dom.test.mjs  (skips if jsdom is missing)
import { createServer } from "node:http"; import { readFileSync, existsSync } from "node:fs"; import path from "node:path"; import { createRequire } from "node:module";
const require = createRequire(import.meta.url);
const root = path.resolve(path.dirname(new URL(import.meta.url).pathname), "..");
let JSDOM; try { ({ JSDOM } = require(process.env.JSDOM_PATH || "jsdom")); } catch { console.log("SKIP  road100 DOM test: jsdom not installed"); process.exit(0); }
let pass = 0, fail = 0; const quiet = !!process.env.QUIET;
const check = (n, ok, x = "") => { if (ok) { pass++; if (!quiet) console.log("PASS  " + n); } else { fail++; console.log("FAIL  " + n + " " + x); } };
const types = { ".html": "text/html", ".js": "text/javascript", ".json": "application/json", ".css": "text/css" };
// mode "fresh": the seed without the owner's video baseline (a new player); mode "real": the seed as shipped.
let mode = "real";
const freshSeed = () => { const s = JSON.parse(readFileSync(root + "/data/seed/seed.json", "utf8")); s.baseline_category_progress = []; s.baseline_objective_progress = []; return JSON.stringify(s); };
const srv = createServer((q, r) => { const p = path.join(root, decodeURIComponent(q.url.split("?")[0]));
  if (mode === "fresh" && q.url.split("?")[0] === "/data/seed/seed.json") { r.writeHead(200, { "content-type": "application/json" }); return r.end(freshSeed()); } if (!p.startsWith(root) || !existsSync(p)) { r.writeHead(404); return r.end(); } r.writeHead(200, { "content-type": types[path.extname(p)] || "application/octet-stream" }); r.end(readFileSync(p)); });
await new Promise((ok) => srv.listen(0, "127.0.0.1", ok)); const base = `http://127.0.0.1:${srv.address().port}/`;

async function open(storage) {
  const dom = await JSDOM.fromURL(base + "index.html", { runScripts: "dangerously", resources: "usable", pretendToBeVisual: true,
    beforeParse(w) {
      w.fetch = (u, o) => { const url = new URL(String(u), base); if (url.origin !== new URL(base).origin) return Promise.reject(new Error("offline in test")); return fetch(url, o); };
      for (const [k, v] of Object.entries(storage || {})) w.localStorage.setItem(k, v);
      w.matchMedia = w.matchMedia || (() => ({ matches: false, addListener() {}, removeListener() {}, addEventListener() {}, removeEventListener() {} }));
      w.scrollTo = () => {};
    } });
  const w = dom.window;
  for (let i = 0; i < 100 && !w.document.querySelector("#road100"); i++) await new Promise((r) => setTimeout(r, 100));
  return w;
}

try {
  const D = JSON.parse(readFileSync(root + "/data/completion/gta6-completion.json", "utf8"));
  const C = require(root + "/js/completion.js"); const seed = JSON.parse(readFileSync(root + "/data/seed/seed.json", "utf8"));
  { // The owner's real baseline (from his 100% screen video): game %, story done, trophies.
    const vals = Object.fromEntries(seed.baseline_category_progress.filter((p) => p.value != null).map((p) => [p.category_id, Number(p.value)]));
    const got = seed.baseline_objective_progress.filter((p) => p.status === "completed").map((p) => p.objective_id);
    const P = C.progress(D, { categoryValues: vals, gamePct100: vals["cat.total"], storyPct: vals["cat.story"], trophiesEarned: D.trophies.map((t) => t.id).filter((id) => got.includes(id)) });
    const w0 = await open(); const q = (s) => w0.document.querySelector(s);
    check(`real baseline: panel shows the game's ${P.pct100}% and ${P.trophies.earned}/54 trophies`, q("#r-pct")?.textContent === P.pct100 + "%" && q("#r-trophies")?.textContent === `${P.trophies.earned}/54` && /شاشة اللعبة/.test(q("#r-pct-src")?.textContent || ""), [q("#r-pct")?.textContent, q("#r-trophies")?.textContent].join(" "));
    check(`real baseline: story ${vals["cat.story"]}% shows as ${P.story.done}/91 and the summary matches`, q("#r-story")?.textContent === `${P.story.done}/91` && q("#r-summary p")?.textContent === C.summary(D, P)[0], q("#r-summary")?.textContent);
    const boxes = [...w0.document.querySelectorAll(".ms-chk")];
    if (vals["cat.story"] >= 100) check("real baseline: story 100% shows every mission ticked and locked", boxes.length === 91 && boxes.every((b) => b.checked && b.disabled));
    w0.close();
  }
  mode = "fresh";
  let w = await open();
  const $ = (s) => w.document.querySelector(s);
  check("panel renders on the overview", !!$("#road100"));
  check("fresh start: 0% and 0/54 trophies and 0/91 story", $("#r-pct")?.textContent.trim() === "0%" && $("#r-trophies")?.textContent === "0/54" && $("#r-story")?.textContent === "0/91", [$("#r-pct")?.textContent, $("#r-trophies")?.textContent, $("#r-story")?.textContent].join(" "));
  check("summary: 2 lines, says not started and names Prologue", $("#r-summary")?.querySelectorAll("p").length === 2 && /ما بديت/.test($("#r-summary").textContent) && /Prologue/.test($("#r-summary").textContent));
  check("91 mission checkboxes and 55 trophy rows", w.document.querySelectorAll(".ms-chk").length === 91 && w.document.querySelectorAll(".tr-row").length === 55);
  const box = w.document.querySelector('.ms-chk[data-mission="mission.c1.01"]'); box.checked = true; box.dispatchEvent(new w.Event("change", { bubbles: true }));
  check("ticking Prologue saves it and moves the story to 1/91", JSON.parse(w.localStorage.getItem("gta6.missions.v1")).includes("mission.c1.01") && $("#r-story")?.textContent === "1/91");
  check("next step now names Gone Fishing", /Gone Fishing/.test($("#r-steps")?.textContent || ""));
  w.close();
  // Reopen with 19 missions done: Tourist Trap is next, so the missable alert shows at the top of the summary.
  w = await open({ "gta6.missions.v1": JSON.stringify(D.missions.slice(0, 19).map((m) => m.id)) });
  const s2 = w.document.querySelector("#r-summary p:nth-child(2)");
  check("missable alert: shown before Tourist Trap, in the summary and first in the steps", s2?.classList.contains("warn") && /انتبه/.test(s2.textContent) && w.document.querySelector("#r-steps li")?.classList.contains("warn"), s2?.textContent);
  check("trophy derived from missions shows as counted", w.document.querySelector('.tr-row[data-trophy="trophy.just-like-paradise"] b')?.textContent === "✓ محسوبة");
  check("summary line 1 says where you stopped", /وقفت بعد مهمة/.test(w.document.querySelector("#r-summary p")?.textContent || ""));
  w.close();
  w = await open({ "gta6.missions.v1": JSON.stringify(D.missions.map((m) => m.id)) });
  check("all 91 ticked: story 91/91 and no next mission", w.document.querySelector("#r-story")?.textContent === "91/91" && !/المهمة الجاية/.test(w.document.querySelector("#r-steps")?.textContent || ""));
  w.close();
} catch (e) { check("DOM test ran", false, String(e && e.stack || e)); }
srv.close(); void existsSync;
console.log(`\nroad100 DOM tests: ${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
