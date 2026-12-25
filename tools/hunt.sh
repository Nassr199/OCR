#!/usr/bin/env bash
# The editor's list flicked on the emulator with its soft edge drawn one way ($1), several times over, a debugger waiting for the emulator's end.
set -u
P=com.abdulrahman.hardsubocr
ADB=$(command -v adb); adb() { timeout 240 "$ADB" "$@"; }
trap 'kill $(jobs -p) 2>/dev/null' EXIT
which gdb || sudo apt-get install -y gdb > /dev/null 2>&1
adb root; sleep 4; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell wm size 540x1200; adb shell wm density 210; sleep 12
adb install -r -t app/build/outputs/apk/bench/app-bench.apk
adb install -r -t app/build/outputs/apk/androidTest/bench/app-bench-androidTest.apk
adb shell cmd package compile -m speed-profile -f $P
adb shell input keyevent 3; sleep 4; adb shell am start -W -n $P/.ui.MainActivity > /dev/null 2>&1; sleep 5; adb shell am force-stop $P
"$ADB" logcat -v time > live.log 2>/dev/null &
Q=$(pgrep -f qemu-system | head -1); ps -o pid,comm,rss -p "$Q"
sudo gdb -p "$Q" -batch -ex "set pagination off" -ex "handle all nostop noprint pass" -ex "handle SIGSEGV SIGABRT SIGILL SIGBUS SIGFPE SIGTRAP stop print pass" \
  -ex continue -ex "echo \nHUNTBT\n" -ex "bt 40" -ex "info registers" -ex "x/40i \$pc-90" -ex "info proc mappings" > gdb.txt 2>&1 &
sleep 25
for k in 1 2 3 4; do
  [ "$(timeout 20 "$ADB" get-state 2>/dev/null)" = device ] || break
  timeout 200 "$ADB" shell am instrument -w -e soft "$1" -e class $P.DrawingOnDeviceTest#theEditorsList $P.test/androidx.test.runner.AndroidJUnitRunner > instrument.txt 2>&1
  sleep 2
  echo "HUNT $1, time $k: the emulator is $(timeout 20 "$ADB" get-state 2>&1); $(grep -c 'flicked' live.log) flicks so far"
done
sed -n '/HUNTBT/,$p' gdb.txt | grep -v "^\[" | head -150 | cut -c1-230 | sed "s/^/GDB $1: /"
echo "HUNT $1: the debugger's last words"; tail -5 gdb.txt | cut -c1-230
exit 0
