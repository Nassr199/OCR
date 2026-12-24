#!/usr/bin/env bash
# On the emulator (.github/workflows/frames.yml): the frames of the app's movements in the two states a phone has the app in,
# and the profile of the code that ran.
set -u
P=com.abdulrahman.hardsubocr
mkdir -p frames
adb root; sleep 4; adb wait-for-device
# a small screen: the emulator draws in software, and it is the app's own thread that is measured
adb shell wm size 540x1200; adb shell wm density 210
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 1; done
adb install -r -t app/build/outputs/apk/bench/app-bench.apk
adb install -r -t app/build/outputs/apk/androidTest/bench/app-bench-androidTest.apk
run() {
  adb shell am force-stop $P; adb logcat -c
  timeout 420 adb shell am instrument -w -e frames 1 -e class $P.FramesOnDeviceTest $P.test/androidx.test.runner.AndroidJUnitRunner > "frames/instrument_$1.txt" 2>&1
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
adb logcat -d | grep -E "AndroidRuntime|FATAL" | head -40 > frames/crashes.txt || true
exit 0
