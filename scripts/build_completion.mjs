// Builds data/completion/gta6-completion.json (and the TV app copy) from data/completion/src/*.json + data/seed/seed.json.
// Usage: node scripts/build_completion.mjs [--check]
//   --check: build in memory, validate, and fail if the committed files differ (used by tests and CI).
import { readFileSync, writeFileSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const rd = (p) => JSON.parse(readFileSync(path.join(ROOT, p), "utf8"));
export const OUT = "data/completion/gta6-completion.json";
export const TV_OUT = "tv-app/app/src/main/assets/completion.json";

export function build() {
  const seed = rd("data/seed/seed.json");
  const { missions } = rd("data/completion/src/missions.json");
  const { trophies } = rd("data/completion/src/trophies.json");
  const cats = rd("data/completion/src/categories.json");
  const meta = rd("data/completion/src/meta.json");
  const secrets = seed.objectives.filter((o) => o.kind === "secret").map((o) => ({
    id: o.id, name_en: o.name_en, location_ar: o.location_text || null, steps_ar: o.how_to_start || [],
    character: o.character_req || null, confidence: o.confidence,
  }));
  const side = seed.categories.filter((c) => c.section === "side").map((c) => ({
    id: c.id, name_en: c.name_en, name_ar: c.name_ar, kind: c.objective_kind,
    listed: seed.objectives.filter((o) => o.category_id === c.id).length, total_known: c.total_known ?? c.required ?? null,
  }));
  return {
    schema: 1,
    game: "Grand Theft Auto VI",
    generated_by: "scripts/build_completion.mjs",
    counts: { missions: missions.length, trophies: trophies.length, categories_100: cats.categories.length, secrets: secrets.length },
    roadmap: meta.roadmap, roadmap_source: meta.roadmap_source, platinum_facts_ar: meta.platinum_facts_ar,
    warnings: meta.warnings, ocr: meta.ocr, sources: meta.sources, weights_source: cats.weights_source,
    categories: cats.categories, missions, trophies, secrets, side_collections: side,
  };
}

const CONF = new Set(["official", "confirmed", "cross_checked", "single_source", "community_report", "unverified"]);

export function validate(d) {
  const errs = [];
  const need = (c, m) => { if (!c) errs.push(m); };
  const ids = new Set();
  const uniq = (id, where) => { need(typeof id === "string" && id.length, `${where}: missing id`); need(!ids.has(id), `${where}: duplicate id ${id}`); ids.add(id); };
  const ar = (s) => typeof s === "string" && /[\u0600-\u06FF]/.test(s);
  // missions
  need(d.missions.length === 91, `missions: expected 91, got ${d.missions.length}`);
  const perCh = [0, 22, 11, 26, 25, 7];
  for (let ch = 1; ch <= 5; ch++) {
    const l = d.missions.filter((m) => m.chapter === ch);
    need(l.length === perCh[ch], `chapter ${ch}: expected ${perCh[ch]}, got ${l.length}`);
    l.forEach((m, i) => need(m.order === i + 1, `${m.id}: order ${m.order} should be ${i + 1}`));
  }
  const missionNames = new Set();
  for (const m of d.missions) {
    uniq(m.id, "mission"); need(ar(m.name_ar), `${m.id}: name_ar not Arabic`); need(/^[\x20-\x7E]+$/.test(m.name_en), `${m.id}: name_en not plain ASCII`);
    need(CONF.has(m.confidence), `${m.id}: bad confidence`);
    const k = m.name_en.toUpperCase(); need(!missionNames.has(k), `duplicate mission name ${m.name_en}`); missionNames.add(k);
    need(Array.isArray(m.sources) && m.sources.length, `${m.id}: no sources`);
    for (const s of m.sources) need(d.sources.some((x) => x.id === s), `${m.id}: unknown source ${s}`);
  }
  // trophies
  need(d.trophies.length === 55, `trophies: expected 55, got ${d.trophies.length}`);
  const g = { platinum: 0, gold: 0, silver: 0, bronze: 0 };
  for (const t of d.trophies) {
    uniq(t.id, "trophy"); g[t.grade] = (g[t.grade] || 0) + 1;
    need(ar(t.name_ar) && ar(t.how_ar), `${t.id}: Arabic text missing`);
    need(t.missable === false, `${t.id}: missable must be false (PowerPyx: 0 missable)`);
    need(["auto", "quick", "grind"].includes(t.effort), `${t.id}: bad effort`);
    const L = t.link || {};
    if (L.type === "mission") need(d.missions.some((m) => m.id === L.id), `${t.id}: unknown mission ${L.id}`);
    if (L.type === "category") need(d.categories.some((c) => c.id === L.id), `${t.id}: unknown category ${L.id}`);
    if (L.type === "secret") need(d.secrets.some((s) => s.id === L.id), `${t.id}: unknown secret ${L.id}`);
    need(["mission", "category", "secret", "manual", "percent100", "all_trophies"].includes(L.type), `${t.id}: bad link type`);
  }
  need(g.platinum === 1 && g.gold === 2 && g.silver === 6 && g.bronze === 46, `trophy grades ${JSON.stringify(g)} != 1/2/6/46`);
  // categories
  let w = 0;
  for (const c of d.categories) {
    uniq(c.id, "category"); w += c.weight_pct;
    need(ar(c.name_ar) && ar(c.how_ar), `${c.id}: Arabic text missing`);
    need(Number(c.required) > 0, `${c.id}: required must be > 0`);
    need(c.weight_pct > 0, `${c.id}: weight must be > 0`);
  }
  need(w === 100, `category weights sum to ${w}, not 100`);
  // warnings, ocr
  for (const x of d.warnings) {
    uniq(x.id, "warning"); need(ar(x.text_ar), `${x.id}: Arabic text missing`);
    for (const k of ["before_mission", "after_mission"]) if (x[k]) need(d.missions.some((m) => m.id === x[k]), `${x.id}: unknown ${k} ${x[k]}`);
    if (x.affects) need(d.categories.some((c) => c.id === x.affects), `${x.id}: unknown category`);
  }
  for (const r of d.ocr.counters) {
    need(d.categories.some((c) => c.id === r.category_id), `ocr counter: unknown ${r.category_id}`);
    need(r.words.every((x) => /^[A-Z]+$/.test(x)), `ocr counter ${r.category_id}: words must be A-Z`);
  }
  for (const s of d.secrets) uniq(s.id, "secret");
  // no links/addresses or instructions inside Arabic text
  const all = JSON.stringify([d.missions, d.trophies, d.categories, d.warnings, d.roadmap]);
  need(!/https?:\/\//.test(all), "a URL leaked into display text");
  return errs;
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const d = build();
  const errs = validate(d);
  if (errs.length) { console.error("INVALID:\n- " + errs.join("\n- ")); process.exit(1); }
  const text = JSON.stringify(d, null, 1) + "\n";
  if (process.argv.includes("--check")) {
    let bad = 0;
    for (const p of [OUT, TV_OUT]) {
      let cur = ""; try { cur = readFileSync(path.join(ROOT, p), "utf8"); } catch {}
      if (cur !== text) { console.error(`${p} is out of date: run node scripts/build_completion.mjs`); bad = 1; }
    }
    if (bad) process.exit(1);
    console.log("completion data OK:", JSON.stringify(d.counts));
  } else {
    writeFileSync(path.join(ROOT, OUT), text); writeFileSync(path.join(ROOT, TV_OUT), text);
    console.log("wrote", OUT, "and", TV_OUT, JSON.stringify(d.counts));
  }
}
