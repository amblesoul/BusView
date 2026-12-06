#!/bin/sh
# BusView release: build → update latest.json → push source to main → GitHub Release (APK, tagged on that commit) → push site → delete old releases.
# usage: GITHUB_TOKEN=ghp_... OWNER=amblesoul sh scripts/release.sh 8 0.8.0 "Release notes"
set -eu
CODE=${1:?version code}; NAME=${2:?version name}; NOTES=${3:?notes}
OWNER=${OWNER:-amblesoul}; SRC=${SRC:-BusView-src}; PUBLIC=${PUBLIC:-BusView}
ROOT=$(cd "$(dirname "$0")/.." && pwd); cd "$ROOT"
export ANDROID_JAR=${ANDROID_JAR:-$HOME/android-sdk/platforms/android-35/android.jar}
MIN_SDK=21 VERSION_CODE="$CODE" VERSION_NAME="$NAME" sh scripts/build-apk.sh app
mkdir -p dist && cp app/build/com.infobus.live.apk "dist/BusView-$NAME.apk"
API=https://api.github.com/repos/$OWNER/$PUBLIC
NOTES_JSON=$(printf '%s' "$NOTES" | python3 -c 'import json,sys;print(json.dumps(sys.stdin.read()))')
# The release is created AFTER the source push below, so its tag lands on the commit just pushed to main.
# (Creating it first tagged the stale main — v0.11.8 — for every release v0.12.7–v0.12.9.)
python3 - "$CODE" "$NAME" "$NOTES" "$OWNER" "$PUBLIC" <<'PY'
import json, sys, datetime
code, name, notes, owner, public = sys.argv[1:6]
p = 'site/latest.json'
try: site = json.load(open(p))
except Exception: site = {}
site.update({"versionCode": int(code), "versionName": name, "notes": notes,
             "apkUrl": f"https://github.com/{owner}/{public}/releases/download/v{name}/BusView-{name}.apk",
             "publishedAt": datetime.date.today().isoformat()})
json.dump(site, open(p, 'w'), indent=2, ensure_ascii=False)
PY
B64=$(printf 'x-access-token:%s' "$GITHUB_TOKEN" | base64 -w0)
# Push the CURRENT branch to origin/main. The work lives on `unified`; the local `main` is stale (v0.11.8),
# so the old `push origin main` was a silent no-op and v0.11.9–v0.12.9 source never reached GitHub.
git add site/latest.json && git commit -q -m "Release v$NAME" && git -c http.extraHeader="Authorization: Basic $B64" push origin HEAD:refs/heads/main
# main is now the commit this APK was built from: create the release (tag → that commit) and upload the APK.
curl -s -X POST -H "Authorization: token $GITHUB_TOKEN" -H "Accept: application/vnd.github+json" "$API/releases" \
  -d "{\"tag_name\":\"v$NAME\",\"target_commitish\":\"main\",\"name\":\"BusView $NAME\",\"body\":$NOTES_JSON}" > dist/release.json
ID=$(python3 -c "import json;print(json.load(open('dist/release.json'))['id'])")
curl -s -X POST -H "Authorization: token $GITHUB_TOKEN" -H "Content-Type: application/octet-stream" \
  "https://uploads.github.com/repos/$OWNER/$PUBLIC/releases/$ID/assets?name=BusView-$NAME.apk" --data-binary "@dist/BusView-$NAME.apk" > /dev/null
# public page repo (README + site + manifest): clone straight into dist/public. A failed clone aborts loudly —
# the old `mv */rmdir || git init` fallback always tripped on dotfiles (.gitignore, .nojekyll) and a fresh
# history can never fast-forward the remote, so the site push was rejected and set -e skipped the cleanup below.
rm -rf dist/public && git clone -q "https://github.com/$OWNER/$PUBLIC.git" dist/public
cp site/index.html site/latest.json dist/public/ 2>/dev/null; cp site/*.png dist/public/ 2>/dev/null
# the public README + screenshots live in public/ (README.md, docs/*.png) — copied over the generated page README
if [ -d public ]; then rm -rf dist/public/docs; cp -r public/. dist/public/; fi
(cd dist/public && git add -A && git commit -q -m "Release v$NAME" && git -c http.extraHeader="Authorization: Basic $B64" push "https://github.com/$OWNER/$PUBLIC.git" main)
# policy: only the newest release stays public (old APKs must not be downloadable)
for RID in $(curl -s -H "Authorization: token $GITHUB_TOKEN" "$API/releases" | python3 -c "import json,sys; print(' '.join(str(r['id']) for r in json.load(sys.stdin) if r['tag_name'] != 'v$NAME'))"); do
  curl -s -X DELETE -H "Authorization: token $GITHUB_TOKEN" "$API/releases/$RID" -o /dev/null
done
for REF in $(curl -s -H "Authorization: token $GITHUB_TOKEN" "$API/tags" | python3 -c "import json,sys; print(' '.join(t['name'] for t in json.load(sys.stdin) if t['name'] != 'v$NAME'))"); do
  curl -s -X DELETE -H "Authorization: token $GITHUB_TOKEN" "$API/git/refs/tags/$REF" -o /dev/null
done
# The site commit above was made inside dist/public, so origin/main is one commit ahead of the working
# branch. Fast-forward it here, otherwise the next release's push is rejected as non-fast-forward.
git -c http.extraHeader="Authorization: Basic $B64" pull -q --ff-only origin main
echo "Released v$NAME → https://github.com/$OWNER/$PUBLIC/releases/tag/v$NAME"
