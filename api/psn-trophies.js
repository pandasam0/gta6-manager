// Vercel serverless function: optional PSN trophy sync. Server-side only: NPSSO lives in the Vercel env var NPSSO, never in the browser, repo or logs.
// Auth: caller must send header x-sync-key equal to env SYNC_KEY. Read-only against PSN (trophy list). Nothing is persisted here.
const crypto = require("node:crypto");
const psn = require("psn-api");

const TITLE_RE = /grand theft auto\s*(vi|6)\b/i;
const same = (a, b) => { const x = Buffer.from(String(a || "")); const y = Buffer.from(String(b || "")); return x.length === y.length && x.length > 0 && crypto.timingSafeEqual(x, y); };

module.exports = async (req, res) => {
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "GET" && req.method !== "POST") return res.status(405).json({ error: "method" });
  if (!process.env.SYNC_KEY || !process.env.NPSSO) return res.status(503).json({ error: "not_configured" });
  if (!same(req.headers["x-sync-key"], process.env.SYNC_KEY)) return res.status(401).json({ error: "unauthorized" });
  try {
    const code = await psn.exchangeNpssoForAccessCode(process.env.NPSSO);
    const auth = await psn.exchangeAccessCodeForAuthTokens(code);
    const authz = { accessToken: auth.accessToken };
    let offset = 0, title = null;
    while (!title && offset < 1000) {
      const page = await psn.getUserTitles(authz, "me", { limit: 100, offset });
      title = page.trophyTitles.find((t) => TITLE_RE.test(t.trophyTitleName)) || null;
      if (!page.nextOffset) break;
      offset = page.nextOffset;
    }
    if (!title) return res.status(200).json({ found: false, trophies: [] });
    const opts = { npServiceName: title.npServiceName };
    const [defs, earned] = await Promise.all([
      psn.getTitleTrophies(authz, title.npCommunicationId, "all", opts),
      psn.getUserTrophiesEarnedForTitle(authz, "me", title.npCommunicationId, "all", opts)
    ]);
    const e = new Map(earned.trophies.map((t) => [t.trophyId, t]));
    const trophies = defs.trophies.map((d) => ({ id: d.trophyId, name: d.trophyName, type: d.trophyType, hidden: !!d.trophyHidden, earned: !!(e.get(d.trophyId) || {}).earned, earnedAt: (e.get(d.trophyId) || {}).earnedDateTime || null }));
    return res.status(200).json({ found: true, title: title.trophyTitleName, progress: title.progress, trophies });
  } catch (err) {
    // Never include tokens or raw upstream bodies.
    return res.status(502).json({ error: "psn_failed", hint: /npsso|401|expired|invalid/i.test(String(err && err.message)) ? "npsso_expired" : "upstream" });
  }
};
