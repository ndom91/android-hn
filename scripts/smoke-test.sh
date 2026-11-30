#!/usr/bin/env bash
# Installs a release APK on the connected emulator, opens the story list and then a story,
# and fails if the app crashes. Catches what unit tests can't, like R8 stripping a class
# that's only found by reflection (the 0.2.0 startup crash).
# Usage: scripts/smoke-test.sh path/to/app-release.apk
set -euo pipefail

apk=$1
pkg=app.hn2

adb uninstall "$pkg" >/dev/null 2>&1 || true
adb install "$apk"
adb logcat -c -b all

adb shell am start -W -n "$pkg/.ui.list.MainActivity"
sleep 15
adb shell am start -W -a android.intent.action.VIEW -d "https://news.ycombinator.com/item?id=1" -p "$pkg"
sleep 15

crash=$(adb logcat -d -b crash | grep -A 30 "Process: $pkg, PID" || true)
if [ -n "$crash" ] || ! adb shell pidof "$pkg" >/dev/null; then
  echo "$crash"
  echo "$pkg crashed or isn't running: $apk"
  exit 1
fi
echo "$pkg ran without crashing: $apk"
