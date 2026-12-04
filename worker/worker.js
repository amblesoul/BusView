/**
 * BusView report worker (Cloudflare Workers, free plan).
 * Receives bug reports / suggestions from the app and files them as GitHub issues.
 * The GitHub token lives only here (wrangler secret put GITHUB_TOKEN) — never inside the APK.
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

export default {
  async fetch(req, env) {
    const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "POST, OPTIONS", "Access-Control-Allow-Headers": "Content-Type" };
    if (req.method === "OPTIONS") return new Response(null, { status: 204, headers });
    const url = new URL(req.url);
    if (req.method !== "POST" || url.pathname !== "/report") return json({ error: "POST /report only" }, 404, headers);

    // simple rate limit per network: 5 reports per hour
    const ip = req.headers.get("CF-Connecting-IP") || "unknown";
    const now = Date.now();
    const recent = (hits.get(ip) || []).filter((t) => now - t < RATE_WINDOW);
    if (recent.length >= RATE_LIMIT) return json({ error: "Too many reports from this network — try again later." }, 429, headers);
    recent.push(now);
    hits.set(ip, recent);

    let body;
    try { body = await req.json(); } catch { return json({ error: "Invalid JSON" }, 400, headers); }
    const meta = TYPES[String(body.type || "")];
    if (!meta) return json({ error: "Unknown report type" }, 400, headers);
    const text = String(body.text || "").trim();
    if (text.length < 10 || text.length > 4000) return json({ error: "Description must be 10–4000 characters" }, 400, headers);
    if (!env.GITHUB_TOKEN || !env.GITHUB_REPO) return json({ error: "Server not configured" }, 500, headers);

    const title = `[${meta[0]}] ${text.replace(/\s+/g, " ").slice(0, 80)}`;
    const md = [
      `**Type:** ${meta[0]}`, "", text, "", "---", "| | |", "|---|---|",
      `| App | ${body.app || ""} |`, `| Android | ${body.android || ""} |`, `| Device | ${body.device || ""} |`,
      `| City | ${body.city || ""} |`, `| Routes on map | ${body.routes || ""} |`, `| Language | ${body.lang || ""} |`,
      `| Theme | ${body.theme || ""} |`, `| Contact | ${body.contact || "—"} |`, `| Reported | ${new Date().toISOString()} |`,
    ].join("\n");

    const r = await fetch(`https://api.github.com/repos/${env.GITHUB_REPO}/issues`, {
      method: "POST",
      headers: { Authorization: `Bearer ${env.GITHUB_TOKEN}`, Accept: "application/vnd.github+json", "User-Agent": "busview-report-worker" },
      body: JSON.stringify({ title, body: md, labels: [meta[1]] }),
    });
    if (!r.ok) {
      const detail = (await r.text()).slice(0, 200);
      return json({ error: "GitHub " + r.status, detail }, 502, headers);
    }
    const issue = await r.json();
    return json({ ok: true, number: issue.number, url: issue.html_url }, 201, headers);
  },
};
