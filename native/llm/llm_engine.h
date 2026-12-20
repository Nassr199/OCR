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
    // 3.0.47: where the model runs: "cpu"; "gpu" (Adreno, OpenCL); "npu" (Hexagon); "auto" = the NPU, else the GPU,
    // else the CPU. A device that cannot load the model falls back to the next one, the CPU last.
    std::string device = "cpu";
    std::string cache_dir;        // where the GPU's compiled kernels are kept between runs ("" = none)
    std::string crash_note;       // a file the engine writes llama.cpp's last words to if it aborts ("" = none)
};

struct ReadStats {
    int image_tokens = 0;
    int prompt_tokens = 0;        // everything before the answer, the picture included
    int out_tokens = 0;
    double encode_ms = 0;         // picture encoded + instruction read
    double vision_ms = 0;         // 3.0.48: of which the vision encoder (the picture into tokens)
    double image_decode_ms = 0;   // 3.0.48: and the language model reading the picture's tokens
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
    // where the model runs ("HTP0", "GPUOpenCL", "CPU") and why, when a device asked for was not used
    std::string device;
    // every compute device this phone offered ("CPU; GPUOpenCL (Adreno …); HTP0 (Hexagon)")
    std::string devices;
    // 3.0.48: llama.cpp's own report while loading: the device of each part, the layers on the GPU, the hops between
    // devices, operations a device lacks, the CPU's matrix units (one fact per line)
    std::string notes;
};

bool load(const LoadOptions & o, std::string & err);
// the prompt as the model is given it (the lab, the log)
std::string debug_prompt(const std::string & prompt, bool think_off);
bool loaded();
void unload();
ModelInfo info();

// image: the encoded picture (JPEG or PNG bytes). think_off: close an empty thinking block for templates that have one.
bool read(const uint8_t * image, size_t len, const std::string & prompt, int max_tokens, bool think_off,
          std::string & out, ReadStats & st, std::string & err);

// Stops a reading in progress at its next token (the answer so far is returned, finish = CANCEL).
void cancel();

}  // namespace hsocr_llm
