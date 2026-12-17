// 3.0.46: the local models' reading engine (see llm_engine.h). Built on llama.cpp and its multimodal library
// (mtmd), as Nuqta OCR's own phone apps are; written for this app: one context kept for the model's whole life
// (cleared before each reading), the model's own chat template, greedy decoding, a repetition guard, and a stop
// that ends a reading at its next token.
#include "llm_engine.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <vector>

#include "ggml-backend.h"
#include "llama.h"
#include "mtmd-helper.h"
#include "mtmd.h"

#ifdef __ANDROID__
#include <android/log.h>
#define LLM_LOG(level, ...) __android_log_print(level, "hsocr_llm", __VA_ARGS__)
#define LLM_WARN ANDROID_LOG_WARN
#define LLM_INFO ANDROID_LOG_INFO
#else
#define LLM_LOG(level, ...) (getenv("HSOCR_LLM_LOG") ? (fprintf(stderr, __VA_ARGS__), fputc('\n', stderr)) : 0)
#define LLM_WARN 1
#define LLM_INFO 2
#endif

namespace hsocr_llm {

static std::mutex g_mu;
static llama_model * g_model = nullptr;
static mtmd_context * g_mtmd = nullptr;
static llama_context * g_ctx = nullptr;
static LoadOptions g_opt;
static ModelInfo g_info;
static std::atomic<bool> g_cancel{false};

static constexpr int N_BATCH = 2048;

static double now_ms() {
    return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

// llama.cpp's own messages: warnings and errors only (to logcat on Android)
static void on_log(ggml_log_level level, const char * text, void *) {
    if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN) LLM_LOG(LLM_WARN, "%s", text);
}

// a running decode stops when a stop was asked (llama.cpp checks it between graph nodes)
static bool abort_cb(void *) { return g_cancel.load(std::memory_order_relaxed); }

// native/llm/patches/clip-abort.patch: the same stop for the vision encoder (the longest part of a reading)
extern "C" void hsocr_clip_set_abort_callback(ggml_abort_callback cb, void * data);

// The CPU backend chosen among the variants, and the features it reports as used
static std::string cpu_description() {
    std::string out;
    for (size_t i = 0; i < ggml_backend_reg_count(); i++) {
        ggml_backend_reg_t reg = ggml_backend_reg_get(i);
        if (!out.empty()) out += "; ";
        out += ggml_backend_reg_name(reg);
        auto get_features = (ggml_backend_get_features_t) ggml_backend_reg_get_proc_address(reg, "ggml_backend_get_features");
        if (!get_features) continue;
        for (ggml_backend_feature * f = get_features(reg); f && f->name; f++) {
            if (f->value && strcmp(f->value, "0") != 0) { out += ' '; out += f->name; if (strcmp(f->value, "1") != 0) { out += '='; out += f->value; } }
        }
    }
    return out;
}

static void free_all() {
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_mtmd) { mtmd_free(g_mtmd); g_mtmd = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_info = ModelInfo{};
}

bool loaded() {
    std::lock_guard<std::mutex> lk(g_mu);
    return g_model && g_mtmd && g_ctx;
}

void unload() {
    std::lock_guard<std::mutex> lk(g_mu);
    free_all();
}

ModelInfo info() {
    std::lock_guard<std::mutex> lk(g_mu);
    return g_info;
}

void cancel() { g_cancel.store(true); }

bool load(const LoadOptions & o, std::string & err) {
    std::lock_guard<std::mutex> lk(g_mu);
    static bool backends = false;
    if (!backends) {
        llama_log_set(on_log, nullptr);
        mtmd_helper_log_set(on_log, nullptr);
        // the CPU backend in its variants (baseline ARMv8, dot product + fp16, int8 matrix multiply…): the best
        // one this processor supports is chosen by its own features
        if (!o.backend_dir.empty()) ggml_backend_load_all_from_path(o.backend_dir.c_str());
        else ggml_backend_load_all();
        llama_backend_init();
        backends = true;
    }
    free_all();
    if (ggml_backend_dev_count() == 0) { err = "no compute backend could be loaded"; return false; }

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;   // the phone's CPU (its fast cores)
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;   // the file is mapped, not copied into memory
    g_model = llama_model_load_from_file(o.model_path.c_str(), mp);
    if (!g_model) { err = "the model file could not be loaded (not a model this version reads, or damaged)"; return false; }

    mtmd_context_params cp = mtmd_context_params_default();
    cp.use_gpu = false;
    cp.n_threads = o.n_threads;
    cp.print_timings = false;
    cp.warmup = false;     // the first reading is the warm-up
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
    if (o.image_min_tokens > 0) cp.image_min_tokens = o.image_min_tokens;
    if (o.image_max_tokens > 0) cp.image_max_tokens = o.image_max_tokens;
    g_mtmd = mtmd_init_from_file(o.mmproj_path.c_str(), g_model, cp);
    if (!g_mtmd) { free_all(); err = "the vision file could not be loaded (or it does not belong to this model)"; return false; }
    if (!mtmd_support_vision(g_mtmd)) { free_all(); err = "the vision file does not read pictures"; return false; }

    llama_context_params cx = llama_context_default_params();
    cx.n_ctx = (uint32_t) o.n_ctx;
    cx.n_batch = N_BATCH;
    cx.n_ubatch = 512;
    cx.n_threads = o.n_threads;
    cx.n_threads_batch = o.n_threads;
    cx.no_perf = true;
    cx.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
    g_ctx = llama_init_from_model(g_model, cx);
    if (!g_ctx) { free_all(); err = "not enough memory for the model's context"; return false; }
    llama_set_abort_callback(g_ctx, abort_cb, nullptr);
    hsocr_clip_set_abort_callback(abort_cb, nullptr);

    char arch[128] = {0};
    if (llama_model_meta_val_str(g_model, "general.architecture", arch, sizeof(arch)) > 0) g_info.arch = arch;
    const char * tmpl = llama_model_chat_template(g_model, nullptr);
    if (tmpl) g_info.chat_template = tmpl;
    g_info.vision = true;
    g_info.cpu = cpu_description();
    g_opt = o;
    LLM_LOG(LLM_INFO, "loaded %s (%s), ctx %d, threads %d", o.model_path.c_str(), g_info.arch.c_str(), o.n_ctx, o.n_threads);
    return true;
}

// The instruction in the model's own chat format: the picture first, then the instruction (the order vision
// models are trained on), and the assistant's turn opened. Templates llama.cpp does not know fall back to ChatML.
static std::string format_prompt(const std::string & prompt, bool think_off) {
    const std::string user = std::string(mtmd_default_marker()) + prompt;
    llama_chat_message msg{"user", user.c_str()};
    const char * tmpl = g_info.chat_template.empty() ? nullptr : g_info.chat_template.c_str();
    std::vector<char> buf(user.size() * 2 + 1024);
    int32_t n = llama_chat_apply_template(tmpl, &msg, 1, true, buf.data(), (int32_t) buf.size());
    if (n > (int32_t) buf.size()) {
        buf.resize((size_t) n + 1);
        n = llama_chat_apply_template(tmpl, &msg, 1, true, buf.data(), (int32_t) buf.size());
    }
    std::string text = n > 0 ? std::string(buf.data(), (size_t) n)
                              : "<|im_start|>user\n" + user + "<|im_end|>\n<|im_start|>assistant\n";
    // a template with a thinking block (Qwen3 / Qwen3.5 and their fine-tunes, Nuqta among them): an empty one
    // closes it, so the model writes the answer straight away
    if (think_off && g_info.chat_template.find("<think>") != std::string::npos) text += "<think>\n\n</think>\n\n";
    return text;
}

// The end of [s] is one piece written over and over: a short one (under 16 bytes) 8 times or more, a longer
// one (up to 160 bytes) 4 times or more. A subtitle never does that; a model that lost its way does.
static bool repeating(const std::string & s) {
    const size_t n = s.size();
    for (size_t len = 4; len <= 160 && len * 4 <= n; len++) {
        const size_t reps = len < 16 ? 8 : 4;
        if (len * reps > n) continue;
        bool same = true;
        for (size_t r = 1; r < reps && same; r++) same = memcmp(s.data() + n - len, s.data() + n - (r + 1) * len, len) == 0;
        if (same) return true;
    }
    return false;
}

// drops an incomplete UTF-8 sequence at the end (the answer stopped inside a character)
static void trim_utf8(std::string & s) {
    size_t i = s.size(), back = 0;
    while (i > 0 && back < 4) {
        unsigned char c = (unsigned char) s[i - 1];
        if ((c & 0xC0) != 0x80) {  // a lead byte (or ASCII): is its sequence complete?
            size_t need = c < 0x80 ? 1 : (c >> 5) == 0x6 ? 2 : (c >> 4) == 0xE ? 3 : (c >> 3) == 0x1E ? 4 : 1;
            if (back + 1 < need) s.resize(i - 1);
            return;
        }
        i--; back++;
    }
}

bool read(const uint8_t * image, size_t len, const std::string & prompt, int max_tokens, bool think_off,
          std::string & out, ReadStats & st, std::string & err) {
    std::lock_guard<std::mutex> lk(g_mu);
    out.clear();
    st = ReadStats{};
    if (!g_model || !g_mtmd || !g_ctx) { err = "no model loaded"; return false; }
    g_cancel.store(false);
    const double t0 = now_ms();

    mtmd_helper_bitmap_wrapper w = mtmd_helper_bitmap_init_from_buf(g_mtmd, image, len, false, mtmd_helper_init_opt_default());
    if (w.video_ctx) mtmd_helper_video_free(w.video_ctx);
    if (!w.bitmap) { err = "the picture could not be decoded"; return false; }
    mtmd::bitmap bmp(w.bitmap);

    const std::string text = format_prompt(prompt, think_off);
    mtmd_input_text in{text.c_str(), text.size(), true, true};
    mtmd::input_chunks chunks(mtmd_input_chunks_init());
    const mtmd_bitmap * bitmaps[] = {bmp.ptr.get()};
    if (mtmd_tokenize(g_mtmd, chunks.ptr.get(), &in, bitmaps, 1) != 0) { err = "the picture could not be prepared"; return false; }
    for (size_t i = 0; i < chunks.size(); i++)
        if (mtmd_input_chunk_get_type(chunks[i]) == MTMD_INPUT_CHUNK_TYPE_IMAGE) st.image_tokens += (int) mtmd_input_chunk_get_n_tokens(chunks[i]);
    st.prompt_tokens = (int) mtmd_helper_get_n_tokens(chunks.ptr.get());
    const int n_ctx = (int) llama_n_ctx(g_ctx);
    if (st.prompt_tokens + 8 >= n_ctx) { err = "the picture is too large for the model's context"; return false; }
    const int room = std::min(max_tokens, n_ctx - st.prompt_tokens - 1);

    llama_memory_clear(llama_get_memory(g_ctx), true);
    llama_pos n_past = 0;
    if (mtmd_helper_eval_chunks(g_mtmd, g_ctx, chunks.ptr.get(), 0, 0, N_BATCH, true, &n_past) != 0) {
        if (g_cancel.load()) { st.finish = FINISH_CANCEL; st.encode_ms = now_ms() - t0; return true; }
        err = "the picture could not be read";
        return false;
    }
    st.encode_ms = now_ms() - t0;

    const double t1 = now_ms();
    const llama_vocab * vocab = llama_model_get_vocab(g_model);
    llama_sampler * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    llama_batch batch = llama_batch_init(1, 0, 1);
    bool ok = true;
    st.finish = FINISH_LENGTH;
    for (int i = 0; i < room; i++) {
        if (g_cancel.load()) { st.finish = FINISH_CANCEL; break; }
        const llama_token tok = llama_sampler_sample(smpl, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, tok)) { st.finish = FINISH_STOP; break; }
        char piece[256];
        const int n = llama_token_to_piece(vocab, tok, piece, sizeof(piece), 0, false);
        if (n > 0) out.append(piece, (size_t) n);
        st.out_tokens++;
        if (out.size() >= 64 && repeating(out)) { st.finish = FINISH_LOOP; break; }
        batch.n_tokens = 1;
        batch.token[0] = tok;
        batch.pos[0] = n_past++;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = 1;
        if (llama_decode(g_ctx, batch) != 0) {
            if (g_cancel.load()) { st.finish = FINISH_CANCEL; break; }
            err = "the answer could not be written";
            ok = false;
            break;
        }
    }
    llama_batch_free(batch);
    llama_sampler_free(smpl);
    st.gen_ms = now_ms() - t1;
    trim_utf8(out);
    return ok;
}

}  // namespace hsocr_llm
