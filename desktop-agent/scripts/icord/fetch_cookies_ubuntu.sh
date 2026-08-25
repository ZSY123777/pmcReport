#!/usr/bin/env bash
# scripts/icord -> desktop-agent 根目录
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
BASE_URL="${EXECUTOR_URL:-http://127.0.0.1:18080}"
BASE_URL="${BASE_URL%/}"
USERNAME="${ICORD_USERNAME:-jinrong.lai}"
PORTAL_URL="${ICORD_PORTAL_URL:-https://portal.innolight.com:50001/go/iCoRD}"

payload=$(cat <<EOF
{"username":"$USERNAME","password_credential_id":"IPORTAL_PASSWORD","portal_url":"$PORTAL_URL"}
EOF
)

echo "[ubuntu] POST $BASE_URL/browser/fetch_icord_cookies"
curl -sS -m 200 -X POST "$BASE_URL/browser/fetch_icord_cookies" \
  -H "Content-Type: application/json" \
  -d "$payload"
echo
