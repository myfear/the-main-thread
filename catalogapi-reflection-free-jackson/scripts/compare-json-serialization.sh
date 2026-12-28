#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

mode=${1:-baseline}
case "$mode" in
  baseline|reflection-free) ;;
  *) echo "Use baseline or reflection-free" >&2; exit 2 ;;
esac
command -v hey >/dev/null || { echo "Install hey to run the comparison." >&2; exit 1; }

./mvnw clean package -DskipTests "-Dquarkus.profile=benchmark,$mode"
java -cp 'target/quarkus-app/lib/main/*' scripts/CatalogBenchmark.java "$mode" "${PORT:-8381}"
