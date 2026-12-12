#!/usr/bin/env bash
set -euo pipefail

chmod +x ./gradlew

# Fail fast on style violations in CI. Local auto-format-on-build is disabled when CI=true.
./gradlew lintKotlin --stacktrace

# Android application plus real headless QuickJS/SQLite runtime tests.
./gradlew \
  :androidApp:assembleDebug \
  :androidApp:testDebugUnitTest \
  :runtime:jvmTest \
  --stacktrace
