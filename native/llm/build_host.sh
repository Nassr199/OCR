#!/usr/bin/env bash
# 3.0.47: the app's reading engine and its tool llm_read built for this computer (Linux), from the same llama.cpp
# commit and patches as the phone's (native/llm/build_android.sh): for checks on a real ARM64 CPU and in the lab.
# GGML_NATIVE: the CPU's own features (on an ARM64 runner: NEON, dot product, int8 matrix multiply, KleidiAI).
set -euo pipefail
cd "$(dirname "$0")/../.."
LLAMA_COMMIT=$(grep -m1 '^LLAMA_COMMIT=' native/llm/build_android.sh | cut -d= -f2)
SRC=native/llm/vendor/llama.cpp
if [ "$(git -C "$SRC" rev-parse HEAD 2>/dev/null || true)" != "$LLAMA_COMMIT" ]; then
  rm -rf native/llm/vendor && mkdir -p "$SRC"
  git -C "$SRC" init -q
  git -C "$SRC" remote add origin https://github.com/ggml-org/llama.cpp.git
  git -C "$SRC" fetch -q --depth 1 origin "$LLAMA_COMMIT"
  git -C "$SRC" checkout -q FETCH_HEAD
fi
for p in native/llm/patches/*.patch; do
  git -C "$SRC" apply --reverse --check "$PWD/$p" 2>/dev/null || git -C "$SRC" apply "$PWD/$p"
done
B=${LLM_HOST_BUILD:-native/llm/build/host}
mkdir -p "$(dirname "$B")"
extra=()
[ "$(uname -m)" = aarch64 ] && extra+=(-DGGML_CPU_KLEIDIAI=ON)
cmake -S native/llm -B "$B" -G Ninja -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=ON \
  -DLLAMA_BUILD_COMMON=ON -DLLAMA_BUILD_TOOLS=OFF -DLLAMA_BUILD_MTMD=ON -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_TESTS=OFF \
  -DLLAMA_BUILD_SERVER=OFF -DLLAMA_CURL=OFF -DLLAMA_OPENSSL=OFF -DMTMD_VIDEO=OFF \
  -DGGML_NATIVE=ON -DGGML_BACKEND_DL=OFF -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF "${extra[@]}" > "$B.configure.log" 2>&1 || { tail -30 "$B.configure.log"; exit 1; }
cmake --build "$B" --parallel "$(nproc)" --target llm_read > "$B.build.log" 2>&1 || { grep -E "error|FAILED" "$B.build.log" | head -30; exit 1; }
echo "built: $(find "$B" -name llm_read -type f | head -1)"
