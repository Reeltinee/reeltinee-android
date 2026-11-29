#!/usr/bin/env bash
# Runs the UI tests (app/src/androidTest) on the adb server's one device, the
# shared Google TV emulator in CI, with plain adb: installs the debug app and its
# test app, runs them, and uninstalls both whatever happens (one TV for everyone).
# Build first: ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
set -euo pipefail
app=app/build/outputs/apk/debug/app-debug.apk
tests=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
pkg=io.github.reeltinee.app.debug
cleanup() {
  adb uninstall "$pkg.test" >/dev/null 2>&1 || true
  adb uninstall "$pkg" >/dev/null 2>&1 || true
}
trap cleanup EXIT
adb wait-for-device
adb install -r -t "$app" >/dev/null
adb install -r -t "$tests" >/dev/null
adb shell input keyevent WAKEUP || true
out=$(adb shell am instrument -w -r "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')
printf '%s\n' "$out" | grep -E '^INSTRUMENTATION_STATUS: test=|^INSTRUMENTATION_STATUS_CODE: -?[0-9]|^OK|^FAILURES|^Tests run|INSTRUMENTATION_FAILED|shortMsg' || true
if ! printf '%s\n' "$out" | grep -q '^OK ('; then
  printf '%s\n' "$out" | grep -A15 '^INSTRUMENTATION_STATUS: stack=' | head -80
  exit 1
fi
