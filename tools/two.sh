#!/usr/bin/env bash
# On the emulator (.github/workflows/grid.yml): two versions by turns, the same test on each.
set -u
P=com.abdulrahman.hardsubocr
mkdir -p frames
ADB=$(command -v adb)
adb() { timeout 240 "$ADB" "$@"; }
adb root; sleep 4; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
D=/data/data/$P/files
for turn in 1 2 3; do for v in old new; do
  adb uninstall $P > /dev/null 2>&1; adb uninstall $P.test > /dev/null 2>&1
  adb install -r -t apks/$v.apk; adb install -r -t apks/$v-test.apk
  adb shell am start -W -n $P/.ui.MainActivity > /dev/null 2>&1; sleep 4; adb shell am force-stop $P
  U=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
  adb shell mkdir -p $D; adb push clip.mp4 $D/clip.mp4 | tail -1; adb shell "chown -R $U:$U $D; restorecon -R $D"
  adb logcat -c
  timeout 400 "$ADB" shell am instrument -w -e player 1 -e class $P.GridOnDeviceTest $P.test/androidx.test.runner.AndroidJUnitRunner > frames/instrument_${v}_$turn.txt 2>&1
  adb logcat -d -s HSPLAYER:I | sed -E 's/.*HSPLAYER: //' | grep -v "^---" > frames/${v}_$turn.txt
  adb logcat -d | grep -E "mpv  .*(video-zoom|Resize|Video display|Video scale|Using FBO|scaler|hwdec|Dither|GL_RENDERER|GL_VERSION|Loading hwdec|shader)" | cut -c1-220 > frames/mpv_${v}_$turn.txt
  echo "== $v, turn $turn"; cat frames/${v}_$turn.txt
  for f in $(adb shell ls $D | tr -d '\r' | grep -E 'player_look_grid.*png$'); do adb pull $D/$f frames/${v}_${turn}_$f > /dev/null; done
done; done
exit 0
