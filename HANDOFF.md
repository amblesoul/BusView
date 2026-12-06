# BusView — Project Handoff

## What this is

BusView is an independent, map-first Android alternative to the official Infobus app (infobus.kz). It shows live buses in Kazakhstan, Russia and Ukraine on a minimal map. ~700 KB, no ads, no account, no frameworks — plain Java against the Android platform.

- **Public repo (download hub):** https://github.com/amblesoul/BusView
- **Website:** https://amblesoul.github.io/BusView/
- **Developer:** Azaan — medical student at Shokan Ualikhanov Kokshetau University — https://amblesoul.com/

## Current state

- **Latest published release:** v0.12.9 (code 39)
- **Phone installed:** build 41 (v0.12.11-dev) — map-tap trip planning complete and verified on device; **not yet released** (run `release.sh 41 0.12.11 "…"` when ready)
- **All known bugs fixed** except: Pages CDN sometimes lags behind releases (self-resolves)
- 🚨 **Live site / updater broken until the next release** — see *Git repos* below. Release v0.12.11 ASAP.

## How to build

```bash
MIN_SDK=21 VERSION_CODE=<N> VERSION_NAME="X.Y.Z" sh scripts/build-apk.sh app
```

Requires the Linux environment with OpenJDK 21, D8, aapt2, and android.jar (API 35) already installed.

## How to release

```bash
GITHUB_TOKEN=<token> OWNER=amblesoul sh scripts/release.sh <code> <version> "release notes"
```

This: builds → publishes GitHub release with APK → updates site/latest.json → pushes site and code → auto-deletes old releases (only newest stays visible).

## Architecture

- `app/` — plain Java, no AndroidX. MinSdk 21, targetSdk 35.
  - `MapView.java` — custom slippy map (Esri/OSM tiles, pinch, double-tap zoom, animated buses)
  - `Arrivals.java` — geometry-based arriving/passed/offline (tested)
  - `RouteMakerScreen.java` — Trip tab: searchable stop pickers, plus the map-driven flow (`startFromStop` → `takeDestinationTap`, state in `waitingForDestination`)
  - `CrashReporter.java` — auto-files crash reports as GitHub issues
  - `Updates.java` — one-tap in-app updates via DownloadManager
  - `StopInfo.java` — stop info cards (routes serving, arrivals, nearby buses)
  - `Geo.java` — bridges Android models to the pure-logic Arrivals engine
  - `logic/` — testable pure-Java logic (G2048Core, Config, MiniJson, Crypto, Identity, CrashFormat, B64, Arrivals, FriendList)
- `worker/` — Cloudflare Worker (free plan) filing bug reports/crashes as GitHub issues. Deployed at `busview-report.amble-soul-1.workers.dev/report`. Needs `GITHUB_TOKEN` secret.
- `site/` — GitHub Pages site (README download hub). Served from repo root: `index.html`, `latest.json`, screenshots.
- `scripts/` — `build-apk.sh`, `release.sh`, `deploy-worker.sh`

## Key design decisions

- **Arrivals logic**: direction from server `reverse` flag when available, else heading alignment with strict thresholds. Uncertain = never claim "arriving."
- **Stops always tappable**: all-city-stations fallback when no routes watched.
- **Trip planning**: tap a stop on the map → **Plan trip from here** on its card → sheet drops to peek, From is filled → tap a destination stop → To fills, search runs, sheet rises with results (direct routes or transfers). Tapping the origin again nudges you to pick another stop. An empty map tap, leaving the Trip tab, or using the From/To pickers cancels the pending destination tap. The Trip tab's own search pickers still work standalone.
- **Offline**: Arcade games work offline. Live data needs internet. Map tiles cache locally.
- **Size**: ~700 KB (no frameworks, no native code, no ad SDKs).

## Pending / known issues

- Google Play Protect may flag sideloaded builds that have `ACCESS_BACKGROUND_LOCATION` + `FOREGROUND_SERVICE_LOCATION` + `REQUEST_INSTALL_PACKAGES` as harmful. The Friends feature (which used these) is parked in `parked/friends/`. If you re-enable it, consider a Google Play listing to avoid the scanner flag.
- Pages CDN occasionally lags behind releases (10-min cache). Not a bug — just wait.
- Cloudflare token needs `D1: Edit` scope if you want to re-enable the D1-backed Friends feature.

## Security notes

- No API keys or tokens are committed to any repo.
- Cloudflare Worker secret holds `GITHUB_TOKEN` (set via REST API, not wrangler).
- Signing key: debug keystore on this phone (`~/.android/debug.keystore`). Backed up encrypted at `tools/out/fav/../ks` and password at `$HOME/.busview-keystore-password.txt`. **Back this up off-device before resetting the phone.**
- Manifest: `allowBackup=false`, no cleartext traffic, only launcher activity exported.

## Git repos

- **Public** (`amblesoul/BusView`): README with screenshots, releases, issues, site. Source lives here under `app/`.
- Origin: `https://github.com/amblesoul/BusView.git`. **Local working branch is `unified`** (no upstream); it is pushed to `origin/main` by `release.sh`. The local `main` branch is stale (v0.11.8) — never commit on it, never `git push origin main` from `unified` (that pushes the stale branch).
- ⚠️ **Found Dec 6 evening (not yet fixed — needs GITHUB_TOKEN):** `release.sh` used to run `git push origin main`, a no-op from `unified`. So **v0.11.9 → v0.12.9 source never reached GitHub** (`origin/main` = v0.11.8, 27 commits behind), release tags v0.12.7–9 point at the v0.11.8 commit, and the live `latest.json` on amblesoul.github.io still says **v0.11.8 → whose APK was deleted (404)**. That means the website download button and the in-app updater are currently broken. This is **not** a Pages CDN lag. `release.sh` is fixed (pushes `HEAD:main`; clean clone for the site push) — running it once for v0.12.11 converges source, site and `latest.json`.
- Pages currently serves from `main:/site` (root `latest.json` is 404 there); after the next release both root and `site/` carry the files.

## API reference (infobus.kz)

See `.harness/memory/infobus-live-api.md` for the full endpoint list and data shapes.

## Credit

Built on a phone using **Android Harness** (agentic coding environment) with **GLM (Z.ai)** — GLM 5.3 Flash and GLM 5.4.
