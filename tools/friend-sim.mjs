// The "second phone": plays a friend of the BusView app against the relay (local or live), with the same
// crypto as the app (ECDH P-256, HKDF-SHA256 salt "a|b" info "busview-friend-v1", AES-256-GCM "iv:ct" base64url).
// Usage:
//   node tools/friend-sim.mjs <base> code   <name>           → registers, prints the 6-digit code
//   node tools/friend-sim.mjs <base> accept                    → accepts the pending request, derives the key
//   node tools/friend-sim.mjs <base> share  <lat> <lon>        → uploads an encrypted location for the friend
//   node tools/friend-sim.mjs <base> watch                     → fetches and decrypts the friend's location
//   node tools/friend-sim.mjs <base> remove                     → removes the friendship
import crypto from 'node:crypto';
import fs from 'node:fs';
const [base, cmd, ...args] = process.argv.slice(2);
const stateFile = process.env.HOME + '/.busview-sim.json';
const state = fs.existsSync(stateFile) ? JSON.parse(fs.readFileSync(stateFile, 'utf8')) : {};
const b64 = (b) => Buffer.from(b).toString('base64url');
const unb64 = (s) => Buffer.from(s, 'base64url');
const call = async (method, path, body) => {
  const r = await fetch(base + path, { method, headers: { 'content-type': 'application/json', authorization: 'Bearer ' + state.token }, body: body ? JSON.stringify(body) : undefined });
  let json = null; try { json = await r.json(); } catch {}
  if (!r.ok) { console.error('HTTP', r.status, JSON.stringify(json)); process.exit(1); }
  return json;
};
if (cmd === 'code') {
  state.token = crypto.randomBytes(32).toString('base64url');
  state.id = crypto.randomBytes(16).toString('hex');
  state.name = args[0] || 'Sim Friend';
  await call('POST', '/f/register', { userId: state.id, name: state.name });
  const c = await call('POST', '/f/code');
  fs.writeFileSync(stateFile, JSON.stringify(state));
  console.log(JSON.stringify({ code: c.code, expiresAt: c.expiresAt }));
} else if (cmd === 'accept') {
  const pending = await call('GET', '/f/pending');
  if (!pending.length) { console.log('no pending request'); process.exit(2); }
  const req = pending[0];
  const kp = crypto.generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
  const other = crypto.createPublicKey({ key: unb64(req.ephPub), format: 'der', type: 'spki' });
  const secret = crypto.diffieHellman({ privateKey: kp.privateKey, publicKey: other });
  const [a, b] = [state.id, req.fromUserId].sort();
  const key = Buffer.from(crypto.hkdfSync('sha256', secret, Buffer.from(a + '|' + b), Buffer.from('busview-friend-v1'), 32));
  await call('POST', '/f/accept', { id: req.id, ephPub: b64(kp.publicKey.export({ type: 'spki', format: 'der' })) });
  state.friend = { id: req.fromUserId, name: req.fromName, key: key.toString('base64url') };
  fs.writeFileSync(stateFile, JSON.stringify(state));
  console.log(JSON.stringify({ paired: req.fromName }));
} else if (cmd === 'share') {
  const [lat, lon] = [Number(args[0]), Number(args[1])];
  const payload = Buffer.from(JSON.stringify({ lat, lon, acc: 8, t: Date.now() }), 'utf8');
  const iv = crypto.randomBytes(12);
  const c = crypto.createCipheriv('aes-256-gcm', unb64(state.friend.key), iv);
  const ct = Buffer.concat([c.update(payload), c.final(), c.getAuthTag()]);
  const r = await call('POST', '/f/loc', { items: [{ friendId: state.friend.id, iv: b64(iv), ct: b64(ct), t: Date.now() }] });
  console.log(JSON.stringify(r));
} else if (cmd === 'watch') {
  const rows = await call('GET', '/f/loc');
  const out = [];
  for (const r of rows) {
    if (r.friendId !== state.friend.id) continue;
    const buf = unb64(r.ct), tag = buf.subarray(buf.length - 16), body = buf.subarray(0, buf.length - 16);   // Java appends the GCM tag
    const d = crypto.createDecipheriv('aes-256-gcm', unb64(state.friend.key), unb64(r.iv));
    d.setAuthTag(tag);
    const pt = Buffer.concat([d.update(body), d.final()]).toString('utf8');
    out.push({ friend: state.friend.name, t: r.t, payload: JSON.parse(pt), ageSec: Math.round((Date.now() - r.t) / 1000) });
  }
  console.log(JSON.stringify(out, null, 1));
} else if (cmd === 'remove') {
  await call('POST', '/f/remove', { userId: state.friend.id });
  delete state.friend; fs.writeFileSync(stateFile, JSON.stringify(state));
  console.log('removed');
} else { console.error('commands: code <name> | accept | share <lat> <lon> | watch | remove'); process.exit(1); }
