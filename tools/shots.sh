#!/usr/bin/env bash
# Screenshots of the demo catalogue on a connected Android TV (emulator or box):
# tools/shots.sh <out dir> [extra am-start args, e.g. --ez sunset true]
# Every title, channel and picture in them is made up (app/src/debug/.../Demo.kt).
set -euo pipefail
out=${1:?out dir}; shift || true
mkdir -p "$out"
pkg=io.github.reeltinee.app.debug
act=$pkg/io.github.reeltinee.app.MainActivity
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 1.2; done; }
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "$out/$1.png"; echo "$out/$1.png"; }
start() { adb shell am start -S -W -n "$act" --ez demo true "$@" >/dev/null; sleep 8; }

start "$@"
key DPAD_DOWN DPAD_RIGHT;                   shot home
key BACK DPAD_RIGHT; sleep 2; key DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot guide
key DPAD_CENTER;                            shot live-player 4
key BACK BACK
key BACK DPAD_RIGHT DPAD_RIGHT; sleep 2; key DPAD_DOWN DPAD_CENTER; shot detail-show 3
key DPAD_DOWN DPAD_DOWN;                    shot detail-episodes
key BACK BACK DPAD_LEFT; sleep 2; key DPAD_DOWN DPAD_CENTER; sleep 3; key DPAD_CENTER; shot player 4
key BACK BACK
start --ez signedOut true "$@";             shot pair 3
start --ez noServer true "$@";              shot server 2
adb shell am force-stop $pkg
