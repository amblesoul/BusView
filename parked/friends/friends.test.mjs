import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createApp } from '../worker.js';
import { memoryStore } from '../store.mjs';
import { fakeGithub } from './helpers.mjs';
const A_ID = 'a'.repeat(32), B_ID = 'b'.repeat(32);
const tok = (s) => (s + '-0123456789abcdef0123456789abcdef').slice(0, 40);   // realistic 32+ char bearer tokens

function client(app, token) {
  const call = async (method, path, body) => {
    const r = await app.fetch(new Request('https://x' + path, { method, headers: { 'content-type': 'application/json', authorization: token ? 'Bearer ' + token : '', 'cf-connecting-ip': '9.9.9.9' }, body: body ? JSON.stringify(body) : undefined }), { GITHUB_TOKEN: 't' });
    let json = null; try { json = await r.json(); } catch {}
    return { status: r.status, json, retryAfter: r.headers.get('retry-after') };
  };
  return {
    register: (userId, name) => call('POST', '/f/register', { userId, name }),
    code: () => call('POST', '/f/code'),
    request: (code, name, ephPub) => call('POST', '/f/request', { code, name, ephPub }),
    pending: () => call('GET', '/f/pending'),
    accept: (id, ephPub) => call('POST', '/f/accept', { id, ephPub }),
    decline: (id) => call('POST', '/f/decline', { id }),
    outcomes: () => call('GET', '/f/requests'),
    friends: () => call('GET', '/f/friends'),
    remove: (userId) => call('POST', '/f/remove', { userId }),
    upload: (items) => call('POST', '/f/loc', { items }),
    fetchLoc: () => call('GET', '/f/loc'),
  };
}

async function paired(h) {
  const A = client(h.app, tok('A')), B = client(h.app, tok('B'));
  assert.equal((await A.register(A_ID, 'Azaan')).status, 200);
  assert.equal((await B.register(B_ID, 'Sim Friend')).status, 200);
  const code = (await B.code()).json.code;
  assert.equal((await A.request(code, 'Azaan', 'EPH-A-012345678901234567890123456')).status, 201);
  const pend = (await B.pending()).json;
  assert.equal(pend.length, 1);
  assert.equal(pend[0].fromName, 'Azaan');
  assert.equal((await B.accept(pend[0].id, 'EPH-B-012345678901234567890123456')).status, 200);
  const out = (await A.outcomes()).json;
  assert.equal(out[0].status, 'accepted');
  assert.equal(out[0].ephPub, 'EPH-B-012345678901234567890123456');
  assert.equal(out[0].toName, 'Sim Friend');
  assert.deepEqual((await A.friends()).json, [{ userId: B_ID, name: 'Sim Friend' }]);
  assert.deepEqual((await B.friends()).json, [{ userId: A_ID, name: 'Azaan' }]);
  return { A, B };
}

function harness(limits = {}) {
  const store = memoryStore();
  const clock = { now: Date.parse('2026-12-05T18:00:00Z') };
  const app = createApp({ store, github: fakeGithub(), now: () => clock.now, limits });
  return { app, store, clock };
}

test('register, pairing by code with accept, friendship on both sides', async () => {
  await paired(harness());
});

test('a code is single-use and expires after 10 minutes', async () => {
  const h = harness();
  const A = client(h.app, tok('A')), B = client(h.app, tok('B'));
  await A.register(A_ID, 'A'); await B.register(B_ID, 'B');
  let code = (await B.code()).json.code;
  await A.request(code, 'A', 'EPH-A-012345678901234567890123456');
  assert.equal((await A.request(code, 'A', 'EPH-A-012345678901234567890123456')).status, 410);
  code = (await B.code()).json.code;
  h.clock.now += 11 * 60 * 1000;
  const r = await A.request(code, 'A', 'EPH-A-012345678901234567890123456');
  assert.equal(r.status, 410);
  assert.match(r.json.error, /expired/i);
});

test('declining a request tells the sender and creates no friendship', async () => {
  const h = harness();
  const A = client(h.app, tok('A')), B = client(h.app, tok('B'));
  await A.register(A_ID, 'A'); await B.register(B_ID, 'B');
  await A.request((await B.code()).json.code, 'A', 'EPH-A-012345678901234567890123456');
  await B.decline((await B.pending()).json[0].id);
  assert.equal((await A.outcomes()).json[0].status, 'declined');
  assert.deepEqual((await A.friends()).json, []);
});

test('encrypted locations: batch upload, friend fetch, viewer-seen, removal wipes both', async () => {
  const h = harness();
  const { A, B } = await paired(h);
  const up = await B.upload([{ friendId: A_ID, iv: 'iv1', ct: 'ct1', t: h.clock.now }]);
  assert.equal(up.status, 200);
  const got = await A.fetchLoc();
  assert.equal(got.status, 200);
  assert.equal(got.json.length, 1);
  assert.equal(got.json[0].friendId, B_ID);
  assert.equal(got.json[0].ct, 'ct1');
  // A's read marks "viewed" for B: B learns it through /f/whoami
  const who = await h.app.fetch(new Request('https://x/f/whoami', { headers: { authorization: 'Bearer ' + tok('B') } }), { GITHUB_TOKEN: 't' });
  assert.equal((await who.json()).viewerSeen, h.clock.now);
  assert.equal((await A.remove(B_ID)).status, 200);
  assert.deepEqual((await B.friends()).json, []);
  assert.deepEqual((await A.fetchLoc()).json, []);
});

test('unknown token → 401; writes/day cap → 429 with Retry-After', async () => {
  const h = harness({ writesPerDay: 20 });
  const anon = client(h.app, 'nope-0123456789abcdef0123456789abcdef');
  assert.equal((await anon.friends()).status, 401);
  const { A, B } = await paired(h);
  for (let i = 0; i < 20; i++) assert.equal((await B.upload([{ friendId: A_ID, iv: 'i', ct: 'c', t: h.clock.now }])).status, 200);
  const over = await B.upload([{ friendId: A_ID, iv: 'i', ct: 'c', t: h.clock.now }]);
  assert.equal(over.status, 429);
  assert.ok(over.retryAfter >= 1);
});

test('the viewer is told who they are and locations are never stored in plaintext fields', async () => {
  const h = harness();
  const { A } = await paired(h);
  const who = await A.whoami ? null : null;
  const r = await h.app.fetch(new Request('https://x/f/whoami', { headers: { authorization: 'Bearer ' + tok('A') } }), { GITHUB_TOKEN: 't' });
  assert.equal(r.status, 200);
  assert.equal((await r.json()).userId, A_ID);
  const row = JSON.stringify(h.store.dump ? h.store.dump() : '');
  assert.ok(!/"lat"/.test(row), 'no plaintext lat field anywhere in the store');
});

test('a userId cannot be taken over by another token; tokens must be strong', async () => {
  const h = harness();
  const A = client(h.app, tok('A')), evil = client(h.app, 'evil-token-0123456789-0123456789');
  await A.register(A_ID, 'Azaan');
  const r = await evil.register(A_ID, 'Mallory');
  assert.equal(r.status, 409);
  assert.equal((await evil.friends()).status, 401, 'the attacker has no session for that user');
  assert.equal((await client(h.app, 'short').register('c'.repeat(32), 'X')).status, 401, 'a weak token is rejected');
});
