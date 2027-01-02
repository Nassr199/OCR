// 3.0.47: the app's reading engine (llm_engine.cpp) on a computer, for checks: the same load, prompt and reading as
// the phone. Used by workflow "llm check" on a real ARM64 CPU and in the lab.
//   llm_read MODEL MMPROJ PROMPT_FILE MIN_TOKENS IMAGE...
// Environment: MAXTOK (max picture tokens), THREADS, NCTX, DEVICE (cpu|gpu|npu|auto), BACKEND_DIR, DUMP_PROMPT=1.
// One line per picture: name, ok or the error, the counts and times, the answer (line breaks as " ⏎ ").
#include "llm_engine.h"

#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <iterator>
#include <string>
#include <vector>

int main(int argc, char ** argv) {
    if (argc < 5) {
        fprintf(stderr, "usage: %s MODEL MMPROJ PROMPT_FILE MIN_TOKENS IMAGE...\n", argv[0]);
        return 2;
    }
    hsocr_llm::LoadOptions o;
    o.model_path = argv[1];
    o.mmproj_path = argv[2];
    o.n_threads = getenv("THREADS") ? atoi(getenv("THREADS")) : 4;
    o.n_ctx = getenv("NCTX") ? atoi(getenv("NCTX")) : 4096;
    o.image_min_tokens = atoi(argv[4]);
    if (getenv("MAXTOK")) o.image_max_tokens = atoi(getenv("MAXTOK"));
    if (getenv("BACKEND_DIR")) o.backend_dir = getenv("BACKEND_DIR");
    if (getenv("DEVICE")) o.device = getenv("DEVICE");
    o.crash_note = "llm_read-last-words.txt";
    std::ifstream pf(argv[3]);
    const std::string prompt((std::istreambuf_iterator<char>(pf)), {});
    std::string err;
    if (!hsocr_llm::load(o, err)) {
        fprintf(stderr, "load: %s\n", err.c_str());
        return 1;
    }
    if (getenv("DUMP_PROMPT")) fprintf(stderr, "PROMPT<<%s>>\n", hsocr_llm::debug_prompt(prompt, true).c_str());
    const auto inf = hsocr_llm::info();
    fprintf(stderr, "arch=%s · device=%s · devices=%s · %s\n", inf.arch.c_str(), inf.device.c_str(), inf.devices.c_str(), inf.cpu.c_str());
    if (!inf.notes.empty()) fprintf(stderr, "load report:\n%s", inf.notes.c_str());
    for (int i = 5; i < argc; i++) {
        std::ifstream f(argv[i], std::ios::binary);
        const std::vector<uint8_t> b((std::istreambuf_iterator<char>(f)), {});
        std::string out;
        hsocr_llm::ReadStats st;
        const bool ok = hsocr_llm::read(b.data(), b.size(), prompt, 512, true, out, st, err);
        std::string line;
        for (char ch : out) { if (ch == '\n') line += " \xE2\x8F\x8E "; else line += ch; }
        const std::string path = argv[i];
        printf("%s\t%s\timg=%d prompt=%d out=%d enc=%.0fms (vision %.0f, picture tokens %.0f) gen=%.0fms fin=%d\t%s\n", path.substr(path.rfind('/') + 1).c_str(), ok ? "ok" : err.c_str(),
               st.image_tokens, st.prompt_tokens, st.out_tokens, st.encode_ms, st.vision_ms, st.image_decode_ms, st.gen_ms, st.finish, line.c_str());
        fflush(stdout);
    }
    hsocr_llm::unload();
    return 0;
}
