#!/usr/bin/env bash
# Builds libhsocr_ass.so (a subtitle drawn as players draw it: native/ass/ass.c) for every Android ABI with the NDK's clang,
# into app/src/main/jniLibs. libass is not linked: the library looks its functions up at run time in the copy the app already
# carries inside its player's library (dev.jdtech.mpv:libmpv); the headers in native/ass/ass are of the same version, 0.17.4.
set -euo pipefail
cd "$(dirname "$0")/../.."
NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}}"
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  NDK=$(ls -d "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"/ndk/* | sort -V | tail -1)
fi
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
OUT=app/src/main/jniLibs
wanted=$(sed -n 's/.*external fun \(native[A-Za-z]*\).*/\1/p' app/src/main/java/com/abdulrahman/hardsubocr/core/AssDraw.kt | sort)
for row in "arm64-v8a aarch64-linux-android26" "armeabi-v7a armv7a-linux-androideabi26" "x86_64 x86_64-linux-android26" "x86 i686-linux-android26"; do
  set -- $row
  so="$OUT/$1/libhsocr_ass.so"
  mkdir -p "$OUT/$1"
  "$TC/$2-clang" -std=gnu11 -O2 -fPIC -shared -fvisibility=hidden -Wall -Wextra -Wno-unused-parameter -Wno-parentheses -Werror \
    native/ass/ass.c -o "$so" -ldl -Wl,-z,max-page-size=16384 -Wl,--build-id=sha1 -Wl,-soname,libhsocr_ass.so -Wl,--no-undefined
  "$TC/llvm-strip" --strip-unneeded "$so"
  for a in $("$TC/llvm-readelf" -lW "$so" | awk '$1 == "LOAD" { print $NF }'); do
    if [ $((a)) -lt 16384 ]; then echo "$1: a LOAD segment aligned to $a, not 16 KB"; exit 1; fi
  done
  exports=$("$TC/llvm-nm" -D --defined-only "$so" | sed -n 's/.* T Java_com_abdulrahman_hardsubocr_core_AssDraw_//p' | sort)
  [ -n "$wanted" ] && [ "$exports" = "$wanted" ] || { echo "$1: exported:" $exports "— called:" $wanted; exit 1; }
  echo "$1: libhsocr_ass.so $(stat -c%s "$so") bytes, 16 KB pages, needs: $("$TC/llvm-readelf" -d "$so" | grep NEEDED | sed 's/.*\[\(.*\)\]/\1/' | tr '\n' ' ')"
done
