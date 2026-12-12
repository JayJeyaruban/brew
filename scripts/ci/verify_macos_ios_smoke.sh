#!/usr/bin/env bash
set -euo pipefail

chmod +x ./gradlew

./gradlew \
  :sharedUI:compileKotlinIosSimulatorArm64 \
  :runtime:iosSimulatorArm64Test \
  --stacktrace
