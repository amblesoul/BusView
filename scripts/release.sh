#!/bin/sh
# BusView release: build → GitHub Release (APK) → latest.json → deploy the Pages site.
# usage: GITHUB_TOKEN=ghp_... CLOUDFLARE_API_TOKEN=... CLOUDFLARE_ACCOUNT_ID=... OWNER=you sh scripts/release.sh 8 0.8.0 "Release notes"
set -eu
CODE=${1:?version code}; NAME=${2:?version name}; NOTES=${3:?notes}
OWNER=${OWNER:?}; REPO=${REPO:-BusView}
ROOT=$(cd "$(dirname "$0")/.." && pwd); cd "$ROOT"
export ANDROID_JAR=${ANDROID_JAR:-$HOME/android-sdk/platforms/android-35/android.jar}
MIN_SDK=21 VERSION_CODE="$CODE" VERSION_NAME="$NAME" sh scripts/build-apk.sh app
mkdir -p dist && cp app/build/com.infobus.live.apk "dist/BusView-$NAME.apk"
API=https://api.github.com/repos/$OWNER/$REPO
curl -s -X POST -H "Authorization: Bearer $GITHUB_TOKEN" -H "Accept: application/vnd.github+json" "$API/releases" \
  -d "{\"tag_name\":\"v$NAME\",\"name\":\"BusView $NAME\",\"body\":$(printf '%s' "$NOTES" | python3 -c 'import json,sys;print(json.dumps(sys.stdin.read()))')}}" > dist/release.json
ID=$(python3 -c "import json;print(json.load(open('dist/release.json'))['id'])")
curl -s -X POST -H "Authorization: Bearer $GITHUB_TOKEN" -H "Content-Type: application/octet-stream" \
  "$API/releases/$ID/assets?name=BusView-$NAME.apk" --data-binary "@dist/BusView-$NAME.apk" > /dev/null
python3 - "$CODE" "$NAME" "$NOTES" "$OWNER" "$REPO" <<'PY'
import json, sys, datetime
code, name, notes, owner, repo = sys.argv[1:6]
try:
    site = json.load(open('site/latest.json'))
except Exception:
    site = {}
site.update({"versionCode": int(code), "versionName": name, "notes": notes,
             "apkUrl": f"https://github.com/{owner}/{repo}/releases/download/v{name}/BusView-{name}.apk",
             "publishedAt": datetime.date.today().isoformat()})
json.dump(site, open('site/latest.json', 'w'), indent=2, ensure_ascii=False)
PY
git add site/latest.json && git commit -m "Release v$NAME" && git push
(cd site && npx -y wrangler pages deploy . --project-name busview)
echo "Released v$NAME"
