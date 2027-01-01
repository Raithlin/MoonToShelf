#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
: "${ANDROID_HOME:=${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
: "${ANDROID_NDK_HOME:=$ANDROID_HOME/ndk/28.2.13676358}"
export ANDROID_HOME ANDROID_NDK_HOME
if [[ ! -d "$ANDROID_NDK_HOME" ]]; then
  printf '%s\n' 'Android NDK 28.2.13676358 is required; install it with the SDK manager.' >&2
  exit 1
fi
TOOLS="$ROOT/native/build/tools"
mkdir -p "$TOOLS" "$(dirname "$1")"
export GOBIN="$TOOLS"
export PATH="$TOOLS:$PATH"
MOBILE_VERSION=v0.0.0-20261210021432-8278c22f72ca
if [[ ! -x "$TOOLS/gomobile" || ! -x "$TOOLS/gobind" ]]; then
  GOTOOLCHAIN=local go install "golang.org/x/mobile/cmd/gomobile@$MOBILE_VERSION"
  GOTOOLCHAIN=local go install "golang.org/x/mobile/cmd/gobind@$MOBILE_VERSION"
fi
cd "$ROOT/native/receiver"
# NDK r28 supports native API 21-35. Java minSdk/targetSdk remain 36; a native
# API-35 library is compatible with Android 16 and later.
# No opaque executable is shipped: both Android ABIs are built from this source.
gomobile bind -target=android/arm64,android/amd64 -androidapi=35 -trimpath -ldflags='-s -w -buildid=' -o "$1" ./bridge
