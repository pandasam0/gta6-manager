// Extracts the DATA of the previous tracker page (reference/index.html) as JSON.
// Usage (from repo root): node scripts/extract_reference.mjs reference/index.html data/seed/reference_extract.json
//
// Step 1: the first block (from `const C=` up to the first `const saved=`) plus the place table (PL) is evaluated
//         in a node:vm context (no DOM, no fetch, no timers in the sandbox).
// Step 2: the later TOP-LEVEL statements that define or override item data (D) are evaluated in the SAME context,
//         in file order, so the extracted D equals the page's final D. Selected by pattern:
//           Object.assign(D,{...})   var B={...}   for(const k in B){...}   var H={...}
//           for(const i of all){if(D[i.id])continue ...}   const secOf=...   (helper used by the loop above)
//         The keys the fallback loop synthesises are recorded in _meta.fallbackKeys (placeholders, not data).
//         A statement that throws (e.g. touches the DOM) is skipped and listed in `_meta.skipped`.
// Statements are split by a small bracket/string-aware scanner, not by lines.
import fs from 'node:fs';
import vm from 'node:vm';
const [,, src, out] = process.argv;
const html = fs.readFileSync(src, 'utf8');
const js = html.slice(html.indexOf('<script>') + 8, html.indexOf('</script>'));
const start = js.indexOf('const C=');
const savedAt = js.indexOf('const saved=');
const plStart = js.indexOf('const PL=');
const plEnd = js.indexOf('for(const o of OPS.concat(JR))PL.push');

const ctx = vm.createContext({});
const run = (code, label) => vm.runInContext(code, ctx, { timeout: 5000, filename: label });
run(js.slice(start, savedAt), 'head');
run(js.slice(plStart, plEnd), 'PL');

// Top-level statement scanner: returns [startIdx, endIdx) of each statement of `s` starting at `from`.
function statements(s, from) {
  const res = []; let i = from, depth = 0, st = null, q = null;
  for (; i < s.length; i++) {
    const c = s[i];
    if (q) { if (c === '\\') i++; else if (c === q) q = null; continue; }
    if (c === '/' && s[i + 1] === '/' && depth === 0) { while (i < s.length && s[i] !== '\n') i++; continue; }
    if (c === '"' || c === "'" || c === '`') { if (st === null) st = i; q = c; continue; }
    if (/\s/.test(c) && st === null) continue;
    if (st === null) st = i;
    if ('([{'.includes(c)) depth++;
    else if (')]}'.includes(c)) { depth--; if (depth === 0 && c === '}' && /^(for|function|async function|if)\b/.test(s.slice(st, st + 14)) && !/^\s*(else|\.)/.test(s.slice(i + 1, i + 8))) { res.push([st, i + 1]); st = null; } }
    else if (c === ';' && depth === 0) { res.push([st, i + 1]); st = null; }
    else if (c === '\n' && depth === 0 && st !== null && /^(Object\.assign|var |const |let )/.test(s.slice(st, st + 14)) && /[;})\]]\s*$/.test(s.slice(st, i))) { res.push([st, i]); st = null; }
  }
  return res;
}
const WANT = [/^Object\.assign\(D,/, /^var B=/, /^for\(const k in B\)/, /^var H=/, /^for\(const i of all\)\{if\(D\[i\.id\]\)continue/, /^const secOf=/];
const applied = [], skipped = [];
let fallbackKeys = [], fallbackVals = {};
for (const [a, b] of statements(js, savedAt)) {
  const code = js.slice(a, b).trim();
  if (!WANT.some(r => r.test(code))) continue;
  const label = code.slice(0, 40).replace(/\s+/g, ' ');
  const isFallback = /^for\(const i of all\)\{if\(D\[i\.id\]\)continue/.test(code);
  const before = isFallback ? new Set(Object.keys(run('D', 'k'))) : null;
  try { run(code, 'late'); applied.push(label); if (isFallback) { const Dn = run('D', 'k'); fallbackKeys = Object.keys(Dn).filter(k => !before.has(k)); for (const k of fallbackKeys) fallbackVals[k] = JSON.stringify(Dn[k]); } } catch (e) { skipped.push(label + ' :: ' + e.message); }
}
// keep only keys still holding the synthesised value (later Object.assign calls may override them with real data)
fallbackKeys = fallbackKeys.filter(k => JSON.stringify(run('D', 'k')[k]) === fallbackVals[k]);
const data = run(`({tabs,D,NL,GD,NOTE,OPS,JR,JOBS,RC,EN,CW,MAP,PL:PL.map(p=>p.slice(0,3)),B:typeof B==='undefined'?null:B,H:typeof H==='undefined'?null:H})`, 'out');
// fallbackKeys: D entries synthesised by the page's generic fallback loop (placeholder text such as
// "الخطوات غير متوفرة" or the section name). They are in D (the page shows them) but carry no real data.
data._meta = { applied, skipped, fallbackKeys, dKeys: Object.keys(data.D).length };
fs.writeFileSync(out, JSON.stringify(data, null, 1));
console.log('keys', Object.keys(data), 'D keys', data._meta.dKeys, 'applied', applied.length, 'skipped', skipped);
