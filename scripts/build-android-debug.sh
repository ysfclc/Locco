#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
command -v gradle >/dev/null || { echo "Gradle 8.11.1 is required. Install it or use the GitHub Actions build." >&2; exit 2; }

# Always rebuild native libraries from this source revision; never package stale JNI outputs.
"$ROOT/scripts/build-rust-android.sh"

gradle -p "$ROOT/android" --no-daemon assembleDebug
APK="$ROOT/android/app/build/outputs/apk/debug/app-debug.apk"
test -s "$APK"
"$ROOT/scripts/verify-android-apk.sh" "$APK"
echo "Debug APK: $APK"
