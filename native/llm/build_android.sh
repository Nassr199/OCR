#!/usr/bin/env bash
# 3.0.46: builds the local models' runtime into app/src/main/jniLibs:
#  - llama.cpp at the commit below (the one Nuqta OCR's GGUF files were tested with), fetched into native/llm/vendor
#  - libhsocr_llm.so: this app's reading engine and its JNI (llm_engine.cpp, llm_jni.cpp)
# arm64-v8a for the phones: the CPU backend in three variants, the best one chosen at run time by the processor's own
# features (baseline ARMv8; dot product + fp16; + int8 matrix multiply), with KleidiAI's kernels: about 5 MB in the APK.
# x86_64 for the emulator of the device test (four variants: its CPU may hide AVX2) (the release APK keeps the two ARM ABIs, and armeabi-v7a gets none: a
# 32-bit phone cannot hold these models). No OpenMP (ggml's own thread pool: no libomp.so to ship). Every library is
# stripped and checked for 16 KB pages (Android 15+).
set -euo pipefail
cd "$(dirname "$0")/../.."
LLAMA_COMMIT=5aeac37a35b44fde4bdffaec9159f2fcb253b622
NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}}"
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  NDK=$(ls -d "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"/ndk/* | sort -V | tail -1)
fi
echo "NDK: $NDK"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"

SRC=native/llm/vendor/llama.cpp
fetch_llama() {
  if [ "$(git -C "$SRC" rev-parse HEAD 2>/dev/null || true)" != "$LLAMA_COMMIT" ]; then
    rm -rf native/llm/vendor && mkdir -p "$SRC"
    git -C "$SRC" init -q
    git -C "$SRC" remote add origin https://github.com/ggml-org/llama.cpp.git
    git -C "$SRC" fetch -q --depth 1 origin "$LLAMA_COMMIT"
    git -C "$SRC" checkout -q FETCH_HEAD
  fi
  # the app's patches (native/llm/patches): applied once (a tree that has them already is left as it is)
  for p in native/llm/patches/*.patch; do
    [ -e "$p" ] || continue
    if git -C "$SRC" apply --reverse --check "$PWD/$p" 2>/dev/null; then echo "patch $(basename "$p"): in place"
    else git -C "$SRC" apply "$PWD/$p" && echo "patch $(basename "$p"): applied"; fi
  done
  echo "llama.cpp $(git -C "$SRC" rev-parse --short HEAD)"
}

# The stripped libraries are staged in native/llm/out/<abi> with a stamp of what made them (this script, the
# engine's sources, llama.cpp's commit, the NDK): CI keeps that folder in its cache and builds again only when one
# of them changed. LLM_ABIS picks the ABIs (default both).
STAMP=$( (cat native/llm/build_android.sh native/llm/CMakeLists.txt native/llm/*.cpp native/llm/*.h native/llm/patches/*.patch; echo "$LLAMA_COMMIT $(basename "$NDK")") | sha256sum | cut -c1-16)
GEN="Unix Makefiles"; command -v ninja >/dev/null && GEN=Ninja
OUT=app/src/main/jniLibs
for abi in ${LLM_ABIS:-arm64-v8a x86_64}; do
  case "$abi" in
    arm64-v8a) variants="android_armv8.0_1 android_armv8.2_2 android_armv8.6_1" ;;
    x86_64) variants="x64 sse42 sandybridge haswell" ;;
    *) echo "unknown ABI: $abi"; exit 1 ;;
  esac
  libs="libhsocr_llm.so libllama.so libmtmd.so libggml.so libggml-base.so"
  for v in $variants; do libs="$libs libggml-cpu-$v.so"; done
  STAGE=native/llm/out/$abi
  if [ "$(cat "$STAGE/.stamp" 2>/dev/null || true)" = "$STAMP" ]; then
    echo "$abi: up to date ($STAMP)"
  else
    fetch_llama
    B=native/llm/build/$abi
    mkdir -p native/llm/build
    extra=()
    [ "$abi" = arm64-v8a ] && extra+=(-DGGML_CPU_KLEIDIAI=ON)
    cmake -S native/llm -B "$B" -G "$GEN" \
      -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26 \
      -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=ON \
      -DLLAMA_BUILD_COMMON=OFF -DLLAMA_BUILD_TOOLS=OFF -DLLAMA_BUILD_MTMD=ON -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_TESTS=OFF \
      -DLLAMA_BUILD_SERVER=OFF -DLLAMA_CURL=OFF -DLLAMA_OPENSSL=OFF -DMTMD_VIDEO=OFF \
      -DGGML_NATIVE=OFF -DGGML_BACKEND_DL=ON -DGGML_CPU_ALL_VARIANTS=ON -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF \
      "${extra[@]}" > "$B.configure.log" 2>&1 || { tail -40 "$B.configure.log"; exit 1; }
    targets="hsocr_llm"
    for v in $variants; do targets="$targets ggml-cpu-$v"; done
    cmake --build "$B" --parallel "$(nproc)" --target $targets > "$B.build.log" 2>&1 || { grep -E "error|FAILED" "$B.build.log" | head -30; exit 1; }
    rm -rf "$STAGE" && mkdir -p "$STAGE"
    for l in $libs; do
      f=$(find "$B" -name "$l" -type f | head -1)
      [ -n "$f" ] || { echo "$abi: $l not built"; exit 1; }
      "$TC/llvm-strip" --strip-unneeded -o "$STAGE/$l" "$f"
      for a in $("$TC/llvm-readelf" -lW "$STAGE/$l" | awk '$1 == "LOAD" { print $NF }'); do
        if [ $((a)) -lt 16384 ]; then echo "$abi: $l has a LOAD segment aligned to $a, not 16 KB"; exit 1; fi
      done
      needs=$("$TC/llvm-readelf" -d "$STAGE/$l" | grep NEEDED | sed 's/.*\[\(.*\)\]/\1/' | tr '\n' ' ')
      case "$needs" in *libomp*|*libc++_shared*) echo "$abi: $l needs $needs (not shipped)"; exit 1;; esac
      echo "$abi: $l $(stat -c%s "$STAGE/$l") bytes · needs: $needs"
    done
    exports=$("$TC/llvm-nm" -D --defined-only "$STAGE/libhsocr_llm.so" | grep -c ' T Java_com_abdulrahman_hardsubocr_core_LlmNative_' || true)
    [ "$exports" = 7 ] || { echo "$abi: $exports JNI functions exported, 7 expected"; exit 1; }
    echo "$STAMP" > "$STAGE/.stamp"
  fi
  rm -f "$OUT/$abi/libhsocr_llm.so" "$OUT/$abi/libllama.so" "$OUT/$abi/libmtmd.so" "$OUT/$abi"/libggml*.so
  mkdir -p "$OUT/$abi"
  for l in $libs; do cp "$STAGE/$l" "$OUT/$abi/$l"; done
  echo "$abi: $(echo $libs | wc -w) libraries in $OUT/$abi"
done
