#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
source "$ROOT/scripts/lib/android-version.sh"
FIXTURE="$(mktemp)"
trap 'rm -f "$FIXTURE"' EXIT

cat > "$FIXTURE" <<'GRADLE'
android {
    defaultConfig {
        applicationId = "com.locco.app"
        versionCode = 7
        versionName = "0.3.9"
    }
}
GRADLE
locco_read_gradle_version "$FIXTURE"
[[ "$LOCCO_VERSION_CODE" == "7" ]]
[[ "$LOCCO_VERSION_NAME" == "0.3.9" ]]

cat >> "$FIXTURE" <<'GRADLE'
versionCode = 8
GRADLE
if locco_read_gradle_version "$FIXTURE" 2>/dev/null; then
  echo "Duplicate versionCode declaration was accepted." >&2
  exit 1
fi

cat > "$FIXTURE" <<'GRADLE'
android {
    defaultConfig {
        versionCode = 7
    }
}
GRADLE
if locco_read_gradle_version "$FIXTURE" 2>/dev/null; then
  echo "Missing versionName declaration was accepted." >&2
  exit 1
fi

echo "Android Gradle version parser tests passed."
