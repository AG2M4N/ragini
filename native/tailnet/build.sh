#!/usr/bin/env bash
# Compiles the embedded-Tailscale Go core for the native apps:
#
#   native/tailnet/build.sh ios       -> native/ios/Frameworks/Tailnet.xcframework
#   native/tailnet/build.sh android   -> native/android/app/libs/tailnet.aar
#
# The Go source still lives with the Expo module
# (mobile/modules/ragini-tailnet/go) until the Expo app is retired; both apps
# are built from that one copy. Needs Go, plus Xcode (iOS) or ANDROID_HOME with
# an NDK (Android). Outputs are build products and are not committed.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
native="$(cd "$here/.." && pwd)"
cd "$native/../mobile/modules/ragini-tailnet/go"

export PATH="$(go env GOPATH)/bin:$PATH"
go install golang.org/x/mobile/cmd/gomobile golang.org/x/mobile/cmd/gobind

flags=(-trimpath -ldflags "-s -w")

case "${1:-}" in
  ios)
    out="$native/ios/Frameworks/Tailnet.xcframework"
    rm -rf "$out"; mkdir -p "$(dirname "$out")"
    gomobile bind "${flags[@]}" -target=ios -iosversion=17.0 -o "$out" .
    ;;
  android)
    # arm64 and 32-bit arm cover phones; x86_64 is for emulators.
    out="$native/android/app/libs/tailnet.aar"
    mkdir -p "$(dirname "$out")"; rm -f "$out"
    gomobile bind "${flags[@]}" -target=android/arm64,android/arm,android/amd64 \
      -androidapi 24 -o "$out" .
    rm -f "${out%.aar}-sources.jar"
    ;;
  *)
    echo "usage: $0 ios|android" >&2
    exit 2
    ;;
esac
