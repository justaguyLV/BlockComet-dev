// Visitor log of the public download page. A SQLite-backed Durable Object keeps one row per page view, so the free KV write quota
// (1000/day) is not touched. Rows older than 60 days are deleted. The panel API below hides IPs / device details unless the account may see them.
import { sha } from "./visits-util.js";

const KEEP_MS = 60 * 86400000, MAX_ROWS = 50000, DAY = 86400000;

export class VisitLog {
  constructor(state, env) {
    this.sql = state.storage.sql;
    this.sql.exec("CREATE TABLE IF NOT EXISTS v (id INTEGER PRIMARY KEY AUTOINCREMENT, t INTEGER NOT NULL, vid TEXT, ip TEXT, c TEXT, cy TEXT, asn TEXT, dv TEXT, os TEXT, br TEXT, ref TEXT, path TEXT, bot INTEGER NOT NULL DEFAULT 0)");
    this.sql.exec("CREATE INDEX IF NOT EXISTS v_t ON v(t)");
  }
  rows(q, ...a) { return this.sql.exec(q, ...a).toArray(); }
  async fetch(req) {
    const u = new URL(req.url);
    if (u.pathname === "/add" && req.method === "POST") {
      const r = await req.json();
      this.sql.exec("INSERT INTO v (t,vid,ip,c,cy,asn,dv,os,br,ref,path,bot) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)", r.t, r.vid, r.ip, r.c, r.cy, r.asn, r.dv, r.os, r.br, r.ref, r.path, r.bot ? 1 : 0);
      if (Math.random() < 0.02) {
        this.sql.exec("DELETE FROM v WHERE t < ?", Date.now() - KEEP_MS);
        this.sql.exec("DELETE FROM v WHERE id <= (SELECT MAX(id) FROM v) - ?", MAX_ROWS);
      }
      return new Response("ok");
    }
    if (u.pathname === "/list") {
      const limit = Math.min(200, Math.max(1, Number(u.searchParams.get("limit")) || 50)), before = Number(u.searchParams.get("before")) || 0, bots = u.searchParams.get("bots") === "1";
      const q = "SELECT * FROM v WHERE 1=1" + (bots ? "" : " AND bot=0") + (before ? " AND id < ?" : "") + " ORDER BY id DESC LIMIT ?";
      return Response.json(this.rows(q, ...(before ? [before, limit] : [limit])));
    }
    if (u.pathname === "/stats") {
      const now = Date.now();
      const agg = (since) => { const r = this.rows("SELECT COUNT(*) n, COUNT(DISTINCT vid) u FROM v WHERE bot=0 AND t > ?", since)[0]; return { n: r.n, u: r.u }; };
      const top = (col, since) => this.rows("SELECT " + col + " k, COUNT(*) n FROM v WHERE bot=0 AND t > ? AND " + col + " <> '' GROUP BY " + col + " ORDER BY n DESC LIMIT 5", since).map((r) => [r.k, r.n]);
      return Response.json({
        d1: agg(now - DAY), d7: agg(now - 7 * DAY), d30: agg(now - 30 * DAY),
        bots7: this.rows("SELECT COUNT(*) n FROM v WHERE bot=1 AND t > ?", now - 7 * DAY)[0].n,
        total: this.rows("SELECT COUNT(*) n FROM v")[0].n,
        days: this.rows("SELECT (t / 86400000) d, COUNT(*) n, COUNT(DISTINCT vid) u FROM v WHERE bot=0 AND t > ? GROUP BY d ORDER BY d", now - 14 * DAY).map((r) => ({ d: r.d, n: r.n, u: r.u })),
        countries: top("c", now - 7 * DAY), devices: top("dv", now - 7 * DAY), browsers: top("br", now - 7 * DAY), refs: top("ref", now - 7 * DAY),
      });
    }
    return new Response("not found", { status: 404 });
  }
}

// ---- what the Worker records for one page view ----
const BOT = /bot|crawl|spider|slurp|preview|facebookexternalhit|whatsapp|telegram|discord|slack|curl|wget|python|axios|go-http|headless|lighthouse|monitor|uptime|scanner/i;
function parseUA(ua) {
  let br = "", os = "", dv = "";
  if (/Edg\//.test(ua)) br = "Edge"; else if (/OPR\/|Opera/.test(ua)) br = "Opera"; else if (/SamsungBrowser/.test(ua)) br = "Samsung Internet"; else if (/Firefox\//.test(ua)) br = "Firefox"; else if (/Chrome\//.test(ua)) br = "Chrome"; else if (/Safari\//.test(ua)) br = "Safari";
  const m = /Android\s+([\d.]+);\s*([^;)]+?)(?:\s+Build\/|[;)])/.exec(ua);
  if (m) { os = "Android " + m[1]; dv = m[2].trim().slice(0, 40); if (dv.length < 2) dv = ""; } // Chrome hides the model as "K"
  else if (/iPhone|iPad/.test(ua)) { os = "iOS"; dv = /iPad/.test(ua) ? "iPad" : "iPhone"; }
  else if (/Windows NT/.test(ua)) os = "Windows"; else if (/Mac OS X/.test(ua)) os = "macOS"; else if (/Linux/.test(ua)) os = "Linux";
  return { br, os, dv };
}
export async function recordVisit(env, req, ip, path) {
  try {
    if (!env.VISITS) return;
    const ua = (req.headers.get("user-agent") || "").slice(0, 300), cf = req.cf || {};
    let ref = "";
    try { const r = new URL(req.headers.get("referer") || ""); if (r.host !== new URL(req.url).host) ref = r.hostname.replace(/^www\./, "").slice(0, 60); } catch (e) { /* no referrer */ }
    const p = parseUA(ua);
    const vid = ip ? (await sha("visit:" + ip + ":" + (env.ADMIN_PASSWORD || ""))).slice(0, 6) : "";
    const rec = { t: Date.now(), vid, ip: ip || "", c: String(cf.country || ""), cy: String(cf.city || "").slice(0, 40), asn: String(cf.asnOrganization || "").slice(0, 40), dv: p.dv, os: p.os, br: p.br, ref, path, bot: !ua || BOT.test(ua) };
    await env.VISITS.get(env.VISITS.idFromName("download")).fetch("https://visits/add", { method: "POST", body: JSON.stringify(rec) });
  } catch (e) { /* analytics must never break the page */ }
}

// ---- staff API ----
export async function visitsAdmin(p, env, url, can, no) {
  if (p !== "visits" && p !== "visits-stats") return null;
  if (!can("visits")) return no();
  if (!env.VISITS) return Response.json({ error: "غير متاح" }, { status: 503 });
  const stub = env.VISITS.get(env.VISITS.idFromName("download"));
  if (p === "visits-stats") {
    const d = await (await stub.fetch("https://visits/stats")).json();
    if (!can("devices")) { delete d.countries; delete d.devices; delete d.browsers; }
    return Response.json(d);
  }
  const qs = new URLSearchParams({ limit: url.searchParams.get("limit") || "50", before: url.searchParams.get("before") || "0", bots: url.searchParams.get("bots") === "1" ? "1" : "0" });
  const rows = await (await stub.fetch("https://visits/list?" + qs)).json();
  return Response.json({ visits: rows.map((r) => {
    const o = { id: r.id, t: r.t, vid: r.vid, bot: !!r.bot, ref: r.ref || "", path: r.path || "" };
    if (can("ips")) o.ip = r.ip || "";
    if (can("devices")) Object.assign(o, { c: r.c || "", cy: r.cy || "", asn: r.asn || "", dv: r.dv || "", os: r.os || "", br: r.br || "" });
    return o;
  }) });
}
