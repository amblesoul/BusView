import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createApp } from '../worker.js';

function memoryStore() {
  const counters = new Map();
  return {
    counters,
    async bump(key, limit, windowMs, now) {
      const win = Math.floor(now / windowMs);
      const k = key + ':' + win;
      const n = (counters.get(k) || 0) + 1;
      counters.set(k, n);
      return n <= limit;
    },
  };
}

function fakeGithub() {
  const issues = [];   // {number, title, labels, body, state}
  const comments = [];
  let next = 1;
  return {
    issues, comments,
    async findOpenIssueByTitle(title) { return issues.find(i => i.state === 'open' && i.title === title) || null; },
    async openIssue(title, body, labels) { const n = next++; issues.push({ number: n, title, body, labels, state: 'open' }); return { number: n, url: 'https://github.com/x/y/issues/' + n }; },
    async addComment(number, body) { comments.push({ number, body }); },
  };
}

function harness({ now = Date.parse('2026-12-05T15:00:00Z') } = {}) {
  const store = memoryStore();
  const github = fakeGithub();
  const clock = { now };
  const app = createApp({ store, github, now: () => clock.now });
  const post = (body, ip = '1.1.1.1') => app.fetch(new Request('https://x/report', { method: 'POST', headers: { 'content-type': 'application/json', 'cf-connecting-ip': ip }, body: JSON.stringify(body) }), { GITHUB_TOKEN: 'test-token' });
  return { app, github, post, clock, store };
}

test('a crash report opens one labelled issue with the exception summary in the title', async () => {
  const h = harness();
  const r = await h.post({ type: 'crash', summary: 'NullPointerException: BusView test crash', text: 'java.lang.NullPointerException: BusView test crash\n at com.infobus.live.Main.onCreate(Main.java:1)', app: '0.10.3 (18)' });
  assert.equal(r.status, 201);
  const j = await r.json();
  assert.equal(j.ok, true);
  assert.equal(h.github.issues.length, 1);
  assert.equal(h.github.issues[0].title, '[Crash] NullPointerException: BusView test crash');
  assert.deepEqual(h.github.issues[0].labels, ['bug']);
  assert.match(h.github.issues[0].body, /at com\.infobus\.live\.Main\.onCreate\(Main\.java:1\)/);
  assert.match(h.github.issues[0].body, /0\.10\.3 \(18\)/);
});

test('the same crash again adds a +1 comment instead of a new issue', async () => {
  const h = harness();
  await h.post({ type: 'crash', summary: 'IllegalStateException: Boom', text: 'java.lang.IllegalStateException: Boom\n at com.infobus.live.X.y(X.java:12)', app: '0.10.3 (18)', device: 'Pixel 7' });
  h.clock.now += 2 * 60 * 1000;
  const r = await h.post({ type: 'crash', summary: 'IllegalStateException: Boom', text: 'java.lang.IllegalStateException: Boom\n at com.infobus.live.X.y(X.java:12)', app: '0.10.3 (18)', device: 'Galaxy S23' });
  assert.equal(r.status, 200);
  const j = await r.json();
  assert.equal(j.deduped, true);
  assert.equal(h.github.issues.length, 1);
  assert.equal(h.github.comments.length, 1);
  assert.match(h.github.comments[0].body, /\+1 · app 0\.10\.3 \(18\) · Galaxy S23/);
});

test('+1 comments for the same crash are throttled to one per hour', async () => {
  const h = harness();
  await h.post({ type: 'crash', summary: 'Error: E', text: 'java.lang.Error: stack trace line one\n at com.infobus.live.X.y(X.java:12)' });
  await h.post({ type: 'crash', summary: 'Error: E', text: 'java.lang.Error: stack trace line one\n at com.infobus.live.X.y(X.java:12)' });
  await h.post({ type: 'crash', summary: 'Error: E', text: 'java.lang.Error: stack trace line one\n at com.infobus.live.X.y(X.java:12)' });
  assert.equal(h.github.comments.length, 1);
  assert.equal(h.github.issues.length, 1);
});

test('at most three new crash issues per hour; the fourth is asked to retry', async () => {
  const h = harness();
  for (let i = 1; i <= 3; i++) assert.equal((await h.post({ type: 'crash', summary: 'Error: number ' + i, text: 'java.lang.Error: stack trace line one\n at com.infobus.live.X.y(X.java:12)' }, '10.0.0.' + i)).status, 201);
  const r = await h.post({ type: 'crash', summary: 'Error: number 4', text: 'java.lang.Error: stack trace line one\n at com.infobus.live.X.y(X.java:12)' }, '10.0.0.4');
  assert.equal(r.status, 429);
  assert.ok(Number((await r.json()).retryAfter) >= 1);
  h.clock.now += 61 * 60 * 1000;
  assert.equal((await h.post({ type: 'crash', summary: 'Error: number 4', text: 'java.lang.Error: stack trace line one\n at com.infobus.live.X.y(X.java:12)' }, '10.0.0.4')).status, 201);
});

test('ordinary bug reports and feature requests still open issues without dedupe', async () => {
  const h = harness();
  assert.equal((await h.post({ type: 'bug', text: 'The map does not load in the evening for me' })).status, 201);
  assert.equal((await h.post({ type: 'feature', text: 'Please add a dark purple theme option' })).status, 201);
  assert.equal(h.github.issues.length, 2);
  assert.deepEqual(h.github.issues[1].labels, ['enhancement']);
});

test('the per-IP report limit still applies (5 per hour)', async () => {
  const h = harness();
  for (let i = 0; i < 5; i++) assert.equal((await h.post({ type: 'bug', text: 'report number ' + i + ' with enough characters' })).status, 201);
  assert.equal((await h.post({ type: 'bug', text: 'the sixth report within the hour' })).status, 429);
});

test('everything else is rejected', async () => {
  const h = harness();
  assert.equal((await h.post({ type: 'crash', text: 'no summary' })).status, 400);
  assert.equal((await h.app.fetch(new Request('https://x/report', { method: 'GET' }), { GITHUB_TOKEN: 'test-token' })).status, 404);
  assert.equal((await h.post({ type: 'bug', text: 'short' })).status, 400);
});
