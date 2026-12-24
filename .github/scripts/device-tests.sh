#!/usr/bin/env bash
# Runs on a booted emulator; see the "Device tests" job in build-somimusic.yml.
#
#   device-tests.sh <the folder the R8 build's APK is in>
#
# Leaves screenshots and the log in device-results/.
set -euo pipefail

results=device-results
mkdir -p "$results"
adb shell settings put global hide_error_dialogs 1
adb shell wm size $SCREEN && adb shell wm density $DENSITY && sleep 20
( while sleep 8; do echo "MEM $(date +%T) qemu $(ps -eo rss,comm | awk '/qemu/{s+=$1}END{print int(s/1024)}') guest $(timeout 5 adb shell cat /proc/meminfo 2>/dev/null | awk '/MemAvailable/{print int($2/1024)}') app $(timeout 8 adb shell dumpsys meminfo com.mahmoud.somimusic.dev 2>/dev/null | awk '/TOTAL PSS/{print "pss",int($3/1024)} /TOTAL:/{print "total",int($2/1024)} /Dalvik Heap/{print "java",int($3/1024)} /Native Heap/{print "native",int($3/1024)} /(GL|EGL) mtrack/{print $1,int($3/1024)}' | tr '\n' ' ')"; (timeout 25 adb exec-out run-as com.mahmoud.somimusic.dev tar -c -C files/device-tests . | tar -x -C "$results") > /dev/null 2>&1 || true; done ) &
trap 'timeout 40 adb logcat -d > "$results/logcat.txt" || true' EXIT
adb logcat -c

# A runner's emulator is slow enough right after it has booted for Android to
# report its own launcher as hanging, in a dialog that covers whatever is tested.
adb shell settings put global hide_error_dialogs 1

echo "PROCESSORS $(adb shell getprop ro.product.cpu.abilist), Android $(adb shell getprop ro.build.version.release), heap $(adb shell getprop dalvik.vm.heapsize)"
adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton || true
adb shell cmd uimode night no
echo "OLD APK: $(adb install old-apk/*.apk 2>&1 | tail -n 2 | tr '\n' ' ')"
adb uninstall com.mahmoud.somimusic.benchmark > /dev/null 2>&1 || true
adb install -g app/build/outputs/apk/dev/debug/*.apk
adb install -g app/build/outputs/apk/androidTest/dev/debug/*.apk
adb logcat -s STEP:V AndroidRuntime:E SomiMusic:V DEBUG:V ActivityManager:I | grep --line-buffered -E "STEP|AndroidRuntime|DEBUG|ANR in|has died|Low on memory|InnerTubeX|playable|esolv|stream|refus|HTTP" | cut -c1-420 &
timeout 1800 adb shell am instrument --no-hidden-api-checks -w \
  -e class com.mahmoud.somimusic.NativeLibrariesTest,com.mahmoud.somimusic.LookAroundTest -e steps "'$STEPS'" \
  com.mahmoud.somimusic.dev.test/androidx.test.runner.AndroidJUnitRunner | tee "$results/tests.txt" || true
kill $(jobs -p) || true
# As the app itself: since Android 11 nobody else gets to see its files.
timeout 60 adb exec-out run-as com.mahmoud.somimusic.dev tar -c -C files/device-tests . | tar -x -C "$results" || true

# `am instrument` exits with 0 whatever happened.
grep -q '^OK (' "$results/tests.txt"
