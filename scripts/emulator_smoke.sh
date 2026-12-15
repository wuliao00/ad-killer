#!/bin/bash
set -euo pipefail
mkdir -p .test-screenshots
exec > >(tee .test-screenshots/emulator-setup.log) 2>&1
# Invalidate a previous manifest even if installation fails before the Python runner starts.
rm -f .test-screenshots/suite-status.json
adb install -r "${APP_APK:-$(find app/build/outputs/apk -name app-debug.apk -print -quit)}"
adb install -r "${TEST_APK:-$(find app/build/outputs/apk -name app-debug-androidTest.apk -print -quit)}"
adb install -r "$(find app/build/outputs/apk -name fixture-debug.apk -print -quit)"
trap 'adb shell settings put system font_scale 1.0; adb shell settings put global animator_duration_scale 1.0; adb shell settings put global window_animation_scale 1.0; adb shell settings put global transition_animation_scale 1.0; adb shell wm size reset; adb shell wm density reset' EXIT
# Install/setup failures remain fatal. Independent instrumentation results are aggregated without
# retries: a prior probe failure must not skip later evidence or become a successful suite.
python3 scripts/emulator_suite.py
