# Quarkus in a Chromium tab

Run an ordinary Linux ARM64 Quarkus service with Podman or with tabc in Chromium. Give it a counter value of 42, snapshot the running guest, and check whether two restores keep its Java state and can change independently.

The Main Thread article [Run Quarkus in a Chrome tab with tabc](https://www.the-main-thread.com/p/run-quarkus-in-chrome-tabc) walks through the experiment one request at a time.

## Run the application locally

Use a JDK 21 and run these commands from this directory. The Maven wrapper downloads Maven and the project dependencies.

```bash
./mvnw verify
java -Dquarkus.http.host=127.0.0.1 -jar target/quarkus-app/quarkus-run.jar
```

Open another terminal in this directory.

```bash
curl -fsS http://127.0.0.1:8080/info
curl -fsS http://127.0.0.1:8080/counter
curl -fsS -X POST http://127.0.0.1:8080/counter
curl -fsS http://127.0.0.1:8080/compute
```

A fresh process starts at `{"value":0}`. Each POST adds one. The `/info` response includes the creation time and UUID of the startup bean, the packaging mode, Java version, OS, architecture and available processors. The fixed workload returns `{"iterations":1000000,"checksum":"d29f3f05"}`. Stop the local application with Ctrl+C.

## Prepare the container runtimes

The tested host was an Apple Silicon Mac with JDK 21, Podman 6.1.3, Google Chrome 158 and tabc 1.2.0. The native compiler runs in an ARM64 Podman Machine. The default tabc mode starts a separate headless browser for each guest. The HTTP probes use Bash, curl, jq and the system Perl. Install Podman and initialize a machine if needed. The machine used for this native build had eight vCPUs and 10 GiB of RAM. If your machine is stopped, run `podman machine start`. Check the server platform with `podman version`. [Podman Machine](https://docs.podman.io/en/latest/markdown/podman-machine.1.html)

Download the Darwin ARM64 tabc release into a temporary directory, verify it, and add the binary to the path in this shell. The release looks for Chrome in `/Applications`. Set `TABC_CHROMIUM` to the executable if you use another compatible Chromium installation. [tabc 1.2.0 release](https://github.com/fzakaria/tabc/releases/tag/v1.2.0)

```bash
tool_dir=$(mktemp -d)
curl -fL https://github.com/fzakaria/tabc/releases/download/v1.2.0/tabc-darwin-arm64.tar.gz \
  -o "$tool_dir/tabc.tar.gz"
echo "20e3677de9b805fe3b42c4391b3cb99f8a3a67c45d822efd4e635c7be1c628f7  $tool_dir/tabc.tar.gz" | shasum -a 256 -c - &&
  tar -xzf "$tool_dir/tabc.tar.gz" -C "$tool_dir"
export PATH="$tool_dir/tabc-darwin-arm64:$PATH"
tabc --version
tabc run alpine@sha256:e233f2058b0628266762f745a2c17e623b418e0090f47d223909d1f9a7d4367e uname -sm
```

The Alpine probe should print `Linux aarch64` and exit. It checks the browser runtime before you build the application images.

## Build both images for a loopback registry

Jib writes the OCI-compatible images to a disposable registry that both engines can read. The JVM packaging step needs access to a registry. This example uses Podman to host one on the Mac. The native compile also uses Podman. Set `JAVA_HOME` to your JDK 21 and run these commands in the same shell.

```bash
podman run -d --rm --name quarkus-tabc-registry \
  -p 127.0.0.1:54871:5000 docker.io/library/registry:3.1.2
repo=127.0.0.1:54871/quarkus-tabc-lab

./mvnw package -DskipTests \
  -Dquarkus.container-image.push=true -Dquarkus.container-image.insecure=true \
  -Dquarkus.container-image.image="$repo:jvm"

./mvnw package -DskipTests -Dnative -Dquarkus.native.remote-container-build=true \
  -Dquarkus.container-image.push=true -Dquarkus.container-image.insecure=true \
  -Dquarkus.container-image.image="$repo:native"
```

The insecure-registry option is for the HTTP registry on loopback. The pinned base and builder digests are in `src/main/resources/application.properties`. The native build copies its input into the builder with Podman. This avoids a bind-mount UID mapping conflict observed with the local-container build on macOS. Mandrel uses JDK 25 to compile the application's Java 21 bytecode. [Quarkus container images](https://quarkus.io/guides/container-image) and [native build guide](https://quarkus.io/guides/building-native-image)

Resolve and cache your own builds by digest. A rebuild can produce a different manifest.

```bash
podman pull --tls-verify=false --platform linux/arm64 "$repo:jvm"
podman pull --tls-verify=false --platform linux/arm64 "$repo:native"
jvm="$repo@$(podman image inspect --format '{{.Digest}}' "$repo:jvm")"
native="$repo@$(podman image inspect --format '{{.Digest}}' "$repo:native")"
podman image inspect --format '{{.Os}}/{{.Architecture}} {{.Digest}}' "$jvm" "$native"
file target/quarkus-tabc-lab-1.0.0-runner
tabc pull "$jvm"
tabc pull "$native"
```

Both images should report `linux/arm64`. The native runner should be an ARM aarch64 ELF executable.

## Run the same image in each engine

Start the JVM version in Podman. In a second terminal run `scripts/smoke.sh http://127.0.0.1:18080`. The probe checks the HTTP contract and increments the counter once. Stop the foreground run with Ctrl+C.

```bash
podman run --pull=never --rm --cpus 2 -m 1g \
  -p 127.0.0.1:18080:8080 "$jvm"
```

Repeat the smoke check with the tabc command. Use `"$native"` in either command to run the native executable. tabc reads cached image layers and handles guest execution in Chrome. A running Podman Machine can coexist with that path.

```bash
tabc run --cpus 2 -m 1g -p 127.0.0.1:18080:8080 "$jvm"
```

## Restore two copies

The following tests use Bash, curl, jq and Perl. Each starts a fresh container, increments its counter to 42, checks the compute result, takes a private temporary snapshot, and restores two guests on different loopback ports. Port 18080 and the next two ports must be free. Stop the foreground service first.

```bash
scripts/checkpoint.sh "$jvm"
scripts/checkpoint.sh "$native"
```

A passing run leaves the first copy at 43 and the second copy and original at 42. A fresh process then gets a different UUID and starts at zero. The probe prints its results directory under `target/lab-runs`. It removes the temporary snapshot when it exits. Snapshots contain process memory, including any secrets present in the guest. Keep them private.

To inspect the mechanism manually, use the same shell in which you set the image variables and added tabc to your path. Launch a fresh service in the background, then wait for its first response.

```bash
tabc run --cpus 2 -m 1g --name quarkus-original -p 127.0.0.1:18080:8080 "$jvm" &
curl --retry 30 --retry-all-errors --retry-max-time 120 --max-time 15 -fsS http://127.0.0.1:18080/info
```

```bash
scratch=$(mktemp -d)
(
  set -e
  for i in $(seq 1 42); do curl -fsS -X POST http://127.0.0.1:18080/counter >/dev/null; done
  curl -fsS http://127.0.0.1:18080/counter | jq -e '.value == 42'
  tabc park quarkus-original "$scratch/warm.snap"
)
tabc restore --name quarkus-copy-a -p 127.0.0.1:18081:8080 "$scratch/warm.snap" &
tabc restore --name quarkus-copy-b -p 127.0.0.1:18082:8080 "$scratch/warm.snap" &
```

Once both copies answer `/info`, send a POST to `/counter` on port 18081 and read `/counter` on all three ports. Port 18081 should return 43. Ports 18080 and 18082 should still return 42. Run `tabc list` and stop each of these three guests with `tabc kill <ID> KILL`, using its ID from the listing. Remove the private file with `rm "$scratch/warm.snap"` and `rmdir "$scratch"`.

For timings, run the four combinations sequentially. The runtime tags and measured units are described in the [probe guide](scripts/README.md).

```bash
scripts/benchmark.sh podman "$jvm" jvm 10
scripts/benchmark.sh podman "$native" native 10
scripts/benchmark.sh tabc "$jvm" jvm 10
scripts/benchmark.sh tabc "$native" native 10
```

When finished, remove the disposable registry with `podman stop quarkus-tabc-registry`. Cached images remain available for subsequent runs.
