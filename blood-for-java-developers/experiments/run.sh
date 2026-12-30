#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd -P)
root=$(dirname "$here")
tmp=$(mktemp -d "${TMPDIR:-/tmp}/approval-experiments.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
export BLOOD_NO_VERDICT_CACHE=1

# Only the intended diagnostic counts. A parse error or a failed build is not evidence.
expect_failure() {
    local expected=$1 rc=0
    shift
    "$@" > "$tmp/failure" 2>&1 || rc=$?
    if [[ $rc != 1 ]] || ! grep -F "$expected" "$tmp/failure"; then
        cat "$tmp/failure" >&2
        echo "Expected exit 1 and $expected, got exit $rc from $*" >&2
        exit 1
    fi
}

mkdir "$tmp/probe"
cd "$tmp/probe"
echo 'Package { name: "probe", entry: "probe.main" }' > package.blood
cp "$here/clock.blood" main.blood
blood check
patch -p0 < "$here/clock.patch"
expect_failure 'rejected service_wiring: this call needs `std.sys.Clock`' blood check
grep -Fq '(probe.save_note)' "$tmp/failure"

sed '4s/std.sys.Fs }/std.sys.Fs, std.sys.Clock }/' main.blood > helper
cp helper main.blood
expect_failure 'rejected service_wiring: this call needs `std.sys.Clock`' blood check
grep -Fq '(probe.archive)' "$tmp/failure"
sed '11s/std.sys.Fs }/std.sys.Fs, std.sys.Clock }/' helper > main.blood
blood check
blood run
sed '12s|save_note("a.txt", b"hi")?|provide { std.sys.Clock.Fixed } { save_note("a.txt", b"hi")? }|' helper > main.blood
blood check
blood run

cp "$here/owner.blood" main.blood
blood check
blood run
patch -p0 < "$here/owner.patch"
expect_failure 'rejected use_after_move: use of moved value `bytes`' blood check
sed 's/consume(move bytes)/consume(bytes.clone())/' main.blood > repaired
cp repaired main.blood
blood check
blood run

cp "$here/SaveNote.java" .
javac --release 25 SaveNote.java
java SaveNote before.txt
sed 's/Instant.EPOCH/Instant.now()/' "$here/SaveNote.java" > SaveNote.java
javac --release 25 SaveNote.java
java SaveNote after.txt
cmp before.txt after.txt
echo 'Both Java signatures compiled and ran.'

mkdir "$tmp/blood" "$tmp/java" "$tmp/bad-blood" "$tmp/bad-java"
cp "$root"/blood/*.blood "$root/blood/package.lock" "$tmp/blood/"
cp -R "$root"/java/{pom.xml,src,mvnw,.mvn} "$tmp/java/"
cd "$tmp/blood"
sed 's/let ts = std.sys.Clock.now()/let ts: u64 = 0/' "$root/blood/save.blood" > save.blood
blood test -k 'save a note'
expect_failure '0 != 37' blood test -k 'timestamp follows'
cp "$root/blood/save.blood" .
sed 's/max_states: .Some(32)/max_states: .Some(1)/' "$root/blood/model_tests.blood" > model_tests.blood
expect_failure 'expected proved, got bounded at 1 states' blood test -k 'finite review model'
cp "$root/blood/model_tests.blood" .
patch -p0 < "$here/stale-blood.patch"
blood check
expect_failure 'trace: action=APPROVE, action=EDIT, action=PUBLISH' blood test -k 'generated histories'
expect_failure 'review breaks publication custom:stale-approval after 3 steps APPROVE EDIT PUBLISH' blood test -k 'finite review model'
blood run -- "$root/scenarios/prefix.txt" "$tmp/bad-blood"

cd "$tmp/java"
patch -p0 < "$here/stale-java.patch"
expect_failure 'stale publication in trial 1' ./mvnw -Dtest=DocumentTest#generatedHistories test
grep -Fq 'Tests run: 1, Failures: 1, Errors: 0, Skipped: 0' "$tmp/failure"
./mvnw -q -DskipTests package
java -jar target/quarkus-app/quarkus-run.jar "$root/scenarios/prefix.txt" "$tmp/bad-java"
for dir in "$tmp/bad-blood" "$tmp/bad-java"; do
    diff -u "$here/prefix-mutant.trace" "$dir/trace.txt"
    cmp "$root/scenarios/stale.body" "$dir/published.txt"
done
echo 'Both mutants published B under approval 1. Both history checks caught them.'
