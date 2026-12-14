#!/usr/bin/env bash
# Resolve the local Android/Gradle toolchain. Source this file from scripts.

ROOT="${ROOT:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"

_find_python311() {
    local candidate
    local -a candidates=()
    [ -n "${BUILD_PYTHON:-}" ] && candidates+=("$BUILD_PYTHON")
    candidates+=("$ROOT/.build-venv/bin/python3.11")
    local which=""
    if which="$(command -v python3.11 2>/dev/null)"; then
        candidates+=("$which")
    fi
    for candidate in "$HOME"/.pyenv/versions/*/bin/python3.11 \
        /home/areche/.pyenv/versions/*/bin/python3.11 \
        /root/.pyenv/versions/*/bin/python3.11 \
        /usr/local/bin/python3.11 /usr/bin/python3.11; do
        [ -x "$candidate" ] && candidates+=("$candidate")
    done
    for candidate in "${candidates[@]}"; do
        if [ -x "$candidate" ] && "$candidate" -c \
            'import sys; raise SystemExit(0 if sys.version_info[:2] == (3, 11) else 1)' \
            >/dev/null 2>&1 && "$candidate" -m pip --version >/dev/null 2>&1; then
            printf '%s\n' "$candidate"
            return 0
        fi
    done
    return 1
}

_find_java() {
    local candidate
    local -a candidates=()
    [ -n "${JAVA_HOME:-}" ] && candidates+=("$JAVA_HOME")
    candidates+=(
        "$HOME/.local/jdk17"
        /usr/lib/jvm/java-21-openjdk-amd64
        /usr/lib/jvm/java-21-openjdk
        /usr/lib/jvm/java-17-openjdk-amd64
        /usr/lib/jvm/java-17-openjdk
        /usr/lib/jvm/java-25-openjdk-amd64
    )
    for candidate in "${candidates[@]}"; do
        if [ -x "$candidate/bin/javac" ]; then
            "$candidate/bin/java" -version >/dev/null 2>&1 || continue
            printf '%s\n' "$candidate"
            return 0
        fi
    done
    return 1
}

_find_sdk() {
    local candidate
    local -a candidates=()
    [ -n "${ANDROID_HOME:-}" ] && candidates+=("$ANDROID_HOME")
    [ -n "${ANDROID_SDK_ROOT:-}" ] && candidates+=("$ANDROID_SDK_ROOT")
    if [ -f "$ROOT/local.properties" ]; then
        local sdk_line
        sdk_line="$(sed -n 's/^sdk\.dir=//p' "$ROOT/local.properties" | head -1)"
        [ -n "$sdk_line" ] && candidates+=("$sdk_line")
    fi
    candidates+=(
        "$HOME/Android/Sdk"
        "/home/areche/Android/Sdk"
        "$HOME/.buildozer/android/platform/android-sdk"
        "/usr/lib/android-sdk"
    )
    for candidate in "${candidates[@]}"; do
        if [ -f "$candidate/platforms/android-36/android.jar" ]; then
            printf '%s\n' "$candidate"
            return 0
        fi
    done
    return 1
}

PYTHON311_BIN="$(_find_python311 || true)"
if [ -z "$PYTHON311_BIN" ]; then
    echo "error: no executable Python 3.11 with pip found (set BUILD_PYTHON)" >&2
    return 1 2>/dev/null || exit 1
fi

JAVA_HOME="$(_find_java || true)"
if [ -z "$JAVA_HOME" ]; then
    echo "error: no JDK 17+ found (set JAVA_HOME)" >&2
    return 1 2>/dev/null || exit 1
fi

ANDROID_HOME="$(_find_sdk || true)"
if [ -z "$ANDROID_HOME" ]; then
    echo "error: Android SDK platform 36 not found (set ANDROID_HOME or run scripts/setup-toolchain.sh)" >&2
    return 1 2>/dev/null || exit 1
fi
ANDROID_SDK_ROOT="$ANDROID_HOME"

export JAVA_HOME ANDROID_HOME ANDROID_SDK_ROOT
export PATH="$(dirname "$PYTHON311_BIN"):$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
if [ -d "$ANDROID_HOME/ndk" ]; then
    NDK_DIR="$(find "$ANDROID_HOME/ndk" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -1)"
    [ -n "$NDK_DIR" ] && export ANDROID_NDK_HOME="$NDK_DIR"
fi

cat > "$ROOT/local.properties" <<EOF
sdk.dir=$ANDROID_HOME
EOF
