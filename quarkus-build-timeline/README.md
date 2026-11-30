# Quarkus build profiling with Maven Timeline

A single-module shipping-quote API for investigating Maven goals and Quarkus augmentation. It uses Quarkus REST Jackson and CDI, with four `@QuarkusTest` methods exercising the HTTP API. There is no database, container, or external runtime service.

Companion to [Where Does Your Quarkus Build Spend Its Time?](https://www.the-main-thread.com/p/quarkus-maven-build-profiling-timeline).

## Prerequisites

- JDK **26**; validated with Eclipse Temurin **26.0.2.1+1**.
- Bash and `/usr/bin/time -p` for the profiling script. Validated on macOS ARM64.
- Network access for the first Maven/dependency downloads. The generated Timeline HTML loads jQuery and jQuery UI from `code.jquery.com`.

The Maven Wrapper pins Maven **3.9.16**. The POM pins Quarkus **3.40.1.1**, and `.mvn/extensions.xml` pins Maven Timeline **2.1.0**. The analyzer uses the Jackson library already in the packaged application; no separate analyzer installation is required.

Clone the repository, then select the JDK with SDKMAN if the selected candidate is installed:

```bash
git clone https://github.com/myfear/the-main-thread.git
cd the-main-thread/quarkus-build-timeline
sdk env
java -version
./mvnw -v
```

Alternatively, set `JAVA_HOME` to your Java 26 installation and put `$JAVA_HOME/bin` on `PATH`. Both `java -version` and `./mvnw -v` must report Java 26. The script rejects a different Java major version.

## Build, test, and run

```bash
./mvnw clean package
java -Dquarkus.http.host=127.0.0.1 -Dquarkus.http.port=18080 \
  -jar target/quarkus-app/quarkus-run.jar
```

From another terminal:

```bash
curl 'http://127.0.0.1:18080/quotes?subtotal=42.00'
```

```json
{"subtotal":42.00,"shipping":4.90,"total":46.90}
```

Standard shipping costs 4.90 below a subtotal of 100.00 and is free at or above that threshold. `express=true` costs 9.90 regardless of the subtotal. Missing or negative subtotals and fractional cents return HTTP 400. Stop the application with Ctrl+C before profiling.

`./mvnw test` runs the four HTTP tests. They verify normal pricing, the free-shipping boundary, express shipping, and invalid amounts using the JDK HTTP client.

## Profile three scenarios

Run from the module directory, with no dev-mode or other build process running:

```bash
scripts/profile.sh
```

The script prints its new result directory. To choose a name, supply a directory that does not already exist:

```bash
scripts/profile.sh results/local-java26
```

It first warms dependencies with a complete clean package, including tests. It then performs these three commands in each of three rounds:

```bash
./mvnw clean package -Dquarkus.builder.metrics.enabled=true
./mvnw package -Dquarkus.builder.metrics.enabled=true
./mvnw clean package -DskipTests -Dquarkus.builder.metrics.enabled=true
```

The script adds `-B -ntp` for compact noninteractive logs. Each repeated build immediately follows a clean build with tests. It preserves compiled classes, removes previous reports, and starts a fresh Maven JVM. It does not use parallel Maven builds or a Maven daemon. `-DskipTests` skips execution, while still compiling the test sources.

Each result directory contains `environment.txt`, an `inputs/` snapshot, `warmup/`, three runs under each scenario, and generated `summary.md` and `summary.json`. Every run preserves:

- `command.txt`, `started-utc.txt`, `exit-code.txt`, and `build.log`.
- `time.txt`: wrapper-process wall, user, and system time from POSIX `time`.
- `execution-metrics.json` and the complete `timeline/` HTML/JS/CSS bundle.
- `build-metrics.json`: Quarkus's final package augmentation metrics.
- `surefire-reports/` when tests execute.

Report copies and summary generation occur outside the timed interval. Warmup is retained but excluded from statistics. A failed build or missing metric stops the script; inspect that run's log instead of treating it as a result.

## Inspect and regenerate reports

Set `run` to the directory printed by the script:

```bash
run=results/local-java26
cat "$run/summary.md"
jwebserver -b 127.0.0.1 -p 8765 -d "$PWD/$run"
```

Open [clean run 2](http://127.0.0.1:8765/clean/run-2/timeline/timeline.html). Move the Zoom slider right to fit the build, then select the goal and duration labels. The viewer can reset labels after zooming; toggle unwanted labels on and off again if needed. Highlight the test and package phases to locate Surefire and Quarkus packaging. Events shorter than 50 ms, or narrower than 20 pixels at the selected zoom, are omitted from the chart; inspect the JSON for those events.

Stop `jwebserver` with Ctrl+C before running the next command in the same terminal, where `run` is set. You can also open `timeline.html` directly in a browser. Keep the entire `timeline/` directory together; the HTML is not standalone. If the timeline is blank, check browser access to the upstream CDN. JSON analysis works without the CDN.

Regenerate a summary without rerunning Maven, while the packaged application dependencies still exist:

```bash
java -cp 'target/quarkus-app/lib/main/*' scripts/Summarize.java "$run"
```

The article’s [recorded measurements](MEASUREMENTS.md) provide a reference from the documented machine and toolchain. Your result directory contains the full reports for your own builds.

The summary reports every run and the three-run medians, compile/test/package goal totals, and five slowest Maven goals and Quarkus steps per scenario. It filters Timeline's resolver events out of goal totals. Compilation includes `compile` and `testCompile`; testing is the Surefire goal; packaging is the `package` phase. Resource copying, cleaning, and code generation are reported separately.

The wall-clock interval, Maven's logged total, the Timeline session interval, and the sum of goal durations have different boundaries. Quarkus steps can run concurrently and are already nested inside Maven work. Neither summed step times nor summed resolver and goal times are elapsed build time. The final Quarkus metrics file can overwrite the earlier test augmentation metrics.

These scripts deliberately target this serial, single-module application. The analyzer rejects overlapping project goals and incomplete runs. To compare another application, adapt the project coordinates and test expectations in `Summarize.java`. Keep the JDK, Maven version, machine, cache policy, and measurement order fixed; three local runs cannot establish a general performance guarantee.


## Check the duration parser

After packaging, run the analyzer’s regression checks without starting another profiling experiment:

```bash
mkdir -p target/profiler-tests
javac -cp 'target/quarkus-app/lib/main/*' -d target/profiler-tests \
  scripts/Summarize.java scripts/SummarizeTest.java
java -cp 'target/profiler-tests:target/quarkus-app/lib/main/*' SummarizeTest
```

Successful checks exit silently with status 0. They cover Maven’s seconds, minutes, hours, and days formats, including the transition at 60 seconds and invalid duration fields. The analyzer preserves the precision of Maven’s log: minute-format totals omit milliseconds, and hour/day totals omit seconds. Use `time.txt` for the independent wall-clock measurement.
