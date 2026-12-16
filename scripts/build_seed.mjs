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
// All door/safe/hatch/keyboard codes (4-6 digits) in a text, in order of appearance, without repeats.
// Keywords: الكود / كود [الخزنة|الفتحة|الباب|الكراج|كراج] (code [safe|hatch|door]), الخزنة / الفتحة (safe / hatch),
// كيبورد ... : (keyboard ...:). A number with no keyword in front (e.g. "مصدر نادر يقول 4242") is not taken.
const CODE_RE = /(?:الكود|كود(?:\s+(?:الخزنة|الفتحة|الباب|الكراج|كراج))?|الخزنة|الفتحة|كيبورد[^:\d\n|]{0,30}:)\s*(\d{4,6})(?!\d)/g;
const codesOf = s => [...new Set([...(s || '').matchAll(CODE_RE)].map(m => m[1]))];
// Adds every code found in `text` to `extra.codes` (unique, in order) and sets `code` to the first one.
const addCodes = (o, text) => {
  const all = [...new Set([...(o.extra.codes || []), ...codesOf(text)])];
  if (all.length) { o.extra.codes = all; o.code = all[0]; }
};

// ------------------------------------------------------------------ sources
const sources = [
  ['pkg.prompt', 'PROMPT.txt (user package)', null, 'user_package', 'Robbery lists from in-game screenshots, gang ops, stick ups, secrets list'],
  ['pkg.reference', 'reference/index.html (previous tracker)', null, 'user_package', 'User state saved in the previous tracker page'],
  ['pkg.watches', 'User package: watches list (34)', 'https://www.keengamer.com', 'user_package', 'Origin: keengamer.com, unverified'],
  ['pkg.cars', 'User package: hidden cars list (16)', 'https://allthings.how', 'user_package', 'Origin: allthings.how, unverified'],
  ['pkg.cards', 'User package: collectible cards instructions', null, 'user_package', '18 card sets; ~484 locations per the package (480 cards per web sources)'],
  ['pkg.stickups', 'User package: stick ups list (87)', null, 'user_package', '87 names from web guides; game counts 91 (4 more candidates from web guides, see web.allthingshow / web.meowdb)'],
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
  // Web research sources (2026-12-15).
  ['web.allthingshow', 'allthings.how GTA 6 stick-up map', 'https://allthings.how/gta-6/map/stick-up/', 'web_guide', 'Partial list (33 stick ups)'],
  ['web.meowdb', 'meowdb GTA 6 stick-ups', 'https://meowdb.com/gta6/stick-ups', 'web_guide', 'Partial crowd-sourced list (45 stick ups)'],
  ['web.metaforge', 'MetaForge GTA 6 stick ups', 'https://metaforge.app/gta-6/gta-6-stick-ups-how-to-rob-stores', 'web_guide', null],
  ['web.libertycity', "libertycity.net: Frank's Waffles", 'https://libertycity.net/map/gta6/836-franks-waffles.html', 'web_map', "Lists Frank's Waffles as fast food in Tequesta; does not say it can be robbed"],
  ['web.gtawiki', 'GTA Wiki', 'https://gta.wiki', 'community', null],
  ['web.gameleap', 'Gameleap trophy list', 'https://www.gameleap.com/articles/gta-6-trophies-achievements-list', 'web_guide', null],
  ['web.ofzen', 'OfZenAndComputing trophy list', 'https://www.ofzenandcomputing.com/gta-6-trophy-list-trophies-achievements/', 'web_guide', null],
  ['web.meowdb-trophies', 'meowdb GTA 6 trophies', 'https://meowdb.com/gta6/trophies', 'web_guide', 'Names and grades (1/2/6/46); lists both Gold trophies'],
  ['web.ggrecon', 'GGRecon GTA 6 trophies list', 'https://www.ggrecon.com/articles/gta-6-trophies-achievements-list-platinum/', 'web_guide', 'Names and grades (cites GTABase); names only one Gold trophy (A Long Road)'],
  ['web.thedroidguy', 'thedroidguy: GTA 6 collectible cards', 'https://thedroidguy.com/gta-6-collectible-cards-1295205', 'web_guide', '480 cards, 18 sets'],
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
// [id, name, section, value, required (null = not established), unit, source, counts_for_100 (null = unknown)]
// counts_for_100 is false only where established: trophies (platinum and 100% are separate) and the
// 3 stats rows (shown under Stats, not on the 100% screen).
const EXTRA_CATS = [
  ['cat.trophies', 'Trophies', 'trophies', 26, 55, 'count', 'pkg.prompt', false],
  ['cat.randy_cars', "Randy's Cars", 'side', 0, 22, 'count', 'pkg.prompt', null],
  ['cat.watches', 'Luxury Watches', 'side', null, 34, 'count', 'pkg.watches', null],
  ['cat.hidden_vehicles', 'Hidden / Rare Vehicles', 'side', null, null, 'count', 'pkg.cars', null],
  ['cat.secrets', 'Secrets & Easter Eggs', 'side', null, null, 'count', 'pkg.reference', null],
  ['cat.collectible_cards', 'Collectible Cards (individual)', 'side', null, null, 'count', 'pkg.cards', null],
  ['cat.standout_vehicles', 'Standout Vehicles Found', 'stats', 27, 280, 'count', 'video.1906', false],
  ['cat.weapon_variants', 'Unique Weapon Variants Found', 'stats', 20, 130, 'count', 'video.1906', false],
  ['cat.gym_memberships', 'Gym Memberships Purchased', 'stats', 3, 8, 'count', 'video.1906', false],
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
const TOTAL_KNOWN = { 'cat.smash_n_grabs': 35, 'cat.stick_ups': 91, 'cat.card_sets': 18, 'cat.bank_jobs': 22, 'cat.collectible_cards': 480 };

const categories = [];
VIDEO.forEach(([id, name_en, section, , required, unit], i) => categories.push({
  id, name_en, name_ar: AR[id] || null, section, required, total_known: TOTAL_KNOWN[id] ?? null, unit,
  counts_for_100: section !== 'total', objective_kind: KIND_OF_CAT[id] || null, sort_order: i,
  confidence: 'official', source_id: 'video.1906', notes: null,
}));
EXTRA_CATS.forEach(([id, name_en, section, , required, unit, src, c100], i) => categories.push({
  id, name_en, name_ar: AR[id] || null, section, required: required ?? null, total_known: TOTAL_KNOWN[id] ?? null, unit,
  counts_for_100: c100, objective_kind: KIND_OF_CAT[id] || null, sort_order: 100 + i,
  confidence: src.startsWith('video') ? 'official' : 'single_source', source_id: src,
  notes: required == null ? 'required count not established' : null,
}));
categories.find(c => c.id === 'cat.card_sets').notes = '18 sets exist; 15 required for 100% (video).';
categories.find(c => c.id === 'cat.smash_n_grabs').notes = '35 names in the in-game list; 34 required.';
categories.find(c => c.id === 'cat.stick_ups').notes =
  '91 = in-game total shown by the game and by FinalBoss; 87 names are confirmed by the user\'s package; 4 more names are ' +
  'candidates from web sources (inferred, no source lists all 91); 50 are required for 100%.';
categories.find(c => c.id === 'cat.bank_jobs').notes =
  '14 small banks + 8 big banks. Big banks also count in cat.vaults (see objective_categories).';
categories.find(c => c.id === 'cat.vaults').notes = 'One vault per big bank (8).';
categories.find(c => c.id === 'cat.collectible_cards').notes =
  'required count not established. 480 cards in 18 sets (cross_checked against web sources). DATA GAP: only 50 of 480 ' +
  'cards are listed as objectives (the 50 most valuable, from the previous tracker); the other 430 cards, with rarity, region ' +
  'and locations, are not in the package.';

// baseline counters: user numbers (SPEC §9) win; video value kept as conflict when different.
const USER_BASELINE = {
  'cat.gang_operations': 19, 'cat.bank_jobs': 15, 'cat.vaults': 5, 'cat.payday_loans': 7,
  'cat.smash_n_grabs': 25, 'cat.stick_ups': 11, 'cat.randy_cars': 0, 'cat.trophies': 26,
};
const baselineCats = [], conflicts = [];
// Neutral note per conflict: the two numbers measure different things. No example is given because
// no item is known to be "Previously Hit" but not "Fully Completed".
const CONFLICT_NOTE = {
  'cat.bank_jobs': 'The difference is "Previously Hit" (in-game robbery list screenshot: 15 of 22 banks, small + big) ' +
    'vs "Fully Completed" (100% Completion screen in IMG_1906: 12 of 22). Which 3 banks are hit but not fully ' +
    'completed is not known. Both values kept. DECIDED by the user on 2026-12-15: the saved baseline (15) is authoritative, not the video.',
  'cat.smash_n_grabs': 'The difference is "Previously Hit" (in-game robbery list screenshot: 25 stores) ' +
    'vs "Fully Completed" (100% Completion screen in IMG_1906: 23 of 34). Which 2 stores are hit but not fully ' +
    'completed is not known. Both values kept. DECIDED by the user on 2026-12-15: the saved baseline (25) is authoritative, not the video.',
};
for (const [id, , , v] of VIDEO) {
  if (id in USER_BASELINE) {
    baselineCats.push({ category_id: id, value: USER_BASELINE[id], evidence: 'user_baseline', evidence_note: 'SPEC §9 / PROMPT.txt' });
    if (USER_BASELINE[id] !== v) {
      if (!CONFLICT_NOTE[id]) throw new Error(`conflict without note: ${id}`);
      conflicts.push({ category_id: id, objective_id: null,
        value_a: String(USER_BASELINE[id]), evidence_a: 'user_baseline (SPEC §9; robbery list screenshot 14 Dec 3:45, "Previously Hit")',
        value_b: String(v), evidence_b: 'user_video IMG_1906 (100% Completion screen, "Fully Completed")',
        note: CONFLICT_NOTE[id] });
    }
  } else {
    baselineCats.push({ category_id: id, value: v, evidence: 'user_video', evidence_note: 'IMG_1906 100% screen' });
  }
}
for (const [id, , , v] of EXTRA_CATS) {
  if (id in USER_BASELINE) baselineCats.push({ category_id: id, value: USER_BASELINE[id], evidence: 'user_baseline', evidence_note: 'SPEC §9 / PROMPT.txt' });
  else if (v != null) baselineCats.push({ category_id: id, value: v, evidence: 'user_video', evidence_note: 'IMG_1906 Jason & Lucia stats' });
}
// M4: the watch counter from the package header. Kept, but it may be a misread of Discovered Styles 10/70.
baselineCats.push({ category_id: 'cat.watches', value: 10, evidence: 'user_baseline',
  evidence_note: 'The user package watches list says the game shows 10/34; unverified, may be Discovered Styles 10/70 from video' });
conflicts.push({ category_id: 'cat.watches', objective_id: null,
  value_a: '10/34', evidence_a: 'user_baseline (user package watches list header: "the game says I have 10 of 34")',
  value_b: '10/70', evidence_b: 'user_video IMG_1906 (cat.styles "Discovered Styles" 10/70)',
  note: 'Unverified: the watch counter 10/34 may be the Discovered Styles counter 10/70 read from the video. ' +
    'Same value, different denominators; neither is confirmed as the watch count. Both kept.' });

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
// ref.D is the page's FINAL D (extract_reference.mjs). Entries the page synthesises itself (placeholder text, see
// _meta.fallbackKeys) are not data and are ignored.
const FALLBACK = new Set(ref._meta.fallbackKeys);
// Hygiene: invisible bidi marks (U+200F) are removed; the page text has one before "7304" (secret.manifest-canyon-monument).
const clean = t => typeof t === 'string' ? t.replace(/\u200f/g, '') : t;
// Placeholders that point at a report outside the data. Replaced by an explicit "not available" text (never invented content).
const NOT_IN_PACKAGE = 'التفاصيل الكاملة غير متوفرة في الحزمة';
const TEXT_FIX = {
  brain: [[/الخطوات الطويلة في التقرير\./, NOT_IN_PACKAGE + '.']],
  verc: [[/\(الجدول في التقرير\)/, '(' + NOT_IN_PACKAGE + ')']],
  b7: [[/عنصر \?\?\?/, 'عنصر غير معروف']],
};
const det = legacy => {
  if (!D[legacy] || FALLBACK.has(legacy)) return {};
  const steps = (D[legacy][1] || []).map(clean).map(t => (TEXT_FIX[legacy] || []).reduce((a, [re, to]) => a.replace(re, to), t));
  return { location_text: clean(D[legacy][0]) || null, how_to_start: steps };
};
const finalText = id => (D[id] && !FALLBACK.has(id) ? [D[id][0], ...(D[id][1] || [])] : []).map(clean).join(' | ');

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
    if (firstByName[name]) {
      if (o.id !== 'rob.bigbank.lombank-ocean-beach-2') throw new Error(`unexpected duplicate name ${name}`);
      // FinalBoss and PowerPyx list two Lombank vaults in Ocean Beach; the game list shows the name twice.
      // Kept as two items with their old ids; no longer marked as a duplicate.
      // The first entry gets the same confidence and source; both are real, which entry is which is unknown.
      const first = objectives.find(x => x.id === firstByName[name]);
      for (const [x, which] of [[first, 'First'], [o, 'Second']]) {
        x.confidence = 'cross_checked';
        x.extra.note = `${which} "Lombank - Ocean Beach" in the in-game Big Bank Jobs list. Two Lombank big-bank vaults in ` +
          'Ocean Beach per FinalBoss (https://finalboss.io/gta-6-bank-jobs-vaults) and PowerPyx; the in-game list shows the ' +
          'name twice. Which entry is which vault is not known. ' +
          'A THIRD Lombank in Ocean Beach exists as a small bank (subtype "bank", id rob.bank.lombank-ocean-beach, ' +
          'same name_en): distinguish by subtype and id, never by name.';
        x.sources.push({ source_id: 'web.finalboss', note: 'https://finalboss.io/gta-6-bank-jobs-vaults: two Lombank vaults in Ocean Beach' });
      }
    } else firstByName[name] = o.id;
    if (type === 'payday') status(o.id, 'previously_hit', 'user_screenshot',
      'White in Robberies list (Previously Hit); 100% screen IMG_1906: Payday Loan Jobs Fully Completed 7/7');
    else if (inferred) {
      // M2: not seen in the screenshot; implied by the counts. Evidence is 'derived', not 'user_screenshot'.
      status(o.id, 'previously_hit', 'derived',
        'Inferred, not observed: the Remaining section of Bank Jobs in the game showed only 4, so with 15 hit this ' +
        'one is counted as Previously Hit. Not in the user screenshot (name from a web guide). Source note: ' + note);
    } else status(o.id, st === 1 ? 'previously_hit' : 'remaining', 'user_screenshot',
      st === 1 ? 'White in Robberies list (Previously Hit)' : 'Green in Robberies list (Remaining)');
  }
}
// research.md §3: guides spell this store "Akoya Jewelers"; the user's list says "Ayoka". Kept as in the user list.
{
  const o = objectives.find(x => x.id === 'rob.smash.ayoka-jewelers');
  o.extra.alt_spelling = 'Akoya';
  o.extra.spelling_conflict = 'Name kept as "Ayoka Jewelers" (user screenshot / PROMPT.txt). gta.wiki and FinalBoss ' +
    'spell it "Akoya Jewelers"; OpenClip uses "Ayoka". In-game spelling not verified.';
  o.sources.push({ source_id: 'web.gtawiki', note: "https://gta.wiki/w/Smash_'N'_Grabs spells it Akoya Jewelers" },
    { source_id: 'web.finalboss', note: 'https://finalboss.io/gta-6-smash-n-grab-locations spells it Akoya Jewelers' });
}

// --- gang operations
for (const [legacy, name, st, note] of ref.NL['Gang Operations']) {
  const gang = note.split(' · ')[0];
  const o = add({
    id: `gang.${slug(name)}`, kind: 'gang_operation', category_id: 'cat.gang_operations', name_en: name,
    location_text: ref.GD[legacy], legacy_id: legacy, counts_for_100: true,
    how_to_start: D[legacy] ? D[legacy][1] : [], confidence: 'single_source',
    sources: ['pkg.prompt', 'pkg.reference'], detail: { table: 'gang_operations', gang },
  });
  addCodes(o, note);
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
// The 4 stick ups missing from the package list (87 + 4 = 91), from docs/reports/research.md §2.
// Names and areas exactly as in research.md. Confidence by number of independent sources.
const EXTRA_STICKUPS = [
  ["Hank's Waffles", 'Port Gellhorn', ['web.allthingshow', 'web.meowdb', 'web.metaforge']],
  ['Righto Cash & Carry', 'Boone Speedway', ['web.allthingshow', 'web.meowdb']],
  ['Marbles - Key Lento', 'Key Lento', ['web.allthingshow', 'web.meowdb']],
  ["Frank's Waffles", 'Tequesta', ['web.allthingshow']],
];
for (const [name, area, srcs] of EXTRA_STICKUPS) {
  const o = add({
    id: `stick.${slug(name)}`, kind: 'stick_up', category_id: 'cat.stick_ups', name_en: name, region: area,
    counts_for_100: true, confidence: srcs.length >= 2 ? 'cross_checked' : 'single_source',
    sources: [...srcs],
    extra: { added_from: 'web guides (allthings.how, meowdb)', candidate: true, note: 'Not in the user package (87 names). Added from web guides; ' +
      'no source shows the full in-game list of 91.' },
    detail: { table: 'robberies', robbery_type: 'stick_up', brand: null },
  });
  if (name === "Frank's Waffles") {
    o.sources.push({ source_id: 'web.libertycity',
      note: 'Lists it as fast food in Tequesta; does not say it can be robbed (not counted as a confirming source)' },
    { source_id: 'map.gtaboss', note: 'https://www.gtaboss.gg/gta-6/map/food-frank-s-waffles: category "Cafes & Takeout", Vice-Dale County; no robbery claim' });
    o.extra.unconfirmed = true;
    o.extra.region_conflict = 'allthings.how: Tequesta; gtaboss: Vice-Dale County';
    o.extra.note = 'UNCONFIRMED candidate. Only allthings.how lists it as a stick-up (Tequesta). gtaboss lists it as a Cafe in ' +
      'Vice-Dale County with no robbery claim; libertycity.net lists fast food only; meowdb lacks it. It is a candidate: ' +
      'the 4 extra names are candidates (87 package names + 4), not a verified list. Not counted toward 100% until confirmed.';
    o.counts_for_100 = null; // unknown: not proven to be a stick up in the game
  }
  status(o.id, 'unknown', 'user_baseline', 'Counter 11/50 does not say which');
}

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

// --- trophies (reference tab كؤوس; 26 earned == SPEC §9 26/55). Grades from web research
// (PowerPyx, Gameleap, OfZenAndComputing agree on 1/2/6/46). The previous tracker has no grade.
const TROPHY_GRADE = {
  platinum: ['Vice Got a Price!'],
  gold: ['You Gotta Know When to Get Off', 'A Long Road'],
  silver: ['Cunning Stunts', 'The Shootist', 'Strangers & Freaks', "Don't Touch My Deck", 'You WAiNKer!', 'Maximum Withdrawal'],
};
const gradeOfTrophy = n => Object.keys(TROPHY_GRADE).find(g => TROPHY_GRADE[g].includes(n)) || 'bronze';
const TROPHY_CAVEAT = {
  'Bad Luck, I Guess': 'Trigger described by PowerPyx only ("rob the same Payday Loans again on foot"); Gameleap gives none. Unverified.',
  "Let's Go Bowling": 'PowerPyx and Gameleap: steal the 3 key valuables at Kingpin Bowling; OfZenAndComputing says "bowl at the Kolt alley". Trigger conflict.',
};
// N3: character restriction for trophies, only where the final reference text states it.
// Trigger doubt from the previous tracker itself ("الطريقة غير مؤكدة" = method unconfirmed) lowers the row to single_source.
const TROPHY_UNCONFIRMED_RE = /غير مؤكد/;
const GOLD_CAVEAT = 'Name and grade of this second Gold trophy are confirmed by meowdb only (ggrecon names only "A Long Road").';
const TROPHY_CHAR = { t2: ['lucia', /Lucia وحدها|روح بـ Lucia وحدها/], s6: ['jason', /بـ Jason فقط/] };
const TGROUP = { 'القصة': 'story', 'البلاتينيوم': 'platinum', 'مرة واحدة': 'one_time', 'مهمات جانبية': 'side' };
for (const [sec, items] of ref.tabs['كؤوس']) {
  const group = TGROUP[sec] || 'grind';
  for (const it of items) {
    const unconfirmedTrigger = TROPHY_UNCONFIRMED_RE.test([it.o, finalText(it.id)].join(' | '));
    const caveat = TROPHY_CAVEAT[it.n] || (unconfirmedTrigger ? `Trigger marked unconfirmed in the previous tracker ("${it.o}"). Only the name and grade are cross-checked.` : null);
    const o = add({
      id: `trophy.${slug(it.n)}`, kind: 'trophy', category_id: 'cat.trophies', name_en: it.n, legacy_id: it.id,
      counts_for_platinum: true, confidence: caveat ? 'single_source' : 'cross_checked', ...det(it.id),
      character_req: TROPHY_CHAR[it.id]?.[0] ?? null,
      sources: ['pkg.reference', 'web.powerpyx', 'web.gameleap', 'web.ofzen', 'web.meowdb-trophies', 'web.ggrecon'],
      extra: { confidence_scope: 'name_grade', ...(it.o ? { note: it.o } : {}), ...(caveat ? { trigger_caveat: caveat } : {}),
        ...(it.n === 'You Gotta Know When to Get Off' ? { grade_caveat: GOLD_CAVEAT } : {}) },
      detail: { table: 'trophies', grade: gradeOfTrophy(it.n), group_name: group },
    });
    if (TROPHY_CHAR[it.id]) {
      const m = TROPHY_CHAR[it.id][1].exec([it.o, finalText(it.id)].join(' | '));
      if (!m) throw new Error(`character_req evidence missing for ${it.id}`);
      o.extra.character_req_evidence = m[0];
    }
    addCodes(o, finalText(it.id));
    status(o.id, it.h ? 'completed' : 'remaining', it.h ? 'user_previous_tracker' : 'derived',
      it.h ? 'Ticked in previous tracker' : 'Derived: the 26 ticks from the previous tracker are assumed accurate; ' +
        'counter Trophies 26/55 (the 29 not ticked are remaining)');
  }
}

// --- secrets (reference tab أسرار)
// N3: character restriction, only where the FINAL reference text states it (the regex is asserted on that text).
// [character, evidence phrase]. Jason's Floor Stash ("غرفة Jason" = Jason's room, a place, not a restriction) stays null.
const SECRET_CHAR = {
  tyr: ['jason', /Jason Only|بدّل على Jason/],
  jet: ['lucia', /خلصها بـ Lucia/],
};
const UNCONFIRMED_RE = /Unconfirmed|غير مؤكد|إشاعة|ما تأكدت|غير معروف/;
const SGROUP = { 'سويتها': 'done', 'تكملتها': 'in_progress' };
for (const [sec, items] of ref.tabs['أسرار']) {
  for (const it of items) {
    const d = det(it.id);
    // N2: confidence from the FINAL reference text (name, note, location and steps): unconfirmed / rumour / not
    // confirmed by sources / trigger unknown. "غير محلول" (unsolved) is not doubt about the place: kept as extra.unsolved.
    const finalAll = [it.n, it.o, finalText(it.id)].join(' | ');
    const unconfirmed = UNCONFIRMED_RE.test(finalAll);
    const unsolved = /غير محلول/.test(finalAll);
    const text = (d.how_to_start || []).join(' ') + ' ' + it.o;
    const base = {
      kind: 'secret', category_id: 'cat.secrets',
      location_text: d.location_text || (it.o ? it.o.replace(/^📍\s*/, '') : null),
      confidence: unconfirmed ? 'unverified' : 'community_report', sources: ['pkg.reference', 'pkg.prompt'],
      detail: { table: 'secrets', group_name: sec },
    };
    // Decision 11: "Ghost Ship + Cursed Knife" is two secrets (SPEC §14 lists them separately). The id and
    // legacy_id stay on the first; the source gives one location and one step list for both.
    const split = it.id === 'ghost';
    const o = add({ ...base, id: `secret.${slug(it.n)}`, name_en: split ? 'Ghost Ship' : it.n, legacy_id: it.id,
      how_to_start: d.how_to_start || [], character_req: SECRET_CHAR[it.id]?.[0] ?? null,
      extra: split ? { split_from: it.n, related_ids: ['secret.cursed-knife'],
        note: 'Was one item "Ghost Ship + Cursed Knife" in the previous tracker; the steps below cover both.' } : {} });
    if (SECRET_CHAR[it.id] && !SECRET_CHAR[it.id][1].test(finalAll)) throw new Error(`character_req evidence missing for ${it.id}`);
    if (SECRET_CHAR[it.id]) SECRET_CHAR[it.id][1] = SECRET_CHAR[it.id][1].exec(finalAll)[0];
    addCodes(o, text);
    if (unsolved) { o.extra.unsolved = true;
      o.extra.note = 'Marked "غير محلول" (unsolved) in the previous tracker: nobody has found it yet; the place itself is not in doubt.'; }
    if (unconfirmed) o.extra.unconfirmed_marker = (UNCONFIRMED_RE.exec(finalAll) || [])[0];
    if (o.character_req) o.extra.character_req_evidence = SECRET_CHAR[it.id][1];
    const alt = /مصدر نادر يقول\s*(\d{4,6})/.exec(text);
    if (alt) o.extra.alt_codes = [{ code: alt[1], note: 'Rare source says this code (مصدر نادر يقول); unverified' }];
    const g = SGROUP[sec];
    const setStatus = x => {
      if (g === 'done') status(x.id, 'completed', 'user_previous_tracker', 'Section "سويتها" in previous tracker');
      else if (g === 'in_progress') status(x.id, 'remaining', 'user_previous_tracker', 'Section "تكملتها" (started) in previous tracker');
      else status(x.id, 'unknown', 'user_previous_tracker', 'Not ticked in previous tracker');
    };
    setStatus(o);
    if (split) {
      const o2 = add({ ...base, id: 'secret.cursed-knife', name_en: 'Cursed Knife', legacy_id: null, how_to_start: [],
        extra: { split_from: it.n, related_ids: [o.id],
          note: 'Was one item "Ghost Ship + Cursed Knife" in the previous tracker. Location is shared; the steps are stored on ' + o.id + '.' } });
      setStatus(o2);
    }
  }
}

// --- watches (data/package/01_watches_34.md), linked to the previous tracker's wt1..wt34 by content, NOT by order.
// The two lists are in a different order (md #11/#12/#13 = wt13/wt11/wt12). A legacy_id is attached only where
// brand/model, character and variant clearly agree (checked by hand below; character and model are asserted).
// Names stay exactly as in the md file.
const refWatch = {};
for (const [, items] of ref.tabs['ساعات']) for (const it of items) {
  const [n, who] = it.n.split(' · ');
  refWatch[it.id] = { name: n, character: who.toLowerCase(), raw: it.n };
}
const WT_LINK = { 1: 'wt1', 2: 'wt2', 3: 'wt3', 5: 'wt5', 6: 'wt6', 7: 'wt7', 8: 'wt8', 9: 'wt9', 10: 'wt10',
  11: 'wt13', 12: 'wt11', 13: 'wt12', 14: 'wt14', 15: 'wt15', 16: 'wt16', 17: 'wt17', 18: 'wt18', 19: 'wt19',
  20: 'wt20', 21: 'wt21', 22: 'wt22', 23: 'wt23', 24: 'wt24', 25: 'wt25', 26: 'wt26', 28: 'wt28', 29: 'wt29',
  30: 'wt30', 31: 'wt31', 32: 'wt32', 34: 'wt34' };
// md numbers that stay unlinked, with the reference entry that looked closest and why it is not accepted.
const WT_MISMATCH = {
  4: ['wt4', 'character differs: md says Lucia, previous tracker says Jason (the md header says 18 Jason + 16 Lucia, the list has 17 + 17)'],
  27: ['wt27', 'variant differs: md "Yellow Gold & Opaline White", previous tracker "White Gold"'],
  33: ['wt33', 'name differs: md "Platinum & Sapphire" (same name as md #18), previous tracker "Platinum Diamond"; md #33 may be a typo'],
};
const strip = x => x.normalize('NFKD').replace(/[̀-ͯ]/g, '').toLowerCase();
const usedLegacy = new Set();
read('01_watches_34.md').split('\n').filter(l => /^\d+\. /.test(l)).forEach(l => {
  const [, num, full, who, loc] = /^(\d+)\. (.+?) \| (\w+) \| (.+)$/.exec(l);
  const m = /^(Novak Laurent|B&G|Crowex) (.+?) \((.+)\)$/.exec(full);
  const link = WT_LINK[num], mm = WT_MISMATCH[num];
  if (!!link === !!mm) throw new Error(`watch ${num}: must be exactly one of linked / mismatch`);
  const o = add({
    id: `watch.${num.padStart(2, '0')}-${slug(full)}`, kind: 'watch', category_id: 'cat.watches', name_en: full,
    location_text: loc, character_req: who.toLowerCase(), legacy_id: link || null,
    confidence: 'single_source', sources: ['pkg.watches'],
    detail: { table: 'watches', brand: m ? m[1] : null, model: m ? m[2] : null, variant: m ? m[3] : null },
  });
  addCodes(o, loc);
  if (link) {
    const rw = refWatch[link];
    if (usedLegacy.has(link)) throw new Error(`legacy ${link} used twice`);
    usedLegacy.add(link);
    if (rw.character !== o.character_req) throw new Error(`watch ${num} vs ${link}: character differs`);
    const modelTokens = strip(m[2]).split(/[^a-z0-9]+/).filter(t => t && !['ark', 'royal'].includes(t));
    o.how_to_start = det(link).how_to_start || [];
    o.extra.reference_location = det(link).location_text || null;
    addCodes(o, finalText(link));
    if (!modelTokens.every(t => strip(rw.name).includes(t))) throw new Error(`watch ${num} vs ${link}: model differs`);
    if (/chrono/.test(strip(m[2])) !== /chrono/.test(strip(rw.name))) throw new Error(`watch ${num} vs ${link}: Chrono differs`);
  } else {
    const [cand, why] = mm;
    o.extra.reference_mismatch = { legacy_candidate: cand, reference_name: refWatch[cand].raw, reason: why,
      note: 'Not linked: legacy_id left null so an import of the previous tracker cannot tick the wrong watch.' };
  }
  status(o.id, 'unknown', 'user_baseline', 'No per-watch status available');
});

// --- vehicles: reference list (40) + data/02_hidden_cars_16.md (16), merged where clearly the same car
const carByLegacy = {};
for (const [, items] of ref.tabs['سيارات']) for (const it of items) {
  const d = det(it.id);
  // Rule: every vehicle whose reference name or text says Unconfirmed / غير مؤكد is unverified (md list entries do not upgrade it).
  const markerM = /Unconfirmed|غير مؤكد/.exec([it.n, it.o, d.location_text, ...(d.how_to_start || [])].join(' | '));
  const unconfirmed = !!markerM, missable = /Missable/.test(it.n);
  const name = it.n.replace(/\s*\((Unconfirmed|Missable)\)/, '');
  const o = add({
    id: `veh.${slug(name)}`, kind: 'vehicle', category_id: 'cat.hidden_vehicles', name_en: name, legacy_id: it.id,
    location_text: d.location_text || (it.o ? it.o.replace(/^📍\s*/, '') : null), how_to_start: d.how_to_start || [],
    missable: missable || null, confidence: unconfirmed ? 'unverified' : 'community_report', sources: ['pkg.reference'],
    detail: { table: 'vehicles', vehicle_class: 'hidden_rare' },
    extra: unconfirmed ? { unconfirmed_marker: markerM[0] } : {},
  });
  addCodes(o, (d.how_to_start || []).join(' ') + ' ' + it.o);
  carByLegacy[it.id] = o;
}
const MD_MATCH = { 1: 'cr1', 3: 'cr5', 4: 'cr2', 5: 'ghostcar', 6: 'cr3', 7: 'cr4', 9: 'cr13', 10: 'cr14', 15: 'cr19' };
const MD_MAYBE = { 2: 'dom', 8: 'b36' };
read('02_hidden_cars_16.md').split('\n').filter(l => /^\d+\. /.test(l)).forEach(l => {
  const [, num, name, loc] = /^(\d+)\. (.+?) \| (.+)$/.exec(l);
  const hit = MD_MATCH[num] && carByLegacy[MD_MATCH[num]];
  if (hit) {
    // Display name = the package spelling (name_en); the previous tracker's name goes to extra.alt_name. Ids never change.
    // The Arabic gloss in parentheses (e.g. "(البورش الوردية)") is not part of the name; kept in extra.package_gloss.
    const pkgName = name.replace(/\s*\(([^)]*[\u0600-\u06ff][^)]*)\)\s*$/, (m, g) => { hit.extra.package_gloss = g; return ''; }).trim();
    if (pkgName !== hit.name_en) { hit.extra.alt_name = hit.name_en; hit.name_en = pkgName; }
    hit.extra.package_name = name; hit.extra.alt_location = loc; hit.sources.push('pkg.cars');
    if (!hit.location_text) hit.location_text = loc;
    addCodes(hit, loc);
    if (hit.legacy_id === 'cr19') {
      // N4: the two sources give different places for this car. Both kept; confidence lowered to unverified.
      hit.confidence = 'unverified';
      hit.extra.location_conflict = { package_md: loc, previous_tracker_final: hit.location_text,
        note: 'Conflict: the user package hidden cars list says it is the reward for the Snapmatic puzzles; the previous ' +
          'tracker (final text) says Southside Storage ("take the car"). location_text keeps the previous tracker value; ' +
          'neither is verified.' };
    }
    return;
  }
  const o = add({
    id: `veh.${slug(name)}`, kind: 'vehicle', category_id: 'cat.hidden_vehicles', name_en: name,
    location_text: loc, confidence: 'single_source', sources: ['pkg.cars'],
    extra: MD_MAYBE[num] ? { possible_duplicate_of: carByLegacy[MD_MAYBE[num]].id } : {},
    detail: { table: 'vehicles', vehicle_class: 'hidden_rare' },
  });
  addCodes(o, loc);
  status(o.id, 'unknown', 'user_baseline', 'No status available');
});
for (const o of Object.values(carByLegacy)) status(o.id, 'unknown', 'user_previous_tracker', 'Not ticked in previous tracker');

// --- card sets + top cards (reference tab بطاقات)
// Evidence rules (decision 6): IMG_1915 (video) confirms only Vice City Narcos 5/24 and Vice City Club de Fútbol 1/30.
// Liberty City Penetrators 2/24 comes from the previous tracker only. Sets with 0 found: the old tracker's 0 is just
// the unticked default, so cards_found is null; their status "remaining" follows from the video counter
// "Collectible Card Sets Found 0/15" (no set is complete).
const [setsSec, cardsSec] = ref.tabs['بطاقات'];
// Names: Right Wing from web research; the other two follow the casing/spelling of the user package (03_cards_instructions.md). Ids unchanged.
const SET_RENAME = { 'Right Wing': "Right Wing: America's Hero", 'Ed Comics Universe': 'ED Comics Universe',
  'Vice City Club De Fútbol': 'Vice City Club de Futbol' };
const VIDEO_COUNTED = { 'Vice City Narcos': 5, 'Vice City Club De Fútbol': 1 };
const setByOrig = {};
for (const it of setsSec[1]) {
  const name = SET_RENAME[it.n] || it.n;
  let found, ev, note;
  if (it.n in VIDEO_COUNTED) {
    if (it.h !== VIDEO_COUNTED[it.n]) throw new Error(`${it.n}: expected ${VIDEO_COUNTED[it.n]} found`);
    found = it.h; ev = 'user_video'; note = `Cards found ${it.h}/${it.t} (IMG_1915 Collections > Collectible Cards)`;
  } else if (it.h > 0) {
    if (it.n !== 'Liberty City Penetrators') throw new Error(`unexpected non-zero set ${it.n}`);
    found = it.h; ev = 'user_previous_tracker';
    note = `Cards found ${it.h}/${it.t} per the previous tracker; not confirmed by IMG_1915`;
  } else { found = null; ev = 'user_video'; note = 'Collectible Card Sets Found 0/15'; }
  const o = add({
    id: `cardset.${slug(it.n)}`, kind: 'card_set', category_id: 'cat.card_sets', name_en: name, legacy_id: it.id,
    counts_for_100: null, confidence: 'single_source', sources: ['pkg.cards', 'pkg.reference'],
    detail: { table: 'collectibles', collection: name, set_size: it.t },
    extra: { cards_found: found, ...(name !== it.n ? { previous_name: it.n } : {}) },
  });
  if (it.n === 'Right Wing') { o.sources.push('web.thedroidguy', 'web.gtawiki'); }
  setByOrig[it.n] = o;
  status(o.id, found != null && found >= it.t ? 'completed' : 'remaining', ev, note);
}
// M7: the previous tracker's short set names -> set (explicit, every value must resolve).
const SET_SHORT = {
  'Narcos': 'Vice City Narcos', 'LC Penetrators': 'Liberty City Penetrators', 'LC Wrath': 'Liberty City Wrath',
  'VC Flamingos': 'Vice City Flamingos', "America's Next Top Hooker": "America's Next Top Hooker",
  'LS Corkers': 'Los Santos Corkers', 'VC Club': 'Vice City Club De Fútbol', 'LS Pounders': 'Los Santos Pounders',
  'LC Swingers': 'Liberty City Swingers', 'Jack of Hearts': 'Jack of Hearts Dancers', 'Manatees': 'Vice City Manatees',
  'Nine1Nine': 'Nine1Nine Dancers', 'LS Panic': 'Los Santos Panic', 'ED Comics': 'Ed Comics Universe',
  'Right Wing': 'Right Wing', 'Backyard Wrestling': 'Backyard Wrestling', 'Ratface': 'The Legends of Ratface',
  'Delights Dancers': 'Delights Dancers',
};
for (const it of cardsSec[1]) {
  const [who, shortSet, price] = it.n.split(' · ');
  const set = setByOrig[SET_SHORT[shortSet]];
  if (!set) throw new Error(`card ${it.id}: no set for short name "${shortSet}"`);
  const words = who.split(' '), rarity = words.pop(), person = words.join(' ');
  const o = add({
    id: `card.${slug(it.n.replace(/ · \$\d+/, ''))}`, kind: 'card', category_id: 'cat.collectible_cards',
    name_en: `${person} (${rarity})`, legacy_id: it.id, confidence: 'single_source', sources: ['pkg.reference'],
    ...det(it.id), extra: { set_id: set.id, collection_short: shortSet },
    detail: { table: 'collectibles', collection: set.name_en, rarity, value_usd: +price.replace(/\D/g, '') },
  });
  status(o.id, it.h ? 'completed' : 'unknown', 'user_previous_tracker', it.h ? 'Ticked in previous tracker' : 'Not ticked');
}

// ------------------------------------------------------------------ data gaps (research backlog; nothing is invented)
// extra.data_gap = what the package / previous tracker / sources do not provide for this objective.
const gap = (o, text) => { o.extra.data_gap = o.extra.data_gap ? o.extra.data_gap + ' ' + text : text; };
for (const o of objectives) {
  if (o.kind === 'trophy') {
    gap(o, 'Missing: official description, verified unlock condition, missable flag, online requirement and PSN trophy id (only name, grade and group are known).');
    if (!o.how_to_start.length) gap(o, 'No trigger steps either (the previous tracker has none for this trophy).');
  } else if (o.kind === 'robbery' && o.subtype === 'smash') {
    gap(o, 'Missing: store location (address / area) and map link; only the name from the in-game list is known.');
  } else if (o.kind === 'robbery' && !o.region) {
    gap(o, 'Missing: region / location; only the name from the in-game list is known.');
  } else if ((o.kind === 'watch' || o.kind === 'vehicle') && !o.how_to_start.length) {
    gap(o, 'Missing: step-by-step instructions (only the location text is known).');
  } else if (o.kind === 'card_set') {
    gap(o, 'Missing: the individual cards, rarity and locations of this set (only the set name and size are known).');
  }
}
{
  const brain = objectives.find(o => o.id === 'secret.brainwashing'), verc = objectives.find(o => o.id === 'secret.tommy-vercetti-portal');
  gap(brain, 'Missing: the full long step list (it was in an external report that is not in the package).');
  gap(verc, 'Missing: the order of the 12 power stations (it was in an external report that is not in the package).');
  const back = objectives.find(o => o.id === 'secret.backrooms');
  gap(back, 'Missing: what the item in the orange container is.');
  back.extra.note = 'The previous tracker wrote "???" for the item inside the container: its identity is unknown, so the step says "unknown item". Not an in-game name.';
}
categories.find(c => c.id === 'cat.trophies').notes = 'Row confidence covers name and grade only (extra.confidence_scope = name_grade). ' +
  'DATA GAP: no trophy has a description, verified unlock condition, missable flag, online requirement or PSN id; the 13 story/platinum trophies have no steps.';
categories.find(c => c.id === 'cat.smash_n_grabs').notes += ' DATA GAP: store locations and map links are missing for all 35.';
categories.find(c => c.id === 'cat.hidden_vehicles').notes = 'required count not established. DATA GAP: 7 package-only cars have no steps (location only).';
categories.find(c => c.id === 'cat.watches').notes = 'required count not established. DATA GAP: watches 4, 27 and 33 have no steps (location only).';

// ------------------------------------------------------------------ objective_categories (M1)
// Every objective counts in its primary category; big banks also count in cat.bank_jobs (game counter "Bank Jobs
// Fully Completed" = small + big banks, 22) while staying in cat.vaults (Vaults Hit, 8).
const objectiveCategories = [];
for (const o of objectives) {
  const cats = [o.category_id];
  if (o.kind === 'robbery' && o.subtype === 'big_bank') cats.push('cat.bank_jobs');
  for (const c of cats) objectiveCategories.push({ objective_id: o.id, category_id: c });
}

// ------------------------------------------------------------------ map locations (percent of reference/map.jpg)
// note = the previous tracker's how-to steps for that marker (joined with " | "); region = the marker's map region.
// observed_done: marker state (7th field of OPS) 0 = not done, 1 = done, 2 = "?" on the marker (unknown, stored as null).
const markerNote = id => (D[id] ? D[id][1].join(' | ') : null);
const markerDone = d => (d === 2 ? null : !!d);
for (const [id, label, done, region, x, y, state] of ref.OPS) mapLocations.push({
  id: `map.gangmarker.${id}`, objective_id: null, label, layer: 'gang', coord_system: 'refmap_pct', x, y,
  observed_done: markerDone(state ?? done), source_id: 'pkg.reference', confidence: 'single_source', region, note: markerNote(id) });
for (const [id, label, done, region, x, y, icon] of ref.JR) mapLocations.push({
  id: `map.robmarker.${id}`, objective_id: null, label, layer: `robbery_${icon}`, coord_system: 'refmap_pct', x, y,
  observed_done: markerDone(done), source_id: 'pkg.reference', confidence: 'single_source', region, note: markerNote(id) });
for (const [label, x, y] of ref.PL) mapLocations.push({
  id: `map.region.${slug(label)}`, objective_id: null, label, layer: 'region', coord_system: 'refmap_pct', x, y,
  observed_done: null, source_id: 'pkg.reference', confidence: 'unverified', region: label, note: null });
// Marker -> objective links only where reliable: same robbery type, the region has exactly one marker and exactly
// one objective of that type (objective.region == marker region), and the marker state agrees with the list status.
// Gang markers are named "<gang> · <area> N", not after the operation, so none of them can be linked.
{
  const typeOfIcon = { bank: 'bank', bigbank: 'big_bank', hand: 'payday', jewel: 'smash' };
  const statusOf = id => baselineObj.find(b => b.objective_id === id).status;
  for (const m of mapLocations.filter(x => x.id.startsWith('map.robmarker.'))) {
    const type = typeOfIcon[m.layer.replace('robbery_', '')];
    if (!type) continue;
    const sameMarkers = mapLocations.filter(x => x.layer === m.layer && x.region === m.region);
    const cands = objectives.filter(o => o.kind === 'robbery' && o.subtype === type && o.region === m.region);
    if (sameMarkers.length !== 1 || cands.length !== 1) continue;
    const listDone = ['previously_hit', 'completed'].includes(statusOf(cands[0].id));
    if (listDone !== m.observed_done) continue;
    m.objective_id = cands[0].id;
  }
}

// ------------------------------------------------------------------ checks
const count = (k, sub) => objectives.filter(o => o.kind === k && (!sub || o.subtype === sub)).length;
const expect = (label, got, want) => { if (got !== want) throw new Error(`${label}: got ${got}, want ${want}`); };
const statusOfObj = id => baselineObj.find(b => b.objective_id === id).status;
expect('big bank', count('robbery', 'big_bank'), 8);
expect('bank', count('robbery', 'bank'), 14);
expect('payday', count('robbery', 'payday'), 7);
expect('smash', count('robbery', 'smash'), 35);
expect('gang ops', count('gang_operation'), 39);
expect('stick ups (87 package + 4 research)', count('stick_up'), 91);
expect('randy', count('randy_car'), 22);
expect('trophies', count('trophy'), 55);
expect('watches', count('watch'), 34);
expect('card sets', count('card_set'), 18);
expect('cards', count('card'), 50);
expect('secrets (123 + split)', count('secret'), 124);
expect('vehicles', count('vehicle'), 47);
const st = (k, s, sub) => objectives.filter(o => o.kind === k && (!sub || o.subtype === sub))
  .filter(o => statusOfObj(o.id) === s).length;
expect('trophies earned', st('trophy', 'completed'), 26);
expect('big bank hit (= vaults 5)', st('robbery', 'previously_hit', 'big_bank'), 5);
expect('bank jobs hit (15 incl. big)', st('robbery', 'previously_hit', 'big_bank') + st('robbery', 'previously_hit', 'bank'), 15);
expect('smash hit', st('robbery', 'previously_hit', 'smash'), 25);
expect('payday previously_hit', st('robbery', 'previously_hit', 'payday'), 7);
expect('ids unique', new Set(objectives.map(o => o.id)).size, objectives.length);
// M1: category membership through objective_categories (what v_category_summary counts)
const inCat = c => objectiveCategories.filter(l => l.category_id === c).map(l => l.objective_id);
expect('cat.bank_jobs items via objective_categories', inCat('cat.bank_jobs').length, 22);
expect('cat.bank_jobs previously_hit', inCat('cat.bank_jobs').filter(id => statusOfObj(id) === 'previously_hit').length, 15);
expect('cat.vaults items', inCat('cat.vaults').length, 8);
expect('cat.vaults previously_hit', inCat('cat.vaults').filter(id => statusOfObj(id) === 'previously_hit').length, 5);
expect('cat.stick_ups listed', inCat('cat.stick_ups').length, 91);
expect('cat.payday_loans listed', inCat('cat.payday_loans').length, 7);
expect('objective_categories unique pairs', new Set(objectiveCategories.map(l => l.objective_id + '|' + l.category_id)).size, objectiveCategories.length);
for (const o of objectives) if (!objectiveCategories.some(l => l.objective_id === o.id && l.category_id === o.category_id)) throw new Error(`no primary link ${o.id}`);
const catIds = new Set(categories.map(c => c.id));
for (const l of objectiveCategories) if (!catIds.has(l.category_id)) throw new Error(`unknown category ${l.category_id}`);
// M2
for (const id of ['rob.bank.gibson-brothers-bank', 'rob.bank.fleeca-ocean-beach', 'rob.bank.shorefront-ambrosia']) {
  const b = baselineObj.find(x => x.objective_id === id);
  if (!b || b.evidence !== 'derived' || !/Inferred/.test(b.evidence_note)) throw new Error(`M2 ${id}`);
}
expect('user_screenshot bank statuses (14 small - 3 inferred + 8 big)', baselineObj.filter(b => /^rob\.(bank|bigbank)\./.test(b.objective_id) && b.evidence === 'user_screenshot').length, 19);
// M3: watches
expect('watch legacy ids linked', objectives.filter(o => o.kind === 'watch' && o.legacy_id).length, 31);
expect('watch reference_mismatch', objectives.filter(o => o.kind === 'watch' && o.extra.reference_mismatch).length, 3);
for (const o of objectives.filter(o => o.kind === 'watch')) if (!o.legacy_id !== !!o.extra.reference_mismatch) throw new Error(`watch ${o.id}`);
// M4
expect('watch counter baseline', baselineCats.find(b => b.category_id === 'cat.watches').value, 10);
if (!conflicts.some(c => c.category_id === 'cat.watches' && c.value_b === '10/70')) throw new Error('M4 conflict missing');
// M5
const cat = id => categories.find(c => c.id === id);
for (const id of ['cat.hidden_vehicles', 'cat.secrets', 'cat.collectible_cards']) expect(`${id} required null`, cat(id).required, null);
for (const id of ['cat.watches', 'cat.hidden_vehicles', 'cat.secrets', 'cat.collectible_cards', 'cat.randy_cars']) expect(`${id} counts_for_100 null`, cat(id).counts_for_100, null);
for (const id of ['cat.trophies', 'cat.standout_vehicles', 'cat.weapon_variants', 'cat.gym_memberships']) expect(`${id} counts_for_100 false`, cat(id).counts_for_100, false);
expect('cat.collectible_cards total_known', cat('cat.collectible_cards').total_known, 480);
expect('cat.stick_ups total_known', cat('cat.stick_ups').total_known, 91);
// M6
{
  const cs = objectives.filter(o => o.kind === 'card_set');
  const ev = o => baselineObj.find(b => b.objective_id === o.id);
  expect('card sets user_video', cs.filter(o => ev(o).evidence === 'user_video').length, 17);
  expect('card sets with cards_found counted', cs.filter(o => o.extra.cards_found != null).length, 3);
  expect('Penetrators evidence', ev(cs.find(o => o.id === 'cardset.liberty-city-penetrators')).evidence, 'user_previous_tracker');
  expect('card sets all remaining', cs.filter(o => ev(o).status === 'remaining').length, 18);
  expect('card sets zero-found note', cs.filter(o => ev(o).evidence_note === 'Collectible Card Sets Found 0/15').length, 15);
}
// M7
{
  const sets = new Map(objectives.filter(o => o.kind === 'card_set').map(o => [o.name_en, o]));
  const cards = objectives.filter(o => o.kind === 'card');
  expect('cards linked to a set by full name', cards.filter(o => sets.has(o.detail.collection) && sets.get(o.detail.collection).id === o.extra.set_id).length, 50);
  expect('Right Wing renamed, id kept', objectives.find(o => o.id === 'cardset.right-wing').name_en, "Right Wing: America's Hero");
}
// M8
expect('op21 observed_done', mapLocations.find(m => m.id === 'map.gangmarker.op21').observed_done, null);
expect('map notes filled', mapLocations.filter(m => m.note).length, 71);
expect('map regions filled', mapLocations.filter(m => m.region).length, mapLocations.length);
// Hygiene
for (const o of objectives) {
  const blob = JSON.stringify(o) + (o.how_to_start || []).join();
  const shown = [o.name_en, o.location_text, ...(o.how_to_start || [])].join(' | ');
  if (/\u200f/.test(blob)) throw new Error(`stray U+200F in ${o.id}`);
  if (/\?\?\?/.test(shown)) throw new Error(`"???" in displayed text of ${o.id}`);
  if (/التقرير/.test(blob)) throw new Error(`dangling "report" reference in ${o.id}`);
}
{
  const internal = /docs\/reports|data\/package|research\.md|supervisor|audit/i;
  const fields = [...objectives.map(o => [o.id, JSON.stringify(o.extra) + JSON.stringify(o.sources)]), ...categories.map(c => [c.id, c.notes || '']),
    ...sources.map(x => [x.id, (x.name || '') + (x.notes || '')]), ...baselineCats.map(b => [b.category_id, b.evidence_note || '']),
    ...baselineObj.map(b => [b.objective_id, b.evidence_note || '']), ...conflicts.map(c => [c.category_id, JSON.stringify(c)])];
  for (const [id, t] of fields) if (internal.test(t)) throw new Error(`internal path in user-facing text: ${id}`);
}
// Cursed Knife: the reference text of Ghost Ship does not separate the knife (no knife step); steps stay on ghost-ship (extra.steps_on).
{
  const gs = objectives.find(o => o.id === 'secret.ghost-ship-cursed-knife'), ck = objectives.find(o => o.id === 'secret.cursed-knife');
  expect('ghost steps', gs.how_to_start.length, 3);
  if (gs.how_to_start.some(t => /Knife|سكين|خنجر/i.test(t))) throw new Error('Ghost Ship steps now mention the knife: give Cursed Knife its own steps');
  expect('cursed knife steps', ck.how_to_start.length, 0);
}
// Unconfirmed vehicles
for (const o of objectives.filter(o => o.kind === 'vehicle' && /Unconfirmed|غير مؤكد/.test(JSON.stringify(o.extra.package_name || '') + (o.extra.unconfirmed_marker || ''))))
  expect(`unconfirmed vehicle ${o.id}`, o.confidence, 'unverified');
for (const id of ['veh.firebug-dominator', 'veh.thrax-andrew-node', 'veh.vanessas-pink-growler'])
  expect(`${id} unverified`, objectives.find(o => o.id === id).confidence, 'unverified');
expect('ten-pin single_source', objectives.find(o => o.id === 'trophy.ten-pin').confidence, 'single_source');
expect('trophy confidence_scope on all', objectives.filter(o => o.kind === 'trophy' && o.extra.confidence_scope === 'name_grade').length, 55);
expect('Frank counts_for_100 null', objectives.find(o => o.id === 'stick.franks-waffles').counts_for_100, null);
expect('card set casing', objectives.filter(o => ['ED Comics Universe', 'Vice City Club de Futbol'].includes(o.name_en)).length, 2);
// Decision 12: codes
expect('brainwashing code', objectives.find(o => o.id === 'secret.brainwashing').code, '090607');
expect('bunker codes', JSON.stringify(objectives.find(o => o.id === 'secret.presidents-bunker').extra.codes), JSON.stringify(['010317', '2975', '085355']));
expect('gang ops with a code', objectives.filter(o => o.kind === 'gang_operation' && o.code).length, 17);
for (const o of objectives) if ((o.extra.codes?.[0] ?? null) !== o.code) throw new Error(`code != first of extra.codes on ${o.id}`);
// Decision 13: research corrections
{
  const g = {};
  for (const o of objectives.filter(o => o.kind === 'trophy')) g[o.detail.grade] = (g[o.detail.grade] || 0) + 1;
  expect('trophy grades', JSON.stringify([g.platinum, g.gold, g.silver, g.bronze]), JSON.stringify([1, 2, 6, 46]));
  for (const n of Object.values(TROPHY_GRADE).flat()) if (!objectives.some(o => o.kind === 'trophy' && o.name_en === n)) throw new Error(`trophy not found: ${n}`);
  for (const n of ["Hank's Waffles", 'Righto Cash & Carry', 'Marbles - Key Lento', "Frank's Waffles"]) {
    const o = objectives.find(x => x.kind === 'stick_up' && x.name_en === n);
    if (!o || statusOfObj(o.id) !== 'unknown') throw new Error(`stick up ${n}`);
  }
  expect('Frank confidence', objectives.find(o => o.name_en === "Frank's Waffles").confidence, 'single_source');
  expect('Hank confidence', objectives.find(o => o.name_en === "Hank's Waffles").confidence, 'cross_checked');
  expect('Ayoka name kept', objectives.find(o => o.id === 'rob.smash.ayoka-jewelers').name_en, 'Ayoka Jewelers');
  expect('Ayoka alt', objectives.find(o => o.id === 'rob.smash.ayoka-jewelers').extra.alt_spelling, 'Akoya');
  const lb = objectives.find(o => o.id === 'rob.bigbank.lombank-ocean-beach-2');
  expect('Lombank #2 is_duplicate_of', lb.is_duplicate_of, null);
  expect('Lombank #2 confidence', lb.confidence, 'cross_checked');
  expect('no is_duplicate_of left', objectives.filter(o => o.is_duplicate_of).length, 0);
}
expect('split secrets', JSON.stringify(['secret.ghost-ship-cursed-knife', 'secret.cursed-knife'].map(id => objectives.find(o => o.id === id)?.name_en)), JSON.stringify(['Ghost Ship', 'Cursed Knife']));
expect('ghost legacy_id stays on first', objectives.find(o => o.id === 'secret.ghost-ship-cursed-knife').legacy_id, 'ghost');
// ---- Round 2 assertions (final reference D)
expect('extractor: D keys (page final D)', Object.keys(D).length, 634);
expect('extractor: skipped statements', ref._meta.skipped.length, 0);
{
  const of = k => objectives.filter(o => o.kind === k);
  const byId = id => objectives.find(o => o.id === id);
  // Steps: every secret has >= 1 step, except the explicitly listed ones.
  const STEPLESS = { 'secret.cursed-knife': 'split from Ghost Ship; the steps are stored on secret.ghost-ship-cursed-knife (extra.related_ids)' };
  const noSteps = of('secret').filter(o => !o.how_to_start.length).map(o => o.id);
  expect('secrets without steps = listed stepless', JSON.stringify(noSteps), JSON.stringify(Object.keys(STEPLESS)));
  expect('secrets with steps', of('secret').filter(o => o.how_to_start.length).length, 123);
  expect('secrets without location', of('secret').filter(o => !o.location_text).length, 0);
  expect('secrets with legacy ref steps = 123', of('secret').filter(o => o.legacy_id && o.how_to_start.length).length, 123);
  // Trophies: real steps for all but the 13 the page itself fills with placeholders (st1..st12, plat).
  const trophyNoSteps = of('trophy').filter(o => !o.how_to_start.length).map(o => o.legacy_id).sort();
  expect('trophies without steps (placeholders in the page)', JSON.stringify(trophyNoSteps),
    JSON.stringify([...Array.from({ length: 12 }, (_, i) => 'st' + (i + 1)), 'plat'].sort()));
  expect('trophies with steps', of('trophy').filter(o => o.how_to_start.length).length, 42);
  // Cards and watches and vehicles
  expect('cards with location and steps', of('card').filter(o => o.location_text && o.how_to_start.length).length, 50);
  expect('watches with steps (linked)', of('watch').filter(o => o.how_to_start.length).length, 31);
  expect('vehicles with legacy_id all have steps', of('vehicle').filter(o => o.legacy_id && !o.how_to_start.length).length, 0);
  // Lost codes recovered
  for (const [id, code] of [['secret.fire-tower-cabin', '69185'], ['secret.prison-escape-tunnel', '120113'], ['secret.party-house-garage', '092319'],
    ['secret.black-eagle-warehouse', '789987'], ['secret.red-apple-orchard-garage', '360782'], ['trophy.lets-go-bowling', '0300']]) {
    const o = byId(id);
    if (!o || o.code !== code || !o.extra.codes.includes(code)) throw new Error(`code ${code} not on ${id}`);
  }
  // Stale 27 entries use the final values
  expect('whale final', byId('secret.exploding-whale').location_text, 'شاطئ قرب Gellhorn Raceway (غير مؤكد)');
  expect('sea monsters final', byId('secret.sea-monsters-leviathan-sos').location_text, 'قاع البحر غرب Bobcat Key (إشاعة)');
  if (!/Gloriana Key/.test(byId('secret.kraken').location_text)) throw new Error('kraken stale');
  if (byId('secret.thrax-andrew-node') && byId('secret.thrax-andrew-node').how_to_start.length < 3) throw new Error('thrax stale');
  if (byId('secret.scarface').how_to_start.length < 3) throw new Error('scarface stale');
  if (!/Capri/.test(byId('veh.ghostbusters-car').location_text) || !/هالوين/.test(byId('veh.ghostbusters-car').location_text)) throw new Error('ghostbusters car stale');
  // N2: confidence
  for (const id of ['exploding-whale', 'sea-monsters-leviathan-sos', 'sahara-crash', 'mount-chiliad-bar-talk', 'wilson-cemetery', 'in-the-tall-grass', 'max-manhours'])
    expect(`unverified secret.${id}`, byId('secret.' + id).confidence, 'unverified');
  expect('gliding-man stays community_report', byId('secret.gliding-man').confidence, 'community_report');
  expect('gliding-man unsolved note', byId('secret.gliding-man').extra.unsolved, true);
  expect('unverified secrets', of('secret').filter(o => o.confidence === 'unverified').length, 8);
  // N3
  expect('tyrone jason', byId('secret.tyrones-gift-jason-only').character_req, 'jason');
  expect('bad luck lucia', byId('trophy.bad-luck-i-guess').character_req, 'lucia');
  expect('jet lucia', byId('secret.free-private-jet').character_req, 'lucia');
  expect('floor stash null', byId('secret.jasons-floor-stash').character_req, null);
  // N4
  expect('cheetah confidence', byId('veh.1010-cheetah').confidence, 'unverified');
  if (!byId('veh.1010-cheetah').extra.location_conflict || byId('veh.1010-cheetah').extra.alt_location !== 'مكافأة حل ألغاز Snapmatic') throw new Error('cheetah conflict');
  // N5
  expect('29 remaining trophies with the derived note', baselineObj.filter(b => b.evidence === 'derived' && /26 ticks from the previous tracker are assumed accurate; counter Trophies 26\/55/.test(b.evidence_note || '')).length, 29);
  // Research corrections
  expect('Frank unconfirmed flag', byId('stick.franks-waffles').extra.unconfirmed, true);
  expect('Frank counts_for_100 unknown', byId('stick.franks-waffles').counts_for_100, null);
  if (!/candidates/.test(byId('stick.franks-waffles').extra.note)) throw new Error('Frank note');
  for (const id of ['rob.bigbank.lombank-ocean-beach', 'rob.bigbank.lombank-ocean-beach-2'])
    if (!/THIRD Lombank/.test(byId(id).extra.note)) throw new Error('Lombank note ' + id);
  expect('third Lombank is a small bank', byId('rob.bank.lombank-ocean-beach').subtype, 'bank');
}
// every status has exactly one baseline row
expect('baseline_objective_progress rows', baselineObj.length, objectives.length);

const out = { generated_from: ['data/package/*', 'reference/index.html', 'videos/IMG_1906.mp4 (transcribed)'],
  sources, categories, objectives, objective_categories: objectiveCategories, map_locations: mapLocations,
  baseline_category_progress: baselineCats, baseline_objective_progress: baselineObj, baseline_conflicts: conflicts };
fs.writeFileSync(outPath, JSON.stringify(out, null, 1));
const byKind = {};
for (const o of objectives) byKind[o.kind] = (byKind[o.kind] || 0) + 1;
console.log(JSON.stringify({ objectives: objectives.length, byKind, map_locations: mapLocations.length,
  categories: categories.length, conflicts: conflicts.length }));
