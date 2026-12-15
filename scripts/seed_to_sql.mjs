// Converts data/seed/seed.json into idempotent SQL for supabase/migrations/0001_schema.sql + 0003_data_model.sql
// (0003 adds objective_categories, map_locations.note/region, nullable completion_categories.required/counts_for_100).
// Usage (run from the repo root): node scripts/seed_to_sql.mjs data/seed/seed.json supabase/seed.sql
//
// - One transaction; every insert is `on conflict (pk) do update ... where <changed>` (or do nothing
//   for pure link tables), so running the file twice is a no-op the second time.
// - objectives.is_duplicate_of is a self-FK: rows are inserted without it, then set in a second pass.
// - Strings are emitted as standard SQL literals with doubled single quotes
//   (standard_conforming_strings=on, so backslashes are literal). jsonb values use '...'::jsonb.
// - Keys that have no column in the schema are dropped and reported on stderr (none are expected any more).
import fs from 'node:fs';
import path from 'node:path';

const [,, inPath, outPath] = process.argv;
if (!inPath || !outPath) {
  console.error('usage: node scripts/seed_to_sql.mjs <seed.json> <out.sql>');
  process.exit(2);
}
const seed = JSON.parse(fs.readFileSync(inPath, 'utf8'));

// Column lists mirror supabase/migrations/0001_schema.sql (server-managed columns such as
// created_at/updated_at are left to their defaults).
const TABLES = {
  sources: { pk: ['id'], cols: ['id', 'name', 'url', 'kind', 'reuse_terms', 'last_checked', 'notes'] },
  completion_categories: { pk: ['id'], cols: ['id', 'name_en', 'name_ar', 'section', 'required', 'total_known', 'unit',
    'counts_for_100', 'objective_kind', 'sort_order', 'confidence', 'source_id', 'notes'] },
  objectives: { pk: ['id'], cols: ['id', 'kind', 'subtype', 'category_id', 'name_en', 'name_ar', 'region', 'location_text',
    'how_to_start', 'code', 'character_req', 'missable', 'counts_for_100', 'counts_for_platinum', 'confidence',
    'legacy_id', 'extra', 'sort_order'], jsonb: ['how_to_start', 'extra'] },
  objective_categories: { pk: ['objective_id', 'category_id'], cols: ['objective_id', 'category_id'] },
  objective_sources: { pk: ['objective_id', 'source_id'], cols: ['objective_id', 'source_id', 'note'] },
  robberies: { pk: ['objective_id'], cols: ['objective_id', 'robbery_type', 'brand'] },
  gang_operations: { pk: ['objective_id'], cols: ['objective_id', 'gang'] },
  trophies: { pk: ['objective_id'], cols: ['objective_id', 'grade', 'group_name', 'psn_trophy_id', 'description', 'requires_online'] },
  secrets: { pk: ['objective_id'], cols: ['objective_id', 'group_name', 'time_window', 'reward', 'repeatable'] },
  watches: { pk: ['objective_id'], cols: ['objective_id', 'brand', 'model', 'variant'] },
  vehicles: { pk: ['objective_id'], cols: ['objective_id', 'vehicle_class', 'manufacturer', 'storable', 'modifiable', 'counts_for_waink'] },
  collectibles: { pk: ['objective_id'], cols: ['objective_id', 'collection', 'set_size', 'rarity', 'value_usd'] },
  animals: { pk: ['objective_id'], cols: ['objective_id', 'habitat'] },
  weapons: { pk: ['objective_id'], cols: ['objective_id', 'weapon_class'] },
  map_locations: { pk: ['id'], cols: ['id', 'objective_id', 'label', 'layer', 'coord_system', 'x', 'y', 'external_url',
    'observed_done', 'source_id', 'confidence', 'note', 'region'] },
  baseline_category_progress: { pk: ['category_id'], cols: ['category_id', 'value', 'evidence', 'evidence_note', 'observed_at'] },
  baseline_objective_progress: { pk: ['objective_id'], cols: ['objective_id', 'status', 'evidence', 'evidence_note'] },
  baseline_conflicts: { pk: ['id'], cols: ['id', 'category_id', 'objective_id', 'value_a', 'evidence_a', 'value_b', 'evidence_b', 'note'] },
};
const DETAIL_TABLES = ['robberies', 'gang_operations', 'trophies', 'secrets', 'watches', 'vehicles', 'collectibles', 'animals', 'weapons'];

const dropped = {};
const warnDrop = (table, key) => { dropped[`${table}.${key}`] = (dropped[`${table}.${key}`] || 0) + 1; };

const lit = (v, jsonb = false) => {
  if (v === undefined || v === null) return 'null';
  if (jsonb) return `'${JSON.stringify(v).replace(/'/g, "''")}'::jsonb`;
  if (typeof v === 'boolean') return v ? 'true' : 'false';
  if (typeof v === 'number') {
    if (!Number.isFinite(v)) throw new Error(`non-finite number ${v}`);
    return String(v);
  }
  if (typeof v === 'string') {
    if (v.includes('\u0000')) throw new Error('NUL byte in string');
    return `'${v.replace(/'/g, "''")}'`;
  }
  // objects in non-jsonb columns are a data error
  throw new Error(`cannot encode ${typeof v} ${JSON.stringify(v)}`);
};

// Only columns present in at least one row are written, so column defaults survive for the rest.
function upsert(table, rows, { onlyCols, doNothing = false } = {}) {
  const def = TABLES[table];
  if (!rows.length) return `-- ${table}: no rows\n`;
  const known = new Set(def.cols);
  for (const r of rows) for (const k of Object.keys(r)) if (!known.has(k)) warnDrop(table, k);
  const cols = (onlyCols || def.cols).filter(c => def.pk.includes(c) || rows.some(r => r[c] !== undefined));
  const jsonb = new Set(def.jsonb || []);
  const nonPk = cols.filter(c => !def.pk.includes(c));
  let conflict;
  if (doNothing || !nonPk.length) {
    conflict = `on conflict (${def.pk.join(', ')}) do nothing`;
  } else {
    conflict = `on conflict (${def.pk.join(', ')}) do update set\n  ` +
      nonPk.map(c => `${c} = excluded.${c}`).join(',\n  ') +
      `\n  where (${nonPk.map(c => `${table}.${c}`).join(', ')}) is distinct from (${nonPk.map(c => `excluded.${c}`).join(', ')})`;
  }
  const out = [];
  const CHUNK = 200;
  for (let i = 0; i < rows.length; i += CHUNK) {
    const values = rows.slice(i, i + CHUNK)
      .map(r => `  (${cols.map(c => lit(r[c], jsonb.has(c))).join(', ')})`).join(',\n');
    out.push(`insert into ${table} (${cols.join(', ')}) values\n${values}\n${conflict};\n`);
  }
  return `-- ${table}: ${rows.length} rows\n` + out.join('');
}

const parts = [];
// The header names the input relative to the repo root (never an absolute path), so the output is the same on every machine.
const repoRoot = path.join(path.dirname(new URL(import.meta.url).pathname), '..');
const relIn = path.relative(repoRoot, path.resolve(inPath));
if (relIn.startsWith('..')) { console.error(`seed_to_sql: input must be inside the repo (${repoRoot})`); process.exit(2); }
parts.push(`-- GENERATED by scripts/seed_to_sql.mjs from ${relIn}. Do not edit by hand.
-- Idempotent: safe to run repeatedly.
-- Literals below are standard SQL strings (backslash is literal), so this must be set before anything else:
set standard_conforming_strings = on;
begin;
set local client_min_messages = warning;
`);

parts.push(upsert('sources', seed.sources || []));
parts.push(upsert('completion_categories', seed.categories || []));

// objectives pass 1 (without is_duplicate_of)
const objectives = seed.objectives || [];
const objKnown = new Set([...TABLES.objectives.cols, 'is_duplicate_of', 'sources', 'detail']);
for (const o of objectives) for (const k of Object.keys(o)) if (!objKnown.has(k)) warnDrop('objectives', k);
// legacy_id has a unique index. When legacy ids move between rows (watch relinking), the single-statement upsert
// could hit a transient duplicate on an already seeded database, so the ids that change are cleared first.
// No-op on an empty database and on a re-run.
parts.push(`-- objectives.legacy_id: free the ids that move
update objectives o set legacy_id = null
from (values
${objectives.map(o => `  (${lit(o.id)}, ${lit(o.legacy_id ?? null)})`).join(',\n')}
) as v(id, legacy)
where o.id = v.id and o.legacy_id is not null and o.legacy_id is distinct from v.legacy;
`);
parts.push(upsert('objectives', objectives.map(o => {
  const r = {};
  for (const c of TABLES.objectives.cols) if (o[c] !== undefined) r[c] = o[c];
  return r;
})));

// objectives pass 2: self-FK (includes nulls, so a re-run also clears links removed from the seed)
const dupRows = objectives.map(o => `  (${lit(o.id)}, ${lit(o.is_duplicate_of ?? null)})`);
parts.push(`-- objectives.is_duplicate_of (second pass)
update objectives o set is_duplicate_of = v.dup
from (values
${dupRows.join(',\n')}
) as v(id, dup)
where o.id = v.id and o.is_duplicate_of is distinct from v.dup;
`);

// objective_sources
const objSources = [];
for (const o of objectives) for (const s of o.sources || []) {
  if (typeof s === 'string') objSources.push({ objective_id: o.id, source_id: s });
  else objSources.push({ objective_id: o.id, ...s });
}
parts.push(upsert('objective_sources', objSources));

// objective_categories (an objective may count in more than one category; needs both parents, so after objectives)
parts.push(upsert('objective_categories', seed.objective_categories || []));

// typed detail tables
const byTable = {};
for (const o of objectives) {
  if (!o.detail) continue;
  const { table, ...cols } = o.detail;
  if (!DETAIL_TABLES.includes(table)) throw new Error(`unknown detail table ${table} on ${o.id}`);
  (byTable[table] ||= []).push({ objective_id: o.id, ...cols });
}
for (const t of DETAIL_TABLES) if (byTable[t]) parts.push(upsert(t, byTable[t]));

parts.push(upsert('map_locations', seed.map_locations || []));

parts.push(upsert('baseline_category_progress', seed.baseline_category_progress || []));
parts.push(upsert('baseline_objective_progress', seed.baseline_objective_progress || []));
// baseline_conflicts has a bigserial id and no natural key: use the array position as a stable id.
const conflicts = (seed.baseline_conflicts || []).map((c, i) => ({ id: c.id ?? i + 1, ...c }));
parts.push(upsert('baseline_conflicts', conflicts));
parts.push(`select setval(pg_get_serial_sequence('baseline_conflicts', 'id'), greatest((select max(id) from baseline_conflicts), 1));\n`);

parts.push('commit;\n');
fs.writeFileSync(outPath, parts.join('\n'));

for (const [k, n] of Object.entries(dropped)) console.error(`seed_to_sql: dropped key ${k} (${n} rows, no column)`);
console.error(`seed_to_sql: wrote ${outPath} (${objectives.length} objectives, ${objSources.length} objective_sources, ` +
  Object.entries(byTable).map(([t, r]) => `${t}=${r.length}`).join(' ') + ')');
