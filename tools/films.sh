#!/usr/bin/env bash
# The films of the region screen's device tests (.github/workflows/frames.yml, "[region]"), made from Blender's open film
# Tears of Steel (CC BY 3.0, mango.blender.org); never committed. Beside each, what ffprobe says of its frames' times.
set -u
sudo apt-get -qq update >/dev/null; sudo apt-get -qq install -y ffmpeg fonts-noto-core >/dev/null
mkdir -p films
F="ffmpeg -v error -nostdin -y"
got() { [ -s "$1" ] && [ "$(stat -c %s "$1")" -gt "$2" ]; }
B=https://download.blender.org/demo/movies/ToS
curl -fsSL "$B/" | grep -oE 'href="[^"?]+\.(mov|mkv|mp4|webm|avi)"' | cut -d'"' -f2 | sort -u > tos.txt; echo "there: $(tr '\n' ' ' < tos.txt)"
for u in $(grep -iE '1080|720' tos.txt | sed "s#^#$B/#") $(grep -viE '1080|720' tos.txt | sed "s#^#$B/#") \
  https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4 \
  https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4 \
  https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/1080/Big_Buck_Bunny_1080_10s_30MB.mp4 \
  https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/360/Big_Buck_Bunny_360_10s_1MB.mp4; do
  at=150; case "$u" in *10s*) at=0;; esac
  timeout 400 $F -ss $at -t 60 -i "$u" -map 0:v:0 -map 0:a:0? -vf "scale=1920:-2" -c:v libx264 -preset veryfast -crf 16 -pix_fmt yuv420p -c:a aac -ac 2 src.mp4
  if got src.mp4 1000000; then echo "a minute of $u"; break; fi
done
got src.mp4 1000000 || { echo "no film to be had"; exit 1; }
case "${REGION_TESTS:-}" in *OldFilms*)
  # (3.0.58, "[old]": the clip with subtitles, and it and others in the files of old works)
  $F -stream_loop 5 -i src.mp4 -t 40 -an -vf "scale=1280:720,subtitles=bench/rust/subs.ass" -c:v libx264 -crf 20 -pix_fmt yuv420p films/clip_subs.mp4
  rm -f src.mp4; bash tools/oldfilms.sh; exit 0;;
esac
case "${REGION_TESTS:-}" in *ScreenTexts*)
  # (3.0.60, "[screen]": lines with a logo beside them and texts of the picture itself; and the same lines dark)
  for s in screen dark; do $F -stream_loop 5 -i src.mp4 -t 75 -an -vf "scale=1280:720,subtitles=bench/rust/$s.ass" -c:v libx264 -crf 20 -pix_fmt yuv420p films/clip_$s.mp4; cp bench/rust/$s.ass films/; done
  rm -f src.mp4; ls -l films; exit 0;;
esac
# a minute with its sound, a key frame every ten seconds (the editor's player)
$F -i src.mp4 -vf "scale=1280:-2" -map 0:v:0 -map 0:a:0? -c:v libx264 -crf 20 -g 240 -pix_fmt yuv420p -c:a copy films/talk.mp4
# (3.0.58, "[panel]": and one that is black)
case "${REGION_TESTS:-}" in *PanelOnDeviceTest*)
  $F -f lavfi -i color=black:s=1280x720:r=24 -f lavfi -i anullsrc=r=44100:cl=stereo -t 20 -c:v libx264 -pix_fmt yuv420p -c:a aac films/black.mp4
  rm -f src.mp4; ls -l films; exit 0;;
esac
# 25 frames a second, lines of every length in it; and the same film saying of itself 120
$F -stream_loop 5 -i src.mp4 -t 36 -an -vf "fps=25,scale=1280:720,subtitles=bench/rust/short.ass" -c:v libx264 -crf 20 -g 50 -pix_fmt yuv420p -video_track_timescale 12000 -movflags +frag_keyframe+empty_moov+default_base_moof films/says25.mp4
cp bench/rust/short.ass films/; cp films/says25.mp4 films/says120.mp4; python3 tools/says120.py films/says120.mp4; ffprobe -v error -show_entries stream=r_frame_rate,avg_frame_rate -of compact films/says120.mp4
case "${REGION_TESTS:-}" in *PlayerOnDeviceTest*) rm -f src.mp4; ls -l films; exit 0;; esac
$F -stream_loop 5 -i src.mp4 -t 40 -an -vf "scale=1280:720,subtitles=bench/rust/subs.ass" -c:v libx264 -crf 20 -pix_fmt yuv420p films/clip_subs.mp4
# its picture begins 0.7 s after its sound
$F -itsoffset 0.7 -t 12.5 -i films/clip_subs.mp4 -f lavfi -t 13 -i sine=frequency=440 -map 0:v -map 1:a -c:v copy -c:a aac films/clip_late.mp4
# HEVC, its key frames with pictures before them that lean on the part before (an open group)
$F -stream_loop 5 -i src.mp4 -t 20 -an -vf scale=1280:720 -c:v libx265 -preset fast -pix_fmt yuv420p -x265-params keyint=100:min-keyint=100:open-gop=1:bframes=4:scenecut=0:log-level=error films/clip_open.mkv
# frames that do not come evenly
$F -stream_loop 5 -i src.mp4 -t 20 -an -vf "scale=1280:720,setpts='PTS+if(gt(N,60),random(1)*0.028/TB,0)'" -fps_mode vfr -video_track_timescale 90000 -c:v libx264 -crf 20 -pix_fmt yuv420p films/clip_uneven.mp4
for f in films/clip_*; do ffprobe -v error -select_streams v:0 -show_entries frame=best_effort_timestamp_time -of csv=p=0 "$f" > "$f.times"; wc -l "$f.times"; done
# two hours, 3840 pixels wide, a key frame every 4 seconds: the minute over and over
$F -i src.mp4 -vf "scale=3840:-2:flags=bicubic" -map 0:v:0 -map 0:a:0? -c:v libx264 -preset veryfast -crf 35 -g 96 -keyint_min 96 -sc_threshold 0 -bf 3 -c:a copy minute.mp4
D=$(ffprobe -v error -show_entries format=duration -of csv=p=0 minute.mp4)
$F -stream_loop $(python3 -c "print(int(7200/$D))") -i minute.mp4 -c copy films/long4k.mp4
ls -l films; ffprobe -v error -show_entries format=duration,size:stream=codec_name,width,height,r_frame_rate -of compact films/long4k.mp4
rm -f minute.mp4 src.mp4; df -h . | tail -1
exit 0
