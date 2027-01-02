#!/usr/bin/env bash
# Real video frames for bench/rust/RustCheck.kt, made in CI and never committed:
#  - Sintel's trailer (Blender Foundation, CC BY 3.0) with Arabic subtitles burnt in by libass (the renderer
#    of most hardsubs): white letters in a black outline over the film, a two-line subtitle, a yellow line in a
#    dark box — the subtitle area (the bottom ~28 %), 8 frames a second, as the app cuts it
#  - the same frames whole (a "whole frame" area: other line heights)
#  - the subtitle area of the film scaled to 4K (3840 px wide: the app reads it every 2 pixels)
#  - Big Buck Bunny (Blender Foundation, CC BY 3.0), whole 640×360 frames, no subtitles
# The lines are this project's own text. Output: raw yuv420p files NAME_WxH.yuv in $1.
set -euo pipefail
OUT="${1:-frames}"
mkdir -p "$OUT"
WORK=$(mktemp -d)
sudo apt-get -qq update >/dev/null
sudo apt-get -qq install -y ffmpeg fonts-noto-core >/dev/null
get() { # file, urls…
  local f=$1; shift
  for u in "$@"; do if curl -fsSL --max-time 300 -o "$WORK/$f" "$u"; then echo "$f: $u"; return 0; fi; done
  echo "could not download $f"; return 1
}
get bbb.mp4 \
  https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/360/Big_Buck_Bunny_360_10s_1MB.mp4 \
  https://download.blender.org/peach/bigbuckbunny_movies/BigBuckBunny_640x360.m4v

cp "$(dirname "$0")/subs.ass" "$WORK/subs.ass"
# the film under the subtitles: Sintel's trailer, or Big Buck Bunny where blender.org refuses this machine
SRC=sintel
if ! get sintel.mp4 \
  https://download.blender.org/durian/trailer/sintel_trailer-1080p.mp4 \
  https://download.blender.org/durian/trailer/sintel_trailer-720p.mp4; then
  SRC=bbb
  ffmpeg -v error -i "$WORK/bbb.mp4" -vf "scale=1920:1080" -c:v libx264 -crf 18 "$WORK/sintel.mp4"
fi

IFS=, read -r W H < <(ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0 "$WORK/sintel.mp4")
SH=$(( (H * 28 / 100) / 2 * 2 )); SY=$(( (H - SH) / 2 * 2 ))
echo "$SRC: ${W}x${H}, subtitle area ${W}x${SH} from row $SY"
SUBS="subtitles=$WORK/subs.ass:original_size=${W}x${H}"
ffmpeg -v error -i "$WORK/sintel.mp4" -vf "$SUBS,fps=8,crop=$W:$SH:0:$SY,format=yuv420p" -f rawvideo "$OUT/${SRC}_subs_${W}x${SH}.yuv"
ffmpeg -v error -i "$WORK/sintel.mp4" -vf "$SUBS,fps=1,format=yuv420p" -frames:v 24 -f rawvideo "$OUT/${SRC}_whole_${W}x${H}.yuv"
K=$(( (2160 * 28 / 100) / 2 * 2 ))
ffmpeg -v error -i "$WORK/sintel.mp4" -vf "$SUBS,fps=1,scale=3840:2160,crop=3840:$K:0:$((2160 - K)),format=yuv420p" -frames:v 30 -f rawvideo "$OUT/${SRC}_4k_3840x${K}.yuv"
IFS=, read -r BW BH < <(ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0 "$WORK/bbb.mp4")
BW=$(( BW / 2 * 2 )); BH=$(( BH / 2 * 2 ))
ffmpeg -v error -i "$WORK/bbb.mp4" -vf "fps=6,crop=$BW:$BH:0:0,format=yuv420p" -frames:v 60 -f rawvideo "$OUT/bbb_whole_${BW}x${BH}.yuv"
ls -l "$OUT"
