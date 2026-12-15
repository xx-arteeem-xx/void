#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to NDK r27c or newer}"
host=linux-x86_64
if [[ "$(uname -s)" == Darwin ]]; then host=darwin-x86_64; fi
tool="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$host/bin"
build_one() {
    local abi="$1" arch="$2" compiler="$3"
    mkdir -p "build/lib/$abi"
    CGO_ENABLED=1 GOOS=android GOARCH="$arch" CC="$tool/${compiler}26-clang" \
      go build -trimpath -buildmode=c-shared -ldflags '-checklinkname=0 -s -w -buildid= -extldflags=-Wl,-z,max-page-size=16384' \
        -o "build/lib/$abi/libvoidcore.so" ./mobile
}
build_one arm64-v8a arm64 aarch64-linux-android
build_one x86_64 amd64 x86_64-linux-android
build_one armeabi-v7a arm armv7a-linux-androideabi
build_one x86 386 i686-linux-android
