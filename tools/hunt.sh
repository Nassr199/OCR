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
ls -l app/build/outputs/apk/release/; adb install -r app/build/outputs/apk/release/*.apk
adb logcat -c
at() { # where a word is on the screen
  adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb shell cat /sdcard/u.xml > u.xml 2>/dev/null
  python3 - "$1" <<'PY'
import re,sys
x=open('u.xml',encoding='utf-8',errors='replace').read(); b=None
for m in re.finditer(r'<node [^>]*>',x):
    n=m.group(0)
    if re.search(r'(?:text|content-desc)="[^"]*'+re.escape(sys.argv[1])+r'[^"]*"',n):
        r=re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"',n)
        if r: b=[int(v) for v in r.groups()]
print(*( [(b[0]+b[2])//2,(b[1]+b[3])//2] if b else []))
PY
}
tap() { local p; for k in 1 2 3; do p=$(at "$1"); [ -n "$p" ] && break; sleep 3; done; echo "tap $1: ${p:-not there}"; [ -n "$p" ] && adb shell input tap $p; sleep "${2:-3}"; }
shot() { adb exec-out screencap -p > "frames/release_$1.png"; echo "shot $1 $(stat -c %s frames/release_$1.png)"; }
adb shell am start -W -n $P/.ui.MainActivity | grep -i "status\|time"; sleep 20; shot 1_start
tap "لاحقًا" 5; shot 2_home
tap "الإعدادات" 4; shot 3_settings
tap "الفيديو" 4; shot 4_page; adb shell input keyevent 4; sleep 3
adb shell input swipe 540 1800 540 700 400; sleep 3; shot 5_scrolled
tap "الإعدادات" 2; tap "التحرير" 4; shot 6_editor
tap "المعالجة" 3; shot 7_process
tap "الاستخراج" 3; tap "اكتشاف تلقائي" 3; shot 8_source
tap "اختيار فيديو" 8; shot 9_picker
tap "clip_subs" 8; shot 10_chosen
adb shell input swipe 540 1700 540 1000 500; sleep 3
tap "منطقة الترجمة" 12; shot 11_region
p=$(at "الوقت في الفيديو"); echo "strip $p"; if [ -n "$p" ]; then set -- $p; adb shell input swipe $1 $2 $1 $2 4000 & sleep 3; shot 12_held; wait $!; sleep 4; shot 13_after; fi
adb shell input keyevent 4; sleep 4; shot 14_back
adb logcat -d > l.txt; grep -a -E "FATAL|AndroidRuntime|ClassNotFound|NoSuchMethod|NoClassDef|UnsatisfiedLink|hardsubocr.*died" l.txt | head -40 > frames/crashes.txt; cat frames/crashes.txt; adb shell pidof $P
exit 0
