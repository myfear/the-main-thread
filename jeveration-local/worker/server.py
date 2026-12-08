"""Loopback HTTP adapter for one resident Jeveration MLX pipeline."""
import argparse
import io
import json
import logging
import sys
import uuid
from functools import partial
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

import mlx.core as mx
import numpy as np
from PIL import Image


class RequestError(Exception):
    def __init__(self, status, message):
        super().__init__(message)
        self.status = status


class Worker:
    def __init__(self, source, weights, revision):
        sys.path.insert(0, str(source.resolve()))
        from jeveration.mlx_pipeline import MLXPipeline

        if not mx.metal.is_available() or mx.default_device() != mx.Device(mx.gpu):
            raise RuntimeError("The MLX worker requires the local Metal GPU.")
        with Image.open(source / "examples/room_1.png") as image:
            self.room = np.array(image.convert("RGB"))
        self.pipeline = MLXPipeline(str(weights))
        self.identity = {
            "workerInstance": str(uuid.uuid4()),
            "checkpointRevision": revision,
            "pipelineLoads": 1,
            "backend": "mlx-metal",
        }

    def render(self, request):
        prompt = request.get("prompt")
        seed = request.get("seed")
        if not isinstance(prompt, str) or not prompt.strip():
            raise RequestError(400, "A nonblank prompt is required.")
        if type(seed) is not int or not 0 <= seed <= 2**63 - 1:
            raise RequestError(400, "seed must be a nonnegative signed 64-bit integer.")
        tokenizer = self.pipeline.ptok
        token_ids = tokenizer.tok(prompt, add_special_tokens=False)["input_ids"]
        if len(token_ids) > tokenizer.max_prompt_tokens:
            raise RequestError(400, f"Prompt exceeds {tokenizer.max_prompt_tokens} generator tokens.")
        return self.pipeline.text_to_image([prompt], self.pipeline.generator(seed))[0]

    def segment(self, request):
        if request.get("assetId") != "room-1":
            raise RequestError(400, "assetId must be room-1.")
        logits = self.pipeline.dense_predict(self.room[None], tasks=("seg",), return_raw=True)["seg"]
        if not logits.isfinite().all().item():
            raise RuntimeError("Segmentation produced nonfinite class logits.")
        return logits.argmax(1)[0].numpy().astype(np.uint8)


class Handler(BaseHTTPRequestHandler):
    timeout = 15

    def __init__(self, *args, worker, **kwargs):
        self.worker = worker
        super().__init__(*args, **kwargs)

    def reply(self, status, media_type, data, headers=None):
        self.send_response(status)
        self.send_header("Content-Type", media_type)
        self.send_header("Content-Length", str(len(data)))
        for key, value in (headers or {}).items():
            self.send_header(key, str(value))
        self.end_headers()
        self.wfile.write(data)

    def json_reply(self, status, body):
        self.reply(status, "application/json", json.dumps(body).encode("utf-8"))

    def read_request(self):
        if self.headers.get_content_type() != "application/json":
            raise RequestError(415, "Send application/json.")
        length = self.headers.get("Content-Length", "")
        if not length.isascii() or not length.isdecimal():
            raise RequestError(411, "Content-Length is required.")
        if len(length) > 5 or int(length) > 16384:
            raise RequestError(413, "Request exceeds 16 KiB.")
        try:
            body = json.loads(self.rfile.read(int(length)).decode("utf-8"))
        except (ValueError, RecursionError):
            raise RequestError(400, "Invalid JSON.") from None
        if not isinstance(body, dict):
            raise RequestError(400, "A JSON object is required.")
        return body

    def do_GET(self):
        if self.path == "/health":
            self.json_reply(200, self.worker.identity)
        else:
            self.json_reply(404, {"error": "Unknown route."})

    def do_POST(self):
        try:
            if self.path == "/render":
                pixels = self.worker.render(self.read_request())
            elif self.path == "/segment":
                pixels = self.worker.segment(self.read_request())
            else:
                raise RequestError(404, "Unknown route.")
            buf = io.BytesIO()
            Image.fromarray(pixels).save(buf, format="PNG")
        except RequestError as error:
            self.json_reply(error.status, {"error": str(error)})
            return
        except Exception:
            logging.exception("Inference failed for %s", self.path)
            self.json_reply(500, {"error": "Inference failed. See the worker log."})
            return
        identity = self.worker.identity
        self.reply(200, "image/png", buf.getvalue(), {
            "X-Worker-Instance": identity["workerInstance"],
            "X-Checkpoint-Revision": identity["checkpointRevision"],
            "X-Pipeline-Loads": identity["pipelineLoads"],
            "X-Inference-Backend": identity["backend"],
        })


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("weights", type=Path)
    parser.add_argument("revision")
    parser.add_argument("--port", type=int, default=8766)
    args = parser.parse_args()
    worker = Worker(args.source, args.weights, args.revision)
    # HTTPServer handles requests serially on the thread that initialized MLX.
    with HTTPServer(("127.0.0.1", args.port), partial(Handler, worker=worker)) as server:
        print(f"Jeveration ready on http://127.0.0.1:{server.server_port} "
              f"({mx.device_info()['device_name']}, worker {worker.identity['workerInstance']})")
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
