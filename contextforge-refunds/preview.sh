#!/usr/bin/env bash
# Preview one issueRefund input as the reviewer, without calling the issue endpoint.
set -euo pipefail
cd "$(dirname "$0")"
gateway=http://127.0.0.1:4455/v1
arguments=${1:?'Pass one JSON object with orderId, amountCents and requestId'}
body=$(jq -nc --argjson args "$arguments" '{arguments:$args}')
token=$(
    sed -n 's/^REVIEWER_PASSWORD=//p' .env |
        jq -Rc '{email:"reviewer@example.com", password:.}' |
        curl -fsS --max-time 15 -H 'Content-Type: application/json' --data-binary @- \
            "$gateway/auth/email/login" |
        jq -er '.access_token | select(length > 0)'
)
printf 'Authorization: Bearer %s\n' "$token" |
    curl -fsS --max-time 15 -H @- -H 'Content-Type: application/json' \
        "$gateway/tools/preview/issuerefund" -d "$body" | jq .
