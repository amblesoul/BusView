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

export const json = (o, status, headers) => new Response(JSON.stringify(o), {
  status,
  headers: { ...headers, "Content-Type": "application/json", ...(o && o.retryAfter ? { "Retry-After": String(o.retryAfter) } : {}) },   // 429s tell the app when to come back
});
const stripCtl = (v) => String(v || "").replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/g, "");
const clean = (v) => stripCtl(v).replace(/@/g, "(at)").replace(/```/g, "'''").trim();
const cell = (v, n) => stripCtl(v).replace(/\|/g, "/").replace(/\n/g, " ").slice(0, n);

const LIMITS = { writesPerDay: 20000, codesPerHour: 10, pairPerMinute: 20, crashNewPerHour: 3 };
export function createApp({ store, github, now = () => Date.now(), limits = {} }) {
  const L = { ...LIMITS, ...limits };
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
      if (!(await store.bump("crash-new", L.crashNewPerHour, 3600000, t))) return json({ error: "Crash report quota reached; the app will retry later", retryAfter: 3600 }, 429, {});
      const issue = await github.openIssue(title, `**Type:** Crash\n\n\`\`\`text\n${text}\n\`\`\`\n\n---\n| | |\n|---|---|\n${info}`, [meta[1]]);
      return json({ ok: true, number: issue.number, url: issue.url }, 201, {});
    }

    const title = `[${meta[0]}] ${text.replace(/\s+/g, " ").slice(0, 80)}`;
    const issue = await github.openIssue(title, `**Type:** ${meta[0]}\n\n\`\`\`text\n${text}\n\`\`\`\n\n---\n| | |\n|---|---|\n${info}`, [meta[1]]);
    return json({ ok: true, number: issue.number, url: issue.url }, 201, {});
  }

  /** Friends protocol: every endpoint needs "Authorization: Bearer <token>"; see docs/superpowers/specs. */
  async function friends(req, env, url, ip) {
    const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "GET, POST, OPTIONS", "Access-Control-Allow-Headers": "Content-Type, Authorization" };
    if (req.method === "OPTIONS") return new Response(null, { status: 204, headers });
    const auth = req.headers.get("authorization") || "";
    const token = auth.startsWith("Bearer ") ? auth.slice(7) : "";
    const t = now();
    const path = url.pathname;
    if (token && token.length < 32) return json({ error: "Unauthorized" }, 401, headers);
    const registering = path === "/f/register" && req.method === "POST";   // the one call made before the token is known
    const me = token ? await store.getUser(token) : null;
    if (!me && !registering) return json({ error: "Unauthorized" }, 401, headers);
    const body = req.method === "POST" ? await readJson(req) : {};
    if (body === undefined) return json({ error: "Invalid JSON" }, 400, headers);

    if (path === "/f/whoami" && req.method === "GET") return json({ userId: me.userId, name: me.name, viewerSeen: await store.viewerSeenFor(me.userId) }, 200, headers);
    if (path === "/f/register" && req.method === "POST") {
      const uid = String(body.userId || ""), name = clean(body.name).slice(0, 40) || "BusView rider";
      if (!/^[0-9a-f]{32}$/.test(uid)) return json({ error: "userId must be 32 hex characters" }, 400, headers);
      if (!token) return json({ error: "Bearer token required" }, 401, headers);
      if (token.length < 32) return json({ error: "Token too short" }, 401, headers);
      const owner = await store.userById(uid);
      if (owner && owner.token !== token) return json({ error: "This user is already registered on another phone" }, 409, headers);   // first registration wins: no takeovers
      if (me && me.userId !== uid) return json({ error: "This token belongs to another user" }, 409, headers);
      await store.upsertUser({ userId: uid, token, name, pubkey: String(body.pubkey || "").slice(0, 200) });
      return json({ ok: true, userId: uid }, 200, headers);
    }
    if (path === "/f/code" && req.method === "POST") {
      if (!(await store.bump("code:" + me.userId, L.codesPerHour, 3600000, t))) return json({ error: "Too many codes; try later", retryAfter: 600 }, 429, headers);
      const code = String(100000 + Math.floor(Math.random() * 900000));
      await store.createCode(me.userId, code, t + 10 * 60 * 1000);
      return json({ code, expiresAt: t + 10 * 60 * 1000 }, 200, headers);
    }
    if (path === "/f/request" && req.method === "POST") {
      if (!(await store.bump("pair:" + ip, L.pairPerMinute, 60000, t))) return json({ error: "Too many pairing attempts", retryAfter: 60 }, 429, headers);
      const got = await store.takeCode(String(body.code || "").trim(), t);
      if (!got || got.unknown) return json({ error: "Unknown code" }, 410, headers);
      if (got.expired) return json({ error: "Code expired — ask for a new one" }, 410, headers);
      if (got.userId === me.userId) return json({ error: "That is your own code" }, 400, headers);
      if (await store.hasFriend(me.userId, got.userId)) return json({ error: "Already friends" }, 409, headers);
      if (String(body.ephPub || "").length < 20) return json({ error: "ephPub required" }, 400, headers);
      const id = await store.createRequest({ fromUserId: me.userId, fromName: me.name, ephPub: String(body.ephPub).slice(0, 300), toUserId: got.userId });
      return json({ ok: true, id }, 201, headers);
    }
    if (path === "/f/pending" && req.method === "GET") return json(await store.pendingFor(me.userId), 200, headers);
    if (path === "/f/accept" && req.method === "POST") {
      const r = await store.getRequest(Number(body.id));
      if (!r || r.toUserId !== me.userId || r.status !== "pending") return json({ error: "No such request" }, 404, headers);
      if (String(body.ephPub || "").length < 20) return json({ error: "ephPub required" }, 400, headers);
      if (!(await store.hasFriend(me.userId, r.fromUserId))) await store.addFriendBoth({ userId: me.userId, name: me.name, pub: String(body.ephPub).slice(0, 300) }, { userId: r.fromUserId, name: r.fromName, pub: r.ephPub });
      await store.setRequestStatus(r.id, "accepted", String(body.ephPub).slice(0, 300));
      return json({ ok: true }, 200, headers);
    }
    if (path === "/f/decline" && req.method === "POST") {
      const r = await store.getRequest(Number(body.id));
      if (!r || r.toUserId !== me.userId || r.status !== "pending") return json({ error: "No such request" }, 404, headers);
      await store.setRequestStatus(r.id, "declined", "");
      return json({ ok: true }, 200, headers);
    }
    if (path === "/f/requests" && req.method === "GET") {
      const out = await store.outcomesFor(me.userId);
      for (const r of out) r.toName = await store.nameOf(r.toUserId);
      return json(out, 200, headers);
    }
    if (path === "/f/friends" && req.method === "GET") {
      const list = await store.friendsOf(me.userId);
      return json(list.map((f) => ({ userId: f.userId, name: f.name })), 200, headers);   // public keys are not needed by the client
    }
    if (path === "/f/remove" && req.method === "POST") {
      const fid = String(body.userId || "");
      if (!/^[0-9a-f]{32}$/.test(fid)) return json({ error: "userId required" }, 400, headers);
      await store.removeFriendBoth(me.userId, fid);
      return json({ ok: true }, 200, headers);
    }
    if (path === "/f/loc" && req.method === "POST") {
      const items = Array.isArray(body.items) ? body.items.slice(0, 20) : [];
      if (items.length === 0) return json({ error: "items required" }, 400, headers);
      const valid = items.filter((i) => i && /^[0-9a-f]{32}$/.test(String(i.friendId)) && typeof i.ct === "string" && i.ct.length > 0 && i.ct.length < 4000 && typeof i.iv === "string" && Number.isFinite(Number(i.t)));
      if (valid.length === 0) return json({ error: "no valid items" }, 400, headers);
      for (let i = 0; i < valid.length; i++) if (!(await store.bump("writes:" + me.userId, L.writesPerDay, 86400000, t))) return json({ error: "Daily location quota reached; retry later", retryAfter: 3600 }, 429, headers);
      const stored = await store.putLocations(me.userId, valid, t + 24 * 3600 * 1000);
      return json({ ok: true, stored }, 200, headers);
    }
    if (path === "/f/loc" && req.method === "GET") {
      const rows = await store.locationsFor(me.userId);
      for (const r of rows) await store.markSeen(r.friendId, me.userId, t);
      return json(rows, 200, headers);
    }
    return json({ error: "Not found" }, 404, headers);
  }

  async function readJson(req) {
    const text = await req.text();
    if (text.trim() === "") return {};                 // POST without a body (e.g. /f/code)
    try { return JSON.parse(text); } catch { return undefined; }
  }

  return {
    async scheduled(event, env, ctx) { await store.cleanupExpired(now()); },
    async fetch(req, env) {
      const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "POST, GET, OPTIONS", "Access-Control-Allow-Headers": "Content-Type, Authorization" };
      if (req.method === "OPTIONS") return new Response(null, { status: 204, headers });
      const url = new URL(req.url);
      if (url.pathname.startsWith("/f/")) return await friends(req, env, url, req.headers.get("CF-Connecting-IP") || "unknown");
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
    const store = env.DB ? d1Store(env.DB) : memoryStore();   // DB is the D1 binding (Friends); falls back in tests
    return createApp({ store, github: githubClient(env) }).fetch(req, env, ctx);
  },
  async scheduled(event, env, ctx) {
    if (env.DB) await d1Store(env.DB).cleanupExpired(Date.now());
  },
};
import { memoryStore, d1Store } from "./store.mjs";
