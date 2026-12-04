/**
 * BusView report worker (Cloudflare Workers, free plan).
 * Receives bug reports / suggestions from the app and files them as GitHub issues in the PUBLIC repo
 * (amblesoul/BusView). The GitHub token lives only here (`wrangler secret put GITHUB_TOKEN`) — never in
 * the APK, the repo, or any log.
 *
 * Hardening: POST + JSON only, strict type whitelist, length limits, per-network rate limit, control
 * characters stripped, "@" neutralised (no mention spam), user text rendered inside a fenced block
 * (no markdown / image / link injection), table cells clamped and pipe-escaped, fixed label set.
 */
const TYPES = {
  bug: ["Bug", "bug"],
  error: ["Error", "bug"],
  feature: ["Feature request", "enhancement"],
  suggestion: ["Suggestion", "enhancement"],
};
const RATE_LIMIT = 5, RATE_WINDOW = 60 * 60 * 1000;
const hits = new Map();

const json = (o, status, headers) => new Response(JSON.stringify(o), { status, headers: { ...headers, "Content-Type": "application/json" } });
const stripCtl = (v) => String(v || "").replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/g, "");
const clean = (v) => stripCtl(v).replace(/@/g, "(at)").replace(/```/g, "'''").trim();
const cell = (v, n) => stripCtl(v).replace(/\|/g, "/").replace(/\n/g, " ").slice(0, n);

export default {
  async fetch(req, env) {
    const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "POST, OPTIONS", "Access-Control-Allow-Headers": "Content-Type" };
    if (req.method === "OPTIONS") return new Response(null, { status: 204, headers });
    const url = new URL(req.url);
    if (req.method !== "POST" || url.pathname !== "/report") return json({ error: "POST /report only" }, 404, headers);
    if (!req.headers.get("content-type") || !req.headers.get("content-type").includes("application/json")) {
      return json({ error: "Content-Type must be application/json" }, 415, headers);
    }

    // rate limit per network: 5 reports per hour
    const ip = req.headers.get("CF-Connecting-IP") || "unknown";
    const now = Date.now();
    const recent = (hits.get(ip) || []).filter((t) => now - t < RATE_WINDOW);
    if (recent.length >= RATE_LIMIT) return json({ error: "Too many reports from this network — try again later." }, 429, headers);
    recent.push(now);
    hits.set(ip, recent);

    let body;
    try { body = await req.json(); } catch { return json({ error: "Invalid JSON" }, 400, headers); }
    if (!body || typeof body !== "object") return json({ error: "Invalid body" }, 400, headers);
    const meta = TYPES[String(body.type || "")];
    if (!meta) return json({ error: "Unknown report type" }, 400, headers);
    const text = clean(body.text);
    if (text.length < 10 || text.length > 4000) return json({ error: "Description must be 10–4000 characters" }, 400, headers);
    const contact = cell(clean(body.contact), 120);
    if (!env.GITHUB_TOKEN || !env.GITHUB_REPO) return json({ error: "Server not configured" }, 500, headers);

    const title = `[${meta[0]}] ${text.replace(/\s+/g, " ").slice(0, 80)}`;
    const md = [
      `**Type:** ${meta[0]}`, "", "```text", text, "```", "", "---", "| | |", "|---|---|",
      `| App | ${cell(body.app, 30)} |`,
      `| Android | ${cell(body.android, 30)} |`,
      `| Device | ${cell(body.device, 60)} |`,
      `| City | ${cell(body.city, 40)} |`,
      `| Routes on map | ${String(body.routes || "").replace(/[^0-9A-Za-z ,./-]/g, "").slice(0, 60)} |`,
      `| Language | ${cell(body.lang, 10)} |`,
      `| Theme | ${cell(body.theme, 20)} |`,
      `| Contact | ${contact || "—"} |`,
      `| Reported | ${new Date().toISOString()} |`,
    ].join("\n");

    try {
      const r = await fetch(`https://api.github.com/repos/${env.GITHUB_REPO}/issues`, {
        method: "POST",
        headers: { Authorization: `Bearer ${env.GITHUB_TOKEN}`, Accept: "application/vnd.github+json", "User-Agent": "busview-report-worker" },
        body: JSON.stringify({ title, body: md, labels: [meta[1]] }),
      });
      if (!r.ok) return json({ error: "Could not file the report", detail: "github " + r.status }, 502, headers);
      const issue = await r.json();
      return json({ ok: true, number: issue.number, url: issue.html_url }, 201, headers);
    } catch (e) {
      return json({ error: "Could not reach GitHub" }, 502, headers);
    }
  },
};
