#!/usr/bin/env bash
# Builds libhsocr_letters.so (the letters engine's per-frame stage in Rust, native/rust) for every Android ABI,
# linked by the NDK's own clang, into app/src/main/jniLibs next to libhsocrvk.so.
#  - arm64-v8a: the hand-written NEON paths (baseline ARMv8-A: every arm64 phone, no CPU-specific flag)
#  - armeabi-v7a: portable code (Rust's armv7 Android target leaves NEON off: no illegal instruction anywhere)
#  - x86_64, x86: portable code, for the emulators
# 16 KB pages (Android 15+): every library is linked with max-page-size=16384 and checked below.
set -euo pipefail
cd "$(dirname "$0")/../.."
APP=app/src/main/java/com/abdulrahman/hardsubocr/core
NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}}"
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  NDK=$(ls -d "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"/ndk/* | sort -V | tail -1)
fi
echo "NDK: $NDK"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
if ! command -v cargo >/dev/null; then
  curl -sSf https://sh.rustup.rs | sh -s -- -y --profile minimal
  . "$HOME/.cargo/env"
fi
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android >/dev/null
rustc --version
OUT=app/src/main/jniLibs
for row in \
  "arm64-v8a aarch64-linux-android aarch64-linux-android26" \
  "armeabi-v7a armv7-linux-androideabi armv7a-linux-androideabi26" \
  "x86_64 x86_64-linux-android x86_64-linux-android26" \
  "x86 i686-linux-android i686-linux-android26"; do
  set -- $row
  abi=$1; target=$2; clang=$3
  key=$(echo "$target" | tr 'a-z-' 'A-Z_')
  export "CARGO_TARGET_${key}_LINKER=$TC/$clang-clang"
  export "CARGO_TARGET_${key}_RUSTFLAGS=-C link-arg=-Wl,-z,max-page-size=16384 -C link-arg=-Wl,--build-id=sha1"
  cargo build --manifest-path native/rust/Cargo.toml --release --target "$target" --quiet
  mkdir -p "$OUT/$abi"
  so="$OUT/$abi/libhsocr_letters.so"
  cp "native/rust/target/$target/release/libhsocr_letters.so" "$so"
  "$TC/llvm-strip" --strip-unneeded "$so"
  # every LOAD segment aligned to 16 KB at least
  for a in $("$TC/llvm-readelf" -lW "$so" | awk '$1 == "LOAD" { print $NF }'); do
    if [ $((a)) -lt 16384 ]; then echo "$abi: a LOAD segment aligned to $a, not 16 KB"; "$TC/llvm-readelf" -lW "$so"; exit 1; fi
  done
  # every function the app calls (RustLetters.kt: the letters engine; RustNet.kt: the networks; RustSync.kt: subtitles in step) is there
  for k in RustLetters RustNet RustSync; do
    wanted=$(sed -n 's/.*external fun \(native[A-Za-z]*\).*/\1/p' "$APP/$k.kt" | sort)
    exports=$("$TC/llvm-nm" -D --defined-only "$so" | sed -n "s/.* T Java_com_abdulrahman_hardsubocr_core_${k}_//p" | sort)
    [ -n "$wanted" ] && [ "$exports" = "$wanted" ] || { echo "$abi: the functions of $k exported:" $exports "— called:" $wanted; exit 1; }
  done
  echo "$abi: libhsocr_letters.so $(stat -c%s "$so") bytes, 16 KB pages, needs: $("$TC/llvm-readelf" -d "$so" | grep NEEDED | sed 's/.*\[\(.*\)\]/\1/' | tr '\n' ' ')"
done
