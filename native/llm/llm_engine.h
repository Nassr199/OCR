// 3.0.46: the local models' reading engine — a vision-language model in GGUF (llama.cpp + mtmd) reads one picture
// and one instruction, and writes the text. One model loaded at a time, one reading at a time.
#pragma once
#include <cstdint>
#include <string>

namespace hsocr_llm {

struct LoadOptions {
    std::string model_path;       // the model (GGUF)
    std::string mmproj_path;      // its vision file (GGUF)
    std::string backend_dir;      // where the ggml CPU variants are (the app's native library folder); "" = default
    int n_threads = 4;            // compute threads (the phone's fast cores)
    int n_ctx = 4096;             // context: the picture's tokens + the instruction + the answer
    int image_min_tokens = 0;     // 0 = the model file's own
    int image_max_tokens = 0;     // 0 = the model file's own
};

struct ReadStats {
    int image_tokens = 0;
    int prompt_tokens = 0;        // everything before the answer, the picture included
    int out_tokens = 0;
    double encode_ms = 0;         // picture encoded + instruction read
    double gen_ms = 0;            // answer written
    int finish = 0;               // see Finish
};

enum Finish { FINISH_STOP = 0, FINISH_LENGTH = 1, FINISH_LOOP = 2, FINISH_CANCEL = 3 };

// The text of the model's chat template (empty when the file has none), its architecture, whether it reads pictures.
struct ModelInfo {
    std::string arch;
    std::string chat_template;
    bool vision = false;
    // the CPU backend that was chosen and the processor features it uses ("CPU: NEON DOTPROD FP16_VA MATMUL_INT8…")
    std::string cpu;
};

bool load(const LoadOptions & o, std::string & err);
bool loaded();
void unload();
ModelInfo info();

// image: the encoded picture (JPEG or PNG bytes). think_off: close an empty thinking block for templates that have one.
bool read(const uint8_t * image, size_t len, const std::string & prompt, int max_tokens, bool think_off,
          std::string & out, ReadStats & st, std::string & err);

// Stops a reading in progress at its next token (the answer so far is returned, finish = CANCEL).
void cancel();

}  // namespace hsocr_llm
