// Builds data/seed/seed.json from the user's package:
//   data/package/*.md, data/package/PROMPT.txt, reference/index.html (via extract_reference.mjs output)
// and the counters read from videos/IMG_1906.mp4 (100% screen), transcribed below.
// Usage: node scripts/build_seed.mjs <ref.json> <out.json>
import fs from 'node:fs';
import path from 'node:path';

const [,, refPath, outPath] = process.argv;
const ref = JSON.parse(fs.readFileSync(refPath, 'utf8'));
const PKG = path.join(path.dirname(new URL(import.meta.url).pathname), '..', 'data', 'package');
const read = f => fs.readFileSync(path.join(PKG, f), 'utf8');

const slug = s => s.normalize('NFKD').replace(/[̀-ͯ]/g, '').toLowerCase()
  .replace(/&/g, 'and').replace(/['’]/g, '').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
const codeOf = s => { const m = /(?:الكود|كود(?: الخزنة| الفتحة)?)\s*(\d{4,6})/.exec(s || ''); return m ? m[1] : null; };

// ------------------------------------------------------------------ sources
const sources = [
  ['pkg.prompt', 'PROMPT.txt (user package)', null, 'user_package', 'Robbery lists from in-game screenshots, gang ops, stick ups, secrets list'],
  ['pkg.reference', 'reference/index.html (previous tracker)', null, 'user_package', 'User state saved in the previous tracker page'],
  ['pkg.watches', 'data/01_watches_34.md', 'https://www.keengamer.com', 'user_package', 'Origin: keengamer.com, unverified'],
  ['pkg.cars', 'data/02_hidden_cars_16.md', 'https://allthings.how', 'user_package', 'Origin: allthings.how, unverified'],
  ['pkg.cards', 'data/03_cards_instructions.md', null, 'user_package', '18 card sets; ~484 locations per sources'],
  ['pkg.stickups', 'data/04_stickups_87.md', null, 'user_package', '87 names from web guides; game counts 91'],
  ['video.1905', 'videos/IMG_1905.mp4', null, 'user_package', 'Character stats + map'],
  ['video.1906', 'videos/IMG_1906.mp4', null, 'user_package', 'Progress > Stats > 100% Completion screen'],
  ['video.1915', 'videos/IMG_1915.mp4', null, 'user_package', 'Collections > Collectible Cards'],
  ['video.1920', 'videos/IMG_1920.mp4', null, 'user_package', 'In-game map pan'],
  ['map.gta6city', 'GTA6.city', 'https://gta6.city/embed/map', 'web_map', 'Embed not yet tested: blocked by network policy'],
  ['map.gtamap', 'GTAMap.io', 'https://gtamap.io', 'web_map', 'Embed not yet tested: blocked by network policy'],
  ['map.gtabase', 'GTABase map', 'https://www.gtabase.com/gta-6/map/', 'web_map', null],
  ['map.thegta6map', 'thegta6map.com', 'https://thegta6map.com/map', 'web_map', null],
  ['map.vicemap', 'vice-map.com', 'https://vice-map.com', 'web_map', null],
  ['map.gtaboss', 'GTABoss map', 'https://www.gtaboss.gg/gta-6/map', 'web_map', 'Link used by previous tracker'],
  ['web.powerpyx', 'PowerPyx', 'https://www.powerpyx.com', 'web_guide', null],
  ['web.game8', 'Game8', 'https://game8.co', 'web_guide', null],
  ['web.finalboss', 'FinalBoss.io', 'https://www.finalboss.io', 'web_guide', null],
  ['web.gtadb', 'GTADB.net', 'https://gtadb.net', 'web_guide', null],
  ['web.trackergg', 'tracker.gg collectible cards', 'https://tracker.gg/gta6/collectible-cards', 'web_guide', null],
  ['web.mobalytics', 'Mobalytics', 'https://mobalytics.gg', 'web_guide', null],
  ['web.gta6info', 'gta6info.com', 'https://gta6info.com', 'web_guide', null],
].map(([id, name, url, kind, notes]) => ({ id, name, url, kind, notes }));

// ------------------------------------------------------------------ completion categories
// Transcribed from videos/IMG_1906.mp4 (Progress > Stats > General > 100% Completion).
// [id, in-game label, section, value_in_video, required, unit]
const VIDEO = [
  ['cat.total', '100% Completion', 'total', 74.9, 100, 'percent'],
  ['cat.story', 'Story Completion', 'story_tasks', 100, 100, 'percent'],
  ['cat.optional_tasks', 'Optional Tasks Completed', 'story_tasks', 100, 100, 'count'],
  ['cat.gang_operations', 'Gang Operations Cleared', 'story_tasks', 19, 39, 'count'],
  ['cat.bank_jobs', 'Bank Jobs Fully Completed', 'story_tasks', 12, 22, 'count'],
  ['cat.payday_loans', 'Payday Loan Jobs Fully Completed', 'story_tasks', 7, 7, 'count'],
  ['cat.smash_n_grabs', "Smash 'n' Grabs Fully Completed", 'story_tasks', 23, 34, 'count'],
  ['cat.stick_ups', 'Stick Ups Fully Completed', 'story_tasks', 11, 50, 'count'],
  ['cat.narcotics_fenced', 'Narcotics Fenced', 'story_tasks', 100000, 100000, 'usd'],
  ['cat.jewelry_fenced', 'Jewelry Fenced', 'story_tasks', 100000, 100000, 'usd'],
  ['cat.marked_bills_fenced', 'Marked Bills Fenced', 'story_tasks', 250000, 250000, 'usd'],
  ['cat.vaults', 'Vaults Hit', 'story_tasks', 5, 8, 'count'],
  ['cat.vehicles_fenced', 'Vehicles Fenced', 'story_tasks', 200000, 200000, 'usd'],
  ['cat.kenton_sets', 'Kenton Sets Completed', 'exploration', 0, 5, 'count'],
  ['cat.card_sets', 'Collectible Card Sets Found', 'exploration', 0, 15, 'count'],
  ['cat.waink', 'WAiNK Locations Scanned', 'exploration', 0, 100, 'count'],
  ['cat.underwater', 'Underwater Discoveries Found', 'exploration', 1, 33, 'count'],
  ['cat.magazines', 'Magazines, Books & Comics Found', 'exploration', 8, 30, 'count'],
  ['cat.meditation', 'Meditation Spots Completed', 'exploration', 0, 15, 'count'],
  ['cat.cocaine_flamingos', 'Cocaine Flamingos Destroyed', 'exploration', 0, 100, 'count'],
  ['cat.playlists', 'Unique Playlists Completed', 'exploration', 0, 2, 'count'],
  ['cat.styles', 'Discovered Styles', 'exploration', 10, 70, 'count'],
  ['cat.unique_races', 'Unique Races Won', 'exploration', 0, 30, 'count'],
  ['cat.race_gold', 'Race Challenge Gold Medals', 'exploration', 0, 10, 'count'],
  ['cat.range_gold', 'Shooting Range Gold Medals', 'exploration', 0, 42, 'count'],
  ['cat.video_games', 'Video Games Played', 'exploration', 2, 4, 'count'],
  ['cat.pool', 'Pool Opponents Defeated', 'exploration', 0, 5, 'count'],
  ['cat.mini_golf', 'Mini Golf Locations Played', 'exploration', 0, 2, 'count'],
  ['cat.basketball_hoops', 'Basketball Hoops', 'exploration', 1, 90, 'count'],
  ['cat.drone_trials', 'Drone Time Trials Completed', 'exploration', 1, 42, 'count'],
  ['cat.stunts', 'Stunts Completed', 'exploration', 4, 300, 'count'],
  ['cat.challenges', 'Challenges Completed', 'exploration', 18, 70, 'count'],
  ['cat.bret_decks', "Bret's Target Decks", 'exploration', 0, 15, 'count'],
  ['cat.base_vehicles', 'Base Model Vehicles', 'discovery', 183, 200, 'count'],
  ['cat.standard_weapons', 'Standard Issue Weapons', 'discovery', 50, 50, 'count'],
  ['cat.animals', 'Animals', 'discovery', 19, 100, 'count'],
];
// Trackers that are not lines of the 100% screen.
const EXTRA_CATS = [
  ['cat.trophies', 'Trophies', 'trophies', 26, 55, 'count', 'pkg.prompt'],
  ['cat.randy_cars', "Randy's Cars", 'side', 0, 22, 'count', 'pkg.prompt'],
  ['cat.watches', 'Luxury Watches', 'side', null, 34, 'count', 'pkg.watches'],
  ['cat.hidden_vehicles', 'Hidden / Rare Vehicles', 'side', null, null, 'count', 'pkg.cars'],
  ['cat.secrets', 'Secrets & Easter Eggs', 'side', null, null, 'count', 'pkg.reference'],
  ['cat.collectible_cards', 'Collectible Cards (individual)', 'side', null, null, 'count', 'pkg.cards'],
  ['cat.standout_vehicles', 'Standout Vehicles Found', 'stats', 27, 280, 'count', 'video.1906'],
  ['cat.weapon_variants', 'Unique Weapon Variants Found', 'stats', 20, 130, 'count', 'video.1906'],
  ['cat.gym_memberships', 'Gym Memberships Purchased', 'stats', 3, 8, 'count', 'video.1906'],
];
const KIND_OF_CAT = {
  'cat.gang_operations': 'gang_operation', 'cat.bank_jobs': 'robbery', 'cat.payday_loans': 'robbery',
  'cat.smash_n_grabs': 'robbery', 'cat.stick_ups': 'stick_up', 'cat.vaults': 'robbery', 'cat.trophies': 'trophy',
  'cat.randy_cars': 'randy_car', 'cat.watches': 'watch', 'cat.hidden_vehicles': 'vehicle', 'cat.secrets': 'secret',
  'cat.card_sets': 'card_set', 'cat.collectible_cards': 'card',
};
const AR = {
  'cat.gang_operations': 'عمليات العصابات', 'cat.bank_jobs': 'البنوك', 'cat.payday_loans': 'محلات القروض',
  'cat.smash_n_grabs': 'المجوهرات والرهونات', 'cat.stick_ups': 'سرقة المحلات', 'cat.vaults': 'الخزنات (البنوك الكبيرة)',
  'cat.trophies': 'الكؤوس', 'cat.randy_cars': 'سيارات Randy', 'cat.watches': 'الساعات الفاخرة', 'cat.secrets': 'الأسرار',
  'cat.hidden_vehicles': 'السيارات المخفية', 'cat.card_sets': 'مجموعات البطاقات', 'cat.collectible_cards': 'البطاقات',
};
const TOTAL_KNOWN = { 'cat.smash_n_grabs': 35, 'cat.stick_ups': 91, 'cat.card_sets': 18, 'cat.bank_jobs': 22 };

const categories = [];
VIDEO.forEach(([id, name_en, section, , required, unit], i) => categories.push({
  id, name_en, name_ar: AR[id] || null, section, required, total_known: TOTAL_KNOWN[id] ?? null, unit,
  counts_for_100: section !== 'total', objective_kind: KIND_OF_CAT[id] || null, sort_order: i,
  confidence: 'official', source_id: 'video.1906', notes: null,
}));
EXTRA_CATS.forEach(([id, name_en, section, , required, unit, src], i) => categories.push({
  id, name_en, name_ar: AR[id] || null, section, required: required ?? 0, total_known: TOTAL_KNOWN[id] ?? null, unit,
  counts_for_100: false, objective_kind: KIND_OF_CAT[id] || null, sort_order: 100 + i,
  confidence: src.startsWith('video') ? 'official' : 'single_source', source_id: src,
  notes: required == null ? 'required count not established' : null,
}));
categories.find(c => c.id === 'cat.card_sets').notes = '18 sets exist; 15 required for 100% (video).';
categories.find(c => c.id === 'cat.smash_n_grabs').notes = '35 names in the in-game list; 34 required.';
categories.find(c => c.id === 'cat.stick_ups').notes = '87 names known, game counts 91; 50 required.';
categories.find(c => c.id === 'cat.bank_jobs').notes = '14 small banks + 8 big banks.';
categories.find(c => c.id === 'cat.vaults').notes = 'One vault per big bank (8).';

// baseline counters: user numbers (SPEC §9) win; video value kept as conflict when different.
const USER_BASELINE = {
  'cat.gang_operations': 19, 'cat.bank_jobs': 15, 'cat.vaults': 5, 'cat.payday_loans': 7,
  'cat.smash_n_grabs': 25, 'cat.stick_ups': 11, 'cat.randy_cars': 0, 'cat.trophies': 26,
};
const baselineCats = [], conflicts = [];
for (const [id, , , v] of VIDEO) {
  if (id in USER_BASELINE) {
    baselineCats.push({ category_id: id, value: USER_BASELINE[id], evidence: 'user_baseline', evidence_note: 'SPEC §9 / PROMPT.txt' });
    if (USER_BASELINE[id] !== v) conflicts.push({ category_id: id, objective_id: null,
      value_a: String(USER_BASELINE[id]), evidence_a: 'user_baseline (SPEC §9; robbery list screenshot 14 Dec 3:45)',
      value_b: String(v), evidence_b: 'user_video IMG_1906 ("Fully Completed")',
      note: 'Screenshot counts Previously Hit; video counts Fully Completed (e.g. Fleeca - Ocean Beach: vault not taken). Both kept.' });
  } else {
    baselineCats.push({ category_id: id, value: v, evidence: 'user_video', evidence_note: 'IMG_1906 100% screen' });
  }
}
for (const [id, , , v] of EXTRA_CATS) {
  if (id in USER_BASELINE) baselineCats.push({ category_id: id, value: USER_BASELINE[id], evidence: 'user_baseline', evidence_note: 'SPEC §9 / PROMPT.txt' });
  else if (v != null) baselineCats.push({ category_id: id, value: v, evidence: 'user_video', evidence_note: 'IMG_1906 Jason & Lucia stats' });
}

// ------------------------------------------------------------------ objectives
const objectives = [], baselineObj = [], mapLocations = [];
const ids = new Set();
function add(o) {
  let id = o.id, n = 2;
  while (ids.has(id)) id = `${o.id}-${n++}`;
  ids.add(id);
  const row = {
    subtype: null, category_id: null, name_ar: null, region: null, location_text: null, how_to_start: [],
    code: null, character_req: null, missable: null, counts_for_100: null, counts_for_platinum: null,
    confidence: 'unverified', is_duplicate_of: null, legacy_id: null, extra: {}, sort_order: objectives.length,
    sources: [], detail: null, ...o, id,
  };
  objectives.push(row);
  return row;
}
const status = (objective_id, s, evidence, evidence_note = null) => baselineObj.push({ objective_id, status: s, evidence, evidence_note });
const D = ref.D;
const det = legacy => D[legacy] ? { location_text: D[legacy][0] || null, how_to_start: D[legacy][1] || [] } : {};

// --- robberies (PROMPT.txt lists == reference NL)
const ROB = {
  'Big Bank Jobs': ['big_bank', 'cat.vaults', 'rob.bigbank'],
  'Bank Jobs': ['bank', 'cat.bank_jobs', 'rob.bank'],
  'Payday Loans': ['payday', 'cat.payday_loans', 'rob.payday'],
  "Smash 'n' Grabs": ['smash', 'cat.smash_n_grabs', 'rob.smash'],
};
for (const [sec, [type, cat, prefix]] of Object.entries(ROB)) {
  const firstByName = {};
  for (const [legacy, name, st, note] of ref.NL[sec]) {
    const [brand, area] = name.includes(' - ') ? name.split(' - ') : [null, null];
    const inferred = /استنتاج/.test(note);
    const o = add({
      id: `${prefix}.${slug(name)}`, kind: 'robbery', subtype: type, category_id: cat, name_en: name,
      region: area, legacy_id: legacy, counts_for_100: true, ...det(legacy),
      confidence: inferred ? 'single_source' : 'confirmed',
      sources: ['pkg.prompt', 'pkg.reference'], detail: { table: 'robberies', robbery_type: type, brand },
      extra: note ? { note } : {},
    });
    if (firstByName[name]) { o.is_duplicate_of = firstByName[name]; o.extra.duplicate_note = 'Listed twice in the in-game list; kept until verified (SPEC §10).'; }
    else firstByName[name] = o.id;
    if (type === 'payday') status(o.id, 'completed', 'user_screenshot', 'Payday Loans 7/7');
    else status(o.id, st === 1 ? 'previously_hit' : 'remaining', 'user_screenshot',
      (st === 1 ? 'White in Robberies list (Previously Hit)' : 'Green in Robberies list (Remaining)') + (inferred ? '; inferred: ' + note : ''));
  }
}

// --- gang operations
for (const [legacy, name, st, note] of ref.NL['Gang Operations']) {
  const gang = note.split(' · ')[0];
  const o = add({
    id: `gang.${slug(name)}`, kind: 'gang_operation', category_id: 'cat.gang_operations', name_en: name,
    location_text: ref.GD[legacy], code: codeOf(note), legacy_id: legacy, counts_for_100: true,
    how_to_start: D[legacy] ? D[legacy][1] : [], confidence: 'single_source',
    sources: ['pkg.prompt', 'pkg.reference'], detail: { table: 'gang_operations', gang },
  });
  if (st === 1) status(o.id, 'previously_hit', 'user_video', 'Tick shown on its card in the user video');
  else status(o.id, 'unknown', 'user_baseline', 'Counter 19/39 does not say which');
}

// --- stick ups (data/04_stickups_87.md)
const suLines = read('04_stickups_87.md').split('\n').filter(l => l.startsWith('- '));
suLines.forEach((l, i) => {
  const m = /^- (.+) \(([^)]+)\)\s*$/.exec(l);
  const o = add({
    id: `stick.${slug(m[1])}`, kind: 'stick_up', category_id: 'cat.stick_ups', name_en: m[1], region: m[2],
    legacy_id: `su${i}`, counts_for_100: true, confidence: 'single_source', ...det(`su${i}`),
    sources: ['pkg.stickups', 'pkg.prompt'], detail: { table: 'robberies', robbery_type: 'stick_up', brand: null },
  });
  status(o.id, 'unknown', 'user_baseline', 'Counter 11/50 does not say which');
});

// --- Randy's cars
for (const [legacy, name, loc, marker, tip] of ref.RC) {
  const o = add({
    id: `randy.${slug(name)}`, kind: 'randy_car', category_id: 'cat.randy_cars', name_en: name,
    location_text: loc, how_to_start: D[legacy] ? D[legacy][1] : [], legacy_id: legacy, confidence: 'single_source',
    extra: { marker, tip: tip || null }, sources: ['pkg.reference'],
    detail: { table: 'vehicles', vehicle_class: 'randy_list', manufacturer: name.split(' ')[0] },
  });
  status(o.id, 'remaining', 'derived', "Counter Randy's Cars 0/22");
}

// --- trophies (reference tab كؤوس; 26 earned == SPEC §9 26/55)
const TGROUP = { 'القصة': 'story', 'البلاتينيوم': 'platinum', 'مرة واحدة': 'one_time', 'مهمات جانبية': 'side' };
for (const [sec, items] of ref.tabs['كؤوس']) {
  const group = TGROUP[sec] || 'grind';
  for (const it of items) {
    const o = add({
      id: `trophy.${slug(it.n)}`, kind: 'trophy', category_id: 'cat.trophies', name_en: it.n, legacy_id: it.id,
      counts_for_platinum: true, confidence: 'single_source', sources: ['pkg.reference'],
      extra: it.o ? { note: it.o } : {},
      detail: { table: 'trophies', grade: group === 'platinum' ? 'platinum' : null, group_name: group },
    });
    status(o.id, it.h ? 'completed' : 'remaining', it.h ? 'user_previous_tracker' : 'derived',
      it.h ? 'Ticked in previous tracker' : 'Trophies 26/55: the 26 earned are listed');
  }
}

// --- secrets (reference tab أسرار)
const SGROUP = { 'سويتها': 'done', 'تكملتها': 'in_progress' };
for (const [sec, items] of ref.tabs['أسرار']) {
  for (const it of items) {
    const unconfirmed = /Unconfirmed|غير مؤكد|غير محلول/.test(it.n + it.o);
    const d = det(it.id);
    const o = add({
      id: `secret.${slug(it.n)}`, kind: 'secret', category_id: 'cat.secrets', name_en: it.n, legacy_id: it.id,
      location_text: d.location_text || (it.o ? it.o.replace(/^📍\s*/, '') : null), how_to_start: d.how_to_start || [],
      code: codeOf((d.how_to_start || []).join(' ') + ' ' + it.o),
      confidence: unconfirmed ? 'unverified' : 'community_report', sources: ['pkg.reference', 'pkg.prompt'],
      detail: { table: 'secrets', group_name: sec },
    });
    const g = SGROUP[sec];
    if (g === 'done') status(o.id, 'completed', 'user_previous_tracker', 'Section "سويتها" in previous tracker');
    else if (g === 'in_progress') status(o.id, 'remaining', 'user_previous_tracker', 'Section "تكملتها" (started) in previous tracker');
    else status(o.id, 'unknown', 'user_previous_tracker', 'Not ticked in previous tracker');
  }
}

// --- watches (data/01_watches_34.md) linked to reference wt1..wt34 by order
read('01_watches_34.md').split('\n').filter(l => /^\d+\. /.test(l)).forEach(l => {
  const [, num, full, who, loc] = /^(\d+)\. (.+?) \| (\w+) \| (.+)$/.exec(l);
  const m = /^(Novak Laurent|B&G|Crowex) (.+?) \((.+)\)$/.exec(full);
  const o = add({
    id: `watch.${num.padStart(2, '0')}-${slug(full)}`, kind: 'watch', category_id: 'cat.watches', name_en: full,
    location_text: loc, code: codeOf(loc), character_req: who.toLowerCase(), legacy_id: `wt${num}`,
    confidence: 'single_source', sources: ['pkg.watches'],
    detail: { table: 'watches', brand: m ? m[1] : null, model: m ? m[2] : null, variant: m ? m[3] : null },
  });
  status(o.id, 'unknown', 'user_baseline', 'No per-watch status available');
});

// --- vehicles: reference list (40) + data/02_hidden_cars_16.md (16), merged where clearly the same car
const carByLegacy = {};
for (const [, items] of ref.tabs['سيارات']) for (const it of items) {
  const unconfirmed = /Unconfirmed/.test(it.n), missable = /Missable/.test(it.n);
  const name = it.n.replace(/\s*\((Unconfirmed|Missable)\)/, '');
  const d = det(it.id);
  carByLegacy[it.id] = add({
    id: `veh.${slug(name)}`, kind: 'vehicle', category_id: 'cat.hidden_vehicles', name_en: name, legacy_id: it.id,
    location_text: d.location_text || (it.o ? it.o.replace(/^📍\s*/, '') : null), how_to_start: d.how_to_start || [],
    missable: missable || null, confidence: unconfirmed ? 'unverified' : 'community_report', sources: ['pkg.reference'],
    detail: { table: 'vehicles', vehicle_class: 'hidden_rare' },
  });
}
const MD_MATCH = { 1: 'cr1', 3: 'cr5', 4: 'cr2', 5: 'ghostcar', 6: 'cr3', 7: 'cr4', 9: 'cr13', 10: 'cr14', 15: 'cr19' };
const MD_MAYBE = { 2: 'dom', 8: 'b36' };
read('02_hidden_cars_16.md').split('\n').filter(l => /^\d+\. /.test(l)).forEach(l => {
  const [, num, name, loc] = /^(\d+)\. (.+?) \| (.+)$/.exec(l);
  const hit = MD_MATCH[num] && carByLegacy[MD_MATCH[num]];
  if (hit) {
    hit.extra.alt_name = name; hit.extra.alt_location = loc; hit.sources.push('pkg.cars');
    if (!hit.location_text) hit.location_text = loc;
    if (!hit.code) hit.code = codeOf(loc);
    if (hit.confidence === 'unverified') hit.confidence = 'single_source';
    return;
  }
  const o = add({
    id: `veh.${slug(name)}`, kind: 'vehicle', category_id: 'cat.hidden_vehicles', name_en: name,
    location_text: loc, code: codeOf(loc), confidence: 'single_source', sources: ['pkg.cars'],
    extra: MD_MAYBE[num] ? { possible_duplicate_of: carByLegacy[MD_MAYBE[num]].id } : {},
    detail: { table: 'vehicles', vehicle_class: 'hidden_rare' },
  });
  status(o.id, 'unknown', 'user_baseline', 'No status available');
});
for (const o of Object.values(carByLegacy)) status(o.id, 'unknown', 'user_previous_tracker', 'Not ticked in previous tracker');

// --- card sets + top cards (reference tab بطاقات; counts confirmed by IMG_1915 for Narcos 5/24, Club de Fútbol 1/30)
const [setsSec, cardsSec] = ref.tabs['بطاقات'];
const setIdByShort = {};
for (const it of setsSec[1]) {
  const o = add({
    id: `cardset.${slug(it.n)}`, kind: 'card_set', category_id: 'cat.card_sets', name_en: it.n, legacy_id: it.id,
    counts_for_100: null, confidence: 'single_source', sources: ['pkg.cards', 'pkg.reference'],
    detail: { table: 'collectibles', collection: it.n, set_size: it.t },
    extra: { cards_found: it.h },
  });
  setIdByShort[it.n] = o.id;
  status(o.id, it.h >= it.t ? 'completed' : 'remaining', it.h ? 'user_video' : 'user_previous_tracker', `Cards found ${it.h}/${it.t}`);
}
for (const it of cardsSec[1]) {
  const [who, set, price] = it.n.split(' · ');
  const words = who.split(' '), rarity = words.pop(), person = words.join(' ');
  const o = add({
    id: `card.${slug(it.n.replace(/ · \$\d+/, ''))}`, kind: 'card', category_id: 'cat.collectible_cards',
    name_en: `${person} (${rarity})`, legacy_id: it.id, confidence: 'single_source', sources: ['pkg.reference'],
    detail: { table: 'collectibles', collection: set, rarity, value_usd: +price.replace(/\D/g, '') },
  });
  status(o.id, it.h ? 'completed' : 'unknown', 'user_previous_tracker', it.h ? 'Ticked in previous tracker' : 'Not ticked');
}

// ------------------------------------------------------------------ map locations (percent of reference/map.jpg)
for (const [id, label, done, region, x, y] of ref.OPS) mapLocations.push({
  id: `map.gangmarker.${id}`, objective_id: null, label, layer: 'gang', coord_system: 'refmap_pct', x, y,
  observed_done: !!done, source_id: 'pkg.reference', confidence: 'single_source', extra_region: region });
for (const [id, label, done, region, x, y, icon] of ref.JR) mapLocations.push({
  id: `map.robmarker.${id}`, objective_id: null, label, layer: `robbery_${icon}`, coord_system: 'refmap_pct', x, y,
  observed_done: !!done, source_id: 'pkg.reference', confidence: 'single_source', extra_region: region });
for (const [label, x, y] of ref.PL) mapLocations.push({
  id: `map.region.${slug(label)}`, objective_id: null, label, layer: 'region', coord_system: 'refmap_pct', x, y,
  observed_done: null, source_id: 'pkg.reference', confidence: 'unverified', extra_region: label });

// ------------------------------------------------------------------ checks
const count = (k, sub) => objectives.filter(o => o.kind === k && (!sub || o.subtype === sub)).length;
const expect = (label, got, want) => { if (got !== want) throw new Error(`${label}: got ${got}, want ${want}`); };
expect('big bank', count('robbery', 'big_bank'), 8);
expect('bank', count('robbery', 'bank'), 14);
expect('payday', count('robbery', 'payday'), 7);
expect('smash', count('robbery', 'smash'), 35);
expect('gang ops', count('gang_operation'), 39);
expect('stick ups', count('stick_up'), 87);
expect('randy', count('randy_car'), 22);
expect('trophies', count('trophy'), 55);
expect('watches', count('watch'), 34);
expect('card sets', count('card_set'), 18);
const st = (k, s, sub) => objectives.filter(o => o.kind === k && (!sub || o.subtype === sub))
  .filter(o => baselineObj.find(b => b.objective_id === o.id).status === s).length;
expect('trophies earned', st('trophy', 'completed'), 26);
expect('big bank hit (= vaults 5)', st('robbery', 'previously_hit', 'big_bank'), 5);
expect('bank jobs hit (15 incl. big)', st('robbery', 'previously_hit', 'big_bank') + st('robbery', 'previously_hit', 'bank'), 15);
expect('smash hit', st('robbery', 'previously_hit', 'smash'), 25);
expect('ids unique', new Set(objectives.map(o => o.id)).size, objectives.length);

const out = { generated_from: ['data/package/*', 'reference/index.html', 'videos/IMG_1906.mp4 (transcribed)'],
  sources, categories, objectives, map_locations: mapLocations,
  baseline_category_progress: baselineCats, baseline_objective_progress: baselineObj, baseline_conflicts: conflicts };
fs.writeFileSync(outPath, JSON.stringify(out, null, 1));
const byKind = {};
for (const o of objectives) byKind[o.kind] = (byKind[o.kind] || 0) + 1;
console.log(JSON.stringify({ objectives: objectives.length, byKind, map_locations: mapLocations.length,
  categories: categories.length, conflicts: conflicts.length }));
