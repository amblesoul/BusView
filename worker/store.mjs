/**
 * Storage for the Worker.
 *   memoryStore()  — Maps; used by the Node tests and as the default until D1 is bound
 *   d1Store(db)    — the same interface on Cloudflare D1 (free plan), tables in schema.sql
 * Every method is async so the two are interchangeable. Coordinates are never stored here in plaintext —
 * only the per-friendship ciphertext (iv/ct) the phones produce.
 */
export function memoryStore() {
  const users = new Map(), codes = new Map(), requests = new Map(), friends = new Map(), locations = new Map(), seen = new Map(), counters = new Map();
  let nextId = 1;
  const fmap = (u) => { if (!friends.has(u)) friends.set(u, new Map()); return friends.get(u); };
  const lmap = (u) => { if (!locations.has(u)) locations.set(u, new Map()); return locations.get(u); };
  const byUserId = (id) => [...users.values()].find((u) => u.userId === id) || null;
  return {
    kind: 'memory',
    counters,
    dump() { return { users: [...users.values()], locations: [...locations].map(([u, m]) => [u, [...m]]) }; },
    async bump(key, limit, windowMs, now) {
      const k = key + ':' + Math.floor(now / windowMs);
      const n = (counters.get(k) || 0) + 1;
      counters.set(k, n);
      return n <= limit;
    },
    async getUser(token) { return users.get(token) || null; },
    async userById(userId) { return byUserId(userId); },
    async upsertUser(u) { users.set(u.token, { userId: u.userId, name: u.name, pubkey: u.pubkey }); },
    async createCode(userId, code, expiresAt) { codes.set(code, { userId, expiresAt }); },
    async takeCode(code, now) { const c = codes.get(code); if (!c) return { unknown: true }; codes.delete(code); return c.expiresAt < now ? { expired: true } : { userId: c.userId }; },
    async createRequest(r) { const id = nextId++; requests.set(id, { ...r, id, status: 'pending' }); return id; },
    async pendingFor(userId) { return [...requests.values()].filter((r) => r.toUserId === userId && r.status === 'pending'); },
    async getRequest(id) { return requests.get(id) || null; },
    async setRequestStatus(id, status, ephPub) { const r = requests.get(id); if (r) { r.status = status; r.toPub = ephPub; } },
    async outcomesFor(fromUserId) { return [...requests.values()].filter((r) => r.fromUserId === fromUserId && r.status !== 'pending').map((r) => ({ id: r.id, toUserId: r.toUserId, status: r.status, ephPub: r.toPub || '' })); },
    async nameOf(userId) { const u = byUserId(userId); return u ? u.name : ''; },
    async hasFriend(a, b) { return fmap(a).has(b); },
    async addFriendBoth(a, b) { fmap(a.userId).set(b.userId, { userId: b.userId, name: b.name, pub: b.pub }); fmap(b.userId).set(a.userId, { userId: a.userId, name: a.name, pub: a.pub }); },
    async friendsOf(userId) { return [...fmap(userId).values()]; },
    async removeFriendBoth(a, b) { fmap(a).delete(b); fmap(b).delete(a); lmap(a).delete(b); lmap(b).delete(a); },
    async putLocations(userId, items, expiresAt) {
      let stored = 0;
      for (const it of items) { if (!fmap(userId).has(it.friendId)) continue; lmap(userId).set(it.friendId, { iv: it.iv, ct: it.ct, t: it.t, expiresAt }); stored++; }
      return stored;
    },
    /** Locations shared WITH userId: rows other users stored with friend_id = userId. friendId in the result = the owner. */
    async locationsFor(userId) {
      const out = [];
      for (const [owner, m] of locations) { const l = m.get(userId); if (l && fmap(owner).has(userId)) out.push({ friendId: owner, iv: l.iv, ct: l.ct, t: l.t }); }
      return out;
    },
    async markSeen(ownerId, viewerId, t) { seen.set(ownerId + '|' + viewerId, t); },
    async viewerSeenFor(userId) { let m = 0; for (const [k, t] of seen) if (k.startsWith(userId + '|') && t > m) m = t; return m; },
    async cleanupExpired(now) {
      let n = 0;
      for (const m of locations.values()) for (const [fid, l] of m) if (l.expiresAt < now) { m.delete(fid); n++; }
      return n;
    },
  };
}

/** Same interface on D1. `db` is the env.DB binding. */
export function d1Store(db) {
  const run = (sql, ...args) => db.prepare(sql).bind(...args).run();
  const all = async (sql, ...args) => (await db.prepare(sql).bind(...args).all()).results || [];
  const first = async (sql, ...args) => (await db.prepare(sql).bind(...args).first()) || null;
  return {
    kind: 'd1',
    async bump(key, limit, windowMs, now) {
      const win = Math.floor(now / windowMs);
      await run('INSERT INTO counters(key, n) VALUES(?, 1) ON CONFLICT(key) DO UPDATE SET n = n + 1', key + ':' + win);
      const row = await first('SELECT n FROM counters WHERE key = ?', key + ':' + win);
      return (row ? row.n : 0) <= limit;
    },
    async getUser(token) { const u = await first('SELECT user_id, name, pubkey FROM users WHERE token = ?', token); return u ? { userId: u.user_id, name: u.name, pubkey: u.pubkey } : null; },
    async userById(userId) { const u = await first('SELECT user_id, name, pubkey, token FROM users WHERE user_id = ? LIMIT 1', userId); return u ? { userId: u.user_id, name: u.name, pubkey: u.pubkey, token: u.token } : null; },
    async upsertUser(u) { await run('INSERT INTO users(token, user_id, name, pubkey, created_at) VALUES(?, ?, ?, ?, ?) ON CONFLICT(token) DO UPDATE SET user_id = excluded.user_id, name = excluded.name, pubkey = excluded.pubkey', u.token, u.userId, u.name, u.pubkey || '', Date.now()); },
    async createCode(userId, code, expiresAt) { await run('INSERT INTO codes(code, user_id, expires_at) VALUES(?, ?, ?) ON CONFLICT(code) DO UPDATE SET user_id = excluded.user_id, expires_at = excluded.expires_at', code, userId, expiresAt); },
    async takeCode(code, now) {
      const c = await first('SELECT user_id, expires_at FROM codes WHERE code = ?', code);
      if (!c) return { unknown: true };
      await run('DELETE FROM codes WHERE code = ?', code);
      return c.expires_at < now ? { expired: true } : { userId: c.user_id };
    },
    async createRequest(r) { const res = await run('INSERT INTO requests(from_user, from_name, eph_pub, to_user, status, created_at) VALUES(?, ?, ?, ?, ?, ?)', r.fromUserId, r.fromName, r.ephPub, r.toUserId, 'pending', Date.now()); return res.meta && res.meta.last_row_id; },
    async pendingFor(userId) { return (await all('SELECT id, from_user, from_name, eph_pub FROM requests WHERE to_user = ? AND status = ?', userId, 'pending')).map((r) => ({ id: r.id, fromUserId: r.from_user, fromName: r.from_name, ephPub: r.eph_pub })); },
    async getRequest(id) { const r = await first('SELECT id, from_user, from_name, eph_pub, to_user, status, to_pub FROM requests WHERE id = ?', id); return r ? { id: r.id, fromUserId: r.from_user, fromName: r.from_name, ephPub: r.eph_pub, toUserId: r.to_user, status: r.status, toPub: r.to_pub } : null; },
    async setRequestStatus(id, status, ephPub) { await run('UPDATE requests SET status = ?, to_pub = ? WHERE id = ?', status, ephPub || '', id); },
    async outcomesFor(fromUserId) { return (await all('SELECT id, to_user, status, to_pub FROM requests WHERE from_user = ? AND status != ?', fromUserId, 'pending')).map((r) => ({ id: r.id, toUserId: r.to_user, status: r.status, ephPub: r.to_pub || '' })); },
    async nameOf(userId) { const u = await first('SELECT name FROM users WHERE user_id = ? LIMIT 1', userId); return u ? u.name : ''; },
    async hasFriend(a, b) { return !!(await first('SELECT 1 FROM friends WHERE user_id = ? AND friend_id = ?', a, b)); },
    async addFriendBoth(a, b) { await run('INSERT OR REPLACE INTO friends(user_id, friend_id, friend_name, friend_pub) VALUES(?, ?, ?, ?)', a.userId, b.userId, b.name, b.pub || ''); await run('INSERT OR REPLACE INTO friends(user_id, friend_id, friend_name, friend_pub) VALUES(?, ?, ?, ?)', b.userId, a.userId, a.name, a.pub || ''); },
    async friendsOf(userId) { return (await all('SELECT friend_id, friend_name FROM friends WHERE user_id = ?', userId)).map((r) => ({ userId: r.friend_id, name: r.friend_name })); },
    async removeFriendBoth(a, b) { await run('DELETE FROM friends WHERE (user_id = ? AND friend_id = ?) OR (user_id = ? AND friend_id = ?)', a, b, b, a); await run('DELETE FROM locations WHERE (user_id = ? AND friend_id = ?) OR (user_id = ? AND friend_id = ?)', a, b, b, a); },
    async putLocations(userId, items, expiresAt) { let stored = 0; for (const it of items) { if (!(await this.hasFriend(userId, it.friendId))) continue; await run('INSERT OR REPLACE INTO locations(user_id, friend_id, iv, ct, t, expires_at) VALUES(?, ?, ?, ?, ?, ?)', userId, it.friendId, it.iv, it.ct, it.t, expiresAt); stored++; } return stored; },
    async locationsFor(userId) { return (await all("SELECT l.user_id, l.iv, l.ct, l.t FROM locations l JOIN friends f ON f.user_id = l.user_id AND f.friend_id = l.friend_id WHERE l.friend_id = ?", userId)).map((r) => ({ friendId: r.user_id, iv: r.iv, ct: r.ct, t: r.t })); },
    async markSeen(ownerId, viewerId, t) { await run('INSERT OR REPLACE INTO viewer_seen(owner_id, viewer_id, t) VALUES(?, ?, ?)', ownerId, viewerId, t); },
    async viewerSeenFor(userId) { const r = await first('SELECT MAX(t) AS t FROM viewer_seen WHERE owner_id = ?', userId); return r && r.t ? r.t : 0; },
    async cleanupExpired(now) { const res = await run('DELETE FROM locations WHERE expires_at < ?', now); return res.meta ? res.meta.changes : 0; },
  };
}
