#!/usr/bin/env bash
# The released app (R8) gone through by hand, as it were: every touch by the words on the screen.
set -u
P=com.abdulrahman.hardsubocr
mkdir -p frames
ADB=$(command -v adb); adb() { timeout 120 "$ADB" "$@"; }
adb root; sleep 4; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell pm set-user-restriction no_system_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 1; done
adb push films/clip_subs.mp4 /sdcard/Movies/clip_subs.mp4 | tail -1
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Movies/clip_subs.mp4 | tail -1
adb shell content call --method scan_volume --uri content://media --arg external_primary | tail -1
at() { # where a word is on the screen
  adb shell rm -f /sdcard/u.xml; adb shell uiautomator dump /sdcard/u.xml 2>&1 | grep -av "dumped to" >&2; adb shell cat /sdcard/u.xml > u.xml 2>/dev/null
  python3 - "$1" <<'PY'
import re,sys
x=open('u.xml',encoding='utf-8',errors='replace').read(); b=None
for m in re.finditer(r'<node [^>]*>',x):
    n=m.group(0)
    w=sys.argv[1]; q=re.escape(w[1:]) if w.startswith('=') else r'[^"]*'+re.escape(w)+r'[^"]*'
    if re.search(r'(?:text|content-desc)="'+q+'"',n):
        r=re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"',n)
        if r: b=[int(v) for v in r.groups()]
print(*( [(b[0]+b[2])//2,(b[1]+b[3])//2] if b else []))
PY
}
tap() { local p; for k in $(seq 1 ${3:-3}); do p=$(at "$1"); [ -n "$p" ] && break; sleep 3; done; echo "tap $1: ${p:-not there}"; [ -n "$p" ] && adb shell input tap $p; sleep "${2:-3}"; }
find() { # brought into the middle of the screen first, by drawing the page up
  local p y
  for k in 1 2 3 4 5 6 7 8; do p=$(at "$1"); y=${p#* }; [ -n "$p" ] && [ "$y" -gt 350 ] && [ "$y" -lt 1950 ] && break; adb shell input swipe 540 1500 540 900 500; sleep 2; done
  tap "$1" "${2:-3}"
}
shot() { adb exec-out screencap -p > "frames/release_$1.png"; echo "shot $1 $(stat -c %s frames/release_$1.png)"; }

adb logcat -G 16M
adb push films/long4k.mp4 /sdcard/Movies/long4k.mp4 | tail -1
adb shell content call --method scan_volume --uri content://media --arg external_primary | tail -1
NEW=$(ls app/build/outputs/apk/release/*.apk | head -1); OLD=$(ls old.apk); ls -l "$NEW" "$OLD"
starts() { # cold starts: until the first picture, and what the app's frames held in the 6 seconds from then
  for i in 1 2 3; do
    adb shell am force-stop $P; sleep 3
    local t; t=$(adb shell am start -W -n $P/.ui.MainActivity | sed -n 's/^TotalTime: //p' | tr -d '\r'); sleep 6
    echo "start $1 $t $(adb shell dumpsys gfxinfo $P | grep -a -E "Total frames|Janky frames:|50th percentile|99th percentile" | head -4 | tr -d '\r' | sed 's/.*: //' | tr '\n' ' ')" | tee -a frames/starts.txt
    echo "      front: $(adb shell dumpsys activity activities | grep -a -m1 topResumedActivity | grep -ao 'com[^ ]*') pid: $(adb shell pidof $P)" | tee -a frames/starts.txt
  done
}
adb install -r "$OLD"; adb shell am start -W -n $P/.ui.MainActivity | grep TotalTime; sleep 15; tap "لاحقًا" 5 15
starts old-a
adb install -r "$NEW"; adb shell am start -W -n $P/.ui.MainActivity | grep TotalTime; sleep 15; shot 01_updated
starts new-a
adb install -r -d "$OLD"; adb shell am start -W -n $P/.ui.MainActivity | grep TotalTime; sleep 15
starts old-b
adb install -r -d "$NEW"; adb shell am start -W -n $P/.ui.MainActivity | grep TotalTime; sleep 15
starts new-b
shot 02_home
adb shell dumpsys activity exit-info $P | grep -a -E "timestamp|reason=|description=|importance=|trace=" | head -80 > frames/exits.txt; cat frames/exits.txt
adb logcat -b all -d > l.txt
grep -a -E "am_anr|am_crash|am_kill|am_proc|am_low|wm_|lmkd|lowmemorykiller|F DEBUG|Fatal signal|FATAL|AndroidRuntime: |ANR in|Killing|OpenGLRenderer|libEGL|hardsubocr" l.txt | cut -c1-260 | tail -4000 > frames/log.txt; wc -l frames/log.txt
for t in $(adb shell ls /data/anr 2>/dev/null | tr -d '\r' | tail -3); do adb shell cat /data/anr/$t | head -300 > frames/$t.txt; done
for t in $(adb shell ls /data/tombstones 2>/dev/null | tr -d '\r' | grep -v pb | tail -3); do adb shell cat /data/tombstones/$t | head -120 > frames/$t.txt; done
exit 0
