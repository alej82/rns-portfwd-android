#!/usr/bin/env bash
# Builds the debug APK with Gradle/Chaquopy and copies it into bin/.

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

# shellcheck disable=SC1091
source "$ROOT/scripts/android-env.sh"

./gradlew :app:assembleDebug --console=plain "$@"
APK="app/build/outputs/apk/debug/app-debug.apk"
mkdir -p bin
cp "$APK" "bin/portfwd-2.0.0-arm64-v8a-debug.apk"
echo "built: bin/portfwd-2.0.0-arm64-v8a-debug.apk"
