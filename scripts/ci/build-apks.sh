#!/usr/bin/env bash
set -euo pipefail
./gradlew --no-daemon --max-workers=1 \
  "-Dorg.gradle.jvmargs=-Xmx1280m -Dfile.encoding=UTF-8" \
  :app:lintDebug :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
python3 scripts/ci/release_apk.py export-tools dist/android-signing-tools.json
