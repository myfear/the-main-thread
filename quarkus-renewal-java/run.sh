#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"

if [[ $# != 1 || "$1" != test ]]; then
    echo "Usage: ./run.sh test" >&2
    exit 2
fi
if [[ "$(uname -ms)" != "Darwin arm64" ]]; then
    echo "Run on macOS with Apple silicon in a native arm64 shell." >&2
    exit 1
fi
export JAVA_HOME="${JAVA_HOME:-$HOME/.sdkman/candidates/java/current}"
if [[ ! -x "$JAVA_HOME/bin/javac" || ! -x "$JAVA_HOME/bin/java" ]]; then
    echo "Set JAVA_HOME to an arm64 JDK 25 installation." >&2
    exit 1
fi
export TORNADOVM_HOME="$PWD/build/sdk"
export PATH="$JAVA_HOME/bin:$TORNADOVM_HOME/bin:$PATH"
mkdir -p build/classes
if [[ ! -f build/sdk/tornado-argfile.template ]]; then
    archive=build/tornado.tar.gz
    sha=a1a2b9e86e7eda4757eb5bc88e34cda37ee37f3ebec1fff0a72eaa6fb9cc9425
    if ! { [[ -f "$archive" ]] && echo "$sha  $archive" | shasum -a 256 -c -; }; then
        curl -Lf --retry 3 -o "$archive.part" https://github.com/beehive-lab/TornadoVM/releases/download/v8.3.0/tornadovm-8.3.0-jdk22plus-metal-mac-aarch64.tar.gz
        echo "$sha  $archive.part" | shasum -a 256 -c -
        mv "$archive.part" "$archive"
    fi
    mkdir -p build/sdk
    tar xzf "$archive" --strip-components=1 -C build/sdk
fi

javac -proc:none -g -cp 'build/sdk/share/java/tornado/*' -d build/classes \
    src/ObjC.java src/Metal.java tests/InteropTest.java
sed 's|${TORNADOVM_HOME}|build/sdk|g' build/sdk/tornado-argfile.template > build/jvm.args
exec java @build/jvm.args --enable-native-access=ALL-UNNAMED,tornado.drivers.metal \
    -cp build/classes InteropTest
