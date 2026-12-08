#!/bin/bash
set -euo pipefail

worker_dir=$(cd "$(dirname "$0")" && pwd)
. "$worker_dir/revisions.sh"
runtime=${JEVERATION_RUNTIME_DIR:-"$worker_dir/../.runtime"}
mkdir -p "$runtime"
runtime=$(cd "$runtime" && pwd)
stage=$(mktemp -d "$runtime/stage.XXXXXXXX")
trap 'rm -rf "$stage"' EXIT

python3.12 -I -c 'import platform, sys; sys.exit(0 if (platform.system(), platform.machine()) == ("Darwin", "arm64") else "Use arm64 Python 3.12 on an Apple Silicon Mac.")'
source_dir="$runtime/src-$source_revision"
if [[ ! -d "$source_dir" ]]; then
    archive=${JEVERATION_ARCHIVE:-"$stage/source.tgz"}
    if [[ -z "${JEVERATION_ARCHIVE:-}" ]]; then
        curl --fail --location --retry 2 \
            "https://codeload.github.com/c2p-cmd/jeveration-mlx-port/tar.gz/$source_revision" -o "$archive"
    fi
    printf '%s  %s\n' "$source_sha256" "$archive" | shasum -a 256 -c -
    mkdir "$stage/src"
    tar -xzf "$archive" --strip-components=1 -C "$stage/src"
    mv "$stage/src" "$source_dir"
fi

python3.12 -m venv "$runtime/venv"
uv pip install --python "$runtime/venv/bin/python" -r "$worker_dir/requirements.lock"
weights="$runtime/weights-$checkpoint_revision"
mkdir -p "$weights"
if ! (cd "$weights" && shasum -a 256 -c "$worker_dir/weights.sha256") >/dev/null 2>&1; then
    files=()
    while read -r digest file; do
        files+=("$file")
    done < "$worker_dir/weights.sha256"
    if [[ -n "${JEVERATION_WEIGHT_CACHE:-}" ]]; then
        for file in "${files[@]}"; do
            cp -c "$JEVERATION_WEIGHT_CACHE/$file" "$weights/$file" || cp "$JEVERATION_WEIGHT_CACHE/$file" "$weights/$file"
        done
    else
        HF_HUB_DISABLE_TELEMETRY=1 "$runtime/venv/bin/hf" download c2p-cmd/Jeveration-MLX-4bit \
            "${files[@]}" --revision "$checkpoint_revision" --local-dir "$weights" --force-download
    fi
fi
(cd "$weights" && shasum -a 256 -c "$worker_dir/weights.sha256")
printf '%s\n' 'Ready. Start the worker with ./worker/start.sh.'
