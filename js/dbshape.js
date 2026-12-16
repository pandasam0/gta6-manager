/* Builds the app's seed-shaped object from Supabase table rows (PostgREST JSON).
   Pure function: used by index.html and tests/dbshape.test.mjs. Baseline/personal data always comes from the static seed. */
(function (root) {
  "use strict";
  const DETAIL = ["robberies", "gang_operations", "trophies", "secrets", "watches", "vehicles", "collectibles", "animals", "weapons"];
  const strip = (o, drop) => { const r = {}; for (const [k, v] of Object.entries(o)) if (v !== null && v !== undefined && !drop.includes(k)) r[k] = v; return r; };
  const num = (x) => (typeof x === "string" && x !== "" && !isNaN(Number(x)) ? Number(x) : x);

  function buildSeed(rows, staticSeed) {
    const need = ["sources", "completion_categories", "objectives", "objective_sources", "objective_categories", "map_locations"];
    for (const t of need) if (!Array.isArray(rows[t])) throw new Error("missing table " + t);
    const srcByObj = new Map();
    for (const r of rows.objective_sources) {
      if (!srcByObj.has(r.objective_id)) srcByObj.set(r.objective_id, []);
      srcByObj.get(r.objective_id).push(r.note ? { source_id: r.source_id, note: r.note } : r.source_id);
    }
    const detail = new Map();
    for (const t of DETAIL) for (const r of rows[t] || []) detail.set(r.objective_id, Object.assign({ table: t }, strip(r, ["objective_id", "requires_online"].filter((k) => k !== "requires_online" || r[k] === false))));
    const objectives = rows.objectives.map((o) => {
      const x = Object.assign({}, o, { sources: srcByObj.get(o.id) || [] });
      delete x.created_at; delete x.updated_at;
      if (detail.has(o.id)) x.detail = detail.get(o.id);
      return x;
    });
    return {
      generated_from: staticSeed.generated_from,
      sources: rows.sources.map((r) => { const c = Object.assign({}, r); delete c.reuse_terms; delete c.last_checked; return c; }),
      categories: rows.completion_categories.map((r) => { const c = Object.assign({}, r); for (const k of ["required", "total_known"]) if (k in c) c[k] = num(c[k]); return c; }),
      objectives,
      objective_categories: rows.objective_categories,
      map_locations: rows.map_locations.map((r) => { const m = Object.assign({}, r); for (const k of ["x", "y"]) if (k in m) m[k] = num(m[k]); return m; }),
      baseline_category_progress: staticSeed.baseline_category_progress,
      baseline_objective_progress: staticSeed.baseline_objective_progress,
      baseline_conflicts: staticSeed.baseline_conflicts
    };
  }
  const api = { buildSeed, DETAIL };
  if (typeof module !== "undefined" && module.exports) module.exports = api; else root.DBShape = api;
})(typeof self !== "undefined" ? self : globalThis);
