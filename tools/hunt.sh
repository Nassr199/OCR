#!/usr/bin/env bash
# Why the released app is not there some seconds after a cold start on this emulator: what the system says of each end.
set -u
P=com.abdulrahman.hardsubocr
mkdir -p frames
ADB=$(command -v adb); adb() { timeout 120 "$ADB" "$@"; }
adb root; sleep 4; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell pm set-user-restriction no_system_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell cat /proc/meminfo | head -5; adb shell nproc; adb shell getprop ro.hardware.egl; adb shell getprop ro.hardware.vulkan
NEW=$(ls app/build/outputs/apk/release/*.apk | head -1); OLD=$(ls old.apk)
starts() {
  for i in 1 2 3 4 5 6; do
    adb shell am force-stop $P; sleep 3
    local t; t=$(adb shell am start -W -n $P/.ui.MainActivity | sed -n 's/^TotalTime: //p' | tr -d '\r'); local a=""
    for k in 1 2 3 4 5 6 7 8; do sleep 2; a="$a$( [ -n "$(adb shell pidof $P)" ] && echo + || echo - )"; done
    echo "start $1 $t there: $a" | tee -a frames/starts.txt
  done
  adb exec-out screencap -p > "frames/release_$1.png"
}
for turn in a b; do
  for v in old new; do
    f=$NEW; [ $v = old ] && f=$OLD
    adb install -r -d "$f" | tail -1; adb logcat -b all -c; adb logcat -G 8M
    starts $v-$turn
    adb shell dumpsys activity exit-info $P | grep -a -E "timestamp|reason=|description=|importance=|trace=" | head -60 > frames/exits_$v-$turn.txt
    adb logcat -b all -d > l.txt
    grep -a -E "am_|lmkd|lowmemorykiller|F DEBUG|Fatal signal|FATAL|AndroidRuntime|ANR|ActivityManager|ActivityTaskManager: (Force|Displayed)|Watchdog|OpenGLRenderer|libEGL|hardsubocr" l.txt | grep -a -v "am_wtf" | cut -c1-260 | head -1500 > frames/log_$v-$turn.txt
    ls -la frames/log_$v-$turn.txt
  done
done
adb shell ls -la /data/tombstones /data/anr 2>/dev/null | tail -20
for t in $(adb shell ls /data/tombstones 2>/dev/null | tr -d '\r' | grep -v pb | tail -3); do adb shell cat /data/tombstones/$t | head -120 > frames/$t.txt; done
for t in $(adb shell ls /data/anr 2>/dev/null | tr -d '\r' | tail -2); do adb shell cat /data/anr/$t | head -400 > frames/$t.txt; done
exit 0
