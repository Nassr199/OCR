#!/usr/bin/env bash
# The films of the region screen's device tests (.github/workflows/frames.yml, "[region]"), made from Blender's open films;
# never committed. Beside each, what ffprobe says of its frames' times.
set -eu
sudo apt-get -qq update >/dev/null; sudo apt-get -qq install -y ffmpeg fonts-noto-core >/dev/null
mkdir -p films
for u in https://download.blender.org/peach/bigbuckbunny_movies/BigBuckBunny_640x360.m4v \
  https://download.blender.org/peach/bigbuckbunny_movies/big_buck_bunny_480p_h264.mov; do
  curl -fsSL --max-time 300 -o clip.mp4 "$u" && break
done
F="ffmpeg -v error -y"
$F -ss 60 -i clip.mp4 -t 40 -an -vf "scale=1280:720,subtitles=bench/rust/subs.ass" -c:v libx264 -crf 20 -pix_fmt yuv420p films/clip_subs.mp4
# its picture begins 0.7 s after its sound
$F -itsoffset 0.7 -t 12.5 -i films/clip_subs.mp4 -f lavfi -t 13 -i sine=frequency=440 -map 0:v -map 1:a -c:v copy -c:a aac films/clip_late.mp4
# HEVC, its key frames with pictures before them that lean on the part before (an open group)
$F -ss 80 -i clip.mp4 -t 20 -an -vf scale=1280:720 -c:v libx265 -preset fast -pix_fmt yuv420p -x265-params keyint=100:min-keyint=100:open-gop=1:bframes=4:scenecut=0:log-level=error films/clip_open.mkv
# frames that do not come evenly
$F -ss 100 -i clip.mp4 -t 20 -an -vf "scale=1280:720,setpts='PTS+if(gt(N,60),random(1)*0.028/TB,0)'" -fps_mode vfr -video_track_timescale 90000 -c:v libx264 -crf 20 -pix_fmt yuv420p films/clip_uneven.mp4
for f in films/clip_*; do ffprobe -v error -select_streams v:0 -show_entries frame=best_effort_timestamp_time -of csv=p=0 "$f" > "$f.times"; wc -l "$f.times"; done
# two hours, 3840 pixels wide, a key frame every 4 seconds: a minute of Tears of Steel, over and over
B=https://download.blender.org/demo/movies/ToS
curl -fsSL "$B/" | grep -oE 'href="[^"?]+\.(mov|mkv|mp4|webm)"' | cut -d'"' -f2 | sort -u | tee tos.txt || true
for f in $(grep -i 1080 tos.txt || true) $(grep -vi 1080 tos.txt || true) LOCAL; do
  if [ "$f" = LOCAL ]; then i=clip.mp4; at=30; else i="$B/$f"; at=150; fi
  echo "a minute of $i"
  timeout 600 $F -ss $at -t 60 -i "$i" -vf "scale=3840:-2:flags=bicubic" -map 0:v:0 -map 0:a:0? -c:v libx264 -preset veryfast -crf 35 -g 96 -keyint_min 96 -sc_threshold 0 -bf 3 -pix_fmt yuv420p -c:a aac -ac 2 -b:a 64k minute.mp4 && [ "$(stat -c %s minute.mp4)" -gt 1000000 ] && break || rm -f minute.mp4
done
$F -stream_loop 119 -i minute.mp4 -c copy films/long4k.mp4
ls -l films; ffprobe -v error -show_entries format=duration,size:stream=codec_name,width,height,r_frame_rate -of compact films/long4k.mp4
rm -f minute.mp4 clip.mp4; df -h . | tail -1
