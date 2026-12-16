# CPU per shipping quote in Quarkus and Spring Boot

Run the same Java pricing code behind two JSON endpoints. Measure the server process CPU consumed per quote and estimate the part spent executing framework methods with JDK Flight Recorder (JFR). Then try the Quarkus event loop, virtual threads in both applications and Spring WebFlux on Reactor Netty.

Read [How to Fail a Benchmark With 300,001 Correct Answers](https://www.the-main-thread.com/p/quarkus-spring-boot-java-framework-cpu) for the four mistakes that changed the experiment.

To build both applications from an empty directory, follow the [step-by-step walkthrough](WALKTHROUGH.md). It covers the shared pricing JAR, both REST endpoints, the load generator and a Java program that reads a flight recording. To run the finished applications, start here.

## Build and verify

Use JDK 25 and the included Maven wrapper. Run commands from the directory containing this README. Maven needs access to its repository on the first build.

```sh
./mvnw verify
```

The build packages both services. Tests cover pricing, error responses, the packaged Quarkus server and the analysis of JFR events. The default test ports are assigned dynamically. You can build and run the applications without a container engine.

- `quote-core` contains the input and output records, generated rates and both searches.
- `quarkus-app` uses Quarkus REST Jackson 4.0.2.
- `spring-app` uses Spring Boot 4.2.0 with Spring MVC and Tomcat.
- `measurement` drives the packaged servers and reads their JFR recordings.

## Get a quote

Start Quarkus and Spring Boot in separate terminals.

```sh
java -jar quarkus-app/target/quarkus-app/quarkus-run.jar
```

```sh
java -Dserver.port=8081 -jar spring-app/target/spring-app-1.0.0-SNAPSHOT.jar
```

Send a request to each server.

```sh
for port in 8080 8081; do
  curl -fsS -w '\n' "http://localhost:$port/quotes" \
    -H 'Content-Type: application/json' \
    -d '{"postalCode":"80331","weightGrams":1800,"maxDeliveryDays":2}'
done
```

Both responses should contain the same quote.

```json
{"carrier":"SwiftShip","service":"STANDARD","priceCents":549,"deliveryDays":2}
```

`POST /quotes` accepts a five-digit postal code as a string, a positive integer weight in grams and a delivery deadline from one to five days. The two-digit prefix selects a region. The cheapest eligible rate wins, with ties resolved by delivery days, carrier and service. All prices are fictional and include 25 cents per started kilogram. An invalid request such as zero grams returns 400. A parcel over 20,000 grams exceeds every rate limit and returns 404.

Stop each process with Ctrl+C. To use the index, add `-Dpricing.strategy=indexed` before `-jar`. The default `scan` checks all 10,000 rates. The index groups those same rates at startup and limits the search to 100. Neither strategy caches responses.

## Check the load generator and both servers

Run the measurements on Linux with [Podman](https://podman.io/docs/installation), cgroup v2, CPU affinity controls, guest CPUs 0 through 7 available and more than 2 GiB free. On macOS, start an eight-vCPU Podman machine first. Use a POSIX shell and run one experiment at a time. The launcher pulls a pinned multi-architecture Temurin 25 image on first use. Each output directory must be new.

```sh
./measure check results/check
cat results/check/report.md
```

Look for two rows marked `ok`. The short check exercises the indexed Quarkus worker and Spring MVC, each at 1,000 requests/s for five seconds. Before every trial the client checks 1,024 seeded requests and empty 400 and 404 responses. During load it compares every successful body byte for byte with the scan implementation. A passing check validates the setup only. The client records its own JVM activity on every run. Only the separate `profiles` suite turns on the server recorder.

## Build the three additional variants

Keep the original packages. Create fresh copies under `target` with `tar` and build them before starting any measurements. A root `clean` removes these copies.

### Quarkus event loop

```sh
mkdir -p target/event-loop
tar cf - pom.xml */pom.xml quote-core/src quarkus-app/src | (cd target/event-loop && tar xf -)
```

In `target/event-loop/quarkus-app/src/main/java/com/themainthread/quarkus/QuoteResource.java`, import `io.smallrye.common.annotation.NonBlocking`. Add `@NonBlocking` immediately below `@POST` on `quote()`. The indexed lookup is short and uses only memory. Keep blocking operations and long calculations off the [Quarkus REST event loop](https://quarkus.io/guides/rest/#execution-model-blocking-non-blocking).

```sh
./mvnw -f target/event-loop/pom.xml -pl quarkus-app -am verify
```

### Virtual threads

Start from the original Quarkus resource. Leave the event-loop copy alone. [Quarkus REST](https://quarkus.io/guides/rest-virtual-threads/) chooses how to run methods with blocking signatures at build time. The launcher enables [Spring Boot virtual threads](https://docs.spring.io/spring-boot/reference/features/spring-application.html#features.spring-application.virtual-threads) for one copy of the Spring MVC process with `-Dspring.threads.virtual.enabled=true`. Both Spring processes use the same JAR.

```sh
mkdir -p target/virtual
tar cf - pom.xml */pom.xml quote-core/src quarkus-app/src | (cd target/virtual && tar xf -)
./mvnw -f target/virtual/pom.xml -pl quarkus-app -am \
  -Dquarkus.rest.blocking.signatures.execution.mode=virtual-thread verify
```

### Spring WebFlux

```sh
mkdir -p target/webflux
tar cf - pom.xml */pom.xml quote-core/src spring-app/src | (cd target/webflux && tar xf -)
```

1. In `target/webflux/spring-app/pom.xml`, replace `spring-boot-starter-webmvc` with `spring-boot-starter-webflux`. This also switches the embedded server from Tomcat to Reactor Netty.
2. In `target/webflux/spring-app/src/main/java/com/themainthread/spring/QuoteController.java`, replace the import of `org.springframework.http.converter.HttpMessageNotReadableException` with `org.springframework.web.server.ServerWebInputException`. Replace `HttpMessageNotReadableException.class` in `@ExceptionHandler` with `ServerWebInputException.class` so malformed JSON produces the same empty 400 response. Keep `quote()` unchanged.

```sh
./mvnw -f target/webflux/pom.xml -pl spring-app -am verify
```

The launcher checks the Quarkus method annotation and Spring web dependencies in the packages. The two unannotated Quarkus builds have the same resource source code. Verify the execution thread with the separate recordings.

## Check the spacing between requests

This optional diagnostic requires the indexed Quarkus event-loop build and the original Spring MVC application. Build the observer once. Use a new directory for each run.

```sh
podman build -t localhost/quote-observer:1 -f measurement/Containerfile.observer measurement
for app in quarkus-indexed-loop spring-indexed; do
  dir=results/spacing/$app
  TRACE_ARRIVALS=1 ./measure-open "$dir" "$app" 2 10000 15 10
  java -cp measurement/target/classes com.themainthread.measure.Loopback "$dir"
  java -cp measurement/target/classes com.themainthread.measure.ClientProfile "$dir"
  cat "$dir/loopback.properties"
done
```

The server runs on CPUs 0–1, the observer on 3 and the client on 4–7. The observer uses `NET_RAW` and tcpdump in the server’s isolated network namespace. The client joins that namespace and connects to `127.0.0.1:8080`. Traffic stays on Linux loopback. Keep the capture off for the CPU suites.

After preflight and five seconds at 2,000/s, each trial runs at 10,000/s for 15 seconds of warmup and ten seconds of measurement. The target interval is 100 µs. The capture records the first 128 bytes of matching TCP packets and can include parts of the HTTP request. Keep `requests.pcap` local.

- `Loopback` finds packets whose TCP payload begins with `POST /quotes` inside the measurement window. It checks capture drops, duplicates and the request and validation counts. Use only a result marked `verified=true`. A missing start, an unsuccessful response or a kernel drop invalidates the trace.
- `loopback.properties` gives nearest-rank percentiles and the start and end of the longest gap. `loopback-dots.csv` shows the eight milliseconds starting one second into the run. `loopback-histogram.csv` groups all consecutive gaps into 10 µs buckets. These timestamps locate packets on loopback. The server may dispatch a request much later.
- For the previous generator, unpack the earlier version linked from the article into a separate directory and follow its README. Compare the POST gaps. The two versions use different latency clocks and dependencies.

## Run the comparison

```sh
./measure probe results/probe
cat results/probe/report.md
./measure comparison results/comparison
cat results/comparison/report.md
```

The probe schedules 20,000 arrivals/s for ten seconds on two indexed Quarkus paths, a worker with one vCPU and an event loop with four. It checks that the generator can exceed the comparison rate on these paths. Inspect the counters before continuing. This probe cannot establish the capacity of either server.

Allow about 36 minutes for the comparison. Hyperfoil 0.30.0 uses [constant-rate arrivals](https://hyperfoil.io/docs/user-guide/benchmark/phases/) with variance disabled. Each arrival starts a new session with one POST. Three client event loops share a pool of 768 persistent HTTP/1.1 connections with one outstanding request per connection. The session limit is 2,048 and reaching it fails the trial. The request timeout is three seconds. The launcher sets [Tomcat’s keep-alive request limit](https://docs.spring.io/spring-boot/appendix/application-properties/index.html#application-properties.server.server.tomcat.max-keep-alive-requests) to `-1` for both MVC thread modes so connections can be reused throughout. Account for this setting when comparing to a default deployment.

Each trial uses fresh client and server JVMs with G1 and 512 MiB fixed heaps. Each container has a 1 GiB memory limit. The server starts with `--network none`. The client shares its loopback and PID namespace so it can contact the service and sample server PID 1. No ports are published. [Podman CPU sets](https://docs.podman.io/en/latest/markdown/podman-run.1.html) restrict the server to CPU 0, 0–1 or 0–3 and the client to CPUs 4–7, with no local CPU quota. Other processes in the VM and host scheduling can affect these vCPUs.

After verification, the client runs for five seconds at 2,000/s, then 20 seconds at 10,000/s. Each phase drains before the next starts. The measured phase schedules 10,000/s for 30 seconds with server JFR off and client JFR on. The final count can differ slightly from 300,000 as the phase ends on a timer. The CPU window includes draining the last responses.

| Server vCPUs | Variants in each of three rounds |
| --- | --- |
| 1 and 4 | Indexed Quarkus worker and event loop |
| 2 | Both scans, indexed Quarkus worker, event loop and virtual threads, indexed Spring MVC platform and virtual threads, indexed Spring WebFlux |

`measure-suite` specifies the run order. The order varies across rounds. Use the same allocation, rate and round when comparing two variants.

## Read the results

`runs.csv` contains each attempted trial. `summary.csv` shows the three measurements without server profiling per configuration. An incomplete or flagged suite returns a nonzero exit code after writing the report. Missing or flagged rounds leave the group median and range blank. Keep the failed results and investigate before repeating a suite.

- **CPU per quote** is the change in the server process CPU duration divided by the number of validated responses. It includes JVM activity. Server and client CPU percentages divide each process’s CPU duration by elapsed time and its allowed vCPU count.
- **Delivery** requires matching counts for bodies generated, requests, responses and successful validations, with no errors or session limit hits in any phase. During measurement, require zero connection wait, counts within 0.5% of the plan and an elapsed window within 1% of the requested duration. The duration from wall timestamps must agree with the monotonic timer within 100 ms. A `clock-step` flag invalidates the run and skips the timeline analysis.
- **Clocks** must match for every phase. With HTTP first in the initial sequence, [`compensateInternalLatency(true)`](https://github.com/Hyperfoil/Hyperfoil/pull/696) starts Hyperfoil’s latency timer at the scheduled session start. The status handler checks that the request carries that timestamp. `p50`, `p95` and `p99` include delays in the generator. All three are in milliseconds. Do not rank servers by these percentiles.
- **Pacing** uses the positive delay from each session’s own deadline until the client starts preparing that request body. `pacing99Ms` must be below 10 ms. `arrivals.csv` gives per-second counts and a final bucket for bodies prepared at or beyond the phase duration. Neither check measures packet spacing.
- **CPU checks** require the expected affinities, no local quota or throttling, client CPU below 70% and server CPU at or below 90% of the respective allocations. Inspect the two `cpu-*.properties` snapshots, including [cgroup counters](https://www.kernel.org/doc/html/latest/admin-guide/cgroup-v2.html) and CPU pressure where available. Guest busy percentages include other activity on those CPUs. These thresholds screen runs for this experiment. They do not prove exclusive access or steady state.

## Check the load generator’s JVM

`measurement/client.jfc` enables client GC, pause, safepoint, compilation, per-thread CPU load and data loss events. The recorder runs from startup through shutdown. Its overhead is included in client CPU. Analysis clips events to the measured interval, checks for reported data loss and unpaired safepoints and writes `client-events.csv` and `client-metrics.properties` beside `client.jfr`.

```sh
dir=results/comparison/runs/1-2-quarkus-indexed
grep -E '^(pacingMaxMs|latestDue|latestPrepared|clockMismatches)=' "$dir/run.properties"
cat "$dir/client-metrics.properties"
head "$dir/client-events.csv"
```

`latestDue` and `latestPrepared` approximate the wall-clock bounds of the largest preparation delay. `clientLateGcPauseMs`, `clientLateSafepointMs` and `clientLateCompilationMs` measure overlap with that interval. Cross-check the corresponding events on the timeline before drawing conclusions.

GC pauses often fall inside safepoints. `clientPauseUnionMs` counts that time once and includes the time to reach a safepoint. `clientCompilationMs` sums elapsed compilation times across threads. `clientCompilationWallMs` counts overlapping time once. Compiler threads can run alongside client threads. The one-second thread CPU load observations are sparse. None of these figures alone identifies the cause of a delay.

## Inspect the code running on each server thread

Allow about six minutes for the separate [JDK 25 Linux CPU-time profiler](https://docs.oracle.com/en/java/javase/25/migrate/significant-changes-jdk-25.html) runs. They use the same eight configurations on two server vCPUs, one recording each, five seconds at 2,000/s, 15 seconds at 10,000/s and 20 measured seconds at 10,000/s.

```sh
./measure profiles results/profiles
cat results/profiles/report.md
run=results/profiles/runs/1-2-quarkus-scan
jfr summary "$run/recording.jfr"
head "$run/methods.csv"
cat "$run/categories.csv"
```

The JFR files include startup and warmup. The analyzer selects the measured interval from `run.properties`. Count a stack containing a quote method once for the thread check. [RecordedThread.isVirtual()](https://docs.oracle.com/en/java/javase/25/docs/api/jdk.jfr/jdk/jfr/consumer/RecordedThread.html#isVirtual()) distinguishes virtual from platform threads. Inspect the thread name and stack to distinguish workers from event loops. Conflicting thread types fail analysis. An inconclusive result means no sampled quote identified its thread.

- **Framework share** divides the sum of `samplingPeriod` for direct framework leaves by the sum for all in-window `jdk.CPUTimeSample` events. A leaf is the method executing at the top of the stack. Each sample contributes once.
- **Framework CPU per quote** divides the same framework sample weight by successful quotes. This is a statistical estimate. The coverage column compares sampled CPU time with independently measured process CPU.
- **Stack** adds generated handlers, proxies and the HTTP implementation to the direct framework figure. The classifier in `Analyzer.java` includes `reactor.netty` under HTTP and counts `reactor.core` under other. It keeps JSON, application code, JDK, native and unknown entries separate.

Treat the profile as a diagnostic. Check `coveragePct`, reported lost samples, failed stack walks, data loss and biased samples before interpreting a percentage. `unflaggedFrameworkPct` excludes flagged events from numerator and denominator. Entire categories can disappear. Keep the server profiles separate from the CPU comparison.

## Repeat the analysis or diagnose a failure

```sh
./measure analyze results/comparison
./measure analyze results/profiles
```

Analysis reads local metadata and recordings, updates the reports in place and sends no requests. Keep the raw run directories. Check `server.log`, `client.log`, `launch.txt` and `run.properties` when a run fails. Check VM CPU availability, cgroup permissions and container PID visibility for affinity errors. Check for pauses, session exhaustion or waits in the connection pool even when every response is correct. The client must be able to read `/proc/1/root/sys/fs/cgroup` in the shared PID namespace.

The article’s results archive contains client summaries and timelines in place of raw recordings. Recheck the `comparison` and `probe` directories with `./measure analyze` after extracting the archive. `profiles` needs the raw server JFR files from your own run. Earlier Hyperfoil and 16-sender trials used different clocks and checks. Treat the archived tables for those experiments as historical observations only.
