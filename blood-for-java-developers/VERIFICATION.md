# Reproduce the approval checks

Run `./verify.sh` from the companion directory with the [README prerequisites](README.md#prerequisites). It resolves source paths from its own location. Exit 0 requires the normal builds to pass, each expected failure to be observed and both programs to match the reference files. No intentionally broken source is part of either default build.

## Tested configuration

On 2026-12-30 the host was macOS 27.3.1 on arm64. Linux was not tested. The compiler reported `blood 0.0.27 (#fcb6d629, store vintage #b6a0044a)`. The [release](https://github.com/anomalyco/blood/releases/tag/v0.0.27) macOS arm64 archive matched SHA-256 `cc95dee3f8a31e936fe7514a99278d6b0498cbb72079a117b37cb08515e1ce2a`. The package lock resolves [verify at the release commit](https://github.com/anomalyco/blood/tree/635fdfc3b31d20361847ba01d5da6d3fd8193937/pkg/verify). The compiler's build identifier and the release source commit are different identifiers.

Quarkus CLI 4.0.2 with a refreshed registry selected platform 4.0.2.1 for `arc`. The BOM and Maven plugin use that version. Maven Wrapper 3.3.4 launched Maven 3.9.16 with Temurin 25.0.4.1+1. The build targets release 25.

## What runs

- `blood/document.blood` and `java/src/main/java/org/acme/Document.java` contain the transitions. The CLI adapters handle input, storage and traces. `blood/save.blood` and `Publisher.java` return the pre-write clock reading only after the save succeeds.
- `(cd blood && blood check && blood test --show-output)` passed seven tests without skips or refusals. `blood run --` and the native executable from `blood build -o` produced the same central trace. Use the [cache override](https://github.com/anomalyco/blood/blob/v0.0.27/docs/compiler-workflow.md#the-cache) below for an empty cache outside the package. This requires downloading the locked dependency again.
- `(cd java && ./mvnw clean verify)` passed six unit tests and two [command-mode integration tests](https://quarkus.io/guides/command-mode-reference). The packaged app exited after each command. The dev-mode command in the README produced the same trace and body, then waited for a restart. Quit with `q`.
- `scenarios/` supplies independent expected traces, byte files and explicit `.absent` markers. The runner compares each executable with the reference first and then compares output directories. `stale`, `prefix`, `draft`, `ordinary`, `repeat`, `edits`, `terminal` and `same` all matched. The five-step run saved one byte, hexadecimal `42`. The three-step run left no publication.
- Per program, usage, unknown action, missing body, missing input and malformed UTF-8 exited 2. A regular file in place of the output directory, a directory at the publication path and a failed trace write exited 1. No failure case produced a successful publication trace.

```bash
cache=$(mktemp -d)
(cd blood && BLOOD_CACHE_DIR="$cache" BLOOD_NO_VERDICT_CACHE=1 blood test --show-output)
```

## Reproduce the compiler decisions

`./experiments/run.sh` makes disposable packages from `clock.blood` and `owner.blood`. It runs `blood check` on each control, applies the corresponding patch, and checks the refusal before compiling and running the repairs. These are excerpts from the 0.0.27 diagnostics.

1. With only `std.sys.Fs` declared, the constant timestamp compiled. Adding the clock read exited 1 at `main.blood:5:19` in `probe.save_note`. Declaring the service there moved the error to the call in `probe.archive` at `main.blood:12:5`, also exit 1.

   ```text
   [check] rejected service_wiring: this call needs `std.sys.Clock`, which the enclosing definition does not hold
   ```

   Propagating the requirement through `archive` and locally providing `Clock.Fixed` each exited 0. The latter fixes the choice inside the caller. The Java control compiled and ran twice with `javac --release 25 SaveNote.java` and `java SaveNote <path>`, substituting `Instant.now()` for `Instant.EPOCH` the second time.
2. After borrowing, mutating and moving a `Vec<u8>`, reusing it exited 1 at `main.blood:16:17`. The compiler also pointed to line 15.

   ```text
   [access] rejected use_after_move: use of moved value `bytes` (moved at expr 11)
   ```

   Passing a clone instead exited 0. This demonstrates one checked move. The [project documents gaps in its ownership checker](https://github.com/anomalyco/blood/blob/v0.0.27/.github/SECURITY.md).
3. Replacing the returned tick with zero passed the fixed-zero test but failed the advanced-clock test with `0 != 37`. The [live provider](https://github.com/anomalyco/blood/blob/v0.0.27/std/sys.blood#L88-L96) reads monotonic nanoseconds. The Java test uses [a fixed instant](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/time/Clock.html). Neither clock measures completion of the rename.

## Reproduce the counterexample

```bash
(cd blood && blood test -k 'generated histories')
(cd java && ./mvnw -Dtest=DocumentTest#generatedHistories test)
(cd blood && blood test -k 'finite review model' --show-output)
./experiments/run.sh
```

The first two tests replay seed 2026 and 500 histories of 12 actions each. They use independent generators. Both track accepted approvals and edits separately from the document. The experiment patches retain the previous approval and accept any recorded revision. Both altered programs compiled and saved `B` for `prefix.txt` with `3 PUBLISH OK PUBLISHED 2 1`. The corrected versions rejected that action.

- Blood's [property driver](https://github.com/anomalyco/blood/blob/v0.0.27/pkg/verify/pbt.blood) failed at trial 2 and reduced the input to draws `[0, 1, 2]` after 21 shrink replays. The resulting actions were `APPROVE EDIT PUBLISH`.
- The Java assertion failed on trial 1 with `[PUBLISH] [EDIT B] [EDIT B] [APPROVE] [APPROVE] [EDIT B] [PUBLISH]`.
- `blood/model_tests.blood` calls the production `apply` on representative revisions. It keeps status, approval relation and the independent history flag. All three actions are offered, including rejections as self-loops. The [breadth-first explorer](https://github.com/anomalyco/blood/blob/v0.0.27/pkg/verify/space.blood) has limits of 32 states and depth 12. The corrected graph exhausted its reachable states and reached a legitimate publication. The mutant stopped on the violation. A one-state control produced `Bounded` and failed the proof assertion. The test only accepts `Proved` with an exhausted space.

```text
Proved states=3 edges=9 depth=3
review breaks publication custom:stale-approval after 3 steps APPROVE EDIT PUBLISH states=5 edges=12
expected proved, got bounded at 1 states, 0 edges, depth 0 (max states)
```

## Scope

The model forgets text and absolute revision numbers. It relies on equality being the only comparison of revisions. It verifies a finite Blood model, with the Java program checked separately through examples and generated histories. It covers neither overflow nor concurrent access, deployment or I/O.

The [Blood write](https://github.com/anomalyco/blood/blob/v0.0.27/std/sys/fs.blood#L1436-L1457) uses a sibling temporary file and rename without `fsync`. A simulated I/O error preserved the previous bytes. [Java atomic moves](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/nio/file/Files.html) depend on the provider when the destination exists. Replacement succeeded on this host. A failed move onto a nonempty directory left its contents intact and the temporary file was removed. These checks cover individual replacements. They establish neither crash durability nor a transaction across the body and trace.
