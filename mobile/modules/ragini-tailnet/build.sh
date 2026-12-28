#!/usr/bin/env bash
# Compiles the Go core in ./go into the native library each platform links:
#
#   ./build.sh ios       -> ios/Tailnet.xcframework  (device + simulator)
#   ./build.sh android   -> android/libs/tailnet-classes.jar
#                           android/src/main/jniLibs/<abi>/libgojni.so
#
# Needs Go (the version in go/go.mod is fetched automatically) and, for
# Android, ANDROID_HOME with an NDK installed; for iOS, Xcode. The outputs are
# build products and are not committed — CI runs this before every app build.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
cd "$here/go"

# gomobile/gobind at the version pinned in go.mod, installed where gomobile
# expects to find gobind.
export PATH="$(go env GOPATH)/bin:$PATH"
go install golang.org/x/mobile/cmd/gomobile golang.org/x/mobile/cmd/gobind

flags=(-trimpath -ldflags "-s -w")

case "${1:-}" in
  ios)
    rm -rf "$here/ios/Tailnet.xcframework"
    gomobile bind "${flags[@]}" -target=ios -iosversion=13.4 \
      -o "$here/ios/Tailnet.xcframework" .
    ;;
  android)
    # arm64 and 32-bit arm cover phones; x86_64 is for emulators.
    tmp="$(mktemp -d)"
    trap 'rm -rf "$tmp"' EXIT
    gomobile bind "${flags[@]}" -target=android/arm64,android/arm,android/amd64 \
      -androidapi 23 -o "$tmp/tailnet.aar" .
    (cd "$tmp" && unzip -q tailnet.aar classes.jar 'jni/*')
    rm -rf "$here/android/libs" "$here/android/src/main/jniLibs"
    mkdir -p "$here/android/libs" "$here/android/src/main"
    mv "$tmp/classes.jar" "$here/android/libs/tailnet-classes.jar"
    mv "$tmp/jni" "$here/android/src/main/jniLibs"
    ;;
  *)
    echo "usage: $0 ios|android" >&2
    exit 2
    ;;
esac
