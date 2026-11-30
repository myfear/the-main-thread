#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
root=$PWD
java_bin=${JAVA_HOME:+$JAVA_HOME/bin/}java
if ! "$java_bin" -version 2>&1 | head -1 | grep -q '"26\.'; then
    echo 'Set JAVA_HOME to a Java 26 JDK before profiling.' >&2
    exit 1
fi
if [[ ! -x /usr/bin/time ]]; then
    echo 'This script requires /usr/bin/time with the POSIX -p option.' >&2
    exit 1
fi

# A new directory prevents accidental replacement of an earlier experiment.
mkdir -p "$root/results"
if [[ $# -gt 1 ]]; then
    echo 'Usage: scripts/profile.sh [new-results-directory]' >&2
    exit 1
elif [[ $# -eq 1 ]]; then
    mkdir "$1"
    session=$(cd "$1" && pwd)
else
    session=$(mktemp -d "$root/results/run-$(date -u +%Y%m%dT%H%M%SZ)-XXXXXX")
fi
echo "Results: $session"
mkdir "$session/inputs"
cp pom.xml mvnw mvnw.cmd "$session/inputs/"
cp -R .mvn src scripts "$session/inputs/"
{
    echo "Recorded UTC: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
    uname -srm
    "$java_bin" -version
    ./mvnw -v
    if [[ $(uname -s) == Darwin ]]; then
        sysctl -n machdep.cpu.brand_string hw.memsize hw.ncpu || true
    elif command -v lscpu >/dev/null; then
        lscpu
    fi
    echo 'Order: warmup; (clean, repeated, skip-tests) three times.'
    echo 'One Maven process per run; no -T or Maven daemon.'
    echo 'Only -B and -ntp added for noninteractive, compact logs.'
    echo 'Metrics: final package augmentation; test augmentation can be overwritten.'
} > "$session/environment.txt" 2>&1

run_build() {
    local label=$1
    shift
    local destination="$session/$label"
    mkdir -p "$destination"
    # Remove only previous reports. Retain compiled classes for the repeated build.
    rm -f target/execution-metrics.json target/build-metrics.json
    rm -rf target/timeline target/surefire-reports
    printf './mvnw -B -ntp' > "$destination/command.txt"
    printf ' %s' "$@" >> "$destination/command.txt"
    printf '\n' >> "$destination/command.txt"
    date -u +%Y-%m-%dT%H:%M:%SZ > "$destination/started-utc.txt"
    echo "Running $label"
    local status=0
    # Keep both Maven streams in build.log and only POSIX timing in time.txt.
    # The timer covers the wrapper process through exit, excluding report copying.
    LC_ALL=C /usr/bin/time -p sh -c 'log=$1; shift; exec ./mvnw -B -ntp "$@" >"$log" 2>&1' \
        profile "$destination/build.log" "$@" 2> "$destination/time.txt" || status=$?
    echo "$status" > "$destination/exit-code.txt"
    for report in execution-metrics.json build-metrics.json; do
        [[ ! -f target/$report ]] || cp "target/$report" "$destination/"
    done
    for report in timeline surefire-reports; do
        [[ ! -d target/$report ]] || cp -R "target/$report" "$destination/"
    done
    if [[ $status -ne 0 ]]; then
        echo "Build failed ($status). See $destination/build.log" >&2
        exit "$status"
    fi
    for report in execution-metrics.json build-metrics.json timeline/timeline.html timeline/maven-timeline.js; do
        if [[ ! -s $destination/$report ]]; then
            echo "Missing $report for $label; refusing to summarize incomplete data." >&2
            exit 1
        fi
    done
}

# Execute the real lifecycle once so test providers and Quarkus deployment
# dependencies are resolved before measurements. Keep warmup evidence separately.
run_build warmup clean package -Dquarkus.builder.metrics.enabled=true
for run in 1 2 3; do
    run_build "clean/run-$run" clean package -Dquarkus.builder.metrics.enabled=true
    run_build "repeated/run-$run" package -Dquarkus.builder.metrics.enabled=true
    run_build "skip-tests/run-$run" clean package -DskipTests -Dquarkus.builder.metrics.enabled=true
done

"$java_bin" -cp 'target/quarkus-app/lib/main/*' scripts/Summarize.java "$session"
echo "Summary: $session/summary.md"
