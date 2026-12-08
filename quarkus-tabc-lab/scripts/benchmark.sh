#!/usr/bin/env bash
source "$(dirname "$0")/common.sh"
[[ $# -ge 3 && $# -le 4 ]] || { echo 'Usage: scripts/benchmark.sh podman|tabc IMAGE jvm|native [RUNS]' >&2; exit 2; }
engine=$1 image=$2 variant=$3 runs=${4:-10}
[[ $engine == podman || $engine == tabc ]] && [[ $variant == jvm || $variant == native ]] \
    && [[ $runs =~ ^[1-9][0-9]{0,2}$ ]] || { echo 'Invalid engine, variant, or repetition count (1..999).' >&2; exit 2; }
setup_runs benchmark
samples="$output/samples.jsonl"
touch "$samples"
one_sample() {
    jq -cn --argjson run "$run" --arg metric "$1" --argjson value "$2" \
        '{run:$run,metric:$metric,value:$value}' >> "$samples"
}

# Prepare the image before starting the timer. tabc checks the registry on an
# explicit pull, then uses its cache on each run. Podman requires a local image.
prepared_at=$(now_ms)
prepare_exit=0
if [[ $engine == podman ]]; then
    operation=podman_local_image_inspect
    bounded "$lab_timeout" podman image inspect "$image" | jq -e '.[0] | select(.Os=="linux" and .Architecture=="arm64")
        | {id:.Id,platform:(.Os+"/"+.Architecture),podmanImageSizeBytes:.Size,digest:.Digest}' > "$output/image.json" || prepare_exit=$?
else
    operation=tabc_registry_pull_cache_refresh
    bounded "$lab_timeout" tabc pull "$image" > "$output/pull.log" 2>&1 || prepare_exit=$?
fi
jq -n --arg operation "$operation" --argjson elapsed "$(( $(now_ms) - prepared_at ))" --argjson code "$prepare_exit" \
    '{operation:$operation,elapsedMs:$elapsed,exitCode:$code}' > "$output/preparation.json"
if (( prepare_exit != 0 )); then
    echo "Image preparation failed. See $output/preparation.json and the runtime diagnostics." >&2
    exit "$prepare_exit"
fi
if [[ $engine == tabc ]]; then
    # In v1.2.0 the cache records point to the uncompressed layer tar streams.
    case $(uname -s) in
        Darwin) cache="$HOME/Library/Caches/tabc/images";;
        *) cache="${XDG_CACHE_HOME:-$HOME/.cache}/tabc/images";;
    esac
    for record in "$cache"/*.json; do
        [[ -f $record ]] || continue
        if jq -e --arg image "$image" '.Reference == $image' "$record" >/dev/null; then
            bytes=0
            while IFS= read -r layer; do bytes=$((bytes + $(wc -c < "$layer"))); done < <(jq -r '.Layers[]' "$record")
            jq --argjson bytes "$bytes" '{id:.ID,reference:.Reference,uncompressedLayerTarBytes:$bytes}' "$record" > "$output/image.json"
            break
        fi
    done
fi

url="http://127.0.0.1:$port"
host_pid=${LAB_HOST_PID:-}
if [[ -n $host_pid ]]; then
    [[ $engine == podman && $host_pid =~ ^[1-9][0-9]*$ ]] || { echo 'LAB_HOST_PID requires Podman and a host process ID.' >&2; exit 2; }
fi

timed_request() {
    local path=$1 verify=$2 seconds
    seconds=$(request -o "$output/response.json" -w '%{time_total}' "$url/$path") || return 1
    jq -e "$verify" "$output/response.json" >/dev/null || return 1
    # jq numbers do not allow leading zeros in decimals, curl uses 0.xxxxxx.
    jq -cn --argjson run "$run" --arg metric "${path}_http_ms" --arg seconds "$seconds" \
        '{run:$run,metric:$metric,value:(($seconds | tonumber)*1000)}' >> "$samples"
}
check_variant() {
    jq -e --arg variant "$variant" '.packaging==$variant' "$1" >/dev/null || {
        echo "/info did not report requested packaging $variant." >&2; return 1;
    }
}

run_one() {
    local base before after pid i
    base="$output/run-$run"
    before=''
    if [[ -n $host_pid ]]; then before=$(tree_rss_kib "$host_pid") || return 1; fi
    launch "run-$run" "$port" || return 1
    wait_ready "$url" "$launcher" "$base-info.json" || return 1
    one_sample launch_to_ready_ms "$(( $(now_ms) - launch_tick ))"
    check_variant "$base-info.json" || return 1
    request "$url/counter" > "$base-counter.json" || return 1
    jq -e '.value==0' "$base-counter.json" >/dev/null || return 1
    for i in {1..5}; do
        request "$url/info" >/dev/null && request "$url/compute" | jq -e "$compute_filter" >/dev/null || return 1
    done
    for i in {1..20}; do
        timed_request info "$info_filter" && timed_request compute "$compute_filter" || return 1
    done
    if [[ $engine == tabc ]]; then
        pid=$(tabc_field "$prefix-run-$run" 3) || return 1
        if [[ -n $pid ]] && after=$(tree_rss_kib "$pid"); then one_sample tabc_tree_rss_kib "$after"; fi
    elif [[ -n $host_pid ]]; then
        after=$(tree_rss_kib "$host_pid") || return 1
        one_sample podman_host_tree_rss_kib "$after"
        one_sample podman_host_tree_delta_kib "$((after - before))"
    fi
    stop_all || return 1
}

status=0
for ((run=1; run<=runs; run++)); do
    if run_one ; then
        result=passed
    else
        result=failed
        status=1
    fi
    jq -cn --argjson run "$run" --arg result "$result" '{run:$run,result:$result}' >> "$output/runs.jsonl"
    if (( status != 0 )); then echo "Run $run failed. Inspect $output/run-$run.log." >&2; break; fi
done
# Summaries include only complete runs. Preserve partial samples separately.
jq -s --slurpfile runs "$output/runs.jsonl" --argjson requested "$runs" '
    def median: sort | if length % 2 == 1 then .[length/2|floor] else (.[length/2-1] + .[length/2])/2 end;
    ($runs | map(select(.result=="passed").run)) as $passed |
    {requested:$requested,attempted:($runs|length),passed:($passed|length),
     metrics:(map(select(.run as $r | $passed | index($r))) | group_by(.metric)
       | map({metric:.[0].metric,n:length,min:(map(.value)|min),median:(map(.value)|median),max:(map(.value)|max)}))}' \
    "$samples" | tee "$output/summary.json"
exit "$status"
