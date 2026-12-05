#!/bin/sh
# BusView release: build → GitHub Release on the PUBLIC repo (APK) → update latest.json → push both repos.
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
curl -s -X POST -H "Authorization: token $GITHUB_TOKEN" -H "Accept: application/vnd.github+json" "$API/releases" \
  -d "{\"tag_name\":\"v$NAME\",\"target_commitish\":\"main\",\"name\":\"BusView $NAME\",\"body\":$NOTES_JSON}" > dist/release.json
ID=$(python3 -c "import json;print(json.load(open('dist/release.json'))['id'])")
curl -s -X POST -H "Authorization: token $GITHUB_TOKEN" -H "Content-Type: application/octet-stream" \
  "https://uploads.github.com/repos/$OWNER/$PUBLIC/releases/$ID/assets?name=BusView-$NAME.apk" --data-binary "@dist/BusView-$NAME.apk" > /dev/null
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
git add site/latest.json && git commit -q -m "Release v$NAME" && git -c http.extraHeader="Authorization: Basic $B64" push -q origin main
# public page repo (README + site + manifest)
rm -rf dist/public && mkdir -p dist/public && git clone -q "https://github.com/$OWNER/$PUBLIC.git" dist/public/public 2>/dev/null || true
[ -d dist/public/public/.git ] && mv dist/public/public/* dist/public/public/.git dist/public/ 2>/dev/null && rmdir dist/public/public || (cd dist/public && git init -q -b main)
cp site/index.html site/latest.json dist/public/ 2>/dev/null; cp site/*.png dist/public/ 2>/dev/null
# the public README + screenshots live in public/ (README.md, docs/*.png) — copied over the generated page README
if [ -d public ]; then rm -rf dist/public/docs; cp -r public/. dist/public/; fi
(cd dist/public && git add -A && git commit -q -m "Release v$NAME" && git -c http.extraHeader="Authorization: Basic $B64" push -q "https://github.com/$OWNER/$PUBLIC.git" main)
# policy: only the newest release stays public (old APKs must not be downloadable)
for RID in $(curl -s -H "Authorization: token $GITHUB_TOKEN" "$API/releases" | python3 -c "import json,sys; print(' '.join(str(r['id']) for r in json.load(sys.stdin) if r['tag_name'] != 'v$NAME'))"); do
  curl -s -X DELETE -H "Authorization: token $GITHUB_TOKEN" "$API/releases/$RID" -o /dev/null
done
for REF in $(curl -s -H "Authorization: token $GITHUB_TOKEN" "$API/tags" | python3 -c "import json,sys; print(' '.join(t['name'] for t in json.load(sys.stdin) if t['name'] != 'v$NAME'))"); do
  curl -s -X DELETE -H "Authorization: token $GITHUB_TOKEN" "$API/git/refs/tags/$REF" -o /dev/null
done
echo "Released v$NAME → https://github.com/$OWNER/$PUBLIC/releases/tag/v$NAME"
