# BusView — Project Handoff

## What this is

BusView is an independent, map-first Android alternative to the official Infobus app (infobus.kz). It shows live buses in Kazakhstan, Russia and Ukraine on a minimal map. ~700 KB, no ads, no account, no frameworks — plain Java against the Android platform.

- **Public repo (download hub):** https://github.com/amblesoul/BusView
- **Website:** https://amblesoul.github.io/BusView/
- **Developer:** Azaan — medical student at Shokan Ualikhanov Kokshetau University — https://amblesoul.com/

## Current state

- **Latest published release:** v0.12.11 (code 41) — https://github.com/amblesoul/BusView/releases/tag/v0.12.11
- **Phone installed:** official v0.12.11 (code 41) — installed through the in-app updater itself during testing. Map-tap trip planning complete and verified on device.
- **Pending release — v0.12.12 (code 42):** one-tap updater fix is committed but not released. Found on a fresh install on Android 15: after the APK downloaded, `UpdateInstall.ready()` only posted a notification, so without `POST_NOTIFICATIONS` nothing ever asked the user to install. Now it opens the installer directly while the app is visible, falls back to the notification in the background, retries on the next `onStart` if neither was possible, and skips the download when the verified APK is already on disk. Verified end to end (39 → Update now → system installer → 41, byte-identical APK). Run `release.sh 42 0.12.12 "…"`.
- Known wrinkle (pre-existing, not fixed): `InstallActivity` uses `ACTION_VIEW`, so on devices with another APK handler installed (this phone has VirusTotal) Android shows an "Open with" chooser before the package installer. `ACTION_INSTALL_PACKAGE` or a `PackageInstaller` session would skip it.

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
- Origin: `https://github.com/amblesoul/BusView.git`. **Local working branch is `unified`**; `release.sh` pushes it to `origin/main` and fast-forwards it back at the end, so the two stay in sync. The local `main` branch is stale (v0.11.8) — never commit on it, never `git push origin main` from `unified` (that pushes the stale branch).
- **Fixed Dec 6 evening (v0.12.11):** `release.sh` had four bugs that had silently broken the pipeline since v0.11.8 — (1) `push origin main` from `unified` was a no-op, so source never reached GitHub and tags landed on the v0.11.8 commit; (2) the site-push `mv */rmdir` fallback always tripped on dotfiles and a fresh-history push was rejected, aborting before old-release cleanup; (3) the release was created *before* the source push, so the tag pointed at stale main; (4) the site commit lived only in the clone, so the next push would be non-fast-forward. All four fixed and verified live with v0.12.11: source on `main`, tag → built commit, `latest.json` → live APK at root and `site/`, only the newest release public.
- Pages serves from `main:/site`; root carries the same files too. The site rebuilt within ~30 s of the push.
- `release.sh` needs `GITHUB_TOKEN` in the env with `repo` (or `public_repo`) scope. Do not put tokens in chat or in the repo.

## API reference (infobus.kz)

See `.harness/memory/infobus-live-api.md` for the full endpoint list and data shapes.

## Credit

Built on a phone using **Android Harness** (agentic coding environment) with **GLM (Z.ai)** — GLM 5.3 Flash and GLM 5.4.
