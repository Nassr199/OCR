#!/usr/bin/env bash
# On the emulator (.github/workflows/frames.yml): the frames of the app's movements in the two states a phone has the app in,
# and the profile of the code that ran.
set -u
P=com.abdulrahman.hardsubocr
mkdir -p frames
# (the emulator draws on this machine's processor, and not every one of them counts to the last digit alike)
grep -m1 "model name" /proc/cpuinfo | tee frames/cpu.txt; grep -m1 "^flags" /proc/cpuinfo | tr ' ' '\n' | grep -E "^(avx|avx2|fma|avx512f|sse4_1)$" | tr '\n' ' ' >> frames/cpu.txt
trap 'kill $(jobs -p) 2>/dev/null' EXIT
# an emulator that died keeps every word to it waiting for ever
ADB=$(command -v adb)
adb() { timeout 240 "$ADB" "$@"; }
alive() { [ "$(timeout 20 "$ADB" get-state 2>/dev/null)" = device ] || { echo "the emulator is gone, before: $1" | tee -a frames/gone.txt; bash tools/gone.sh frames/dmesg.txt; exit 1; }; }
adb root; sleep 4; adb wait-for-device
adb logcat -G 16M
# (before the screen's size: the system reads it as that changes. The emulator's launcher, too slow for the new size, put its
# «isn't responding» over the app)
adb shell settings put global hide_error_dialogs 1
adb shell pm set-user-restriction no_system_error_dialogs 1
# a small screen: the emulator draws in software, and it is the app's own thread that is measured
adb shell wm size 540x1200; adb shell wm density 210; sleep 12
adb shell settings put secure immersive_mode_confirmations confirmed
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
    # at a phone's full size
    case $c in GridOnDeviceTest|PanelOnDeviceTest|ScriptOnDeviceTest|FilmSubsOnDeviceTest) adb shell wm size reset; adb shell wm density reset; sleep 12;; esac
    of="$c${ONLY:+#$ONLY}"; [ $c != PlayerOnDeviceTest ] || of="$c#alone_it_goes_on_after_a_pause $c#goes_on_after_a_pause"
    lasts=900; case $c in PanelOnDeviceTest|ScriptOnDeviceTest|ScreenTextsOnDeviceTest) lasts=1500;; esac
    for t in $of; do timeout $lasts "$ADB" shell am instrument -w -e region 1 -e player 1 ${ONLY:+-e alone 1} -e ways "${WAYS:-0}" -e class $P.$t $P.test/androidx.test.runner.AndroidJUnitRunner; done > frames/instrument_$c.txt 2>&1
    adb logcat -d -s HSREGION:I HSPLAYER:I | sed -E 's/.*HS(REGION|PLAYER): //' | grep -v "^---" > frames/$c.txt
    adb logcat -d -s HSTOUCH:I TaplEvents:D | grep -E "HSTOUCH|ACTION_(DOWN|UP)" | tail -c 300000 > frames/touches_$c.txt
    adb logcat -d > frames/logcat_$c.txt; tail -c 400000 frames/logcat_$c.txt > t && mv t frames/logcat_$c.txt
    echo "== $c"; cat frames/$c.txt; tail -40 frames/instrument_$c.txt
  done
  case "${REGION_TESTS:-}" in *PanelOnDeviceTest*)
    # the same on a tablet's screen
    alive tablet; adb shell am force-stop $P; adb shell wm size 1600x2560; adb shell wm density 320; sleep 15; adb logcat -c
    timeout 900 "$ADB" shell am instrument -w -e player 1 -e class $P.PanelOnDeviceTest#on_a_tablet $P.test/androidx.test.runner.AndroidJUnitRunner > frames/instrument_tablet.txt 2>&1
    adb logcat -d -s HSPLAYER:I | sed -E 's/.*HSPLAYER: //' | grep -v "^---" > frames/tablet.txt; cat frames/tablet.txt; tail -20 frames/instrument_tablet.txt;;
  esac
  case "${REGION_TESTS:-}" in *EditorTimeOnDeviceTest*)
    # the editor at a phone's full size, to look at
    alive pictures; adb shell am force-stop $P; adb shell wm size reset; adb shell wm density reset; sleep 12; adb logcat -c
    timeout 700 "$ADB" shell am instrument -w -e pictures 1 -e class $P.EditorTimeOnDeviceTest#looks $P.test/androidx.test.runner.AndroidJUnitRunner > frames/instrument_pictures.txt 2>&1
    adb logcat -d -s HSPLAYER:I | sed -E 's/.*HSPLAYER: //' | grep -v "^---" > frames/looks.txt; cat frames/looks.txt; tail -20 frames/instrument_pictures.txt;;
  esac
  for f in $(adb shell ls $D | tr -d '\r' | grep -E 'player_.*(png|jpg|gz)$'); do adb pull $D/$f frames/$f > /dev/null; done
  if [ -n "${REGION_TESTS:-}" ]; then
    apk=$(adb shell pm path $P | head -1 | sed 's/package://' | tr -d '\r')
    adb shell "profman --dump-classes-and-methods --profile-file=/data/misc/profiles/cur/0/$P/primary.prof --apk=$apk --dex-location=$apk" > frames/profile_player.txt 2>&1; wc -l frames/profile_player.txt
    exit 0
  fi
  # the app at a phone's full size, to look at
  alive pictures; adb shell am force-stop $P; adb shell wm size reset; adb shell wm density reset; sleep 12
  timeout 600 "$ADB" shell am instrument -w -e pictures 1 -e class $P.PicturesOnDeviceTest $P.test/androidx.test.runner.AndroidJUnitRunner > frames/instrument_pictures.txt 2>&1
  apk=$(adb shell pm path $P | head -1 | sed 's/package://' | tr -d '\r')
  adb shell "profman --dump-classes-and-methods --profile-file=/data/misc/profiles/cur/0/$P/primary.prof --apk=$apk --dex-location=$apk" > frames/profile_region.txt 2>&1; wc -l frames/profile_region.txt
  # what the app itself wrote down of its trouble, if any
  adb shell "cat $D/diagnostics/*" 2>/dev/null | grep -a " W/\| E/\| F/\|إطارات منطقة" | tail -60 > frames/diagnostics.txt; wc -l frames/diagnostics.txt
  for f in $(adb shell ls $D | tr -d '\r' | grep -E 'region_.*(png|jpg)$'); do adb pull $D/$f frames/$f > /dev/null; done
  exit 0
fi
# what happens is written down as it goes: an emulator that dies takes its log with it
"$ADB" logcat -v time HSFRAMES:I AndroidRuntime:E DEBUG:F libc:F lowmemorykiller:I ActivityManager:I OpenGLRenderer:W *:S > frames/live.log 2>/dev/null &
( while sleep 10; do echo "== $(date +%T) $(free -m | sed -n 2p)"; ps -eo rss,comm --sort=-rss | sed -n 2,3p
  timeout 8 "$ADB" shell dumpsys meminfo $P | grep -E "GL mtrack|Graphics|Native Heap|TOTAL PSS" | head -6; done ) > frames/memory.txt 2>&1 &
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
