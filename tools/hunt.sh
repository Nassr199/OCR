#!/usr/bin/env bash
# The app's movements on the emulator with one thing left out ($1): which of them the emulator's graphics cannot take.
set -u
P=com.abdulrahman.hardsubocr
ADB=$(command -v adb); adb() { timeout 240 "$ADB" "$@"; }
trap 'kill $(jobs -p) 2>/dev/null' EXIT
adb root; sleep 4; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell wm size 540x1200; adb shell wm density 210; sleep 12
adb install -r -t app/build/outputs/apk/bench/app-bench.apk
adb install -r -t app/build/outputs/apk/androidTest/bench/app-bench-androidTest.apk
adb shell cmd package compile -m speed-profile -f $P
adb shell input keyevent 3; sleep 4; adb shell am start -W -n $P/.ui.MainActivity > /dev/null 2>&1; sleep 5; adb shell am force-stop $P
"$ADB" logcat -v time > live.log 2>/dev/null &
G=now; [ "$1" = wide ] && G=wide
timeout 300 "$ADB" shell am instrument -w -e frames 1 -e glass $G -e class $P.DrawingOnDeviceTest $P.test/androidx.test.runner.AndroidJUnitRunner > drawing.txt 2>&1
timeout 420 "$ADB" shell am instrument -w -e frames 1 -e glass $G -e without "$1" -e class $P.FramesOnDeviceTest $P.test/androidx.test.runner.AndroidJUnitRunner > instrument.txt 2>&1
sleep 2
echo "HUNT $1: the emulator is $(timeout 20 "$ADB" get-state 2>&1)"
grep HSFRAMES live.log | sed 's/.*HSFRAMES[^:]*: //' | grep -v "not on" | cut -c1-240 | sed "s/^/HUNT $1: /"
echo "HUNT $1: its last words"; tail -45 live.log | cut -c1-230
sudo dmesg | tail -4
exit 0
