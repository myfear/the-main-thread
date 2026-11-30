# Recorded Java 26 build measurements

These are the measurements discussed in [Where Does Your Quarkus Build Spend Its Time?](https://www.the-main-thread.com/p/quarkus-maven-build-profiling-timeline), recorded on November 7, 2026. This is a reference for interpreting the example, not an expected performance target.

Environment: Apple M4 Max, 16 logical CPUs, 64 GiB RAM, macOS 27.2 ARM64; Eclipse Temurin 26.0.2.1+1, Maven 3.9.16, Quarkus 3.40.1.1, Maven Timeline 2.1.0. The application targets Java 26. Dependencies were warmed by one complete clean package with tests; that warmup is excluded from the statistics. All nine measured builds succeeded, and each of the six measured builds with tests passed all four test methods.

Run `scripts/profile.sh` from the companion directory to collect your own logs, HTML timelines, JSON metrics, environment, and source snapshot. The script creates a new result directory and preserves each run. See the [README](README.md) for setup and inspection commands.

## Durations

All values are seconds. Wall time comes from `/usr/bin/time -p real` around the wrapper through process exit (0.01 s resolution here). Maven time is its log's `Total time`. Timeline time is the report's session end minus start. Goal sum includes only this project's mojos, excluding resolver events. These clocks cover different intervals.

| Scenario/run | Wall | Maven | Timeline session | Goal sum | Quarkus builder |
| --- | ---: | ---: | ---: | ---: | ---: |
| clean/run-1 | 5.270 | 4.278 | 4.252 | 3.732 | 0.484 |
| clean/run-2 | 5.310 | 4.309 | 4.282 | 3.786 | 0.486 |
| clean/run-3 | 5.320 | 4.325 | 4.299 | 3.811 | 0.483 |
| **clean median** | **5.310** | 4.309 | 4.282 | 3.786 | 0.484 |
| repeated/run-1 | 4.910 | 3.914 | 3.881 | 3.395 | 0.491 |
| repeated/run-2 | 4.960 | 3.932 | 3.900 | 3.408 | 0.484 |
| repeated/run-3 | 5.110 | 4.041 | 4.008 | 3.503 | 0.499 |
| **repeated median** | **4.960** | 3.932 | 3.900 | 3.408 | 0.491 |
| skip-tests/run-1 | 3.310 | 2.331 | 2.306 | 1.816 | 0.520 |
| skip-tests/run-2 | 3.310 | 2.309 | 2.283 | 1.793 | 0.496 |
| skip-tests/run-3 | 3.390 | 2.369 | 2.345 | 1.842 | 0.534 |
| **skip-tests median** | **3.310** | 2.331 | 2.306 | 1.816 | 0.520 |

## Compile, test, and package

Compilation = compiler `compile` + `testCompile`. Testing = Surefire `test`, including its fork, test augmentation, startup, and shutdown. Packaging = all mojos bound to `package` (Quarkus `build` here). Other = clean, resources, and code generation. Values are goal durations in seconds.

| Scenario/run | Compile | Test | Package | Other |
| --- | ---: | ---: | ---: | ---: |
| clean/run-1 | 0.361 | 2.037 | 0.809 | 0.525 |
| clean/run-2 | 0.370 | 2.061 | 0.825 | 0.530 |
| clean/run-3 | 0.374 | 2.069 | 0.830 | 0.538 |
| **clean median** | 0.370 | 2.061 | 0.825 | 0.530 |
| repeated/run-1 | 0.039 | 2.016 | 0.838 | 0.502 |
| repeated/run-2 | 0.039 | 2.037 | 0.823 | 0.509 |
| repeated/run-3 | 0.041 | 2.085 | 0.859 | 0.518 |
| **repeated median** | 0.039 | 2.037 | 0.838 | 0.509 |
| skip-tests/run-1 | 0.372 | 0.031 | 0.883 | 0.530 |
| skip-tests/run-2 | 0.369 | 0.031 | 0.862 | 0.531 |
| skip-tests/run-3 | 0.369 | 0.031 | 0.921 | 0.521 |
| **skip-tests median** | 0.369 | 0.031 | 0.883 | 0.530 |

Category medians are calculated independently; their sum need not equal the median goal sum. `-DskipTests` still compiles test sources and invokes a short skipped Surefire goal.

## clean: five slowest Maven goals

Ranked by median duration across the three runs.

| Goal or step | Median (ms) |
| --- | ---: |
| `org.apache.maven.plugins:maven-surefire-plugin:test` | 2061 |
| `io.quarkus.platform:quarkus-maven-plugin:build` | 825 |
| `io.quarkus.platform:quarkus-maven-plugin:generate-code-tests` | 278 |
| `org.apache.maven.plugins:maven-compiler-plugin:compile` | 252 |
| `io.quarkus.platform:quarkus-maven-plugin:generate-code` | 194 |

## clean: five most expensive Quarkus steps

Ranked by median duration in the final package augmentation. Step times can overlap.

| Goal or step | Median (ms) |
| --- | ---: |
| `io.quarkus.deployment.pkg.steps.JarResultBuildStep#buildRunnerJar` | 117 |
| `io.quarkus.arc.deployment.ArcProcessor#generateResources` | 88 |
| `io.quarkus.deployment.index.ApplicationArchiveBuildStep#build` | 61 |
| `io.quarkus.arc.deployment.ArcProcessor#registerBeans` | 41 |
| `io.quarkus.jackson.deployment.JacksonProcessor#generateCustomizer` | 38 |

## repeated: five slowest Maven goals

Ranked by median duration across the three runs.

| Goal or step | Median (ms) |
| --- | ---: |
| `org.apache.maven.plugins:maven-surefire-plugin:test` | 2037 |
| `io.quarkus.platform:quarkus-maven-plugin:build` | 838 |
| `io.quarkus.platform:quarkus-maven-plugin:generate-code-tests` | 280 |
| `io.quarkus.platform:quarkus-maven-plugin:generate-code` | 195 |
| `org.apache.maven.plugins:maven-resources-plugin:resources` | 34 |

## repeated: five most expensive Quarkus steps

Ranked by median duration in the final package augmentation. Step times can overlap.

| Goal or step | Median (ms) |
| --- | ---: |
| `io.quarkus.deployment.pkg.steps.JarResultBuildStep#buildRunnerJar` | 123 |
| `io.quarkus.arc.deployment.ArcProcessor#generateResources` | 77 |
| `io.quarkus.deployment.index.ApplicationArchiveBuildStep#build` | 64 |
| `io.quarkus.arc.deployment.ArcProcessor#registerBeans` | 44 |
| `io.quarkus.jackson.deployment.JacksonProcessor#generateCustomizer` | 39 |

## skip-tests: five slowest Maven goals

Ranked by median duration across the three runs.

| Goal or step | Median (ms) |
| --- | ---: |
| `io.quarkus.platform:quarkus-maven-plugin:build` | 883 |
| `io.quarkus.platform:quarkus-maven-plugin:generate-code-tests` | 279 |
| `org.apache.maven.plugins:maven-compiler-plugin:compile` | 251 |
| `io.quarkus.platform:quarkus-maven-plugin:generate-code` | 195 |
| `org.apache.maven.plugins:maven-compiler-plugin:testCompile` | 118 |

## skip-tests: five most expensive Quarkus steps

Ranked by median duration in the final package augmentation. Step times can overlap.

| Goal or step | Median (ms) |
| --- | ---: |
| `io.quarkus.deployment.pkg.steps.JarResultBuildStep#buildRunnerJar` | 121 |
| `io.quarkus.arc.deployment.ArcProcessor#generateResources` | 77 |
| `io.quarkus.deployment.index.ApplicationArchiveBuildStep#build` | 68 |
| `io.quarkus.arc.deployment.ArcProcessor#registerBeans` | 45 |
| `io.quarkus.jackson.deployment.JacksonProcessor#generateCustomizer` | 38 |

## Scenario differences

- **repeated vs clean:** -0.350 s (-6.6%) in median wall time.
- **skip-tests vs clean:** -2.000 s (-37.7%) in median wall time.

## Interpretation and limits

The three rounds each run clean, repeated, then skip-tests. Repeated preserves classes from the immediately preceding clean build; every invocation starts a fresh Maven JVM. All runs use a warm local dependency repository. The fixed order can introduce bias; these nine local builds are diagnostic observations, not a statistically powered benchmark.

Maven goal timing includes the plugin's synchronous work and waiting. Quarkus records internal build-chain steps, including parallel work, inside augmentation. Its top-level duration is the builder interval, narrower than the augmentation message and the Maven build goal. Do not add step times to goal times, or treat their sum as elapsed time or CPU time. The final `build-metrics.json` can overwrite metrics from test augmentation; it does not explain every millisecond of Surefire. Resolver spans also overlap goals and are deliberately excluded.

A missing named step or goal is treated as zero when calculating medians across runs. The analyzer rejects overlapping project goals: its categories are for this serial, single-module companion, not an arbitrary parallel reactor. The profiling script preserves raw JSON alongside the generated summary so you can inspect the events behind each ranking in your own runs.

Profiler overhead, OS caches, CPU scheduling, background load, and timestamp granularity affect these values. Dependency warmup does not establish a cold-cache CI result. Archive the complete timeline directory: its HTML uses local JS/CSS and upstream CDN-hosted jQuery assets.
