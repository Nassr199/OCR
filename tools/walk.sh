#!/usr/bin/env bash
# 3.0.55: the app as it is released, its names shrunk (R8), new on the emulator and gone through as by a hand, by the words on
# its screen: the guided setup put off, a film from the phone's own picker, its region with the finger held on its time, the
# pictures of its subtitles saved, then their text read and written, the editor on it, and the app closed and opened again.
# 3.0.58: and the same film once more as those of old works are, an AVI of XviD, which the phone itself does not read.
# (.github/workflows/walk.yml, "[walk]"; pictures, what was touched and the system's own words of every end go to walk/.)
set -u
P=com.abdulrahman.hardsubocr
mkdir -p walk
ADB=$(command -v adb); adb() { timeout 120 "$ADB" "$@"; }
say() { echo "$(date -u +%H:%M:%S) $*" | tee -a walk/walk.txt >&2; }

# the emulator's own end, for whoever reads the run: what the machine had left, who stopped it, and what it wrote of itself
gone() {
  say "the emulator is gone"
  [ -f walk/dmesg.txt ] && exit 1
  { sudo dmesg | tail -30; echo; free -m; echo; pgrep -af "qemu|emulator" | cut -c1-200; echo; sudo journalctl --no-pager --since "4 min ago" 2>/dev/null | grep -viE "apparmor|audit|CRON|sudo" | tail -80; } > walk/dmesg.txt 2>&1
  for f in $(sudo find /tmp "$HOME/.android" /var/crash -name "*.dmp" -newer walk/walk.begin 2>/dev/null | head -2); do sudo cat "$f" | gzip > "walk/$(basename "$f").gz"; done
  exit 1
}
: > walk/walk.begin
# every two seconds what the emulator's program holds on this machine and what the machine has left, MB; and what the app holds in the emulator
( while sleep 2; do echo "$(date -u +%H:%M:%S) $(ps -eo rss=,args= | grep -a "[q]emu-system" | awk '{s+=$1} END {printf "%d", s/1024}') $(free -m | awk '/^Mem/ {m=$7} /^Swap/ {print m, $3}') $(timeout 5 "$ADB" shell "grep -h -E 'VmRSS|RssAnon' /proc/\$(pidof $P)/status 2>/dev/null; grep -h -E 'MemAvailable' /proc/meminfo" 2>/dev/null | awk '{printf "%d ", $2/1024}')"; done > walk/mem.txt ) &
MEM=$!; trap 'kill $MEM 2>/dev/null' EXIT
# how many frames the app draws in five seconds in which nothing is touched
still() { adb shell dumpsys gfxinfo $P reset > /dev/null 2>&1; sleep 5; say "$1: $(adb shell dumpsys gfxinfo $P 2>/dev/null | grep -a -m1 'Total frames rendered' | tr -d '\r') in five seconds in which nothing is touched"; }

screen() { # the words on the screen, another program's «isn't responding» put away first (the emulator is slow)
  local k p
  for k in 1 2 3 4 5 6 7 8; do
    [ "$(timeout 20 "$ADB" get-state 2>/dev/null)" = device ] || gone
    adb shell "rm -f /data/local/tmp/u.xml; uiautomator dump /data/local/tmp/u.xml > /data/local/tmp/u.say 2>&1; cat /data/local/tmp/u.xml" > u.xml 2>/dev/null
    # (an emulator that has just begun may give nothing for a while)
    [ -s u.xml ] && grep -q "<node" u.xml || { say "nothing was read of the screen: $(adb shell cat /data/local/tmp/u.say | tr -d '\r' | head -1 | cut -c1-90)"; sleep 5; continue; }
    grep -q "responding" u.xml || break
    # another program is closed (told to wait, the emulator's launcher says it again at once), the app itself is waited for
    p=$(place "=Close app"); grep -q "HardSub OCR isn" u.xml && p=$(place "=Wait")
    say "a window in the way: $(grep -ao 'text="[^"]*responding"' u.xml | head -1)"; [ -n "$p" ] && adb shell input tap $p; sleep 4
  done
}
place() { # where a word is («=word»: that and nothing more)
  python3 - "$1" <<'PY'
import re,sys
x=open('u.xml',encoding='utf-8',errors='replace').read(); w=sys.argv[1]; b=None
q=re.escape(w[1:]) if w.startswith('=') else r'[^"]*'+re.escape(w)+r'[^"]*'
for m in re.finditer(r'<node [^>]*>',x):
    n=m.group(0)
    if re.search(r'(?:text|content-desc)="'+q+'"',n):
        r=re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"',n)
        if r: b=[int(v) for v in r.groups()]
print(*([(b[0]+b[2])//2,(b[1]+b[3])//2] if b else []))
PY
}
at() { screen; place "$1"; }
tap() { # word, seconds after, tries
  local p k; for k in $(seq 1 "${3:-5}"); do p=$(at "$1"); [ -n "$p" ] && break; sleep 3; done
  if [ -n "$p" ]; then adb shell input tap $p; say "touched $1 at $p"; else say "NOT THERE: $1"; cp u.xml "walk/without_$(date +%s).xml"; fi
  sleep "${2:-3}"; [ -n "$p" ]
}
find() { # brought to the middle of the screen, then touched
  local p y k
  for k in 1 2 3 4 5 6 7 8; do p=$(at "$1"); y=${p#* }; [ -n "$p" ] && [ "$y" -gt 350 ] && [ "$y" -lt 1950 ] && break; adb shell input swipe 540 1500 540 950 500; sleep 2; done
  tap "$1" "${2:-3}"
}
up() { adb shell input swipe 540 800 540 1700 300; sleep 2; }
above() { # further up the page (how far the swipes before went is not the same every time), then touched
  local p y k
  for k in 1 2 3 4 5 6; do p=$(at "$1"); y=${p#* }; [ -n "$p" ] && [ "$y" -gt 130 ] && break; up; done
  tap "$1" "${2:-3}"
}
shot() {
  adb exec-out screencap -p > "walk/$1.png"
  say "$1: in front $(adb shell dumpsys activity activities | grep -a -m1 topResumedActivity | grep -ao 'com[^ ]*' | head -1), the app's process $(adb shell pidof $P)"
}
begin() { adb shell am start -W -n $P/.ui.MainActivity | grep TotalTime; }

adb root; sleep 4; adb wait-for-device; adb logcat -G 16M
adb shell settings put secure immersive_mode_confirmations confirmed
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 1; done
adb push films/clip_subs.mp4 /sdcard/Movies/clip_subs.mp4 | tail -1
sudo apt-get -qq install -y libxvidcore-dev > /dev/null; gcc -O2 tools/xvid_chunks.c -o ./xvid -lxvidcore
R=$(ffprobe -v error -select_streams v:0 -show_entries stream=r_frame_rate -of default=nw=1:nk=1 films/clip_subs.mp4 | head -1)
ffmpeg -v error -nostdin -i films/clip_subs.mp4 -pix_fmt yuv420p -f rawvideo - | ./xvid 1280 720 2 1 0 0 0 > c.bin && python3 tools/oldfilms.py avi c.bin films/clip_old.avi 1280 720 ${R%/*} ${R#*/}; rm -f c.bin; ls -l films
adb push films/clip_old.avi /sdcard/Movies/clip_old.avi | tail -1
adb shell content call --method scan_volume --uri content://media --arg external_primary | tail -1
# the phone's own list of films is behind at times: its picker is not opened before the film is in it
for k in $(seq 1 40); do adb shell content query --uri content://media/external/video/media --projection _display_name 2>/dev/null | grep -q clip_subs && break; sleep 6; done
say "the film in the phone's list after $k looks"
sleep 15; screen
APK=$(ls app/build/outputs/apk/release/*.apk | head -1); ls -l "$APK"; adb install "$APK" | tail -1

for k in 1 2 3 4; do begin; sleep 20; [ -n "$(at "=لاحقًا")" ] && break; say "started again ($k)"; done
shot 01_new; for k in 1 2 3; do tap "=لاحقًا" 6 && break; done; shot 02_first_page
find "اكتشاف تلقائي" 4; find "=اختيار فيديو" 8; tap "clip_subs" 8 15; shot 03_film
find "=منطقة الترجمة" 1; shot 04_region_at_once; sleep 9; shot 05_region
p=$(at "الوقت في الفيديو")
if [ -n "$p" ]; then
  set -- $p; adb shell input swipe $1 $2 $1 $2 5000 & h=$!; sleep 3; shot 06_held; wait $h; sleep 4; adb shell input swipe $1 $2 900 $2 1500; sleep 4; shot 07_moved
else say "NOT THERE: the time of the film"; fi
tap "=تم" 4

find "=حفظ الصور فقط" 3; up; above "=اختيار مجلد" 6; tap "=Movies" 5; tap "USE THIS FOLDER" 5; tap "=ALLOW" 5; shot 08_ready
# (folded, the bar opens at the first touch and acts at the second)
up; tap "=استخراج" 4; [ -n "$(at "=Allow")" ] || tap "=استخراج" 4; tap "=Allow" 4; shot 09_pictures
for k in $(seq 1 14); do sleep 10; n=$(adb shell ls /sdcard/Movies/clip_subs_RGBImages 2>/dev/null | wc -l); echo "$n pictures"; [ "$k" -gt 3 ] && [ "$n" = "${was:-x}" ] && [ "$n" -gt 0 ] && break; was=$n; done
shot 10_pictures_saved; say "$n pictures saved"

# their text: Google Lens over the network, if it lets this machine
tap "=الاستخراج" 5; up; find "=استخراج كامل" 3; up; tap "=استخراج" 6; shot 11_text
for k in $(seq 1 24); do sleep 10; f=$(adb shell ls /sdcard/Movies 2>/dev/null | tr -d '\r' | grep -m1 'srt$'); [ -n "$f" ] && break; [ "$k" = 3 ] && shot 12_text_later; done
sleep 4; shot 13_result; say "the subtitle: ${f:-none}"
[ -n "$f" ] && { adb shell cat "/sdcard/Movies/$f" > walk/clip_subs.srt.txt; head -12 walk/clip_subs.srt.txt; }
find "=عرض وتعديل" 8; shot 14_editor
# 3.0.59: the same subtitle as a script (ASS): a line drawn over the film by the libass inside the player, its tags, the styles, and the file
tap "صيغة الترجمة" 4; shot 14a_formats
if tap "Advanced Sub Station Alpha" 6; then
  back() { adb shell input keyevent 4; sleep "${1:-3}"; }
  tap "هل رأيت" 9; shot 14b_line; still "a line of a script open"
  tap "=الوسوم" 6; shot 14c_tags; still "its tags open"; tap "=الألوان" 6; shot 14d_colors; still "their colours"; back; back 4
  # (and once more: an emulator ended here twice)
  for k in 1 2 3; do tap "=الوسوم" 5; tap "=الألوان" 5; back; back 4; say "the colours open and shut, $k"; done
  tap "الأدوات" 5; tap "=الأنماط" 9; shot 14e_styles; tap "Arial" 9; shot 14f_style
  # (out of the style, out of the styles, and the menu they were opened from)
  back 5; back 6; back 6
  tap "=حفظ" 8; shot 14g_saved
  a=$(adb shell ls /sdcard/Movies 2>/dev/null | tr -d '\r' | grep -m1 'ass$'); say "the script: ${a:-none}"
  [ -n "$a" ] && { adb shell cat "/sdcard/Movies/$a" > walk/clip_subs.ass.txt; head -24 walk/clip_subs.ass.txt; }
fi
adb shell am force-stop $P; sleep 3; begin; sleep 20; screen; shot 15_again

tap "=المصدر" 4; find "=اختيار فيديو" 8; tap "clip_old" 10 15; shot 16_old_film
find "=منطقة الترجمة" 12; shot 17_old_region; tap "=تم" 5
up; up; tap "=استخراج" 5; shot 18_old_under_way
for k in $(seq 1 24); do sleep 10; o=$(adb shell ls /sdcard/Movies 2>/dev/null | tr -d '\r' | grep -m1 'clip_old.*srt$'); [ -n "$o" ] && break; [ "$k" = 3 ] && { tap "=استخراج" 5; shot 18b_old_again; }; done
sleep 4; shot 19_old_result; say "the AVI's subtitle: ${o:-none}"
if [ -n "$o" ]; then
  adb shell cat "/sdcard/Movies/$o" > walk/clip_old.srt.txt
  say "times that differ from the MP4's: $(diff <(grep -- '-->' walk/clip_subs.srt.txt | tr -d '\r') <(grep -- '-->' walk/clip_old.srt.txt | tr -d '\r') | grep -c '^[<>]'), lines in all $(diff <(tr -d '\r' < walk/clip_subs.srt.txt) <(tr -d '\r' < walk/clip_old.srt.txt) | grep -c '^[<>]')"
fi

# what the engine answered, picture by picture, as the app's own log has it
adb shell "cat /data/data/$P/files/diagnostics/diag.log" | grep -a -E "lens|vision|Job" | grep -a -v -i -E "key|http" | cut -c1-900 > walk/answers.txt; wc -l walk/answers.txt
adb shell dumpsys activity exit-info $P | grep -a -E "timestamp|reason=|description=" | sed 's/^ *//' | cut -c1-260 > walk/ends.txt; cat walk/ends.txt
adb logcat -b all -d > l.txt
grep -a -E "am_anr|am_crash|am_kill|am_proc_died|F DEBUG|Fatal signal|FATAL EXCEPTION|AndroidRuntime: |ANR in|hardsubocr|ClassNotFound|NoSuchMethodError|UnsatisfiedLink" l.txt | cut -c1-260 | tail -3000 > walk/log.txt
grep -c "NOT THERE" walk/walk.txt
exit 0
