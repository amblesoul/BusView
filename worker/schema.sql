-- BusView relay (Cloudflare D1, free plan). Locations are ciphertext only (iv/ct per friendship).
CREATE TABLE IF NOT EXISTS users(token TEXT PRIMARY KEY, user_id TEXT NOT NULL, name TEXT NOT NULL, pubkey TEXT, created_at INTEGER NOT NULL);
CREATE INDEX IF NOT EXISTS users_user ON users(user_id);
CREATE TABLE IF NOT EXISTS codes(code TEXT PRIMARY KEY, user_id TEXT NOT NULL, expires_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS requests(id INTEGER PRIMARY KEY AUTOINCREMENT, from_user TEXT NOT NULL, from_name TEXT NOT NULL, eph_pub TEXT NOT NULL, to_user TEXT NOT NULL, status TEXT NOT NULL, to_pub TEXT, created_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS friends(user_id TEXT NOT NULL, friend_id TEXT NOT NULL, friend_name TEXT NOT NULL, friend_pub TEXT, PRIMARY KEY(user_id, friend_id));
CREATE TABLE IF NOT EXISTS locations(user_id TEXT NOT NULL, friend_id TEXT NOT NULL, iv TEXT NOT NULL, ct TEXT NOT NULL, t INTEGER NOT NULL, expires_at INTEGER NOT NULL, PRIMARY KEY(user_id, friend_id));
CREATE TABLE IF NOT EXISTS viewer_seen(owner_id TEXT NOT NULL, viewer_id TEXT NOT NULL, t INTEGER NOT NULL, PRIMARY KEY(owner_id, viewer_id));
CREATE TABLE IF NOT EXISTS counters(key TEXT PRIMARY KEY, n INTEGER NOT NULL);
