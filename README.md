# BusView

Live buses for Kokshetau (infobus.kz data) in a minimal, map-first Android app. Plain Java, no libraries, Android 5.0+.

- `app/` — the Android app (build: `MIN_SDK=21 VERSION_CODE=8 VERSION_NAME=0.8.0 sh scripts/build-apk.sh app`)
- `worker/` — Cloudflare Worker that files bug reports / suggestions as GitHub issues
- `site/` — Cloudflare Pages site: download page + `latest.json` (used by the app's *Check for updates*)
- `scripts/release.sh` — build, publish a GitHub release with the APK, update `latest.json`, deploy the site

Deploy the worker once: `cd worker && npx wrangler deploy` then `npx wrangler secret put GITHUB_TOKEN`.
