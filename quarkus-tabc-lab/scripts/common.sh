# Shared by the Bash probes. The client and the container run on the same host.
set -euo pipefail

info_filter='(.instanceId | type == "string" and test("^[0-9a-fA-F]{8}-([0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}$"))
  and (.startedAt | type == "string" and length > 0)
  and (.packaging == "jvm" or .packaging == "native")'
compute_filter='.iterations == 1000000 and .checksum == "d29f3f05"'
lab_timeout=${LAB_TIMEOUT:-120}
[[ $lab_timeout =~ ^[1-9][0-9]{0,3}$ ]] || { echo 'LAB_TIMEOUT must be 1..9999 seconds.' >&2; exit 2; }

# milliseconds on a monotonic clock, including across child processes
now_ms() { perl -MTime::HiRes=clock_gettime,CLOCK_MONOTONIC -e 'printf "%.0f", 1000 * clock_gettime(CLOCK_MONOTONIC)'; }

# Bound control-plane calls independently of HTTP readiness.
bounded() { perl -e 'alarm shift; exec @ARGV or die "exec: $!"' "$@"; }

request() {
    curl --noproxy '*' --fail --silent --show-error --connect-timeout 2 --max-time 10 "$@"
}

counter() { request -X "${2:-GET}" "$1/counter" | jq -er '.value | numbers | select(. >= 0 and floor == .)'; }
identity() { request "$1/info" | jq -ceS '[.startedAt, .instanceId]'; }

require_free_port() {
    perl -MIO::Socket::INET -e '
      IO::Socket::INET->new(LocalAddr => "127.0.0.1", LocalPort => shift,
        Listen => 1, ReuseAddr => 1) or die "Cannot bind test port: $!\n"' "$1"
}

setup_runs() {
    umask 077
    port=${LAB_PORT:-18080}
    [[ $port =~ ^[1-9][0-9]{0,4}$ && $port -le 65532 ]] || { echo 'LAB_PORT must be 1..65532.' >&2; exit 2; }
    mkdir -p "${LAB_OUTPUT_DIR:-target/lab-runs}"
    output=$(mktemp -d "${LAB_OUTPUT_DIR:-target/lab-runs}/$1.XXXXXX")
    prefix=tmt-${output##*/}
    echo "Results in $output" >&2
    names=()
    pids=()
    ports=()
    snapshot=''
    trap cleanup EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    "$engine" --version > "$output/runtime-version.txt"
    jq -n --arg image "$image" --arg runtime "$engine" --arg host "$(uname -smr)" \
        --arg captured "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" --argjson timeout "$lab_timeout" \
        '{image:$image,runtime:$runtime,host:$host,capturedAt:$captured,readinessTimeoutSeconds:$timeout,cpus:2,memoryMiB:1024}' \
        > "$output/environment.json"
}

# Both engines attach in the foreground. Give each container a unique name so
# cleanup can reach its supervisor even if the foreground command gets stuck.
launch() {
    local suffix=$1 host_port=$2
    shift 2
    local name="$prefix-$suffix"
    require_free_port "$host_port" || return 1
    launch_tick=$(now_ms)
    if [[ ${1:-} == restore ]]; then
        tabc restore --name "$name" -p "127.0.0.1:$host_port:8080" "$snapshot" > "$output/$suffix.log" 2>&1 &
    elif [[ $engine == podman ]]; then
        podman run --pull=never --rm --name "$name" --platform linux/arm64 --cpus 2 -m 1g \
            -p "127.0.0.1:$host_port:8080" "$image" > "$output/$suffix.log" 2>&1 &
    else
        tabc run --name "$name" --cpus 2 -m 1g -p "127.0.0.1:$host_port:8080" "$image" > "$output/$suffix.log" 2>&1 &
    fi
    launcher=$!
    names+=("$name")
    pids+=("$launcher")
    ports+=("$host_port")
}

tabc_field() {
    bounded 10 tabc list | awk -v name="$1" -v col="$2" '$2 == name {print $col}'
}

wait_exit() {
    local pid=$1 i
    for ((i=0; i<$2; i++)); do
        kill -0 "$pid" 2>/dev/null || return 0
        sleep .1
    done
    ! kill -0 "$pid" 2>/dev/null
}

stop_all() {
    local i pid name id supervisor status=0
    for i in "${!names[@]}"; do
        name=${names[$i]}
        pid=${pids[$i]}
        if [[ $engine == podman ]]; then
            bounded 15 podman rm --force --ignore --time 1 "$name" >/dev/null || status=1
        else
            id=$(tabc_field "$name" 1) || status=1
            supervisor=$(tabc_field "$name" 3) || status=1
            if [[ -n $id ]]; then
                # The guest receives KILL and its supervisor closes the browser.
                # The v1.2.0 supervisor waits up to five seconds for guest exit.
                bounded 10 tabc kill "$id" KILL >/dev/null 2>&1 || true
                if ! wait_exit "$pid" 70; then
                    bounded 15 tabc delete --force "$id" >/dev/null || status=1
                fi
            fi
        fi
        # A failed pull or a command still waiting for its guest can outlive
        # the named container. The PID belongs to this launch.
        if kill -0 "$pid" 2>/dev/null; then
            kill "$pid" 2>/dev/null || true
            wait_exit "$pid" 20 || kill -KILL "$pid" 2>/dev/null || true
        fi
        wait "$pid" 2>/dev/null || true
        if [[ $engine == podman ]]; then
            # The remote service could register a pending create after the
            # initial removal. Lookup is scoped to this run's unique name.
            bounded 15 podman rm --force --ignore --time 1 "$name" >/dev/null || status=1
        else
            # A supervisor can register between the first lookup and CLI exit.
            id=$(tabc_field "$name" 1) || status=1
            if [[ -n $id ]]; then bounded 15 tabc delete --force "$id" >/dev/null || status=1; fi
            if [[ -n $supervisor && $supervisor -gt 0 ]] && kill -0 "$supervisor" 2>/dev/null; then
                echo "Supervisor $supervisor for $name is still present." >&2
                status=1
            fi
        fi
        require_free_port "${ports[$i]}" || status=1
    done
    if (( status == 0 )); then names=(); pids=(); ports=(); fi
    return "$status"
}

cleanup() {
    local status=$?
    set +e
    stop_all || { echo 'Cleanup failed. Inspect the runtime and the recorded run names.' >&2; status=1; }
    if [[ -n $snapshot ]]; then
        rm -f -- "$snapshot" "$snapshot.part" || status=1
        rmdir -- "$scratch" || status=1
    fi
    exit "$status"
}

wait_ready() {
    local url=$1 pid=$2 file=$3 deadline remaining timeout
    deadline=$(( $(now_ms) + lab_timeout * 1000 ))
    while (( (remaining = deadline - $(now_ms)) > 0 )); do
        if ! kill -0 "$pid" 2>/dev/null; then echo 'Launcher exited before HTTP readiness.' >&2; return 1; fi
        (( remaining <= 15000 )) || remaining=15000
        printf -v timeout '%d.%03d' "$((remaining / 1000))" "$((remaining % 1000))"
        if curl --noproxy '*' -fsS --connect-timeout 1 --max-time "$timeout" "$url/info" -o "$file" 2>/dev/null \
            && jq -e "$info_filter" "$file" >/dev/null; then return 0; fi
        sleep .1
    done
    echo "No valid $url/info within ${lab_timeout}s." >&2
    return 1
}

# Aggregate a host process and its descendants. RSS can include shared pages
# several times. Missing process visibility produces no sample.
tree_rss_kib() {
    ps -axo pid=,ppid=,rss= | awk -v root="$1" '
      {parent[$1]=$2; rss[$1]=$3}
      END {
        if (!(root in rss)) exit 1
        for (p in rss) {
          walk=p
          while (walk in parent && walk != root && walk != parent[walk]) walk=parent[walk]
          if (walk == root) total+=rss[p]
        }
        print total
      }'
}
