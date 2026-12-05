# Friends, crash reports, remote config, one-tap updates, 2048 animation — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship v0.10.3 (2048 slide animation, 🩺 fix, remote config, crash reports, one-tap updates) and v0.11.0 (Friends: share my live location with paired friends and see theirs on the map), on the free Cloudflare + GitHub plans, without regressions.

**Architecture:** Pure-Java logic (no `android.*` imports) in `app/src/com/infobus/live/logic/` is unit-tested on the device's JVM through `app/tests/run.sh`; the Cloudflare Worker is refactored to `createApp(store)` and tested in Node with an in-memory store; Android UI/service parts are verified by build + install + screenshots, and the full Friends protocol end-to-end with `tools/friend-sim.mjs` (a second phone, in Node).

**Tech Stack:** Java 8 (plain Android framework), Node 26 (`node:test`), Cloudflare Workers + D1 (REST API), GitHub releases/issues.

**Spec:** `docs/superpowers/specs/2026-12-05-friends-crash-updates-design.md`

## Global Constraints

- minSdk 21, targetSdk 35, no AndroidX, no new libraries; APK stays under 1.2 MB.
- Free plans only: Workers free (100k req/day), D1 free (100,000 rows written/day; indexed columns count double), GitHub free.
- Signing key stays `~/.android/debug.keystore` (alias `androiddebugkey`); back it up encrypted outside the repo; the build never mints a new one for a release.
- Live API host: `https://busview-report.amble-soul-1.workers.dev`; app derives `/f/*` base from `reportUrl` (strip `/report`), overridable by config `apiUrl`.
- Worker changes deploy before the app release that depends on them.
- No coordinate in plaintext ever leaves the phone; locations expire after 24 h; sharing is visible (ongoing notification) and stoppable at any time.
- Tests: JVM logic tests via `sh app/tests/run.sh <TestName>`; worker tests via `node worker/test/worker.test.mjs` (NODE_OPTIONS breaks `node --test` here).

## Review Focus

- Broadcast stopped by the user, then the app relaunched: sharing must **not** resume if the Friends-screen switch is off; if it was only paused from the notification, it resumes and the notification reappears. (Task 8 test: `FriendsStore.sharingEnabled` vs `pausedUntilNextLaunch`.)
- Pairing code entered after expiry or already used: the app must say "code expired, ask for a new one", never create a friendship. (Task 7 test: `used or expired code → 410`.)
- Friend removes me while I'm offline: on my next poll my app deletes the key locally and stops uploading ciphertext for them. (Task 8 test: `GET /f/friends` missing id → local removal.)
- Clock skew between phones: a location with a timestamp more than 10 min in the future or 24 h in the past is not shown as "now". (Task 6 test: `Crypto/Gcm` payload age check.)
- D1 daily quota exhausted mid-evening: the app gets `429` with `Retry-After`, backs off, and the Friends list keeps showing the cached last-seen rows instead of an error. (Task 7 test: `counters` → 429; Task 8: cached render.)

---

### Task 1: JVM test harness + 2048 move records + slide animation + 🩺

**Files:**
- Create: `app/tests/run.sh`, `app/tests/T.java`, `app/tests/G2048CoreTest.java`
- Create: `app/src/com/infobus/live/logic/G2048Core.java`
- Modify: `app/src/com/infobus/live/GamesB.java` (G2048 uses the core; animates `Move`s), `app/src/com/infobus/live/Dialogs.java` (🩺)

**Interfaces:**
- Produces: `G2048Core` — `int[][] board()`, `int score()`, `List<Move> slide(int dir)` (dir 0 up, 1 right, 2 down, 3 left), `void spawn()`, `boolean canMove()`, `void reset()`; `Move { int fr, fc, tr, tc, value, mergedValue; }` (mergedValue 0 = plain move, else the tile this one merged into), `boolean moveChangedBoard` via `slide()` returning an empty list when nothing moved.

- [ ] **Step 1: Write the harness and the failing test**

`app/tests/run.sh` compiles `app/tests/*.java` + the `logic/` package into `/tmp/bv-tests` and runs the named test class; exit code non-zero on any failure. `T.java`: `static void check(boolean c, String msg)`, `static void done(String name)` (prints `name: N checks passed`, exits 1 on failure).

`G2048CoreTest`: reset → two tiles; set board to `{{2,2,4,4},{2,0,2,0},{0,0,0,0},{0,0,0,0}}`; slide right → board row 0 `{0,0,4,8}`, row 1 `{0,0,0,4}`, score 16, moves size 4 with `mergedValue` 4 for the first `2→4` and 8 for the `4→8`; slide left on an empty-change board returns empty; `canMove()` false on a full board with no equal neighbours, true with one empty.

- [ ] **Step 2: Run `sh app/tests/run.sh G2048CoreTest` → FAIL ("class G2048Core not found")**
- [ ] **Step 3: Implement `G2048Core` (pure Java, deterministic `spawn()` through a `Random` field with a setter for tests)**
- [ ] **Step 4: Run → PASS**
- [ ] **Step 5: G2048 view uses the core; `draw` interpolates each `Move` over 110 ms ease-out from (fr,fc) to (tr,tc), merged tiles pop 1.15× at the end, the spawned tile scales 0.6→1; input during the animation fast-forwards it. Replace `\uD83E\uDE81` with `\uD83E\uuDE7A`.**
- [ ] **Step 6: Build (`MIN_SDK=21 VERSION_CODE=18 VERSION_NAME=0.10.3 sh scripts/build-apk.sh app`), install, open 2048, swipe, screenshot shows tiles mid-slide or settled with pop; About screenshot shows 🩺.**
- [ ] **Step 7: Commit `feat(games): 2048 slide/pop animation on a tested core; stethoscope emoji`**

### Task 2: Remote config

**Files:**
- Create: `app/src/com/infobus/live/logic/MiniJson.java`, `app/src/com/infobus/live/logic/Config.java`, `app/tests/ConfigTest.java`
- Modify: `app/src/com/infobus/live/Updates.java` (apply config after check), `Live.java`/`Health.java`/`MapView.java`/`MainActivity.java` read `Config` instead of constants.

**Interfaces:**
- Produces: `MiniJson.parse(String) → Object` (Map<String,Object> / List<Object> / String / Double / Boolean / null), `MiniJson.get(Map, "a.b") → Object` (dotted path).
- `Config` (static): `void apply(String json)` (ignores unknown keys, keeps defaults on bad values), `int liveRefreshMs()=5000`, `int staleMin()=5`, `int offRouteMin()=5`, `int stopDotsZoom()=15`, `boolean friends()=true`, `int pingMovingMs()=30000`, `int pingStillMs()=120000`, `int expireH()=24`, `String apiUrl()` (derived), `String reportUrl()`.

- [ ] Step 1: failing `ConfigTest`: parse `{"config":{"liveRefreshMs":9000,"friends":false,"sharing":{"pingStillMs":60000}}}` → 9000/false/60000; missing config → defaults; `liveRefreshMs:"x"` → default 5000; `apiUrl` derivation strips `/report`.
- [ ] Step 2: run → FAIL. Step 3: implement. Step 4: run → PASS.
- [ ] Step 5: wire (`Updates.check` → `Config.apply(o.optJSONObject("config").toString())`; `Live.STALE_MS`, `Health.OFF_ROUTE_MIN`, `LiveMap` zoom, `Updates.REPORT_URL` → `Config.apiUrl()`); `MainActivity` tick uses `Config.liveRefreshMs()`.
- [ ] Step 6: Build + install; `adb`-free check: logcat line `Config applied` with the values. Step 7: commit.

### Task 3: Worker `createApp(store)`, crash type with dedupe, Node tests

**Files:**
- Modify: `worker/worker.js` → `export function createApp(store, github, opts)`; `export default createApp(d1Store(env))` resolved at request time (env available only in `fetch`).
- Create: `worker/store.mjs` (`memoryStore()` and `d1Store(db)`), `worker/test/worker.test.mjs`

**Interfaces:**
- `store` (sync or async): `report` part needs `findOpenIssueByTitle`, `commentIssue`, `openIssue` → these live in the injected `github` object `{ findOpenIssueByTitle(title), addComment(n, body), openIssue(title, body, labels) }`; store handles counters.
- `app.fetch(req, env)`; `handleReport(body, ip)` returns `{status, json}`.

- [ ] Step 1: failing tests: crash report opens `[Crash] NullPointerException: x` once, second one adds a "+1" comment; non-crash report opens an issue without dedupe; >3 new crash issues/hour → 4th becomes a comment or 429.
- [ ] Step 2: `node --test worker/test/` → FAIL. Step 3: implement. Step 4: PASS. Step 5: commit.

### Task 4: Crash reporter (Android) + upload

**Files:**
- Create: `app/src/com/infobus/live/logic/CrashFormat.java`, `app/tests/CrashFormatTest.java`, `app/src/com/infobus/live/CrashReporter.java`
- Modify: `App.java` (install handler, flush on start), `Dialogs.settings` (hidden: 5 taps on the version line → `throw new IllegalStateException("BusView test crash")`).

**Interfaces:** `CrashFormat.summary(Throwable) → "IllegalStateException: BusView test crash"` (first line, 80 chars), `CrashFormat.describe(Throwable, Map<String,String> info) → String` (stack + key: value lines).

- [ ] Step 1: failing test (summary truncation; describe contains the info lines and the top frame). Step 2: FAIL. Step 3: implement. Step 4: PASS.
- [ ] Step 5: `CrashReporter.install(Context)` writes `files/crash.txt` then delegates; `CrashReporter.flush(Activity)` posts type `crash` with `summary`, deletes on 2xx, max 3 files. Build, install, trigger the hidden crash, relaunch, check the GitHub issue appears (curl). Step 6: commit.

### Task 5: One-tap update

**Files:**
- Create: `app/src/com/infobus/live/UpdateInstall.java`, `app/src/com/infobus/live/ApkProvider.java`
- Modify: `AndroidManifest.xml` (`REQUEST_INSTALL_PACKAGES`, provider), `Updates.java` (dialog + notification action → `UpdateInstall.start(activity, url)`).

**Interfaces:** `UpdateInstall.start(Activity, String apkUrl)` → DownloadManager → on `ACTION_DOWNLOAD_COMPLETE` receiver: `signatureMatches(downloaded) ? promptInstall() : explain()`. `static boolean signatureMatches(Context, File)` compares `PackageManager.getPackageArchiveInfo(path, GET_SIGNATURES).signatures[0]` with the running package's.

- [ ] Step 1: Build + install this version (18). Step 2: publish v0.10.3 to GitHub (release script) so the manifest is newer than the installed 0.10.2 on the *previous* install — sequence: install 0.10.2, launch → dialog → Update → download → Android installer → Install → `dumpsys package` shows 0.10.3. Step 3: commit.

### Task 6: Crypto, identity, pairing logic (pure Java)

**Files:**
- Create: `app/src/com/infobus/live/logic/B64.java`, `Crypto.java`, `Identity.java`, `Pairing.java`, `app/tests/CryptoTest.java`, `app/tests/PairingTest.java`

**Interfaces:**
- `B64.urlEnc(byte[]) / urlDec(String)` (no padding).
- `Crypto`: `KeyPair ecdhKeyPair()`, `byte[] ecdhSecret(PrivateKey, PublicKey)`, `byte[] hkdf(byte[] ikm, byte[] salt, String info, int len)`, `Key aesKey(byte[] raw)`, `String gcmEncrypt(Key, byte[] plaintext)` → `iv:ct` base64url, `byte[] gcmDecrypt(Key, String)` (throws `AEADBadTagException` on tamper), `boolean fresh(long tMs, long nowMs)` (not > 10 min future, not > 24 h old).
- `Identity`: `static Identity load(Map<String,String> prefs)` / `new Identity(String id, String token, String name)`; `static Identity generate(SecureRandom)`.
- `Pairing`: `static String friendKeyB64(byte[] ecdhSecret, String myId, String friendId)` (HKDF salt = min||max, info `busview-friend-v1`), `static String payloadJson(double lat, double lon, float acc, long tMs)`.

- [ ] Step 1: failing tests: both sides derive identical `friendKey` from exchanged public keys; roundtrip encrypt/decrypt; tampered ciphertext throws; `fresh` boundaries; `friendKey` is order-independent; base64url roundtrip incl. empty and 3 bytes.
- [ ] Step 2: FAIL. Step 3: implement. Step 4: PASS. Step 5: commit.

### Task 7: Worker `/f/*` endpoints, counters, cron, deploy

**Files:**
- Modify: `worker/worker.js` (routes), `worker/store.mjs` (`d1Store` SQL), `worker/schema.sql`
- Create: `scripts/deploy-worker.sh` (REST: ensure D1 db, run schema, upload script with `d1_databases` binding + cron, set secret), `tools/friend-sim.mjs`
- Test: `worker/test/friends.test.mjs`

**Interfaces (JSON over `Authorization: Bearer <token>`):**
`POST /f/register {userId,name}`, `POST /f/code → {code, expiresAt}`, `POST /f/request {code,name,ephPub}`, `GET /f/pending → [{id,fromUserId,fromName,ephPub}]`, `POST /f/accept {id, ephPub}`, `POST /f/decline {id}`, `GET /f/requests → [{toUserId,toName,status,ephPub}]`, `GET /f/friends → [{userId,name}]`, `POST /f/remove {userId}`, `POST /f/loc {items:[{friendId, iv, ct, t}]}` (batch; counts 1 written row per item), `GET /f/loc → [{friendId, iv, ct, t, viewerSeen}]` (also records the viewer's read time for the owner), `GET /f/whoami`. Errors: `401`, `410` (used/expired code), `429` + `Retry-After` (counters: writes/day per token 20,000; pairing 20/min per IP).

- [ ] Step 1: failing Node tests: full happy path register→code→request→pending→accept→requests(accepted+ephPub)→friends both ways→loc batch→loc read→remove; expired code → 410; counter over limit → 429; unknown token → 401; `crash` dedupe from Task 3 still passes.
- [ ] Step 2: FAIL. Step 3: implement + SQL. Step 4: PASS.
- [ ] Step 5: deploy with the token (`scripts/deploy-worker.sh`); curl smoke: register two users, pair, write and read a ciphertext row; confirm `locations` holds only `iv/ct`. Step 6: commit.

### Task 8: Friends on Android

**Files:**
- Create: `app/src/com/infobus/live/FriendsApi.java`, `FriendsStore.java`, `ShareService.java`, `FriendsScreen.java`, `app/res/drawable/ic_people.xml`, `ic_stop.xml`
- Modify: `MainActivity.java` (chip "Friends", banner, markers, service start/stop, permission flow), `AndroidManifest.xml` (permissions, service with `foregroundServiceType="location"`, `POST_NOTIFICATIONS`), `MapView.java` (friend markers), `Dialogs.java` (add-friend code entry, show-code, request prompt, explainer).

**Interfaces:**
- `FriendsApi`: `void register(Cb)`, `void requestCode(Cb)`, `void sendRequest(code, name, ephPubB64, Cb)`, `void pending(Cb)`, `void accept(id, ephPubB64, Cb)`, `void decline(id, Cb)`, `void requestOutcomes(Cb)`, `void friends(Cb)`, `void remove(userId, Cb)`, `void upload(List<Item>, Cb)`, `void fetch(Cb)`; `Cb.done(Object res, Exception err)` on the main thread; base URL `Config.apiUrl()`.
- `FriendsStore`: `List<Friend> friends()` with `Friend { String id, name, keyB64; Long lastT; Double lat, lon; Float acc; boolean paused; }`, `addFriend/removeFriend`, `boolean sharingEnabled()`, `void setSharingEnabled(boolean)`, `boolean pausedThisLaunch()`, `String myCode()`, `void setName(String)`, `String name()`, `Identity identity()`.
- `ShareService.start(Context) / stop(Context)`, `boolean running`; pings at `Config.pingMovingMs()/pingStillMs()` using `LocationManager` updates (25 m) + a handler; ongoing notification with "Stop sharing" action; banner state exposed via `ShareService.listener`.
- `MainActivity`: chip 5 = Friends; `FriendsScreen` shows profile name, pending requests, friends with "Show on map"/"Remove", "Add a friend", "Show my code", sharing switch + explainer; map markers for friends with `Show on map`; a home banner while sharing.

- [ ] Step 1: Build + install; screenshot Friends screen (empty), show-code, add-friend dialog, explainer. Step 2: run `tools/friend-sim.mjs` as phone B: it registers, creates a code; enter it in the app → sim accepts → app lists "Sim Friend". Step 3: sim uploads an encrypted location near Kokshetau → app shows "Sim Friend · now" and a marker → screenshot. Step 4: turn on sharing in the app (grant "Allow all the time") → sim polls `/f/loc`, decrypts, prints coordinates → compare with the device location; Stop from the notification → sim sees `sharing paused`. Step 5: commit.

### Task 9: Release v0.11.0, final verification

- [ ] Publish (`scripts/release.sh 19 0.11.0 …`), install over the previous build (signature continuity), launch, logcat clean, screenshots of home with the Friends chip and a friend marker. Commit + push.
