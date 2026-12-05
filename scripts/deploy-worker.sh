#!/bin/sh
# Deploys the BusView relay: ensures the D1 database + schema, uploads the Worker with its binding and cron, sets the secret.
# usage: CLOUDFLARE_API_TOKEN=... CLOUDFLARE_ACCOUNT_ID=... GITHUB_TOKEN=... sh scripts/deploy-worker.sh
set -eu
CF=${CLOUDFLARE_API_TOKEN:?}; ACC=${CLOUDFLARE_ACCOUNT_ID:?}; GH=${GITHUB_TOKEN:?}
API=https://api.cloudflare.com/client/v4/accounts/$ACC
NAME=busview-report; DB=busview
j() { python3 -c "import json,sys; d=json.load(sys.stdin); $1"; }
echo "== D1 database"
DBID=$(curl -s -H "Authorization: Bearer $CF" "$API/d1/database" | j "print(next((x['uuid'] for x in d['result'] if x['name']=='$DB'), ''))")
if [ -z "$DBID" ]; then
  DBID=$(curl -s -X POST -H "Authorization: Bearer $CF" -H "Content-Type: application/json" "$API/d1/database" -d "{\"name\":\"$DB\"}" | j "print(d['result']['uuid'])")
  echo "created $DB ($DBID)"
else echo "exists $DB ($DBID)"; fi
echo "== schema"
SQL=$(python3 -c "import json; print(json.dumps(open('worker/schema.sql').read()))")
curl -s -X POST -H "Authorization: Bearer $CF" -H "Content-Type: application/json" "$API/d1/database/$DBID/query" -d "{\"sql\": $SQL}" | j "print('ok' if d.get('success') else d.get('errors'))"
echo "== worker upload"
cd worker
curl -s -X PUT -H "Authorization: Bearer $CF" "$API/workers/scripts/$NAME" \
  -F "metadata={\"main_module\":\"worker.js\",\"compatibility_date\":\"2025-01-01\",\"bindings\":[{\"type\":\"plain_text\",\"name\":\"GITHUB_REPO\",\"text\":\"amblesoul/BusView\"},{\"type\":\"d1\",\"name\":\"DB\",\"id\":\"$DBID\"}]};type=application/json" \
  -F 'worker.js=@worker.js;type=application/javascript+module' \
  -F 'store.mjs=@store.mjs;type=application/javascript+module' | j "print('uploaded' if d.get('success') else d.get('errors'))"
echo "== secret"
curl -s -X PUT -H "Authorization: Bearer $CF" -H "Content-Type: application/json" "$API/workers/scripts/$NAME/secrets" -d "{\"name\":\"GITHUB_TOKEN\",\"text\":\"$GH\",\"type\":\"secret_text\"}" | j "print('ok' if d.get('success') else d.get('errors'))"
echo "== cron (daily cleanup of expired locations, 03:10 UTC)"
curl -s -X PUT -H "Authorization: Bearer $CF" -H "Content-Type: application/json" "$API/workers/scripts/$NAME/schedules" -d '[{"cron":"10 3 * * *"}]' | j "print('ok' if d.get('success') else d.get('errors'))"
echo "deployed: https://$NAME.amble-soul-1.workers.dev"
