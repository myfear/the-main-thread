#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd -P)
cd "$root"
tmp=$(mktemp -d "${TMPDIR:-/tmp}/approval-check.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
export BLOOD_NO_VERDICT_CACHE=1

blood --version | tee "$tmp/version"
grep -q '^blood 0\.0\.27 ' "$tmp/version"
mkdir "$tmp/run"
(
    cd blood
    blood check
    blood test --show-output 2>&1 | tee "$tmp/blood.log"
    grep -Fq 'executed=7 passed=7 failed=0 skipped=0 refused=0' "$tmp/blood.log"
    grep -Fq 'Proved states=3 edges=9 depth=3' "$tmp/blood.log"
    blood run -- ../scenarios/stale.txt "$tmp/run"
    blood build -o "$tmp/workflow"
)
diff -u scenarios/stale.trace "$tmp/run/trace.txt"
cmp scenarios/stale.body "$tmp/run/published.txt"
(
    cd java
    ./mvnw --version | tee "$tmp/maven.log"
    grep -q 'Java version: 25[.,]' "$tmp/maven.log"
    ./mvnw clean verify
    for report in surefire:DocumentTest:2 surefire:PublisherTest:4 failsafe:WorkflowIT:2; do
        IFS=: read -r plugin suite count <<< "$report"
        grep -Fq "Tests run: $count, Failures: 0, Errors: 0, Skipped: 0" \
            "target/$plugin-reports/org.acme.$suite.txt"
    done
)

launch() {
    local app=$1
    shift
    if [[ $app == blood ]]; then
        "$tmp/workflow" "$@"
    else
        java -jar "$root/java/target/quarkus-app/quarkus-run.jar" "$@"
    fi
}

for name in stale prefix draft ordinary repeat edits terminal same; do
    base="scenarios/$name"
    for app in blood java; do
        out="$tmp/$app-$name"
        mkdir "$out"
        launch "$app" "$base.txt" "$out"
        diff -u "$base.trace" "$out/trace.txt"
        if [[ -f $base.absent ]]; then
            [[ ! -e $out/published.txt && ! -e $base.body ]]
        else
            cmp "$base.body" "$out/published.txt"
        fi
    done
    diff -ru "$tmp/blood-$name" "$tmp/java-$name"
    echo "matched $name"
done

failure() {
    local app=$1 code=$2 message=$3 rc=0
    shift 3
    launch "$app" "$@" > "$tmp/error" 2>&1 || rc=$?
    if [[ $rc != "$code" ]] || ! grep -Fq "$message" "$tmp/error"; then
        cat "$tmp/error" >&2
        echo "Expected $app to exit $code with $message, got $rc" >&2
        exit 1
    fi
    # Failed actions must never produce a success record.
    if [[ $# == 2 ]]; then
        [[ ! -f $2/trace.txt && ! -f $2/published.txt ]]
    fi
}

printf '\377\n' > "$tmp/invalid-utf8"
for app in blood java; do
    failure "$app" 2 'usage: workflow'
    failure "$app" 2 'invalid action at line 2' scenarios/unknown.txt "$(mktemp -d "$tmp/out.XXXXXX")"
    failure "$app" 2 'invalid action at line 1' scenarios/missing-body.txt "$(mktemp -d "$tmp/out.XXXXXX")"
    for file in missing invalid-utf8; do
        failure "$app" 2 'cannot read UTF-8 scenario' "$tmp/$file" "$(mktemp -d "$tmp/out.XXXXXX")"
    done
    blocked="$tmp/$app-file"
    printf 'first' > "$blocked"
    failure "$app" 1 'published.txt' scenarios/ordinary.txt "$blocked"
    [[ $(cat "$blocked") == first ]]
    conflict="$tmp/$app-conflict"
    mkdir -p "$conflict/published.txt"
    failure "$app" 1 'published.txt' scenarios/ordinary.txt "$conflict"
    [[ -d $conflict/published.txt ]]
    failure "$app" 1 'trace.txt' scenarios/draft.txt "$(mktemp "$tmp/file.XXXXXX")"
    echo "checked 8 failure cases for $app"
done

"$root/experiments/run.sh"
echo 'Verified both applications, eight scenarios, failure handling and compiler experiments.'
