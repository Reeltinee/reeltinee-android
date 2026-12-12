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
# The adb server is shared: a real TV may be attached beside the emulator. Use the emulator
# unless ANDROID_SERIAL names a device.
if [ -z "${ANDROID_SERIAL:-}" ]; then
  ANDROID_SERIAL=$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" { print $1; exit }')
  [ -n "$ANDROID_SERIAL" ] || { echo "no emulator attached to the adb server" >&2; adb devices >&2; exit 1; }
  export ANDROID_SERIAL
fi
echo "UI tests on $ANDROID_SERIAL"
trap cleanup EXIT
adb wait-for-device
adb install -r -t "$app" >/dev/null
adb install -r -t "$tests" >/dev/null
adb shell input keyevent WAKEUP || true
# A "Process crashed" result carries no stack: keep this run's crashes for the failure dump.
adb logcat -b crash -c >/dev/null 2>&1 || true
out=$(adb shell am instrument -w -r "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')
printf '%s\n' "$out" | grep -E '^INSTRUMENTATION_STATUS: test=|^INSTRUMENTATION_STATUS: hitches=|^INSTRUMENTATION_STATUS: playback=|^INSTRUMENTATION_STATUS_CODE: -?[0-9]|^OK|^FAILURES|^Tests run|INSTRUMENTATION_FAILED|shortMsg' || true
if ! printf '%s\n' "$out" | grep -q '^OK ('; then
  printf '%s\n' "$out" | grep -A15 '^INSTRUMENTATION_STATUS: stack=' | head -80
  echo "--- crash buffer"
  adb logcat -b crash -d 2>/dev/null | tail -150 || true
  exit 1
fi
