# Exercise the container lab

Run these commands from the module root on macOS with Bash, curl, jq and the system Perl. The two launch scripts also need the selected runtime on your PATH. Set `IMAGE` to the Linux ARM64 application image for the command you intend to run. Use the same digest with both engines when comparing results. Start Podman Machine before timing Podman.

## Check a running application

```bash
scripts/smoke.sh http://127.0.0.1:8080
```

The probe increments the counter once. Run it against an instance you own with no concurrent writers. It checks the resulting value, the stable startup timestamp and UUID, and the checksum for one million input bytes. On success it prints the runtime information and both counter values.

## Measure startup and requests

```bash
scripts/benchmark.sh podman "$IMAGE" jvm 10
scripts/benchmark.sh tabc "$IMAGE" jvm 10
```

Use `native` for the native executable image. Each run checks the packaging field in `/info`. Podman requires a locally available image. The tabc probe runs `tabc pull` before timing starts, so its registry must be reachable. For a local registry, keep it running during preparation. The scripts use loopback port 18080, two guest CPUs and a 1 GiB memory setting. Override the host port with `LAB_PORT` and the readiness deadline in seconds with `LAB_TIMEOUT` (default 120). A probe allows one second to connect and up to 15 seconds to receive a response, within the overall readiness deadline.

Each invocation prints its output directory under `target/lab-runs`. Set `LAB_OUTPUT_DIR` to change the parent directory. The scripts create a new subdirectory for each invocation. On the first failed repetition the benchmark records the failure, stops, and exits nonzero. Inspect the corresponding `run-N.log` and `runs.jsonl`. A successful run retains its initial `/info` and `/counter` responses.

- **Launch to ready** measures elapsed time on the host's monotonic clock, from launching the runtime CLI to reading and validating the first successful `/info` response. Polls are about 100 ms apart. Each launch starts a new application. Podman reuses its running Linux machine. Standalone tabc starts a new headless browser for each launch.
- **HTTP latency** uses curl's total elapsed time, in milliseconds, for a single request over a new loopback connection. Each repetition warms up with five pairs of `GET /info` and `GET /compute`, then times twenty pairs, one request at a time. The compute measurement includes both the fixed workload and the HTTP round trip. Every measured response must pass its JSON check. `samples.jsonl` contains raw observations. `summary.json` reports median, minimum and maximum across completed repetitions.
- **Image size** for Podman comes from the local image's `Size` field. For a fully qualified tabc image reference, the probe sums the bytes in the uncompressed layer tar files listed in its v1.2.0 cache record. These sizes use different accounting conventions. Pulls, compressed registry transfer size and cold VM startup are outside the timed interval.
- **Host memory** for tabc sums the supervisor's resident set size (RSS) and its descendants after the timed requests where the host permits process inspection. For Podman, supply the running machine process ID as `LAB_HOST_PID` to record the host process tree RSS and the change since just before each launch. Both measurements are in KiB. RSS can count shared pages more than once. The VM also retains memory across launches. A missing sample means no host process measurement was available.

`preparation.json` records the operation, elapsed milliseconds and exit code before the startup samples. On Podman this times local image inspection and the platform check. On tabc it times an explicit registry pull with the existing cache, so the amount transferred depends on which layers are already present.

`environment.json` records the host OS, experiment time, image reference and resource settings. `runtime-version.txt` records the runtime CLI version. `image.json` records the image ID and available size information. For a performance report, also record the host model, browser version, power state and concurrent workloads. Use a quiet host and run each variant in sequence.

## Check independent restores

```bash
LAB_TIMEOUT=240 scripts/checkpoint.sh "$IMAGE"
```

This experiment needs three free consecutive loopback ports starting at `LAB_PORT`, enough host memory for three headless browsers, and space in `/tmp` for a process snapshot. It uses the tabc v1.2.0 file-based park and restore commands. [tabc snapshot documentation](https://github.com/fzakaria/tabc/blob/v1.2.0/README.md#save-a-container-and-start-from-the-save)

The probe starts its own container, increments its counter from zero to 42, calls `/compute`, and parks it to a private temporary file. It reconnects to the original and restores two copies with separate ports. Both copies must retain the saved startup timestamp, UUID, counter and checksum. After an increment on the first copy, the expected counters are 43 on that copy and 42 on both the second copy and the original. A fresh launch from the image must have a new startup timestamp and UUID and a counter of zero.

The result directory contains JSON responses from each stage, the park duration and file size, and the time to the first successful HTTP response on each restore. The script removes its snapshot on exit. If the host or script is forcibly killed, a private `/tmp/quarkus-checkpoint.*` directory can remain. Treat the snapshot as process memory.
