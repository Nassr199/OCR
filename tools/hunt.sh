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
  adb shell rm -f /data/local/tmp/u.xml; adb shell uiautomator dump /data/local/tmp/u.xml 2>&1 | grep -av "dumped to" >&2; adb shell cat /data/local/tmp/u.xml > u.xml 2>/dev/null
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
tap() { local p; for k in $(seq 1 ${3:-3}); do p=$(at "$1"); [ -n "$p" ] && break; sleep 3; done; echo "tap $1: ${p:-not there}"; [ -z "$p" ] && { K=$((${K:-0}+1)); cp u.xml "frames/lost_$K.xml" 2>/dev/null; }; [ -n "$p" ] && adb shell input tap $p; sleep "${2:-3}"; }
find() { # brought into the middle of the screen first, by drawing the page up
  local p y
  for k in 1 2 3 4 5 6 7 8; do p=$(at "$1"); y=${p#* }; [ -n "$p" ] && [ "$y" -gt 350 ] && [ "$y" -lt 1950 ] && break; adb shell input swipe 540 1500 540 900 500; sleep 2; done
  tap "$1" "${2:-3}"
}
shot() { adb exec-out screencap -p > "frames/release_$1.png"; echo "$(date -u +%H:%M:%S) shot $1 $(stat -c %s frames/release_$1.png) front: $(adb shell dumpsys activity activities | grep -a -m1 topResumedActivity | grep -ao 'com[^ ]*')"; }

adb logcat -G 16M

adb shell content call --method scan_volume --uri content://media --arg external_primary | tail -1
sleep 20
NEW=$(ls app/build/outputs/apk/release/*.apk | head -1); ls -l "$NEW"
adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 2; adb shell input keyevent 3; sleep 12
for k in 1 2 3; do p=$(at "=Wait"); [ -n "$p" ] && { echo "another's window: $p"; adb shell input tap $p; sleep 3; }; done
adb install -r "$NEW"; adb shell am start -W -n $P/.ui.MainActivity | grep TotalTime; sleep 20; shot 01_start
tap "لاحقًا" 5 10; shot 02_home
find "اكتشاف تلقائي" 4; shot 03_video
find "=اختيار فيديو" 8; shot 04_picker
tap "clip_subs" 8; shot 05_chosen
find "=حفظ الصور فقط" 3; shot 12_only
adb shell input swipe 540 900 540 1900 300; adb shell input swipe 540 900 540 1900 300; sleep 2; tap "=اختيار مجلد" 6
tap "Movies" 5 8; tap "USE THIS FOLDER" 5 8; tap "ALLOW" 5 8; shot 15_folder
adb shell input swipe 540 900 540 1500 300; sleep 3; tap "=استخراج" 4; shot 16_asked; tap "=Allow" 4; shot 16_started; for k in 1 2 3 4 5 6; do sleep 12; shot 17_going_$k; done
adb shell ls -R /sdcard/Movies | head -60 | tee frames/saved.txt
# again, the text too: read by Google Lens over the network, if it lets this machine
tap "=الاستخراج" 5; adb shell input swipe 540 900 540 1900 300; sleep 2; find "=استخراج كامل" 3; shot 30_full
adb shell input swipe 540 900 540 1500 300; sleep 3; tap "=استخراج" 5; shot 31_started; for k in 1 2 3 4 5 6 7 8; do sleep 12; shot 32_going_$k; done
adb shell ls -R /sdcard/Movies | grep -a "srt" | tee -a frames/saved.txt; for f in $(adb shell ls /sdcard/Movies | tr -d '\r' | grep srt); do adb shell cat "/sdcard/Movies/$f" > "frames/$f.txt"; done
adb shell input swipe 540 900 540 1900 300; sleep 2; shot 33_result; tap "=التحرير" 6; shot 34_editor
adb shell input swipe 540 1600 540 900 400; sleep 3; shot 35_editor_scrolled
adb shell am force-stop $P; sleep 3; adb shell am start -W -n $P/.ui.MainActivity | grep TotalTime; sleep 15; shot 36_again
adb shell dumpsys activity exit-info $P | grep -a -E "timestamp|reason=|description=" | head -40 > frames/exits.txt; cat frames/exits.txt
adb logcat -b all -d > l.txt
grep -a -E "am_anr|am_crash|am_kill|am_proc_died|F DEBUG|Fatal signal|FATAL EXCEPTION|AndroidRuntime: |ANR in|hardsubocr|OpenGLRenderer|ClassNotFound|NoSuchMethodError|UnsatisfiedLink" l.txt | cut -c1-260 | tail -3000 > frames/log.txt; wc -l frames/log.txt
exit 0
