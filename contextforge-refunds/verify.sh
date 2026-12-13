#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

echo "Resetting the simulated orders, request log and refund ledger for this run."
podman-compose restart refunds
for attempt in {1..30}; do
    if curl -fs --max-time 2 http://127.0.0.1:8096/evidence |
        jq -e '.requests == [] and .refunds == []' >/dev/null; then
        (cd refund-service && ./mvnw -B -ntp -f ../checks/pom.xml test)
        jq -r '
          def outcome:
            .gateway.body |
            if has("validated") then "validated=\(.validated)"
            elif .error then .error.message
            elif .detail then .detail
            elif .result.isError then (.result.content[0].text | split(":")[0])
            else (.result.content[0].text | fromjson | .status) end;
          (["Scenario","Action","Gateway result","Quarkus HTTP","New refunds"],
           (.observations[] | [.scenario,.operation,outcome,(.backendRequests[0].status // "-"),.refundsAdded])) | @tsv
        ' checks/target/refund-run.json
        exit 0
    fi
    sleep 1
done
echo 'No fresh ledger available. Check podman-compose logs refunds.' >&2
exit 1
