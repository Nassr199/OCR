#!/usr/bin/env bash
# A film with subtitles inside it, for FilmSubsOnDeviceTest (.github/workflows/frames.yml, "[inside]"): films/talk.mp4 (Tears of Steel,
# CC BY 3.0, mango.blender.org) with an Arabic script in a font of its own (Amiri, SIL OFL) and an English SubRip; and one with a single
# subtitle, written by FFmpeg into an MP4. Never committed.
set -eu
sudo apt-get -qq update >/dev/null; sudo apt-get -qq install -y ffmpeg mkvtoolnix fonts-hosny-amiri >/dev/null
export LC_ALL=C.UTF-8
python3 - <<'P'
ar = ["هل رأيت إلى أين ذهب؟", "أعرف ذلك", "كنا نظن أن الشتاء لن ينتهي\\Nلكن الربيع جاء في موعده", "سأعود قبل أن تغيب الشمس", "لم أنظر إلى أحد غيرك قط"]
en = ["Did you see where he went?", "I know that", "We thought the winter would never end\nbut spring came in its time", "I will be back before the sun sets", "I never looked at anyone but you"]
def ass(ms): cs = (ms + 5) // 10; return "%d:%02d:%02d.%02d" % (cs // 360000, cs // 6000 % 60, cs // 100 % 60, cs % 100)
def srt(ms): return "%02d:%02d:%02d,%03d" % (ms // 3600000, ms // 60000 % 60, ms // 1000 % 60, ms % 1000)
head = """[Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 536
WrapStyle: 0

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: حوار,Amiri,104,&H00FFFFFF,&H000000FF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2.5,1,2,20,20,24,1
Style: لافتة,Amiri,80,&H0000E0FF,&H000000FF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,0,8,20,20,20,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
"""
n = 22
with open("a.ass", "w", encoding="utf-8-sig") as f:
    f.write(head)
    for k in range(n): f.write("Dialogue: 0,%s,%s,%s,,0,0,0,,%s\n" % (ass(600 + k * 2620), ass(2500 + k * 2620), "لافتة" if k % 7 == 5 else "حوار", ar[k % 5]))
with open("b.srt", "w", encoding="utf-8") as f:
    for k in range(n): f.write("%d\n%s --> %s\n%s\n\n" % (k + 1, srt(604 + k * 2620), srt(2507 + k * 2620), en[k % 5]))
P
font=$(fc-list | grep -i 'Amiri-Regular' | head -1 | cut -d: -f1); ls -l "$font"
mkvmerge -q -o films/inside.mkv films/talk.mp4 --language 0:ara a.ass --language 0:eng --track-name 0:Full --default-track-flag 0:no b.srt --attachment-mime-type font/ttf --attach-file "$font"
ffmpeg -v error -nostdin -y -i films/talk.mp4 -i b.srt -map 0 -map 1 -c copy -c:s mov_text -metadata:s:s:0 language=eng films/one.mp4
ls -l films/inside.mkv films/one.mp4
