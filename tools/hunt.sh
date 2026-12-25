#!/usr/bin/env bash
# What the drawing thread does at the first touches after a start: the system's own trace, the graphics library's programs in it.
set -u
P=com.abdulrahman.hardsubocr
mkdir -p frames
ADB=$(command -v adb); adb() { timeout 240 "$ADB" "$@"; }
adb root; sleep 4; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell pm set-user-restriction no_system_error_dialogs 1
adb shell wm size 540x1200; adb shell wm density 210; sleep 12
adb shell settings put secure immersive_mode_confirmations confirmed
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 1; done
adb shell setprop debug.hwui.skia_tracing_enabled true
adb shell setprop debug.hwui.skia_use_perfetto_track_events false
adb install -r -t app/build/outputs/apk/bench/app-bench.apk
adb install -r -t app/build/outputs/apk/androidTest/bench/app-bench-androidTest.apk
adb shell input keyevent 3; sleep 4; adb shell am start -W -n $P/.ui.MainActivity > /dev/null 2>&1; sleep 5; adb shell am force-stop $P
adb shell cmd package compile -m speed-profile -f $P
adb shell atrace --list_categories | head -40
for turn in 1 2; do
  adb shell am force-stop $P
  # the first turn as after an update, nothing of the graphics driver's kept; the second as any later start
  [ $turn = 1 ] && adb shell "rm -rf /data/data/$P/code_cache/*"
  adb shell "atrace --async_start -c -b 65536 -a $P gfx view" > /dev/null
  timeout 420 "$ADB" shell am instrument -w -e first 1 -e class $P.FramesOnDeviceTest#firstTouches $P.test/androidx.test.runner.AndroidJUnitRunner | tail -5; adb logcat -d -s HSFRAMES:I | grep -a "front\|ahead"
  adb shell "atrace --async_stop > /data/local/tmp/t$turn.txt"; adb pull /data/local/tmp/t$turn.txt frames/trace$turn.txt | tail -1
  grep -a "$P\|RenderThread\|HSMARK\|tracer\|TASK-PID" frames/trace$turn.txt | gzip -9 > frames/trace$turn.gz; ls -l frames/trace$turn.txt; rm -f frames/trace$turn.txt
done
ls -l frames
exit 0
