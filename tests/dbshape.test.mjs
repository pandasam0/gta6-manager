// Loads supabase/bundle.sql into a throwaway Postgres, dumps rows as PostgREST would, runs buildSeed and compares with data/seed/seed.json.
import { execSync } from "node:child_process"; import { readFileSync, mkdtempSync, rmSync, chmodSync } from "node:fs"; import { createRequire } from "node:module"; import os from "node:os"; import path from "node:path";
const require = createRequire(import.meta.url); const { buildSeed, DETAIL } = require("../js/dbshape.js");
const root = path.resolve(path.dirname(new URL(import.meta.url).pathname), "..");
const B = "/usr/lib/postgresql/16/bin"; const d = mkdtempSync("/tmp/dbs."); const port = 54420;
const sh = (c) => execSync(c, { stdio: "pipe", encoding: "utf8", maxBuffer: 1 << 28 });
let fail = 0; const check = (n, ok, x = "") => { console.log((ok ? "PASS  " : "FAIL  ") + n + (ok ? "" : " " + x)); if (!ok) fail++; };
try {
  sh("id postgres >/dev/null 2>&1 || useradd -r -M -s /usr/sbin/nologin postgres; chmod 755 " + d + "; chown postgres " + d);
  const as = (c) => sh(`runuser -u postgres -- ${c}`);
  as(`${B}/initdb -D ${d}/pg -U postgres --auth=trust -E UTF8 --locale=C.UTF-8`); sh(`mkdir ${d}/s && chown postgres ${d}/s`);
  as(`${B}/pg_ctl -D ${d}/pg -l ${d}/log -w -o "-p ${port} -k ${d}/s -c listen_addresses=''" start`);
  const P = `${B}/psql -h ${d}/s -p ${port} -U postgres -X -q -v ON_ERROR_STOP=1`;
  sh(`${P} -d postgres -c 'create database t'`); sh(`${P} -d t -f ${root}/tests/auth_stub.sql`); sh(`${P} -d t -f ${root}/supabase/bundle.sql 2>&1`);
  const rows = {};
  for (const t of ["sources", "completion_categories", "objectives", "objective_sources", "objective_categories", "map_locations", ...DETAIL])
    rows[t] = JSON.parse(sh(`${P} -d t -At -c "select coalesce(json_agg(row_to_json(tt)),'[]') from ${t} tt" `).trim() || "[]");
  if (process.env.DUMP_ROWS) (await import("node:fs")).writeFileSync(process.env.DUMP_ROWS, JSON.stringify(rows));
  const seed = JSON.parse(readFileSync(root + "/data/seed/seed.json", "utf8"));
  const out = buildSeed(rows, seed);
  check("objectives 544", out.objectives.length === 544, out.objectives.length);
  check("categories count", out.categories.length === seed.categories.length);
  check("sources count", out.sources.length === seed.sources.length);
  check("map_locations count", out.map_locations.length === seed.map_locations.length);
  check("objective_categories count", out.objective_categories.length === seed.objective_categories.length);
  const sm = new Map(seed.objectives.map((o) => [o.id, o])); let bad = 0, ex = "";
  for (const o of out.objectives) {
    const s = sm.get(o.id); if (!s) { bad++; continue; }
    for (const k of ["kind", "name_en", "name_ar", "category_id", "confidence", "region", "location_text", "subtype", "legacy_id"]) if ((o[k] ?? null) !== (s[k] ?? null)) { bad++; ex = o.id + "." + k; }
    if (JSON.stringify(o.how_to_start) !== JSON.stringify(s.how_to_start)) { bad++; ex = o.id + ".how_to_start"; }
    if ((o.detail?.table ?? null) !== (s.detail?.table ?? null)) { bad++; ex = o.id + ".detail"; }
    if (o.sources.length !== s.sources.length) { bad++; ex = o.id + ".sources"; }
  }
  check("objective fields match seed", bad === 0, bad + " " + ex);
  const catBad = out.categories.filter((c) => { const s = seed.categories.find((x) => x.id === c.id); return !s || c.name_en !== s.name_en || c.section !== s.section || c.required !== s.required; }).length;
  check("category fields match seed", catBad === 0, catBad);
} finally { try { sh(`runuser -u postgres -- ${B}/pg_ctl -D ${d}/pg -m fast stop`); } catch {} rmSync(d, { recursive: true, force: true }); }
console.log(fail ? "FAILED " + fail : "ALL PASSED"); process.exit(fail ? 1 : 0);
