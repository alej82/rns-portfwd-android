#!/usr/bin/env bash
# Installs the debug APK on the connected device and launches it.
# Usage: scripts/install-apk.sh [adb-serial]

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SERIAL="${1:-${ANDROID_SERIAL:-}}"
APK="$ROOT/bin/portfwd-2.0.0-arm64-v8a-debug.apk"
if [ ! -f "$APK" ]; then
    APK="$(ls -t "$ROOT"/bin/*.apk "$ROOT"/app/build/outputs/apk/debug/*.apk 2>/dev/null | head -1 || true)"
fi
[ -n "$APK" ] && [ -f "$APK" ] || {
    echo "error: no APK found (run scripts/build-apk.sh)" >&2
    exit 1
}

ADB=(adb)
[ -n "$SERIAL" ] && ADB+=( -s "$SERIAL" )

"${ADB[@]}" install -r -t "$APK"
"${ADB[@]}" shell am start -n io.areche.portfwd/.MainActivity >/dev/null
echo "installed and launched: $APK"
