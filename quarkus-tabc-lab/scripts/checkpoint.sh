#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"
[[ $# == 1 ]] || { echo 'Usage: scripts/checkpoint.sh IMAGE' >&2; exit 2; }
engine=tabc
image=$1
setup_runs checkpoint

# A separate 0700 directory keeps process memory out of the results folder.
scratch=$(mktemp -d /tmp/quarkus-checkpoint.XXXXXX)
snapshot="$scratch/warm.snap"
url="http://127.0.0.1:$port"
state() {
    local label=$1 base=$2
    request "$base/info" > "$output/$label-info.json"
    request "$base/counter" > "$output/$label-counter.json"
    request "$base/compute" > "$output/$label-compute.json"
    jq -e "$info_filter" "$output/$label-info.json" >/dev/null
    jq -e "$compute_filter" "$output/$label-compute.json" >/dev/null
}
assert_value() {
    jq -e --argjson expected "$2" '.value == $expected' "$output/$1-counter.json" >/dev/null || {
        echo "$1 counter differs from expected $2." >&2; exit 1;
    }
}
assert_copy() {
    local label=$1 file="$output/$1-info.json"
    jq -e --slurpfile original "$output/warm-info.json" \
        '[.startedAt,.instanceId,.packaging] == ($original[0] | [.startedAt,.instanceId,.packaging])' "$file" >/dev/null \
        || { echo "$label failed identity check." >&2; exit 1; }
    assert_value "$label" 42
}

launch original "$port"
wait_ready "$url" "$launcher" "$output/original-ready.json"
state initial "$url"
assert_value initial 0
for ((i=1; i<=42; i++)); do
    [[ $(counter "$url" POST) == "$i" ]] || { echo "Increment $i failed." >&2; exit 1; }
done
state warm "$url"
assert_value warm 42
stamp=$(now_ms)
bounded "$lab_timeout" tabc park "$prefix-original" "$snapshot" > "$output/park.log" 2>&1
duration=$(( $(now_ms) - stamp ))
bytes=$(wc -c < "$snapshot")
jq -n --argjson ms "$duration" --argjson bytes "$bytes" '{parkMs:$ms,fileBytes:$bytes}' > "$output/park.json"
state original-after-park "$url"
assert_copy original-after-park

for clone in 1 2; do
    clone_port=$((port + clone))
    clone_url="http://127.0.0.1:$clone_port"
    launch "clone-$clone" "$clone_port" restore
    wait_ready "$clone_url" "$launcher" "$output/clone-$clone-ready.json"
    duration=$(( $(now_ms) - launch_tick ))
    jq -n --argjson ms "$duration" '{restoreToReadyMs:$ms}' > "$output/clone-$clone-time.json"
    state "clone-$clone" "$clone_url"
    assert_copy "clone-$clone"
done

[[ $(counter "http://127.0.0.1:$((port+1))" POST) == 43 ]]
state clone-1-after-write "http://127.0.0.1:$((port+1))"
state clone-2-after-write "http://127.0.0.1:$((port+2))"
state original-after-write "$url"
assert_value clone-1-after-write 43
assert_copy clone-2-after-write
assert_copy original-after-write
stop_all

launch fresh "$port"
wait_ready "$url" "$launcher" "$output/fresh-ready.json"
state fresh "$url"
assert_value fresh 0
jq -e --slurpfile original "$output/warm-info.json" \
    '.instanceId != $original[0].instanceId and .startedAt != $original[0].startedAt' \
    "$output/fresh-info.json" >/dev/null || { echo 'Fresh start reused the saved identity.' >&2; exit 1; }
echo 'Verified two independent restores at 42, one increment to 43 and a fresh start at 0.'
