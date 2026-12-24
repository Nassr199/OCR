#!/usr/bin/env bash
# Builds libhsocr_film.so (a film's sound and the subtitles inside it: native/film/film.c) for every Android ABI with the
# NDK's clang, into app/src/main/jniLibs. FFmpeg is not linked: the library looks its functions up at run time in the
# copies the app already carries for its player (dev.jdtech.mpv:libmpv); the headers in native/film/ffmpeg are of the
# same version, FFmpeg 8.1, and the library refuses any other major version.
set -euo pipefail
cd "$(dirname "$0")/../.."
NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}}"
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  NDK=$(ls -d "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"/ndk/* | sort -V | tail -1)
fi
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
OUT=app/src/main/jniLibs
wanted=$(sed -n 's/.*external fun \(native[A-Za-z]*\).*/\1/p' app/src/main/java/com/abdulrahman/hardsubocr/core/Film.kt | sort)
for row in "arm64-v8a aarch64-linux-android26" "armeabi-v7a armv7a-linux-androideabi26" "x86_64 x86_64-linux-android26" "x86 i686-linux-android26"; do
  set -- $row
  so="$OUT/$1/libhsocr_film.so"
  mkdir -p "$OUT/$1"
  "$TC/$2-clang" -std=gnu11 -O2 -fPIC -shared -fvisibility=hidden -Wall -Wextra -Wno-unused-parameter -Werror \
    -I native/film/ffmpeg native/film/film.c -o "$so" -ldl -lm -Wl,-z,max-page-size=16384 -Wl,--build-id=sha1 -Wl,-soname,libhsocr_film.so -Wl,--no-undefined
  "$TC/llvm-strip" --strip-unneeded "$so"
  for a in $("$TC/llvm-readelf" -lW "$so" | awk '$1 == "LOAD" { print $NF }'); do
    if [ $((a)) -lt 16384 ]; then echo "$1: a LOAD segment aligned to $a, not 16 KB"; exit 1; fi
  done
  exports=$("$TC/llvm-nm" -D --defined-only "$so" | sed -n 's/.* T Java_com_abdulrahman_hardsubocr_core_Film_//p' | sort)
  [ -n "$wanted" ] && [ "$exports" = "$wanted" ] || { echo "$1: exported:" $exports "— called:" $wanted; exit 1; }
  echo "$1: libhsocr_film.so $(stat -c%s "$so") bytes, 16 KB pages, needs: $("$TC/llvm-readelf" -d "$so" | grep NEEDED | sed 's/.*\[\(.*\)\]/\1/' | tr '\n' ' ')"
done
