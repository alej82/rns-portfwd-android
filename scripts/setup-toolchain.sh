#!/usr/bin/env bash
# Verifies/prepares the Gradle + Android SDK + JDK + Python 3.11 toolchain.

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

# On an explicit ANDROID_HOME without platform 36, try the SDK manager first.
if [ -n "${ANDROID_HOME:-}" ] && [ ! -f "$ANDROID_HOME/platforms/android-36/android.jar" ]; then
    SDKMANAGER="$(find "$ANDROID_HOME" -path '*/cmdline-tools/*/bin/sdkmanager' 2>/dev/null | sort -V | tail -1)"
    if [ -n "$SDKMANAGER" ]; then
        echo "Installing Android platform 36 and build-tools 36.0.0..."
        yes | "$SDKMANAGER" --sdk_root="$ANDROID_HOME" --licenses >/dev/null || true
        "$SDKMANAGER" --sdk_root="$ANDROID_HOME" "platforms;android-36" "build-tools;36.0.0" "platform-tools"
    fi
fi

# shellcheck disable=SC1091
source "$ROOT/scripts/android-env.sh"

GRADLE_DIST="${GRADLE_USER_HOME:-$HOME/.gradle}/wrapper/dists/gradle-9.4.1-bin"
if ! ls "$GRADLE_DIST"/*/gradle-9.4.1/bin/gradle >/dev/null 2>&1; then
    echo "Gradle wrapper will download Gradle 9.4.1 on first build."
fi

echo "python3.11: $PYTHON311_BIN ($("$PYTHON311_BIN" --version 2>&1))"
echo "JAVA_HOME: $JAVA_HOME ($("$JAVA_HOME/bin/java" -version 2>&1 | head -1))"
echo "ANDROID_HOME: $ANDROID_HOME (platform 36, build-tools 36.0.0)"
if [ -n "${ANDROID_NDK_HOME:-}" ]; then
    echo "NDK: $ANDROID_NDK_HOME"
else
    echo "NDK: not required for prebuilt Chaquopy wheels; not found in SDK"
fi
echo "wrapper: Gradle 9.4.1, Android Gradle Plugin 9.1.0, Kotlin 2.4.21, Chaquopy 17.0.0"
echo "next: scripts/build-apk.sh"
