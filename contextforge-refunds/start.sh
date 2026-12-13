#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

for tool in podman-compose curl openssl jq; do
    command -v "$tool" >/dev/null || { echo "Missing command: $tool" >&2; exit 1; }
done
./scripts/credentials.sh
(cd refund-service && ./mvnw -B -ntp verify)
podman-compose up -d --build
for attempt in {1..60}; do
    if curl -fs --max-time 2 http://127.0.0.1:4455/health >/dev/null &&
        curl -fs --max-time 2 http://127.0.0.1:8096/evidence >/dev/null; then
        ./scripts/setup-users.sh
        exec ./scripts/setup-tools.sh
    fi
    sleep 1
done
echo 'Startup timed out. Inspect podman-compose logs.' >&2
exit 1
