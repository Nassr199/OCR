#!/usr/bin/env bash
# 3.0.58: films as those of old works are, for OldFilmsOnDeviceTest (.github/workflows/frames.yml, "[old]"); after tools/films.sh.
#  films/old_n_*     every frame has its number in it; old_src.txt says which belongs in each place, old_truth.txt where the first is
#  films/old_clip_*  the clip with burnt-in subtitles (films/clip_subs.mp4) in other files, its sound with it
#  films/old_held.*  the clip with each of its pictures for one to four frames, one of which is in the file; films/clip_held.mp4 has them all
#  films/old_real_*  a few of FFmpeg's own samples, of codecs nothing here writes; old_real.txt says how many frames FFmpeg finds,
#                    and *.times when a player shows each of them
# Made or fetched each time, never committed.
set -u
sudo apt-get -qq install -y libxvidcore-dev python3-numpy mpv > /dev/null
F="ffmpeg -v error -nostdin -y"
T=$(mktemp -d)
gcc -O2 tools/xvid_chunks.c -o "$T/xvid" -lxvidcore
python3 tools/oldfilms.py draw 480 films/old_src.txt > "$T/n.yuv"
I="$F -f rawvideo -pix_fmt yuv420p -s 640x360 -r 24000/1001 -i $T/n.yuv"
S="-f lavfi -t 20 -i sine=frequency=330"
# as Xvid and VirtualDub wrote them: with frames that lean on later ones, two in one chunk, frames left out, and all at once
while read -r name b packed drop q gmc null; do
  "$T/xvid" 640 360 $b $packed $drop $q $gmc < "$T/n.yuv" > "$T/c" && python3 tools/oldfilms.py avi "$T/c" films/old_n_$name.avi 640 360 24000 1001 $null
done <<'L'
xvid 2 0 0 0 0
packed 2 1 0 0 0
dropped 0 0 60 0 0
null 0 0 60 0 0 null
all 1 1 60 1 1
L
$I $S -c:v mpeg4 -bf 2 -q:v 3 -g 120 -vtag DX50 -c:a libmp3lame films/old_n_divx5.avi
$I -c:v msmpeg4 -q:v 3 -g 120 -vtag DIV3 films/old_n_divx3.avi
$I $S -c:v wmv2 -q:v 3 -g 120 -c:a wmav2 films/old_n_wmv.wmv
$I $S -c:v flv -q:v 3 -g 120 -c:a libmp3lame -ar 44100 films/old_n_flv.flv
$I $S -c:v mpeg1video -bf 2 -q:v 3 -g 15 -c:a mp2 films/old_n_mpeg1.mpg
$I $S -c:v mpeg2video -bf 2 -q:v 3 -g 15 -c:a mp2 -f vob films/old_n_mpeg2.vob
$I -c:v libtheora -q:v 8 -g 64 films/old_n_theora.ogv
$I -c:v libx264 -pix_fmt yuv420p10le -profile:v high10 -bf 3 -crf 18 -g 120 films/old_n_hi10.mkv
$I $S -c:v libx264 -bf 3 -crf 18 -g 120 -pix_fmt yuv420p -c:a libmp3lame films/old_n_h264.mp4
$F -i films/old_n_h264.mp4 -c copy films/old_n_h264.avi
# where the first frame is, µs from the file's own beginning, as players count (an AVI's is at its beginning)
first() {
  local a b; case "$1" in *.avi) echo 0; return;; esac
  a=$(ffprobe -v error -show_entries format=start_time -of default=nw=1:nk=1 "$1" | head -1); b=$(ffprobe -v error -select_streams v:0 -show_entries stream=start_time -of default=nw=1:nk=1 "$1" | head -1)
  python3 -c "print(max(0,round((float('$b')-float('$a'))*1e6)))" 2>/dev/null || echo 0
}
rm -f films/old_truth.txt
for f in films/old_n_*; do
  echo "$(basename "$f") $(first "$f")" >> films/old_truth.txt
done
cat films/old_truth.txt

C=films/clip_subs.mp4
A="-f lavfi -t 40 -i sine=frequency=330"
$F -i $C $A -map 0:v -map 1:a -c:v copy -c:a libmp3lame -shortest films/old_clip_h264.avi
R=$(ffprobe -v error -select_streams v:0 -show_entries stream=r_frame_rate -of default=nw=1:nk=1 $C | head -1)
$F -i $C -pix_fmt yuv420p -f rawvideo - | "$T/xvid" 1280 720 2 1 0 0 0 > "$T/c" && python3 tools/oldfilms.py avi "$T/c" films/old_clip_xvid.avi 1280 720 ${R%/*} ${R#*/}; rm -f "$T/c"
$F -i $C $A -map 0:v -map 1:a -c:v mpeg4 -bf 2 -q:v 2 -g 240 -vtag DX50 -c:a libmp3lame -shortest films/old_clip_divx5.avi
$F -i $C $A -map 0:v -map 1:a -c:v wmv2 -q:v 2 -g 240 -c:a wmav2 -shortest films/old_clip_wmv.wmv
$F -i $C $A -map 0:v -map 1:a -c:v mpeg2video -bf 2 -q:v 2 -g 15 -c:a mp2 -shortest -f vob films/old_clip_mpeg2.vob
$F -i $C -map 0:v -c:v libx264 -pix_fmt yuv420p10le -profile:v high10 -crf 14 films/old_clip_hi10.mkv
# its pictures for one, two, three and four frames in turn, as drawn films have them: with every frame, and as written by those who leave out what is the same
P="select=lt(mod(n\\,10)\\,2)+eq(mod(n\\,10)\\,3)+eq(mod(n\\,10)\\,6)"
$F -i $C -vf "$P,fps=$R" -c:v libx264 -crf 12 -g 120 -pix_fmt yuv420p films/clip_held.mp4
$F -i films/clip_held.mp4 -vf "$P" -fps_mode passthrough -pix_fmt yuv420p -f rawvideo - | "$T/xvid" 1280 720 0 0 0 0 0 > "$T/c" && python3 tools/oldfilms.py avi "$T/c" films/old_held.avi 1280 720 ${R%/*} ${R#*/} held; rm -f "$T/c"
$F -i films/clip_held.mp4 -vf "$P" -fps_mode passthrough -c:v wmv2 -q:v 2 -g 80 films/old_held.wmv
rm -f films/old_clips.txt; for f in films/old_clip_*; do echo "$(basename "$f") $(first "$f")" | tee -a films/old_clips.txt; done

R=https://fate-suite.ffmpeg.org; X=https://samples.ffmpeg.org
fetch() { curl -fsSL --retry 2 --max-time 150 -o "films/old_real_$1" "$2" && return; echo "not to be had: $2"; rm -f "films/old_real_$1"; }
fetch rv40.rmvb $R/real/spygames-2MB.rmvb
fetch rv30.rm $R/real/rv30.rm
fetch divx.avi $R/mpeg4/packed_bframes.avi
fetch msmpeg4v1.avi $R/msmpeg4v1/mpg4.avi
fetch vp6.flv $R/flash-vp6/clip1024.flv
fetch vp3.avi $R/vp3/vp31.avi
fetch indeo5.avi $R/iv50/Educ_Movie_DeadlyForce.avi
fetch svq3.mov $R/svq3/Vertical400kbit.sorenson3.mov
fetch wmv8.wmv $R/wmv8/wmv8_x8intra.wmv
for d in V-codecs/WMV9 V-codecs/WMV3 V-codecs/WVC1 asf-wmv WMV; do
  u=$(curl -fsSL --max-time 40 "$X/$d/" 2>/dev/null | grep -oiE 'href="[^"?/]+\.(wmv|asf|avi)"' | cut -d'"' -f2 | head -3)
  k=0; for n in $u; do k=$((k + 1)); fetch "$(echo "$d" | tr -dc 'A-Za-z0-9')$k.${n##*.}" "$X/$d/$n"; done
done
rm -f films/old_real.txt
for f in films/old_real_*; do
  case "$f" in *.times) continue;; esac
  [ -s "$f" ] || continue
  [ "$(stat -c %s "$f")" -lt 40000000 ] || { rm -f "$f"; continue; }
  n=$($F -i "$f" -map 0:v:0 -fps_mode passthrough -f null - 2>/dev/null; ffprobe -v error -select_streams v:0 -count_frames -show_entries stream=codec_name,codec_tag_string,width,height,avg_frame_rate,nb_read_frames -of csv=p=0 "$f" 2>/dev/null | head -1)
  echo "$(basename "$f") $n" | tee -a films/old_real.txt
  timeout 120 mpv --no-config --vo=null --ao=null --no-audio --untimed --hwdec=no --framedrop=no --vf='lavfi=[showinfo]' --msg-level=all=error,ffmpeg=v "$f" 2>&1 \
    | grep -oE "pts_time:[-0-9.e+]+" | cut -d: -f2 > "$f.times"
done
rm -rf "$T"
touch films/old.done
ls -l films; exit 0
