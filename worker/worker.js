/**
 * BusView Worker (Cloudflare free plan).
 *   - POST /report        bug / error / feature / suggestion / crash reports from the app → GitHub issues
 *                         (crashes are de-duplicated by exception summary and rate-capped)
 *   - /f/*                Friends protocol (added in a later task) — see store.mjs for the D1 binding
 * The GitHub token lives only here (`wrangler secret put GITHUB_TOKEN` / the REST secrets API) — never in the APK.
 *
 * Structure: `createApp({ store, github, now })` is the whole handler with its dependencies injected, so it runs in
 * Node tests with an in-memory store and a fake GitHub; the default export wires the real D1 store and GitHub client.
 */
const TYPES = {
  bug: ["Bug", "bug"],
  error: ["Error", "bug"],
  feature: ["Feature request", "enhancement"],
  suggestion: ["Suggestion", "enhancement"],
  crash: ["Crash", "bug"],
};
const RATE_LIMIT = 5, RATE_WINDOW = 60 * 60 * 1000;
const CRASH_NEW_PER_HOUR = 3, CRASH_COMMENT_PER_HOUR = 1;

export const json = (o, status, headers) => new Response(JSON.stringify(o), { status, headers: { ...headers, "Content-Type": "application/json" } });
const stripCtl = (v) => String(v || "").replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/g, "");
const clean = (v) => stripCtl(v).replace(/@/g, "(at)").replace(/```/g, "'''").trim();
const cell = (v, n) => stripCtl(v).replace(/\|/g, "/").replace(/\n/g, " ").slice(0, n);

export function createApp({ store, github, now = () => Date.now() }) {
  const hits = new Map();          // per-IP sliding window for /report
  const crashComments = new Map(); // summary → last comment time

  async function report(body, ip) {
    const t = now();
    const recent = (hits.get(ip) || []).filter((x) => t - x < RATE_WINDOW);
    if (recent.length >= RATE_LIMIT) return json({ error: "Too many reports from this network — try again later.", retryAfter: 60 }, 429, {});
    recent.push(t);
    hits.set(ip, recent);

    const meta = TYPES[String(body.type || "")];
    if (!meta) return json({ error: "Unknown report type" }, 400, {});
    const text = clean(body.text);
    if (text.length < 10 || text.length > 20000) return json({ error: "Description must be 10–20000 characters" }, 400, {});
    const contact = cell(clean(body.contact), 120);
    const info = [
      `| App | ${cell(body.app, 30)} |`, `| Android | ${cell(body.android, 30)} |`, `| Device | ${cell(body.device, 60)} |`,
      `| City | ${cell(body.city, 40)} |`, `| Routes on map | ${String(body.routes || "").replace(/[^0-9A-Za-z ,./-]/g, "").slice(0, 60)} |`,
      `| Language | ${cell(body.lang, 10)} |`, `| Theme | ${cell(body.theme, 20)} |`, `| Contact | ${contact || "—"} |`, `| Reported | ${new Date(t).toISOString()} |`,
    ].join("\n");

    if (body.type === "crash") {
      const summary = String(body.summary || "").replace(/\s+/g, " ").trim().slice(0, 80);
      if (!summary) return json({ error: "Crash reports need a summary" }, 400, {});
      const title = `[Crash] ${summary}`;
      const open = await github.findOpenIssueByTitle(title);
      if (open) {
        const last = crashComments.get(title) || 0;
        if (t - last < 3600000 / CRASH_COMMENT_PER_HOUR) return json({ ok: true, deduped: true, number: open.number }, 200, {});
        await github.addComment(open.number, `+1 · app ${cell(body.app, 30) || "?"} · ${cell(body.device, 60) || "unknown device"} · ${cell(body.android, 30) || "?"}`);
        crashComments.set(title, t);
        return json({ ok: true, deduped: true, number: open.number }, 200, {});
      }
      if (!(await store.bump("crash-new", CRASH_NEW_PER_HOUR, 3600000, t))) return json({ error: "Crash report quota reached; the app will retry later", retryAfter: 3600 }, 429, {});
      const issue = await github.openIssue(title, `**Type:** Crash\n\n\`\`\`text\n${text}\n\`\`\`\n\n---\n| | |\n|---|---|\n${info}`, [meta[1]]);
      return json({ ok: true, number: issue.number, url: issue.url }, 201, {});
    }

    const title = `[${meta[0]}] ${text.replace(/\s+/g, " ").slice(0, 80)}`;
    const issue = await github.openIssue(title, `**Type:** ${meta[0]}\n\n\`\`\`text\n${text}\n\`\`\`\n\n---\n| | |\n|---|---|\n${info}`, [meta[1]]);
    return json({ ok: true, number: issue.number, url: issue.url }, 201, {});
  }

  return {
    async fetch(req, env) {
      const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "POST, GET, OPTIONS", "Access-Control-Allow-Headers": "Content-Type, Authorization" };
      if (req.method === "OPTIONS") return new Response(null, { status: 204, headers });
      const url = new URL(req.url);
      if (!url.pathname.startsWith("/report")) return json({ error: "Not found" }, 404, headers);
      if (req.method !== "POST") return json({ error: "POST /report only" }, 404, headers);
      if (!req.headers.get("content-type") || !req.headers.get("content-type").includes("application/json")) return json({ error: "Content-Type must be application/json" }, 415, headers);
      let body;
      try { body = await req.json(); } catch { return json({ error: "Invalid JSON" }, 400, headers); }
      if (!body || typeof body !== "object") return json({ error: "Invalid body" }, 400, headers);
      if (!env.GITHUB_TOKEN) return json({ error: "Server not configured" }, 500, headers);
      try {
        return await report(body, req.headers.get("CF-Connecting-IP") || "unknown");
      } catch (e) {
        return json({ error: "Could not reach GitHub" }, 502, headers);
      }
    },
  };
}

/** GitHub REST client for the issues the reports become. `fetchImpl` is injectable for tests. */
export function githubClient(env, fetchImpl = fetch) {
  const repo = env.GITHUB_REPO;
  const call = async (path, init = {}) => {
    const r = await fetchImpl(`https://api.github.com/repos/${repo}${path}`, {
      ...init,
      headers: { Authorization: `Bearer ${env.GITHUB_TOKEN}`, Accept: "application/vnd.github+json", "User-Agent": "busview-worker", "Content-Type": "application/json", ...(init.headers || {}) },
    });
    if (!r.ok) throw new Error("github " + r.status);
    return r.status === 204 ? null : r.json();
  };
  return {
    async findOpenIssueByTitle(title) {
      const q = encodeURIComponent(`repo:${repo} is:issue is:open in:title "${title.replace(/"/g, '\\"')}"`);
      const r = await fetchImpl(`https://api.github.com/search/issues?q=${q}&per_page=5`, { headers: { Authorization: `Bearer ${env.GITHUB_TOKEN}`, Accept: "application/vnd.github+json", "User-Agent": "busview-worker" } });
      if (!r.ok) return null;
      const items = (await r.json()).items || [];
      return items.find((i) => i.title === title) || null;
    },
    openIssue: (title, body, labels) => call("/issues", { method: "POST", body: JSON.stringify({ title, body, labels }) }),
    addComment: (number, body) => call(`/issues/${number}/comments`, { method: "POST", body: JSON.stringify({ body }) }),
  };
}

export default {
  async fetch(req, env, ctx) {
    const { memoryStore } = await import("./store.mjs");   // replaced by the D1 store in the Friends task
    return createApp({ store: memoryStore(), github: githubClient(env) }).fetch(req, env, ctx);
  },
};
