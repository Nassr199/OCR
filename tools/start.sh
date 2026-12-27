#!/usr/bin/env bash
# On the emulator (.github/workflows/grid.yml, «[start]»): how two versions start, by turns: what their threads do in the first
# seconds, and once for each where the app's own thread is.
set -u
P=com.abdulrahman.hardsubocr
A=$P/.ui.MainActivity
mkdir -p frames
ADB=$(command -v adb)
adb() { timeout 240 "$ADB" "$@"; }
adb root; sleep 4; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell pm set-user-restriction no_system_error_dialogs 1
adb logcat -G 16M
for turn in ${TURNS:-1 2}; do for v in ${VERSIONS:-old new}; do
  adb uninstall $P > /dev/null 2>&1
  adb install -r -t apks/$v.apk
  adb shell pm grant $P android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
  adb logcat -c
  # the first start after an installation; by its end the app has put its profile where the system looks for it
  echo "== $v, turn $turn, the first: $(adb shell am start -W -n $A | tr -d '\r' | grep TotalTime)" | tee -a frames/start.txt
  sleep 14; adb shell am force-stop $P; sleep 2
  adb shell cmd package compile -m speed-profile -f $P > /dev/null
  for k in 1 2 3; do
    adb shell atrace --async_start -b 50000 -a $P gfx view am dalvik > /dev/null
    echo "$v $turn $k: $(adb shell am start -W -n $A | tr -d '\r' | grep TotalTime)" | tee -a frames/start.txt
    sleep 10
    adb shell atrace --async_stop | gzip > frames/start_${v}_${turn}_$k.gz
    adb shell am force-stop $P; sleep 2
  done
  adb logcat -d | grep -E "spent [0-9]+ms processing FocusEvent|Displayed $P|Skipped [0-9]+ frames|ANR in $P" | cut -c1-240 > frames/log_${v}_$turn.txt; cat frames/log_${v}_$turn.txt
  if [ $turn = 1 ]; then
    adb shell am start -W --start-profiler /data/local/tmp/s_$v.trace --sampling 500 -n $A > /dev/null; sleep 14
    adb shell am profile stop $P; sleep 4; adb pull /data/local/tmp/s_$v.trace frames/s_$v.trace | tail -1; gzip -f frames/s_$v.trace
    adb shell am force-stop $P
  fi
done; done
ls -l frames
exit 0
