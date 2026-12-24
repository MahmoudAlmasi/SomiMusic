#!/usr/bin/env bash
# Runs on a booted emulator; see the "Device tests" job in build-somimusic.yml.
#
#   device-tests.sh <the folder the R8 build's APK is in>
#
# Leaves screenshots and the log in device-results/.
set -euo pipefail

release_apk=$(find "$1" -name '*.apk' -print -quit)
results=device-results
mkdir -p "$results"
trap 'adb logcat -d > "$results/logcat.txt" || true' EXIT
adb logcat -c

# A runner's emulator is slow enough right after it has booted for Android to
# report its own launcher as hanging, in a dialog that covers whatever is tested.
adb shell settings put global hide_error_dialogs 1

# The build people install has been through R8, which can break what every other
# test sees working. So first: does it start?
package=$("$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -n 1)/aapt2" dump packagename "$release_apk")
adb install -g "$release_apk"
# Closes a report that was up before they were switched off.
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
adb shell monkey -p "$package" -c android.intent.category.LAUNCHER 1
for attempt in $(seq 1 30); do
  sleep 3
  adb shell uiautomator dump /sdcard/window.xml > /dev/null 2>&1 || true
  window=$(adb shell cat /sdcard/window.xml 2> /dev/null || true)
  if [[ $window == *'Use the username and password you were given.'* ]]; then
    echo "The R8 build opens with its sign-in after $((attempt * 3)) seconds."
    break
  fi
  if [ "$attempt" = 30 ]; then
    adb exec-out screencap -p > "$results/r8-build.png"
    adb logcat -d | grep -E "AndroidRuntime|FATAL EXCEPTION" | tail -n 40 || true
    echo "::error::The R8 build did not get as far as its sign-in."
    exit 1
  fi
done
adb exec-out screencap -p > "$results/r8-build.png"
adb uninstall "$package"

adb install -g app/build/outputs/apk/dev/debug/*.apk
adb install -g app/build/outputs/apk/androidTest/dev/debug/*.apk
adb shell am instrument -w \
  -e class com.mahmoud.somimusic.AccessGateDeviceTest,com.mahmoud.somimusic.NativeLibrariesTest \
  com.mahmoud.somimusic.dev.test/androidx.test.runner.AndroidJUnitRunner | tee "$results/tests.txt"
# As the app itself: since Android 11 nobody else gets to see its files.
adb exec-out run-as com.mahmoud.somimusic.dev tar -c -C files/device-tests . | tar -x -C "$results" || true

# `am instrument` exits with 0 whatever happened.
grep -q '^OK (' "$results/tests.txt"
