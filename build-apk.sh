#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

if [ -z "${AAPT2_OVERRIDE:-}" ]; then
  exec nix develop --command ./build-apk.sh "$@"
fi

./gradlew :app:assembleDebug -Pandroid.aapt2FromMavenOverride="$AAPT2_OVERRIDE" "$@"
echo "APK built: app/build/outputs/apk/debug/app-debug.apk"
ls -lh app/build/outputs/apk/debug/app-debug.apk
