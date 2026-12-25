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
  for i in 1 2 3 4 5; do
    adb shell am force-stop $P; sleep 3
    local t; t=$(adb shell am start -W -n $P/.ui.MainActivity | sed -n 's/^TotalTime: //p' | tr -d '\r'); sleep 12
    adb shell dumpsys gfxinfo $P framestats > "frames/fs_$1_$i.txt"
    echo "start $1 $t frames: $(grep -a -m1 "Total frames" "frames/fs_$1_$i.txt" | tr -d '\r' | sed 's/.*: //') pid: $(adb shell pidof $P)" | tee -a frames/starts.txt
  done
  adb exec-out screencap -p > "frames/release_$1.png"
}
done_setup() { # the setup said to be done, as after «لاحقًا»
  adb shell am force-stop $P; local f; f=$(adb shell ls /data/data/$P/shared_prefs | tr -d '\r' | grep -v key | head -20); echo "prefs: $f"
  for x in $f; do adb shell cat /data/data/$P/shared_prefs/$x | grep -a -c . ; done
}
for turn in a b; do
  for v in old new; do
    f=$NEW; [ $v = old ] && f=$OLD
    adb uninstall $P > /dev/null 2>&1; adb install "$f" | tail -1; adb logcat -b all -c; adb logcat -G 8M
    starts setup-$v-$turn
    adb logcat -b all -d | grep -a -E "am_anr|am_crash|ActivityTaskManager: Displayed" | cut -c1-220 > frames/log_$v-$turn.txt; cat frames/log_$v-$turn.txt | head -20
  done
done
done_setup
exit 0
