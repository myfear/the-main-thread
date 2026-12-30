# Blood for Java Developers

Run the document approval example from [Blood for Java Developers: Making Side Effects Visible](https://www.the-main-thread.com/p/blood-for-java-developers). Compare a native Blood program with a Java 25 Quarkus command. Both read the same scenario and write the same trace. Stop after the first publication attempt to see why checking only the final file can miss a bug.

## Prerequisites

- Use Bash, Git, `patch`, `diff`, `cmp` and standard Unix tools. The scripts target macOS and Linux. The example was tested on macOS 27.3.1 arm64.
- Install a [JDK 25](https://adoptium.net/temurin/releases/?version=25) and set `JAVA_HOME` and `PATH` to it. Tested with Temurin 25.0.4.1+1. The wrapper downloads Maven 3.9.16. The project pins Quarkus 4.0.2.1. You don't need the Quarkus CLI to run it.
- Use [Blood 0.0.27](https://github.com/anomalyco/blood/releases/tag/v0.0.27). Check the [host requirements](https://github.com/anomalyco/blood/blob/v0.0.27/README.md#get-started) first. Use Apple Silicon with macOS 15+ and Xcode Command Line Tools, or supported Linux x86-64 or arm64 hardware with glibc 2.27+ and Clang 16+. Blood is pre-alpha.
- Allow network access for the first build. Blood fetches the locked `verify` test dependency from GitHub. No database, container or running service is needed.

If you need Blood, download and inspect the [official installer](https://blood-lang.org/install.sh). To keep the compiler local to this shell session, use a temporary installation directory. The installer checks the archive against the release's SHA-256 list. The directory can be removed after the session.

```bash
tools=$(mktemp -d)
curl -fLsS https://blood-lang.org/install.sh -o "$tools/install.sh"
less "$tools/install.sh"
```

After reviewing the script, install the pinned release.

```bash
sh "$tools/install.sh" --version 0.0.27 --root "$tools/tc"
export PATH="$tools/tc/bin:$PATH"
blood --version
java -version
```

## Verify everything

Start in `blood-for-java-developers`. Run all commands below from this directory. The parentheses keep directory changes local to each command.

```bash
./verify.sh
```

The script builds both programs, runs the tests, compares eight scenarios with their expected traces and bytes, and checks eight error cases per program. It then applies deliberately broken changes in temporary directories. Expect compiler refusals and failing assertions **inside those experiments**. The script checks their messages and exit codes. A complete run ends with `Verified both applications, eight scenarios, failure handling and compiler experiments.`

## Run Blood

```bash
out=$(mktemp -d)
(cd blood && blood check && blood test)
(cd blood && blood run -- ../scenarios/stale.txt "$out")
cat "$out/trace.txt"
cmp scenarios/stale.body "$out/published.txt"
```

To build the executable and try the shorter input directly, use a new directory for the output.

```bash
bin=$(mktemp -d)
short=$(mktemp -d)
(cd blood && blood build -o "$bin/workflow")
"$bin/workflow" scenarios/prefix.txt "$short"
diff -u scenarios/prefix.trace "$short/trace.txt"
test ! -e "$short/published.txt"
```

## Run Java

```bash
(cd java && ./mvnw --version && ./mvnw clean verify)
out=$(mktemp -d)
java -jar java/target/quarkus-app/quarkus-run.jar scenarios/stale.txt "$out"
cat "$out/trace.txt"
cmp scenarios/stale.body "$out/published.txt"
```

Keep the entire `java/target/quarkus-app/` directory together. To try dev mode with the same input, use an output path without spaces and press `q` when Quarkus offers to restart.

```bash
dev=$(mktemp -d)
(cd java && ./mvnw quarkus:dev -Ddebug=false -Dquarkus.args="../scenarios/stale.txt $dev")
diff -u scenarios/stale.trace "$dev/trace.txt"
```

## Read the results

Both commands take `SCENARIO OUTPUT_DIR`, in that order. Create a fresh, empty directory for each run. Each line in the UTF-8 input is `APPROVE`, `EDIT` followed by a space and a nonempty body, or `PUBLISH`. Use LF or CRLF line endings. There are no comments or blank commands.

The starting body is `A` at revision 1. Only a draft can be approved. Every edit increments the revision and clears the approval, even when the text repeats. Approval must match the current revision for publication. All actions after publication are rejected. Rejections preserve state and the next line runs.

For `scenarios/stale.txt`, `trace.txt` contains the step, action, result, state, revision and approved revision. A dash means no approval.

```text
1 APPROVE OK APPROVED 1 1
2 EDIT OK DRAFT 2 -
3 PUBLISH REJECTED DRAFT 2 -
4 APPROVE OK APPROVED 2 2
5 PUBLISH OK PUBLISHED 2 2
```

`published.txt` contains only `B` without a newline. In `prefix.txt` the input stops after step 3. There must be no `published.txt` in that output directory. Both runs exit 0. The save functions return clock readings to the caller. The trace deliberately omits them.

## Troubleshooting

- Exit 2 indicates a usage error, unreadable input, invalid UTF-8 or an invalid action. Check the path, letter case and the space after `EDIT`.
- Exit 1 indicates an output error. Check that the directory already exists, is writable and supports atomic moves. The Java version fails if the provider refuses atomic replacement. Neither program rolls back an earlier publication if a later input or trace operation fails. Discard partial output and retry in a new directory.
- If the build reports a different compiler version, check `blood --version` from the companion root and `(cd java && ./mvnw --version)`. Put the pinned Blood compiler and JDK 25 first on `PATH`. Check `JAVA_HOME` too.
- To inspect the failures separately, run `./experiments/run.sh`. See [Verification and limits](VERIFICATION.md) for individual commands, seeds, diagnostics and the finite model.
