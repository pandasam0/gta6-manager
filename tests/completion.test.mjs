// Completion data + engine: data check, matchers, real-OCR frames, a full simulated playthrough to 100% and platinum,
// and (when the Kotlin harness is built) JS vs Kotlin parity on the same scenarios.
// Run: node tests/completion.test.mjs        (exit code 1 on any FAIL)
import { execFileSync } from "node:child_process"; import { readFileSync, writeFileSync, existsSync, mkdtempSync } from "node:fs";
import { createRequire } from "node:module"; import path from "node:path"; import os from "node:os";
const require = createRequire(import.meta.url);
const root = path.resolve(path.dirname(new URL(import.meta.url).pathname), "..");
const C = require(root + "/js/completion.js");
const D = JSON.parse(readFileSync(root + "/data/completion/gta6-completion.json", "utf8"));
let pass = 0, fail = 0; const quiet = !!process.env.QUIET;
const check = (n, ok, x = "") => { if (ok) { pass++; if (!quiet) console.log("PASS  " + n); } else { fail++; console.log("FAIL  " + n + " " + x); } };
const ev = (t) => C.readScreen(D, t);
const key = (es) => es.map((e) => e.type + ":" + (e.mission_id || e.trophy_id || e.category_id + "=" + e.current + "/" + e.total)).sort().join(",");

// 1. Data is valid and both copies (site + TV asset) are fresh.
try { execFileSync("node", [root + "/scripts/build_completion.mjs", "--check"], { stdio: "pipe" }); check("data: build --check (valid, site and TV copies fresh)", true); }
catch (e) { check("data: build --check", false, String(e.stdout || e)); }
const tvCopy = JSON.parse(readFileSync(root + "/tv-app/app/src/main/assets/completion.json", "utf8"));
check("data: TV asset identical to site copy", JSON.stringify(tvCopy) === JSON.stringify(D));
check("data: 91 missions, 55 trophies, weights sum 100", D.missions.length === 91 && D.trophies.length === 55 && Math.abs(D.categories.reduce((a, c) => a + c.weight_pct, 0) - 100) < 1e-9);

// 2. Matchers on clean text.
for (const m of D.missions) {
  const e = ev("MISSION PASSED\n" + m.name_en);
  if (!(e.length === 1 && e[0].mission_id === m.id)) { check("clean mission " + m.name_en, false, key(e)); }
}
check("clean: every mission name is recognised after MISSION PASSED", true);
check("clean: OCR slips in header still match", ev("MISSI0N PASSFD\nGone Fishing")[0]?.mission_id === "mission.c1.02");
check("clean: one wrong letter in a long name still matches", ev("MISSION PASSED\nGone Fishinq")[0]?.mission_id === "mission.c1.02");
check("clean: mission name without MISSION PASSED does nothing", ev("Gone Fishing").length === 0);
check("clean: MISSION FAILED does nothing", ev("MISSION FAILED\nGone Fishing").filter((x) => x.type === "mission_passed").length === 0);
let trOk = 0, trShort = [];
for (const t of D.trophies) { const e = ev("You've earned a trophy.\n" + t.name_en); if (e.some((x) => x.trophy_id === t.id)) trOk++; else trShort.push(t.name_en); }
check(`clean: trophy pop-ups recognised ${trOk}/55`, trOk + trShort.length === 55 && trShort.every((n) => C.letters(n).length < 5), trShort.join("|"));
check("clean: trophy name with no trophy word does nothing", ev("Just Like Paradise").length === 0);
check("clean: counter matched to its category", ev("Cocaine Flamingos\n12/125")[0]?.category_id === "cat.cocaine_flamingos");
check("clean: counter with unknown total does nothing", ev("Cocaine Flamingos\n12/7").length === 0);
check("clean: plain help text does nothing", ev("Press R2 to accelerate.").length === 0);

// 3. Real OCR of synthetic stream frames (tests/ocr/make_frames.py). Subtitle region is never used for progress.
const frames = JSON.parse(readFileSync(root + "/tests/ocr/frames.json", "utf8"));
const byKind = {};
for (const f of frames) {
  const got = []; for (const [rid, txt] of Object.entries(f.regions)) if (rid !== "subtitle" && txt) got.push(...ev(txt));
  const want = ["mission", "trophy", "counter"].includes(f.kind) ? ev(f.clean) : [];
  const ok = key(got) === key(want);
  (byKind[f.kind] ||= { ok: 0, n: 0, bad: [] }).n++; if (ok) byKind[f.kind].ok++; else byKind[f.kind].bad.push(`#${f.id} want[${key(want)}] got[${key(got)}] ocr=${JSON.stringify(f.regions)}`);
}
for (const [k, r] of Object.entries(byKind)) check(`ocr frames ${k}: ${r.ok}/${r.n} give the same result as clean text`, r.ok === r.n, "\n   " + r.bad.slice(0, 5).join("\n   "));
const ocrResults = Object.fromEntries(Object.entries(byKind).map(([k, r]) => [k, r.ok + "/" + r.n]));

// 4. Full simulated playthrough: OCR'd mission screens in story order, counters climbing, trophy pop-ups.
{
  const ocrMission = new Map(frames.filter((f) => f.kind === "mission").map((f) => [f.clean.split("\n")[1], f.regions.mission]));
  let s = C.normState({}); let last = C.progress(D, s); let mono = true; const alertsAt = [];
  check("play: start is 0% with Prologue next", last.pct100 === 0 && last.story.next.id === "mission.c1.01" && C.summary(D, last)[0].startsWith("ما بديت"));
  const counters = D.categories.filter((c) => c.id !== "cat.story");
  for (const [i, m] of D.missions.entries()) {
    const before = s;
    s = C.apply(s, ev(ocrMission.get(m.name_en) || "MISSION PASSED\n" + m.name_en));
    for (const a of C.newAlerts(D, before, s)) alertsAt.push(a.id + "@" + m.id);
    if (i % 3 === 0) for (const c of counters) { // a bit of everything between missions
      const step = Math.ceil(c.required / 60); const cur = Math.min(c.required, (Number(s.categoryValues[c.id]) || 0) + step);
      s.categoryValues[c.id] = cur;
    }
    const p = C.progress(D, s); if (p.pct100 < last.pct100) mono = false; last = p;
    if (!s.missionsDone.has(m.id)) { check("play: mission screen read for " + m.name_en, false); break; }
  }
  check("play: all 91 missions recorded from OCR'd screens", s.missionsDone.size === 91);
  check("play: % never goes down", mono);
  check("play: alerts fire only for real missables (exactly the two story ones)", alertsAt.length === 2, alertsAt.join(" "));
  check("play: alert before Tourist Trap fires as it becomes next", alertsAt.includes("warn.tourist-trap-cash@mission.c1.19"), alertsAt.join(" "));
  check("play: alert before Checking Out fires as it becomes next", alertsAt.includes("warn.checking-out@mission.c2.10"), alertsAt.join(" "));
  const mid = C.progress(D, s);
  check("play: story done, not 100% while counters are short", mid.story.done === 91 && mid.pct100 < 100);
  for (const c of counters) s.categoryValues[c.id] = c.required;
  let p = C.progress(D, s);
  check("play: everything done = 100%", p.pct100 === 100, String(p.pct100));
  check("play: platinum once every trophy is earned", (() => { for (const t of D.trophies) s.trophiesEarned.add(t.id); p = C.progress(D, s); return p.trophies.platinum && p.trophies.earned === 54; })());
  check("play: final summary says done", C.summary(D, p)[1].includes("البلاتينيوم"), C.summary(D, p).join(" | "));
  const derived = C.progress(D, Object.assign(C.normState({}), { missionsDone: s.missionsDone, categoryValues: s.categoryValues })).trophies;
  const linked = D.trophies.filter((t) => t.grade !== "platinum" && ["mission", "category", "percent100"].includes(t.link?.type)).length;
  check(`play: with no pop-ups at all, every trophy tied to a mission, a counter or 100% is worked out (${derived.earned}/${linked})`, derived.earned === linked, String(derived.earned));
  check("play: game's own % wins over the estimate", C.progress(D, { gamePct100: 42.3 }).pct100 === 42.3 && C.progress(D, { gamePct100: 42.3 }).pct100_source === "game");
  check("play: Tourist Trap alert gone once that mission is passed", !C.progress(D, { missionsDone: D.missions.slice(0, 20).map((m) => m.id) }).next_steps.some((x) => x.id === "warn.tourist-trap-cash"));
  check("play: alerts don't repeat for an unchanged state", C.newAlerts(D, s, s).length === 0);
  check("play: reading the same screen twice changes nothing", JSON.stringify([...C.apply(s, ev("MISSION PASSED\nGone Fishing")).missionsDone].sort()) === JSON.stringify([...s.missionsDone].sort()));
  check("play: a lower counter reading never lowers progress", C.apply({ categoryValues: { "cat.cocaine_flamingos": 50 } }, ev("Cocaine Flamingos\n12/125")).categoryValues["cat.cocaine_flamingos"] === 50);
}

// 5. JS vs Kotlin (TV engine) on the same scenarios. Needs: (cd tests/kotlin-completion && gradle installDist)
{
  const bin = root + "/tests/kotlin-completion/build/install/completion-parity/bin/completion-parity";
  if (!existsSync(bin)) { console.log("SKIP  parity: Kotlin harness not built"); }
  else {
    let seed = Number(process.env.SEED || 1); const rnd = () => ((seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648);
    const pick = (a) => a[Math.floor(rnd() * a.length)];
    const texts = frames.flatMap((f) => Object.entries(f.regions).filter(([r, t]) => r !== "subtitle" && t).map(([, t]) => t));
    const scen = [];
    for (let i = 0; i < 120; i++) {
      const n = Math.floor(rnd() * 92); const st = { missionsDone: D.missions.slice(0, n).map((m) => m.id).filter(() => rnd() > 0.05),
        trophiesEarned: D.trophies.filter(() => rnd() < 0.2).map((t) => t.id),
        categoryValues: Object.fromEntries(D.categories.filter(() => rnd() < 0.6).map((c) => [c.id, Math.floor(rnd() * (c.required + 5))])) };
      if (rnd() < 0.15) st.gamePct100 = Math.round(rnd() * 1000) / 10;
      if (rnd() < 0.1) st.storyPct = Math.round(rnd() * 1000) / 10; else if (rnd() < 0.08) st.storyPct = 100;
      scen.push({ state: st, texts: Array.from({ length: Math.floor(rnd() * 6) }, () => pick(texts)) });
    }
    const tmp = mkdtempSync(os.tmpdir() + "/par."); writeFileSync(tmp + "/s.json", JSON.stringify(scen));
    execFileSync(bin, [root + "/data/completion/gta6-completion.json", tmp + "/s.json", tmp + "/k.json"], { stdio: "pipe" });
    const K = JSON.parse(readFileSync(tmp + "/k.json", "utf8")); let bad = [];
    scen.forEach((sc, i) => {
      const start = C.normState(sc.state); let s = start; const events = [];
      for (const t of sc.texts) { const e = ev(t); events.push(e); s = C.apply(s, e); }
      const p = C.progress(D, s);
      const J = { events, pct100: p.pct100, pct100_estimate: p.pct100_estimate, pct100_source: p.pct100_source, story_done: p.story.done, story_pct: p.story.pct,
        next: p.story.next?.id ?? null, last: p.story.last?.id ?? null, trophies_earned: p.trophies.earned, trophies_total: p.trophies.total, platinum: p.trophies.platinum,
        trophy_pct: p.trophies.pct, trophy_status: Object.fromEntries([...p.trophies.status].sort()), steps: p.next_steps.map((x) => ({ id: x.id, text_ar: x.text_ar, type: x.type })),
        summary: C.summary(D, p), alerts: C.newAlerts(D, start, s).map((x) => x.id), missions_done: [...s.missionsDone].sort(), trophies_seen: [...s.trophiesEarned].sort(),
        values: Object.fromEntries(Object.entries(s.categoryValues).map(([k, v]) => [k, Number(v)]).sort()) };
      const k = K[i]; k.trophy_status = Object.fromEntries(Object.entries(k.trophy_status).sort()); k.steps = k.steps.map((x) => ({ id: x.id, text_ar: x.text_ar, type: x.type }));
      k.values = Object.fromEntries(Object.entries(k.values).sort());
      const canon = (v) => JSON.stringify(v, (_, x) => (x && typeof x === "object" && !Array.isArray(x) ? Object.fromEntries(Object.entries(x).sort()) : x));
      for (const f of Object.keys(J)) if (canon(J[f]) !== canon(k[f])) bad.push(`#${i}.${f} js=${JSON.stringify(J[f]).slice(0, 160)} kt=${JSON.stringify(k[f]).slice(0, 160)}`);
    });
    check(`parity: JS and Kotlin agree on ${scen.length} scenarios (events, %, trophies, steps, summary, alerts)`, bad.length === 0, "\n   " + bad.slice(0, 6).join("\n   "));
  }
}

console.log(`\ncompletion tests: ${pass} passed, ${fail} failed; real-OCR frames ${JSON.stringify(ocrResults)}`);
process.exit(fail ? 1 : 0);
