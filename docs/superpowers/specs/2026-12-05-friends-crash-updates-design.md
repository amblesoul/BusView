# BusView — Friends (live location), crash reports, remote config, one-tap updates, 2048 animation

Date: 2026-12-05 · Status: written for approval · Author: Azaan (product) with the agent (design)

## 1. Intent and the why

BusView (Android, plain Java, package `com.infobus.live`, minSdk 21, targetSdk 35) already shows live
buses on a map, favorites, a trip planner, settings with themes/languages, bug reports (filed as GitHub
issues through a Cloudflare Worker) and update checks. This design adds four things:

1. **Friends — see where a friend is right now.** The scenario: two friends part after the evening;
   one opens BusView and sees the other's dot near their own home — "they got off the bus, they're
   walking home / they're home and safe" — without a phone call. It is a quiet safety check, not
   tracking for its own sake.
2. **Crash reports arrive by themselves** — every crash becomes a GitHub issue, with device details
   nobody would type.
3. **Fixes that need no download** — a remote-config block lets us change behaviour (endpoints,
   intervals, thresholds, wording, feature flags) by pushing a file.
4. **One-tap updates** — the app says "update available", downloads the APK itself and hands over to
   Android's installer; no browser, no website.

Plus two small fixes: a smooth slide/pop animation for the 2048 tiles, and the stethoscope emoji
(🩺, U+1FA7A) in the About sheet instead of the kite (U+1FA81) that was typed by mistake.

## 2. Goals, non-goals, anti-goals

**Goals**
- A friend's location visible on my map within ~30 s of them moving, with a "last seen HH:MM" time,
  and the last known place shown (greyed) when their app isn't running.
- The broadcaster is always in control and always knows: a persistent notification
  "BusView is sharing your location with N friends · Stop" plus an in-app banner with Stop.
  Stopping only stops uploading; the phone's location permission is untouched and my own location
  keeps showing on my own map.
- Pairing by a short code with an accept/decline request that shows the requester's name; removal
  is one tap and works on both sides.
- The server never sees a coordinate in plaintext; locations expire automatically.
- Zero cost: Cloudflare free plan + GitHub free plan only.
- No regression to the existing app: Friends is additive and switchable off remotely.

**Non-goals (this round)**
- QR pairing (encoder + camera scanning) — scheduled as a follow-up update.
- Phone-number identity (needs paid SMS verification).
- Push notifications through Firebase; pairing requests are fetched by polling while the app runs.
- Chat, history/trails, geofence alerts ("friend arrived home").

**Anti-goals (a failure even if it technically works)**
- Location visible to anyone who is not a paired friend, or recoverable from the server/database.
- Broadcasting without the user seeing it (no hidden sharing), or sharing starting before the user
  has at least one friend and has seen the explanation.
- Draining the battery: no sub-30 s pings, no pinging while nothing changes for long periods.
- Any paid dependency or an APK that balloons (keep the APK under ~1.2 MB).

## 3. Constraints

- Android platform: code changes require an installed update; "self-fixing" is only possible for
  data-driven behaviour (hence remote config).
- Background location: `ACCESS_BACKGROUND_LOCATION` ("Allow all the time") + a foreground service
  with `foregroundServiceType="location"` (Android 14+ also needs `FOREGROUND_SERVICE_LOCATION`);
  the service must be started while the app is in the foreground. When the OS kills the app, the
  last uploaded location simply stays as "last seen".
- Cloudflare free plan: Workers 100k requests/day and 10 ms CPU/request; KV only 1k writes/day
  (too little for pings) → **D1** free: 5 GB storage, **100,000 rows written/day**, 5M rows read/day;
  writing an indexed column counts as two rows; cron triggers allowed. The API token must have
  **D1: Edit** in addition to Workers Scripts: Edit; if it lacks it, the user adds it (one click in
  the Cloudflare dashboard).
- **Scale target: a handful of friends** (the brief: "I have a friend"). Budget: one `POST /f/loc`
  per ping carrying all friends' ciphertexts (1 row per friendship per ping, **no index on
  `expires_at`** so each upsert is 1 written row); at 30 s moving / 120 s still that is roughly
  1,000–2,500 writes/day per broadcaster → **~40 broadcasters/day** before the daily quota is
  exhausted (a hard error until the next UTC day, not a throttle). Mitigations: server-side
  per-token daily counters returning `429` + `Retry-After`, client back-off (ping × 4 for an hour),
  and a "Viewed/last seen" that keeps working from cached rows. If the user base grows past that,
  the follow-up is a second free Worker dedicated to `/f/*` plus stricter counters — out of scope.
  Reports/crash uploads are tiny (< 50/day) and stay on the same Worker.
- Crypto on Android 5+: ECDH P-256 (`KeyPairGenerator "EC"`, `KeyAgreement "ECDH"`), AES-GCM
  (API 21+), SHA-256/HKDF via `javax.crypto.Mac` — all platform, no libraries.
- GitHub free: issues are the inbox; the Worker already files them (secret `GITHUB_TOKEN`).
- The build pipeline (scripts/release.sh) and the app's update manifest
  (`https://amblesoul.github.io/BusView/latest.json`) already exist.
- **Signing key (owner decision, made now):** every release so far, including 0.10.2, is signed with
  the debug keystore generated on this phone (`~/.android/debug.keystore`, alias `androiddebugkey`).
  Releases keep using it so in-app updates install over existing installs
  (`INSTALL_FAILED_UPDATE_INCOMPATIBLE` otherwise). The keystore is backed up, encrypted, outside
  the repo (a private GitHub release asset marked "keystore-backup", password kept by the owner);
  the release script refuses to ship if the keystore is missing rather than generating a new one.
  Before installing an update the app compares the downloaded APK's signature with its own and, on a
  mismatch, explains it instead of showing Android's bare "App not installed".
- **Canonical API host:** the live Worker is `busview-report.amble-soul-1.workers.dev` (the account
  subdomain `amble-soul-1`; the `azaan` host in `Updates.REPORT_URL` was a placeholder and is never
  used at runtime because `latest.json.reportUrl` overrides it). The app derives the `/f/*` base from
  `reportUrl` (strip `/report`); config gets an optional `apiUrl` override and the placeholder is
  corrected to the real host.
- **Deploy order:** the Worker change (new `crash` report type, `/f/*`, D1 binding, cron) goes live
  via the Cloudflare REST API *before* the app release that depends on it; otherwise crash uploads
  would be rejected and retried forever. The README's `npx wrangler deploy` note is replaced by the
  REST deploy script (`scripts/deploy-worker.sh`).

## 4. Approaches considered (Friends relay)

- **A — Cloudflare Worker + D1, code-first pairing (chosen).** Plain HTTPS from the app, no SDK,
  no extra permissions beyond location; same account/token; ciphertext-only storage. Pairing by a
  6-digit code valid for 10 minutes that creates a request the other person accepts. QR later.
- **B — A plus QR + camera scanning now.** Adds ~300 KB (ZXing core) and camera code; the riskiest
  part of the feature and not needed for the scenario. Rejected for this round, kept as follow-up.
- **C — Firebase Realtime Database.** Real push, but needs a Google project + Firebase SDK (~1 MB),
  and stores coordinates in plaintext outside the user's control. Rejected.

## 5. Decisions already taken (from the conversation)

- Order of work: (1) 2048 animation + 🩺 fix; (2) crash reports + remote config + one-tap update;
  (3) Friends. Each ships as its own release; nothing waits on Friends.
- The "why" is a safety check: show *now* + *last seen*; no history, no trails.
- Broadcasting is visible and controllable at all times; stopping it never touches the phone's
  location setting and never hides my own location from me.
- Free plans only.
- One-tap update as described (in-app prompt → download → "Install" prompt).

## 6. Design

### 6.1 Identity and profile (`Store` + new `Identity.java`)
- On first launch: generate `userId` = 32 random hex chars (UUID v4 without dashes), an
  `apiToken` = 32 random bytes base64url (request bearer), stored in SharedPreferences (private).
- Profile name: user-editable in the Friends screen ("Your name"); default "BusView rider".
  The name is shown to friends and in pairing requests; any name is allowed.
- Registration: `POST /f/register {userId, name, pubkey}` with `Authorization: Bearer <token>`
  → D1 `users(user_id PK, token, name, pubkey, created_at)`. Idempotent (upsert).

### 6.2 Pairing protocol (`Pairing.java`)
1. **Show my code**: Bob's app → `POST /f/code` → server generates/returns a 6-digit code bound to
   Bob's `user_id`, `expires_at = now + 10 min` (D1 `pair_codes(code PK, user_id, expires_at)`),
   rate-limited 5/hour per user. Bob's screen shows it large.
2. **Request**: Alice enters the code → `POST /f/request {code, name, eph_pub}` (Alice's ephemeral
   P-256 public key, generated per request; the private key stays on her phone) → server writes
   `requests(id PK autoincrement, from_user, from_name, eph_pub, to_user, status 'pending',
   created_at)`; the code is deleted after use.
3. **Accept**: Bob's app polls `GET /f/pending` (at launch and every 3 min while running; also right
   after showing his code) → in-app card + notification "Alice wants to pair on BusView · Accept /
   Decline". On Accept: Bob generates his own ephemeral P-256 key pair, computes
   `secret = ECDH(bob_eph_priv, alice_eph_pub)`, derives `friendKey = HKDF-SHA256(secret,
   salt = min(userIdA,userIdB) || max(userIdA,userIdB), info = "busview-friend-v1")`,
   `POST /f/accept {request_id, eph_pub(bob)}` → server marks the request `accepted` and inserts
   two rows in `friends(user_id, friend_id, friend_name, friend_pub, status 'active', created_at)`
   (both directions). Alice polls `GET /f/requests` (pending outcomes) → sees `accepted` + Bob's
   eph_pub → derives the same `friendKey` → stores `{friendId, name, friendKey}` locally.
   Decline → status `declined`; Alice sees "Bob declined".
4. **Removal**: `POST /f/remove {friend_id}` → server deletes both `friends` rows and all location
   rows for the pair; the other side's next poll sees the friendship gone → deletes the key locally.
   Removal works offline: queued and sent on next run.
5. **Ephemeral keys** are discarded after the key is derived; only `friendKey` (never uploaded) is kept.

Security notes: the server sees only public keys, so it cannot derive `friendKey`; the 6-digit code
only allows *sending a request* (the target must accept); codes expire in 10 min and are rate-limited;
all endpoints require the bearer token and are rate-limited per IP (reuse the Worker's limiter).
The friend's *name* is stored in plaintext on the server (needed for the accept prompt) — accepted.

### 6.3 Location protocol (`Share.java`, `ForegroundService` `ShareService`)
- **Broadcaster**: runs while the app is in the foreground or background (foreground service with
  type `location`, started from the foreground; a persistent notification is mandatory anyway and is
  exactly the indicator the user asked for). Every `pingMs` (default 30 s when moved > 25 m since the
  last ping, else 120 s; configurable remotely) it takes the best location (GPS/network/fused:
  `LocationManager.getLastKnownLocation` + `requestLocationUpdates` on GPS and network) and for each
  active friend builds `payload = {lat, lon, acc, t}` → JSON → `AES-256-GCM(friendKey, nonce 12 B)`
  → `POST /f/loc {friend_id, iv, ct, t}` → D1 `locations(user_id, friend_id, iv, ct, t, expires_at)`
  upsert (one row per friendship). On upload it also learns `viewer_seen` (last time the friend
  fetched this user's location) from the response → shown in the notification/banner ("Alice viewed
  2 min ago").
- **Viewer**: the Friends tab and the map overlay poll `GET /f/loc` (all friends of the caller) every
  30 s while visible, every 5 min otherwise; decrypt each row with the matching `friendKey`;
  ignore payloads older than 24 h; show age as "now · 18:42 · 2.1 km away".
- **Expiry**: `expires_at = t + 24 h`; a daily cron on the Worker deletes expired rows
  (`DELETE FROM locations WHERE expires_at < ?`).
- **Stop**: the Stop action in the notification/banner sets `sharing=false`, stops the service and
  uploads a final `{lat:0,lon:0,cleared:true}` so friends see "sharing paused" instead of a stale
  place; the user's own location keeps showing on their own map (that code is independent).
  Sharing resumes on the next launch unless the user turned the Friends-screen switch off.
- **Visibility rule**: sharing is OFF until the user has ≥ 1 friend and has tapped "Turn on location
  sharing" once (a short explainer: who sees it, how to stop). After that it starts with the app.

### 6.4 Relay API (Worker `busview-report` → renamed conceptually "busview-api"; same script)
Endpoints (all `Authorization: Bearer <token>`, JSON, CORS not needed):
`POST /f/register`, `POST /f/code`, `POST /f/request`, `GET /f/pending`, `POST /f/accept`,
`POST /f/decline`, `GET /f/requests`, `GET /f/friends`, `POST /f/remove`, `POST /f/loc`,
`GET /f/loc`, plus the existing `POST /report` and a new type `crash` (label `bug`, title
`[Crash] <exception class>: <message>`). Rate limit: 300 req/min per token, 20/min per IP for
pairing endpoints. Free-tier math: 2 friends pinging every 30 s for 4 h ≈ 960 written rows/day
(one per friendship per ping); viewers polling every 30 s for 2 h ≈ 240 reads/day.

### 6.5 UI (Operate mode: scanability, native expectations)
- **Chip row**: add "Friends" (5 chips: Favorites · Recent · All Buses · Trip · Friends) with a new
  `ic_people` vector; verify fit at font scale 1.3.
- **Friends screen** (`FriendsScreen`): header "Friends"; profile row ("Your name" editable);
  pending request cards at the top ("Alice wants to pair · Accept / Decline"); friend rows
  (initial avatar, name, "now · 2.1 km away" or "last seen 18:42" or "sharing paused",
  "Show on map" eye, "Remove"); bottom actions "Add a friend" (code entry dialog) and
  "Show my code" (big code, 10-minute countdown, "Share this code with your friend").
- **Sharing banner** on the home screen while broadcasting: "Sharing your location with 2 friends ·
  viewed by Alice 2 min ago · Stop" (dismissible to a small pill; the notification persists).
- **Map**: friend markers = sage ring with the friend's initial and a small direction-less dot;
  tapping shows "Alice · now · 2.1 km from you". Friends are not buses; never mixed with bus tags.
- **Notification**: ongoing, low importance, "BusView is sharing your location with 2 friends" with
  action "Stop sharing"; tapping opens Friends. A second (normal) notification for pairing requests.
- **Permissions flow**: location "Allow all the time" is requested from the explainer (Android 11+
  needs a two-step: first precise location, then background); if denied, sharing stays off with a
  clear note; the app never nags again until the user returns to the Friends screen.

### 6.6 Crash reports (`CrashReporter.java`)
- `Thread.setDefaultUncaughtExceptionHandler` in `App.onCreate`: write `crash.txt`
  (stack, thread, app version, Android, device, city, routes, language, theme, free memory, uptime)
  then delegate to the previous handler (so the system dialog still appears).
- On next launch, if `crash.txt` exists → POST `/report` with type `crash`, a short `summary`
  (`<exception class>: <first line>`), app version and the file as text → delete on success; at most
  one upload per launch and at most 3 files kept (no flooding, even in a crash-on-launch loop).
- **Dedupe on the server:** the Worker searches open issues with the title `[Crash] <summary>`; if
  one exists it appends a comment "+1 · app x.y · <device> · <Android>" (max one comment per
  signature per hour) instead of opening a new issue; it opens at most 3 new crash issues per hour
  overall. The Worker maps `crash` → label `bug`.

### 6.7 Remote config (`Config.java`)
- `latest.json` gains `"config": { "liveRefreshMs": 5000, "staleMin": 5, "offRouteMin": 5,
  "stopDotsZoom": 15, "tileMode": "esri-osm", "friends": true, "sharing": {"pingMovingMs":30000,
  "pingStillMs":120000, "expireH":24}, "notes": "…" }`; the app applies it after `Updates.check`
  at launch and caches the last good copy. Keys unknown to the app are ignored; a missing config
  leaves built-in defaults. The feature flag `friends` hides the chip and stops the service when false.
- Documented rule: anything that is a *number, a string, a URL or a toggle* lives here; logic bugs
  still need an update.

### 6.8 One-tap update (`Updates.java` + `UpdateJob` notification)
- When a newer release exists: notification "BusView X.Y is available · Update" + an in-app dialog
  with the notes and "Update now". Tapping it downloads the APK with `DownloadManager` (requires
  `REQUEST_INSTALL_PACKAGES`; the first time, Android asks to allow installs from BusView — the
  app opens that settings page via `ACTION_MANAGE_UNKNOWN_APP_SOURCES`), and on completion fires
  `ACTION_VIEW` on a `content://` URI from a small hand-written `ContentProvider` (no AndroidX
  FileProvider) so Android's installer shows "Install". If the download finishes while the app is
  in the background, a "Tap to install" notification replaces the dialog.
  Existing behaviour stays (manifest check at launch, 6-hour background job).

### 6.9 2048 slide animation (`GamesB.G2048`)
- `slide()` records moves `{fromR, fromC, toR, toC, value, mergedInto}` against the pre-move board;
  the board state switches immediately for logic, while drawing interpolates tile positions over
  ~110 ms (ease-out), merged tiles pop to 1.15× and back, the new tile scales in from 0.6×.
  Input during the animation is accepted only after it ends (or fast-forwarded).

### 6.10 About emoji
- Replace `\uD83E\uDE81` with `\uD83E\uDE7A` (🩺).

## 7. Deployment and operations (all free)
- D1 database `busview` created via the Cloudflare REST API (`POST /accounts/{id}/d1/database`);
  tables created via `POST /accounts/{id}/d1/database/{db}/query` with the schema above; the Worker
  gets a D1 binding (`"d1_databases"` in the metadata) and a cron trigger
  (`POST /accounts/{id}/workers/scripts/{name}/schedules` → `0 3 * * *`).
- Token: must include D1 Edit; if the current one lacks it, ask the user to add it.
- Secrets: `GITHUB_TOKEN` (exists). No new secrets.
- Release order: v0.10.3 (2048 + 🩺 + crash reports + remote config + one-tap update),
  v0.11.0 (Friends), v0.11.1 (QR pairing, later).

## 8. Verification
- Unit-ish checks on-device where possible (pairing flow between two emulator-less devices is not
  available; test both roles sequentially on one device with two user identities via a debug flag,
  and verify the real flow when the user tests with a friend).
- Screenshots of every new screen (Friends, pairing code, request prompt, banner, notification).
- Crash test: a hidden debug action throws once → next launch files an issue (verify on GitHub).
- Worker: curl the endpoints; check rate limits and that `locations` rows contain only ciphertext.
- Battery: 30 minutes with sharing on, screen off → battery drain recorded in the summary.

## 9. Left to the builder
- Exact D1 SQL (`locations` PK `(user_id, friend_id)` with **no** secondary index; `friends`
  PK `(user_id, friend_id)`; the daily cron deletes with `WHERE expires_at < ?`).
- Per-token daily write counters (a `counters` table) and the `429` + `Retry-After` path.
- HTTP client reuse (`Api.postJson` with an `Authorization` overload), JSON field names.
- How the Friends tab integrates with the swipe pager (`Screen` base) and the chip row widths.
- Notification channel ids, icons (new `ic_people`, `ic_stop`), strings.
- Whether the viewer poll uses the existing `Live` loop or its own handler.
- Animation easing curves for 2048.
