#!/bin/sh
set -eu

worker_dir=$(cd "$(dirname "$0")" && pwd)
. "$worker_dir/revisions.sh"
runtime=${JEVERATION_RUNTIME_DIR:-"$worker_dir/../.runtime"}
weights="$runtime/weights-$checkpoint_revision"
if [ ! -x "$runtime/venv/bin/python" ] || [ ! -d "$weights" ]; then
    echo 'Run ./worker/setup.sh before starting the worker.' >&2
    exit 1
fi
(cd "$weights" && shasum -a 256 -c "$worker_dir/weights.sha256")
export HF_HUB_OFFLINE=1 HF_HUB_DISABLE_TELEMETRY=1
exec "$runtime/venv/bin/python" -I -u "$worker_dir/server.py" \
    "$runtime/src-$source_revision" "$weights" "$checkpoint_revision" "$@"
