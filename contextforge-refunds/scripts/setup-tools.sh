#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/admin.sh

existing=$(admin /tools)
jq -c '.[]' tools.json | while IFS= read -r tool; do
    name=$(jq -r '.name' <<< "$tool")
    id=$(jq -r --arg name "$name" '.[] | select(.originalName == $name) | .id' <<< "$existing")
    if [[ -z "$id" ]]; then
        admin /tools -d "{\"tool\":$tool}"
    else
        admin "/tools/$id" -X PUT -d "$tool"
    fi | jq -e '{name, url, integrationType, requestType}'
done
