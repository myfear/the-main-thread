# Jeveration with Quarkus on Apple Silicon

Use one local Jeveration checkpoint to render a 512 × 512 RGB image or segment the supplied indoor photograph into 13 classes. Quarkus queues the requests, validates the PNGs, counts the predicted classes and serves the results. The separate MLX process keeps the model in memory between requests. [The Main Thread article](https://www.the-main-thread.com/p/jeveration-quarkus-image-segmentation)

## Build and test the Java service

Run the following commands from this directory with JDK 25. The Maven wrapper downloads the build dependencies. The automated tests run a local Java fixture in both Quarkus test mode and against the packaged application. They require neither a GPU nor model weights.

```sh
./mvnw verify
```

## Start the model on the Mac

For real inference, use an Apple Silicon Mac with Metal, an arm64 Python 3.12 installation, uv, curl and shasum. Allow about 6 GiB of free disk for the isolated environment, seven runtime files (3.84 GB) and package cache. Model execution also uses unified memory. Tested on an M4 Max with 64 GiB and macOS 27.2.1. No model account is required for these public files.

```sh
./worker/setup.sh
./worker/start.sh
```

Setup fetches the pinned MLX inference source, installs its dependencies under `.runtime/` and verifies SHA-256 digests for the model files. Startup checks the digests again and loads the safetensors checkpoint with the Hugging Face Hub offline. MLX runs the neural networks on Metal. PyTorch on CPU handles sampling and parts of input and output processing. Leave the worker in the foreground. In a second terminal, check the worker is ready and start Quarkus.

```sh
curl -fsS http://127.0.0.1:8766/health
java -jar target/quarkus-app/quarkus-run.jar
```

The worker binds to `127.0.0.1:8766`, and the service binds to `127.0.0.1:8080`. To use another worker port, pass `--port 8767` to `./worker/start.sh` and set `JEVERATION_WORKER_URL=http://127.0.0.1:8767` in the Java service environment.

## Submit a job and retrieve its files

In a third terminal, use curl with JSON support and jq. A successful submission returns HTTP 202 and the job’s status URL in `Location`. Both examples below submit directly to Quarkus.

```sh
base=http://127.0.0.1:8080
render_id=$(curl -fsS --json '{
  "prompt": "A stone cottage with a thatched roof and a flower garden in the countryside.",
  "seed": 0
}' "$base/jobs/render" | jq -er .id)
segment_id=$(curl -fsS --json '{"assetId":"room-1"}' "$base/jobs/segment" | jq -er .id)
curl -fsS "$base/jobs/$render_id" | jq
curl -fsS "$base/jobs/$segment_id" | jq
```

Poll both status URLs until each returns `succeeded`. The other states are `queued`, `running` and `failed`. On failure, read `error` in the status response. On success, the job lists the worker instance, model revision, load count and artifact URLs. The service verifies the expected PNG dimensions and channel layout, and includes a SHA-256 digest for each artifact.

```sh
curl -fsS "$base/jobs/$render_id/artifacts/render.png" -o cottage.png
curl -fsS "$base/jobs/$segment_id/artifacts/classes.png" -o room-classes.png
curl -fsS "$base/jobs/$segment_id/artifacts/histogram.json" | jq
```

`room-1` selects `examples/room_1.png` in the pinned inference source. Its 384 × 288 mask contains **class IDs** in a single grayscale channel. Use `getRaster().getSample(x, y, 0)` to read an ID with Java ImageIO. The histogram reports the dimensions, `pixelCount` and a count for each NYU13 label, including zero counts. The counts for this image must sum to 110,592. The render seed is a nonnegative Java `long`. Prompts longer than 128 generator tokens fail in the worker after admission.

## Verify the live path

With the packaged service and worker running, run the Java live check from this directory.

```sh
./mvnw test -Dtest=LiveWorkerTest -Djeveration.live=true
```

The check submits both operations through HTTP, verifies one worker instance and one load of the pinned MLX checkpoint, decodes the files, and compares their digests and pixel counts. Find the PNGs, histogram and both job records under `target/live-results/`. To target another Java service port, add `-Djeveration.url=http://127.0.0.1:PORT` using the port you configured.

## Job lifetime and cleanup

The service accepts one active job and one waiting job. An additional request receives HTTP 429 while both places are occupied. Java rejects invalid request fields with HTTP 400. An unreachable worker or invalid worker result marks an accepted job as failed and frees its slot. Only the most recent 16 finished jobs are retained. Fetch the files you want to keep before they expire or you restart the Java service.

Press Ctrl-C in each server terminal to stop it. Keep `.runtime/` to reuse the weights at the next start, or remove that directory to reclaim the local runtime and weights. If the health request fails on the first startup, wait for the worker’s ready message after checksum verification and model loading.

The original project, source port and converted model publish their own license and attribution details. [Jeveration](https://github.com/Carol-lyh/Jeveration/tree/cf74be36efe522bdf49adc3326fe233190731812) · [MLX port](https://github.com/c2p-cmd/jeveration-mlx-port/tree/c16e0a899ff0b12cb53145a48e6be6165fb39b21) · [Converted model and notices](https://huggingface.co/c2p-cmd/Jeveration-MLX-4bit/blob/90cca091e164871e6976872f093988bad825a84e/THIRD_PARTY_NOTICES.md)
