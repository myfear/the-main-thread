#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"
[[ $# == 1 ]] || { echo 'Usage: scripts/smoke.sh http://127.0.0.1:8080' >&2; exit 2; }
url=${1%/}
info=$(request "$url/info")
jq -e "$info_filter" <<< "$info" >/dev/null
before=$(counter "$url")
after=$(counter "$url" POST)
[[ $after == $((before + 1)) && $(counter "$url") == "$after" ]] || { echo 'Counter increment failed.' >&2; exit 1; }
[[ $(identity "$url") == "$(jq -cS '[.startedAt, .instanceId]' <<< "$info")" ]] || { echo 'Instance identity changed.' >&2; exit 1; }
request "$url/compute" | jq -e "$compute_filter" >/dev/null
jq -n --argjson info "$info" --argjson before "$before" --argjson after "$after" \
    '{info:$info,counterBefore:$before,counterAfter:$after,checksum:"d29f3f05"}'
