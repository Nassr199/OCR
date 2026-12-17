#!/usr/bin/env bash
# 3.0.46: builds the local models' runtime into app/src/main/jniLibs:
#  - llama.cpp at the commit below (3.0.47: 2026-12-17, for the Hexagon v85 NPU of Snapdragon 8 Elite Gen 6, Hexagon 2.0
#    and Gemma 4 / PaddleOCR-VL fixes; Nuqta's readings checked again on it), fetched into native/llm/vendor
#  - libhsocr_llm.so: this app's reading engine and its JNI (llm_engine.cpp, llm_jni.cpp)
# arm64-v8a for the phones: the CPU backend in three variants, the best one chosen at run time by the processor's own
# features (baseline ARMv8; dot product + fp16; + int8 matrix multiply), with KleidiAI's kernels: about 5 MB in the APK.
# x86_64 for the emulator of the device test (four variants: its CPU may hide AVX2) (the release APK keeps the two ARM ABIs, and armeabi-v7a gets none: a
# 32-bit phone cannot hold these models). No OpenMP (ggml's own thread pool: no libomp.so to ship). Every library is
# stripped and checked for 16 KB pages (Android 15+).
set -euo pipefail
cd "$(dirname "$0")/../.."
LLAMA_COMMIT=60b2c9740170f9322eb8cde9095f5448a6cb6247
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
#
# 3.0.47: LLM_ACCEL=1 also builds the Adreno GPU (OpenCL) and Hexagon NPU backends. It runs inside Qualcomm's
# Snapdragon toolchain image (ghcr.io/snapdragon-toolchain/arm64-android, as llama.cpp's docs/backend/snapdragon):
# its Hexagon SDK builds the NPU kernels (libggml-htp-v73…v85.so, Hexagon code the NPU loads through FastRPC) and its
# OpenCL SDK the GPU backend. The phone's own OpenCL driver and FastRPC library are used (not shipped); a phone
# without them simply has no such device, and the model runs on the CPU.
ACCEL="${LLM_ACCEL:-0}"
STAMP=$( (cat native/llm/build_android.sh native/llm/CMakeLists.txt native/llm/*.cpp native/llm/*.h native/llm/patches/*.patch; echo "$LLAMA_COMMIT $(basename "$NDK") accel=$ACCEL") | sha256sum | cut -c1-16)
GEN="Unix Makefiles"; command -v ninja >/dev/null && GEN=Ninja
OUT=app/src/main/jniLibs
for abi in ${LLM_ABIS:-arm64-v8a x86_64}; do
  case "$abi" in
    arm64-v8a) variants="android_armv8.0_1 android_armv8.2_2 android_armv8.6_1" ;;
    x86_64) variants="x64 sse42 sandybridge haswell" ;;
    *) echo "unknown ABI: $abi"; exit 1 ;;
  esac
  libs="libhsocr_llm.so libllama.so libmtmd.so libllama-common.so libggml.so libggml-base.so"
  for v in $variants; do libs="$libs libggml-cpu-$v.so"; done
  accel=0
  [ "$ACCEL" = 1 ] && [ "$abi" = arm64-v8a ] && accel=1
  [ "$accel" = 1 ] && libs="$libs libggml-opencl.so libggml-hexagon.so"
  htp="v73 v75 v79 v81 v85"   # the NPU's kernels, one per Hexagon version (v73 = Snapdragon 8 Gen 2, and newer)
  STAGE=native/llm/out/$abi
  if [ "$(cat "$STAGE/.stamp" 2>/dev/null || true)" = "$STAMP" ]; then
    echo "$abi: up to date ($STAMP)"
  else
    fetch_llama
    B=native/llm/build/$abi
    mkdir -p native/llm/build
    extra=()
    [ "$abi" = arm64-v8a ] && extra+=(-DGGML_CPU_KLEIDIAI=ON)
    if [ "$accel" = 1 ]; then
      [ -d "${HEXAGON_SDK_ROOT:-}" ] || { echo "LLM_ACCEL=1 needs the Snapdragon toolchain image (HEXAGON_SDK_ROOT not set)"; exit 1; }
      extra+=(-DGGML_OPENCL=ON -DGGML_OPENCL_EMBED_KERNELS=ON -DGGML_OPENCL_USE_ADRENO_KERNELS=ON
              -DGGML_HEXAGON=ON -DHEXAGON_SDK_ROOT="$HEXAGON_SDK_ROOT" -DPREBUILT_LIB_DIR=android_aarch64)
      [ -n "${HEXAGON_TOOLS_ROOT:-}" ] && extra+=(-DHEXAGON_TOOLS_ROOT="$HEXAGON_TOOLS_ROOT")
      [ -n "${OPENCL_SDK_ROOT:-}" ] && extra+=(-DCMAKE_PREFIX_PATH="$OPENCL_SDK_ROOT")
    fi
    cmake -S native/llm -B "$B" -G "$GEN" \
      -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26 \
      -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=ON \
      -DLLAMA_BUILD_COMMON=ON -DLLAMA_BUILD_TOOLS=OFF -DLLAMA_BUILD_MTMD=ON -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_TESTS=OFF \
      -DLLAMA_BUILD_SERVER=OFF -DLLAMA_CURL=OFF -DLLAMA_OPENSSL=OFF -DMTMD_VIDEO=OFF \
      -DGGML_NATIVE=OFF -DGGML_BACKEND_DL=ON -DGGML_CPU_ALL_VARIANTS=ON -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF \
      "${extra[@]}" > "$B.configure.log" 2>&1 || { tail -40 "$B.configure.log"; exit 1; }
    targets="hsocr_llm"
    for v in $variants; do targets="$targets ggml-cpu-$v"; done
    # the NPU's kernels are llama.cpp's own sub-builds (one per Hexagon version, built with the Hexagon SDK's tools)
    [ "$accel" = 1 ] && { targets="$targets ggml-opencl ggml-hexagon"; for v in $htp; do targets="$targets htp-$v"; done; }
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
    if [ "$accel" = 1 ]; then
      # the NPU's kernels are Hexagon code, loaded by the NPU itself: no ARM page check; only their debug information
      # is removed, by the Hexagon tools' own strip (their symbols, which the NPU's loader uses, stay)
      hstrip=$(ls "${HEXAGON_TOOLS_ROOT:-/nonexistent}"/Tools/bin/hexagon-llvm-strip "${HEXAGON_TOOLS_ROOT:-/nonexistent}"/Tools/bin/llvm-strip 2>/dev/null | head -1 || true)
      for v in $htp; do
        f=$(find "$B" -name "libggml-htp-$v.so" -type f | head -1)
        [ -n "$f" ] || { echo "$abi: libggml-htp-$v.so not built"; exit 1; }
        cp "$f" "$STAGE/libggml-htp-$v.so"
        built=$(stat -c%s "$STAGE/libggml-htp-$v.so")
        [ -n "$hstrip" ] && "$hstrip" --strip-debug "$STAGE/libggml-htp-$v.so"
        echo "$abi: libggml-htp-$v.so $(stat -c%s "$STAGE/libggml-htp-$v.so") bytes (Hexagon $v; built $built${hstrip:+, debug information removed by $(basename "$hstrip")})"
      done
    fi
    exports=$("$TC/llvm-nm" -D --defined-only "$STAGE/libhsocr_llm.so" | grep -c ' T Java_com_abdulrahman_hardsubocr_core_LlmNative_' || true)
    [ "$exports" = 7 ] || { echo "$abi: $exports JNI functions exported, 7 expected"; exit 1; }
    echo "$STAMP" > "$STAGE/.stamp"
  fi
  rm -f "$OUT/$abi/libhsocr_llm.so" "$OUT/$abi/libllama.so" "$OUT/$abi/libllama-common.so" "$OUT/$abi/libmtmd.so" "$OUT/$abi"/libggml*.so
  mkdir -p "$OUT/$abi"
  for l in $libs; do cp "$STAGE/$l" "$OUT/$abi/$l"; done
  if [ "$accel" = 1 ]; then for v in $htp; do cp "$STAGE/libggml-htp-$v.so" "$OUT/$abi/"; done; fi
  echo "$abi: $(echo $libs | wc -w) libraries in $OUT/$abi"
done
