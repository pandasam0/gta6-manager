/* GTA VI completion logic: % to 100, platinum progress, next step, and screen-text matching.
   Pure functions, no DOM. Works in the browser (window.GTA6Completion) and in Node (module.exports).
   The TV app has the same rules in Kotlin (tv-app/.../completion/Completion.kt); tests/completion.test.mjs checks both agree. */
(function (root, factory) {
  if (typeof module === "object" && module.exports) module.exports = factory();
  else root.GTA6Completion = factory();
})(typeof self !== "undefined" ? self : this, function () {
  "use strict";

  const letters = (s) => String(s || "").toUpperCase().replace(/[^A-Z]/g, "");

  function edit(a, b) {
    const d = Array.from({ length: b.length + 1 }, (_, j) => j);
    for (let i = 1; i <= a.length; i++) {
      let prev = d[0]; d[0] = i;
      for (let j = 1; j <= b.length; j++) {
        const t = d[j];
        d[j] = Math.min(d[j] + 1, d[j - 1] + 1, prev + (a[i - 1] === b[j - 1] ? 0 : 1));
        prev = t;
      }
    }
    return d[b.length];
  }

  // Allowed OCR mistakes for a name of n letters.
  const tolerance = (n) => (n <= 4 ? 0 : n <= 8 ? 1 : n <= 14 ? 2 : 3);

  // Best name for one piece of text -> {x, d} or null.
  function bestNameD(list, text, key) {
    const t = letters(text);
    if (t.length < 4) return null;
    let best = null, bestD = Infinity;
    for (const x of list) {
      for (const n of [x[key], ...(x.aliases_en || [])]) {
        const k = letters(n);
        if (!k) continue;
        const dd = edit(t, k);
        if (dd <= tolerance(k.length) && dd < bestD) { best = x; bestD = dd; }
      }
    }
    return best ? { x: best, d: bestD } : null;
  }
  const bestName = (list, text, key) => bestNameD(list, text, key)?.x || null;

  const lines = (text) => String(text || "").split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
  const hasHeader = (line, headers, maxEdits) => headers.some((h) => {
    const a = letters(line), b = letters(h);
    return a.length >= b.length - maxEdits && a.length <= b.length + maxEdits && edit(a, b) <= maxEdits;
  });
  // OCR often splits one caption over two lines ("MISSION" / "PASSED", "Feng" / "Shui"): try each line and each adjacent pair.
  function pieces(L, skip) {
    const out = [];
    for (let i = 0; i < L.length; i++) {
      if (skip.has(i)) continue;
      out.push(L[i]);
      if (i + 1 < L.length && !skip.has(i + 1)) out.push(L[i] + " " + L[i + 1]);
    }
    return out;
  }
  function bestOf(list, texts, key) {
    let best = null;
    for (const t of texts) { const r = bestNameD(list, t, key); if (r && (!best || r.d < best.d)) best = r; }
    return best ? best.x : null;
  }

  /** "MISSION PASSED" + a mission name in the same reading -> mission id. */
  function matchMission(data, text) {
    const L = lines(text), rule = data.ocr.mission_passed;
    if (L.some((l) => letters(l).includes("FAIL"))) return null;
    let head = null;
    for (let i = 0; i < L.length && !head; i++) {
      if (hasHeader(L[i], rule.headers, rule.max_edits)) head = [i];
      else if (i + 1 < L.length && hasHeader(L[i] + " " + L[i + 1], rule.headers, rule.max_edits)) head = [i, i + 1];
    }
    if (!head) return null;
    const m = bestOf(data.missions, pieces(L, new Set(head)), "name_en");
    return m ? m.id : null;
  }

  /** A trophy pop-up: needs a context word (TROPHY/EARNED/grade) and a trophy name. */
  function matchTrophy(data, text) {
    const rule = data.ocr.trophy, L = lines(text);
    const words = new Set(String(text).toUpperCase().split(/[^A-Z]+/).filter(Boolean));
    if (!rule.context_words.some((w) => words.has(w))) return null;
    const texts = pieces(L, new Set(L.map((l, i) => (rule.context_words.includes(letters(l)) ? i : -1)).filter((i) => i >= 0)))
      .filter((t) => letters(t).length >= rule.min_name_letters);
    const t = bestOf(data.trophies, texts, "name_en");
    return t ? t.id : null;
  }

  /** A counter such as "Cocaine Flamingos 12/125" -> {category_id, current, total}. */
  function matchCounter(data, text) {
    const L = lines(text);
    for (const [i, l] of L.entries()) {
      const m = /(\d{1,3})\s*[/\\]\s*(\d{1,3})/.exec(l);
      if (!m) continue;
      const cur = Number(m[1]), tot = Number(m[2]);
      if (!tot || cur > tot) continue;
      const ctx = new Set((l + " " + (L[i - 1] || "")).toUpperCase().split(/[^A-Z]+/).filter((w) => w.length > 2));
      let best = null, score = 0;
      for (const r of data.ocr.counters) {
        if (!r.totals.includes(tot)) continue;
        const s = r.words.filter((w) => ctx.has(w)).length;
        if (s > score) { score = s; best = r; }
      }
      if (best) return { category_id: best.category_id, current: cur, total: tot };
    }
    return null;
  }

  /** Everything one screen reading tells us. */
  function readScreen(data, text) {
    const ev = [];
    const m = matchMission(data, text); if (m) ev.push({ type: "mission_passed", mission_id: m });
    const t = matchTrophy(data, text); if (t) ev.push({ type: "trophy", trophy_id: t });
    const c = matchCounter(data, text); if (c) ev.push(Object.assign({ type: "counter" }, c));
    return ev;
  }

  /** Applies events to a state (pure: returns a new state). */
  function apply(state, events) {
    const s = normState(state);
    for (const e of events) {
      if (e.type === "mission_passed") s.missionsDone.add(e.mission_id);
      else if (e.type === "trophy") s.trophiesEarned.add(e.trophy_id);
      else if (e.type === "counter") s.categoryValues[e.category_id] = Math.max(Number(s.categoryValues[e.category_id]) || 0, e.current);
    }
    return s;
  }

  function normState(st) {
    st = st || {};
    return {
      missionsDone: new Set(st.missionsDone || []),
      trophiesEarned: new Set(st.trophiesEarned || []),
      categoryValues: Object.assign({}, st.categoryValues || {}),
      gamePct100: st.gamePct100 == null || st.gamePct100 === "" ? null : Number(st.gamePct100),
      storyPct: st.storyPct == null || st.storyPct === "" ? null : Number(st.storyPct),
    };
  }

  const r1 = (x) => Math.round(x * 10) / 10;

  function progress(data, state) {
    const s = normState(state);
    // The game's own Story % at 100 means every mission is done, even if none were ticked here.
    const storyComplete = s.storyPct != null && s.storyPct >= 100;
    const done = (id) => storyComplete || s.missionsDone.has(id);
    const ordered = data.missions.slice().sort((a, b) => a.chapter - b.chapter || a.order - b.order);
    const doneCount = ordered.filter((m) => done(m.id)).length;
    const next = ordered.find((m) => !done(m.id)) || null;
    const last = ordered.filter((m) => done(m.id)).pop() || null;
    const storyFrac = s.storyPct != null ? Math.max(0, Math.min(1, s.storyPct / 100)) : doneCount / ordered.length;

    let est = 0;
    const cats = data.categories.map((c) => {
      const cur = c.id === "cat.story" ? r1(storyFrac * 100) : Number(s.categoryValues[c.id]) || 0;
      const req = c.id === "cat.story" ? 100 : Number(c.required);
      const frac = Math.max(0, Math.min(1, cur / req));
      est += c.weight_pct * frac;
      return { id: c.id, name_ar: c.name_ar, name_en: c.name_en, how_ar: c.how_ar, unit: c.unit, current: cur, required: req, frac, weight: c.weight_pct, gain: c.weight_pct * (1 - frac) };
    });
    est = r1(est);
    const pct100 = s.gamePct100 != null ? r1(Math.max(0, Math.min(100, s.gamePct100))) : est;
    const storyDone = !next;

    // Trophies: earned = told so (pop-up / PSN / manual) or follows from what we know.
    const catVal = (id) => cats.find((c) => c.id === id)?.current || 0;
    const earned = new Map();
    for (const t of data.trophies) {
      if (s.trophiesEarned.has(t.id)) { earned.set(t.id, "seen"); continue; }
      const L = t.link || {};
      if (L.type === "mission" && done(L.id)) earned.set(t.id, "derived");
      else if (L.type === "category" && catVal(L.id) >= L.target) earned.set(t.id, "derived");
      else if (L.type === "percent100" && storyDone && pct100 >= 100) earned.set(t.id, "derived");
    }
    const plat = data.trophies.find((t) => t.grade === "platinum");
    const others = data.trophies.filter((t) => t !== plat);
    const othersEarned = others.filter((t) => earned.has(t.id)).length;
    if (plat && othersEarned === others.length && !earned.has(plat.id)) earned.set(plat.id, "derived");

    // What to do next.
    const steps = [];
    for (const w of data.warnings) {
      if (w.always) continue;
      const beforeDone = w.before_mission && done(w.before_mission);
      let show = false;
      if (w.after_mission) show = done(w.after_mission) && !beforeDone;
      else show = next && next.id === w.before_mission;
      if (w.id === "warn.balcony-meditation" && (Number(s.categoryValues["cat.meditation"]) || 0) >= 18) show = false;
      if (show) steps.push({ type: "warning", id: w.id, text_ar: w.text_ar });
    }
    if (next) steps.push({ type: "mission", id: next.id, text_ar: `المهمة الجاية: ${next.name_en} (${next.name_ar})، الفصل ${next.chapter}.` });
    const cat = cats.filter((c) => c.id !== "cat.story" && c.frac < 1).sort((a, b) => b.gain - a.gain || (a.required - a.current) - (b.required - b.current))[0];
    if (cat) steps.push({ type: "category", id: cat.id, text_ar: `${cat.name_ar}: ${fmtNum(cat.current, cat.unit)} من ${fmtNum(cat.required, cat.unit)}. ${cat.how_ar}` });
    const quick = others.filter((t) => !earned.has(t.id) && t.effort === "quick")[0];
    if (quick && (storyDone || steps.length < 3)) steps.push({ type: "trophy", id: quick.id, text_ar: `كأس سهلة: ${quick.name_en} (${quick.name_ar}). ${quick.how_ar}` });

    return {
      pct100, pct100_source: s.gamePct100 != null ? "game" : "estimate", pct100_estimate: est,
      story: { done: doneCount, total: ordered.length, pct: r1(storyFrac * 100), next, last },
      categories: cats,
      trophies: { earned: othersEarned, total: others.length, platinum: plat ? earned.has(plat.id) : false, pct: r1((othersEarned / others.length) * 100), status: earned },
      next_steps: steps.slice(0, 4),
    };
  }

  /** Two lines for when the game opens: where you stopped, and the next thing to do. */
  function summary(data, p) {
    const l = p.story.last;
    const where = !p.story.next ? "خلصت القصة." : l ? `وقفت بعد مهمة ${l.name_en} (${l.name_ar})، الفصل ${l.chapter}.` : p.story.pct > 0 ? `القصة ${p.story.pct}%.` : "ما بديت القصة للحين.";
    const line1 = `${where} الإنجاز ${p.pct100}%، الكؤوس ${p.trophies.earned}/${p.trophies.total}.`;
    const s = p.next_steps[0];
    const line2 = s ? (s.type === "warning" ? "انتبه: " + s.text_ar : "الجاية: " + s.text_ar.replace(/^المهمة الجاية: /, "")) : "خلصت كل شي. مبروك البلاتينيوم.";
    return [line1, line2];
  }

  /** Missable warnings that became active between two states (for a pop-up alert). */
  function newAlerts(data, before, after) {
    const had = new Set(progress(data, before).next_steps.filter((x) => x.type === "warning").map((x) => x.id));
    return progress(data, after).next_steps.filter((x) => x.type === "warning" && !had.has(x.id));
  }

  function fmtNum(v, unit) {
    const n = Number(v).toLocaleString("en-US", { maximumFractionDigits: 1 });
    return unit === "usd" ? "$" + n : unit === "percent" ? n + "%" : n;
  }

  /** Mission id for a name read anywhere (tracker inbox, manual text). */
  function missionByName(data, name) { const m = bestName(data.missions, name, "name_en"); return m ? m.id : null; }

  return { letters, edit, missionByName, matchMission, matchTrophy, matchCounter, readScreen, apply, progress, normState, summary, newAlerts };
});
