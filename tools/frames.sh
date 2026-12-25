#!/usr/bin/env bash
# On the emulator (.github/workflows/frames.yml): the frames of the app's movements in the two states a phone has the app in,
# and the profile of the code that ran.
set -u
P=com.abdulrahman.hardsubocr
mkdir -p frames
trap 'kill $(jobs -p) 2>/dev/null' EXIT
# an emulator that died keeps every word to it waiting for ever
ADB=$(command -v adb)
adb() { timeout 240 "$ADB" "$@"; }
alive() { [ "$(timeout 20 "$ADB" get-state 2>/dev/null)" = device ] || { echo "the emulator is gone, before: $1" | tee -a frames/gone.txt; sudo dmesg | tail -40 > frames/dmesg.txt 2>&1; exit 1; }; }
adb root; sleep 4; adb wait-for-device
# a small screen: the emulator draws in software, and it is the app's own thread that is measured
adb shell wm size 540x1200; adb shell wm density 210
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
# the emulator's own launcher, too slow for the new size, put its «isn't responding» over the app: it is not needed here
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 1; done
adb install -r -t app/build/outputs/apk/bench/app-bench.apk
adb install -r -t app/build/outputs/apk/androidTest/bench/app-bench-androidTest.apk
if [ "${REGION:-0}" = 1 ]; then
  # the films into the app's own files
  adb shell am start -W -n $P/.ui.MainActivity > /dev/null 2>&1; sleep 4; adb shell am force-stop $P
  D=/data/data/$P/files; U=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
  adb shell mkdir -p $D
  for f in films/*; do adb push "$f" "$D/$(basename "$f")" | tail -1; done
  adb shell "chown -R $U:$U $D; restorecon -R $D; ls -l $D"
  adb shell cmd package compile -m speed-profile -f $P
  for c in ${REGION_TESTS:-RegionTimeOnDeviceTest RegionOpensOnDeviceTest}; do
    alive $c; adb logcat -c; adb shell am force-stop $P
    timeout 900 "$ADB" shell am instrument -w -e region 1 -e class $P.$c $P.test/androidx.test.runner.AndroidJUnitRunner > frames/instrument_$c.txt 2>&1
    adb logcat -d -s HSREGION:I | sed 's/.*HSREGION: //' | grep -v "^---" > frames/$c.txt
    adb logcat -d > frames/logcat_$c.txt; tail -c 400000 frames/logcat_$c.txt > t && mv t frames/logcat_$c.txt
    echo "== $c"; cat frames/$c.txt; tail -40 frames/instrument_$c.txt
  done
  apk=$(adb shell pm path $P | head -1 | sed 's/package://' | tr -d '\r')
  adb shell "profman --dump-classes-and-methods --profile-file=/data/misc/profiles/cur/0/$P/primary.prof --apk=$apk --dex-location=$apk" > frames/profile_region.txt 2>&1; wc -l frames/profile_region.txt
  for f in $(adb shell ls $D | tr -d '\r' | grep -E 'region_.*(png|jpg)$'); do adb pull $D/$f frames/$f > /dev/null; done
  exit 0
fi
# what happens is written down as it goes: an emulator that dies takes its log with it
"$ADB" logcat -v time HSFRAMES:I AndroidRuntime:E DEBUG:F libc:F lowmemorykiller:I ActivityManager:I OpenGLRenderer:W *:S > frames/live.log 2>/dev/null &
( while sleep 10; do echo "== $(date +%T) $(free -m | sed -n 2p)"; ps -eo rss,comm --sort=-rss | sed -n 2,3p
  timeout 8 "$ADB" shell dumpsys meminfo $P | grep -E "GL mtrack|Graphics|Native Heap|TOTAL PSS" | head -6; done ) > frames/memory.txt 2>&1 &
# the system's own home comes up in place of the launcher now, not over the test
adb shell input keyevent 3; sleep 4; adb shell am start -W -n $P/.ui.MainActivity > /dev/null 2>&1; sleep 5; adb shell am force-stop $P
run() {
  alive "$1"
  adb shell am force-stop $P; adb logcat -c
  timeout 420 "$ADB" shell am instrument -w -e frames 1 -e class $P.FramesOnDeviceTest $P.test/androidx.test.runner.AndroidJUnitRunner > "frames/instrument_$1.txt" 2>&1
  adb logcat -d -s HSFRAMES:I | sed 's/.*HSFRAMES: //' | grep -v "^---" > "frames/$1.txt"
  echo "== $1"; cat "frames/$1.txt"
}
apk=$(adb shell pm path $P | head -1 | sed 's/package://' | tr -d '\r')
# as after an update: nothing compiled, no profile
adb shell cmd package compile --reset $P; adb shell cmd package compile -m verify -f $P
run just_updated
adb shell "profman --dump-classes-and-methods --profile-file=/data/misc/profiles/cur/0/$P/primary.prof --apk=$apk --dex-location=$apk" > frames/profile.txt 2>&1
wc -l frames/profile.txt
# as after the night's compiling by the profile the APK carries alone
adb shell cmd package compile --reset $P
adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE $P/androidx.profileinstaller.ProfileInstallReceiver | tail -1
sleep 3
adb shell cmd package compile -m speed-profile -f $P
adb shell dumpsys package dexopt | grep -A6 "\[$P\]" > frames/dexopt.txt; cat frames/dexopt.txt
run after_the_night
# and what each page costs to draw
alive drawing; adb logcat -c
timeout 420 "$ADB" shell am instrument -w -e frames 1 -e class $P.DrawingOnDeviceTest $P.test/androidx.test.runner.AndroidJUnitRunner > frames/instrument_drawing.txt 2>&1
adb logcat -d -s HSFRAMES:I | sed 's/.*HSFRAMES: //' | grep -v "^---" > frames/drawing.txt; cat frames/drawing.txt
sudo dmesg | tail -30 > frames/dmesg.txt 2>&1
adb logcat -d | grep -E "AndroidRuntime|FATAL" | head -40 > frames/crashes.txt || true
exit 0
