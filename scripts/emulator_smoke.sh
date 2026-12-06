#!/bin/bash
set -euo pipefail
mkdir -p .test-screenshots
exec > >(tee .test-screenshots/emulator-setup.log) 2>&1
adb install -r "${APP_APK:-$(find app/build/outputs/apk -name app-debug.apk -print -quit)}"
adb install -r "${TEST_APK:-$(find app/build/outputs/apk -name app-debug-androidTest.apk -print -quit)}"
adb install -r "$(find app/build/outputs/apk -name fixture-debug.apk -print -quit)"
run_case() {
  adb shell am instrument -w -e scenario "$1" io.github.adkiller.test/io.github.adkiller.UiSmokeInstrumentation | tee ".test-screenshots/$1.txt"
  grep -q 'PASS: launcher/icon' ".test-screenshots/$1.txt"
  ! grep -q 'FAIL:' ".test-screenshots/$1.txt"
}
trap 'adb shell settings put system font_scale 1.0; adb shell settings put global animator_duration_scale 1.0; adb shell settings put global window_animation_scale 1.0; adb shell settings put global transition_animation_scale 1.0; adb shell wm size reset; adb shell wm density reset' EXIT
adb shell settings put system font_scale 1.0
# Screenshot API handshake needs a settled fixture, not an activity-transition race.
# Moving geometry must still fail closed in production. The seven UI cases below retain animations.
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell am instrument -w -e scenario capture io.github.adkiller.test/io.github.adkiller.UiSmokeInstrumentation | tee .test-screenshots/learning-capture.txt
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 34 ]; then
  grep -q 'PASS: real window screenshot' .test-screenshots/learning-capture.txt
else
  grep -q 'PASS: legacy ordinary service connects' .test-screenshots/learning-capture.txt
fi
! grep -q 'FAIL:' .test-screenshots/learning-capture.txt
adb shell settings put global window_animation_scale 1.0
adb shell settings put global transition_animation_scale 1.0
adb shell am instrument -w -e scenario cascade io.github.adkiller.test/io.github.adkiller.UiSmokeInstrumentation | tee .test-screenshots/cascade.txt
grep -q 'PASS: bounded cascade' .test-screenshots/cascade.txt
! grep -q 'FAIL:' .test-screenshots/cascade.txt
adb shell am instrument -w -e scenario private-dns io.github.adkiller.test/io.github.adkiller.UiSmokeInstrumentation | tee .test-screenshots/private-dns.txt
grep -q 'PASS: private DNS UID guard' .test-screenshots/private-dns.txt
! grep -q 'FAIL:' .test-screenshots/private-dns.txt
# Emulator-only crash diagnostics: locale changes can recreate Activities; retain main-thread failures.
adb logcat -b crash -c
adb shell am instrument -w -e scenario locales io.github.adkiller.test/io.github.adkiller.UiSmokeInstrumentation | tee .test-screenshots/locales.txt
adb logcat -b crash -d > .test-screenshots/locales-crash.log
grep -q 'PASS: actual app locales' .test-screenshots/locales.txt
! grep -q 'FAIL:' .test-screenshots/locales.txt
run_case default
run_case dark
run_case dark-dynamic
adb shell settings put system font_scale 1.6
run_case large-font
adb shell wm size 640x1280
adb shell wm density 320
run_case compact-large
adb shell settings put global animator_duration_scale 0
run_case reduced-motion
adb shell settings put system font_scale 1.0
adb shell settings put global animator_duration_scale 1.0
# This Android 8 image cannot reliably switch to a landscape virtual framebuffer at runtime.
# Exercise tablet dp in portrait using the native framebuffer; newer APIs cover landscape tablets.
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -lt 34 ]; then
  adb shell wm size reset
  adb shell wm density 160
else
  adb shell wm size 2560x1600
fi
run_case tablet
adb pull /sdcard/Android/data/io.github.adkiller/files/screenshots .test-screenshots/

# Seven scenarios, four pages and seven functional dialogs each.
test "$(find .test-screenshots/screenshots -name '*.png' | wc -l)" -eq 77
