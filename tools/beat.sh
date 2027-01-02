#!/usr/bin/env bash
# Films that count their own frames (.github/workflows/frames.yml, "[player] [clock]"): each half of the picture in one of eight greys, the
# left one the frame's number and the right one its eighth, so that a picture tells which frame it is. For the clock of the editor's player.
set -u
command -v ffmpeg >/dev/null || { sudo apt-get -qq update >/dev/null; sudo apt-get -qq install -y ffmpeg >/dev/null; }
mkdir -p films
for r in 18 24000/1001 25 30 60; do
  ffmpeg -v error -nostdin -y -f lavfi -i "color=black:s=320x180:r=$r,geq=lum='if(lt(X,W/2),30+25*mod(N,8),30+25*mod(floor(N/8),8))':cb=128:cr=128" -f lavfi -i sine=frequency=330:sample_rate=48000 \
    -t 16 -c:v libx264 -crf 12 -pix_fmt yuv420p -c:a aac films/beat_${r%%/*}.mp4
done
ls -l films/beat_*; rm -f films/talk.mp4 films/says*.mp4
