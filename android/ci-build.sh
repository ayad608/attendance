#!/usr/bin/env bash
# Builds the attendance APK and uploads it to a GitHub release.
# On a GitHub Actions runner (java 17 + Android SDK preinstalled):
#   gradle -p android assembleRelease
# In a bare sandbox without the SDK, the same APK can be built by hand with
# aapt2 + javac + d8 + zipalign + apksigner.
set -euo pipefail
cd "$(dirname "$0")/.."
KS="${RUNNER_TEMP:-/tmp}/attendance.jks"
if [ -n "${KEYSTORE_B64:-}" ]; then
  printf '%s' "$KEYSTORE_B64" | base64 -d > "$KS"
  export KEYSTORE_PASSWORD="${KEYSTORE_PASSWORD:?KEYSTORE_PASSWORD missing}"
else
  PW="$(head -c 32 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)"
  keytool -genkeypair -v -keystore "$KS" -storepass "$PW" -keypass "$PW" \
    -alias attendance -keyalg RSA -keysize 2048 -validity 10950 \
    -dname "CN=Attendance, O=Ayad, C=EG" >/dev/null
  export KEYSTORE_PASSWORD="$PW"
fi
export KEYSTORE_FILE="$KS" KEY_ALIAS=attendance KEY_PASSWORD="${KEY_PASSWORD:-$KEYSTORE_PASSWORD}"
gradle -p android assembleRelease --no-daemon --stacktrace
APK="android/app/build/outputs/apk/release/app-release.apk"
test -f "$APK"
cp "$APK" attendance-1.0.apk
sha256sum attendance-1.0.apk
TAG="apk-v1.0"
if gh release view "$TAG" >/dev/null 2>&1; then
  gh release upload "$TAG" attendance-1.0.apk --clobber
else
  gh release create "$TAG" attendance-1.0.apk --title "حضور وانصراف — تطبيق أندرويد 1.0" --notes-file android/RELEASE_NOTES.md
fi
