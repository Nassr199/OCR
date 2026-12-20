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

#include "ggml.h"
#include "ggml-backend.h"
#include "llama.h"
#include "mtmd-helper.h"
#include "mtmd.h"
#include "chat.h"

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
static common_chat_templates_ptr g_tmpls;   // the model's chat template for llama.cpp's Jinja engine
static std::vector<std::string> g_stops;    // extra stop strings some templates ask for

static constexpr int N_BATCH = 2048;
static int g_batch = N_BATCH;   // the loaded model's batch and step (see load_on)
static int g_ubatch = 512;

static double now_ms() {
    return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

// 3.0.48: what llama.cpp says while loading about where the work goes (the device of each part, the layers on the
// GPU, the hops between devices, the operations a device lacks, the CPU's matrix units): kept for the model test
static std::mutex g_notes_mu;
static bool g_collect = false;
static std::string g_notes;
// and, while reading, how long the picture took in the vision encoder and in the language model
static std::atomic<long> g_vision_ms{0};
static std::atomic<long> g_imgdec_ms{0};

static const char * const NOTE_KEYS[] = {
    "offloaded", "graph splits", "using ", "unsupported", "flash attention", "ggml_opencl: device", "ggml_opencl: OpenCL driver",
    "ggml_opencl: perf", "ggml_opencl: priority", "kleidiai", "Hexagon Arch", "SME", "fallback", "falling back",
};

static long ms_after(const char * text, const char * key) {
    const char * k = strstr(text, key);
    return k ? strtol(k + strlen(key), nullptr, 10) : 0;
}

// llama.cpp's own messages: warnings and errors to logcat (on Android); the facts above kept
static void on_log(ggml_log_level level, const char * text, void *) {
    if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN) LLM_LOG(LLM_WARN, "%s", text);
    if (!text) return;
    if (strstr(text, "slice encoded in ")) g_vision_ms += ms_after(text, "slice encoded in ");
    else if (strstr(text, "decoded (batch ")) g_imgdec_ms += ms_after(text, ") in ");
    std::lock_guard<std::mutex> lk(g_notes_mu);
    if (!g_collect || g_notes.size() > 6000) return;
    for (const char * k : NOTE_KEYS) {
        if (!strstr(text, k)) continue;
        std::string line(text);
        while (!line.empty() && (line.back() == '\n' || line.back() == ' ')) line.pop_back();
        size_t a = line.find_first_not_of(" \n");
        if (a == std::string::npos) return;
        g_notes += line.substr(a);
        g_notes += '\n';
        return;
    }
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
    g_tmpls.reset();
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

// llama.cpp's last words before an abort (GGML_ASSERT, GGML_ABORT), written to the crash note: the process dies
// right after, and the app reads them to say why
static char g_crash_note[1024] = {0};
static void on_ggml_abort(const char * message) {
    if (!g_crash_note[0] || !message) return;
    FILE * f = fopen(g_crash_note, "w");
    if (f) { fputs(message, f); fclose(f); }
}

static bool starts_with(const char * s, const char * prefix) { return s && strncmp(s, prefix, strlen(prefix)) == 0; }

// The compute devices other than the CPU: the Hexagon NPU ("HTP…") and the GPU (OpenCL…, Vulkan…)
static ggml_backend_dev_t find_named(const char * want);

static ggml_backend_dev_t find_device(const std::string & kind) {
    // the NPU session llama.cpp names HTP0
    if (kind == "npu") if (auto h0 = find_named("HTP0")) return h0;
    for (size_t i = 0; i < ggml_backend_dev_count(); i++) {
        ggml_backend_dev_t d = ggml_backend_dev_get(i);
        const char * name = ggml_backend_dev_name(d);
        const enum ggml_backend_dev_type t = ggml_backend_dev_type(d);
        if (kind == "npu" && starts_with(name, "HTP")) return d;
        if (kind == "gpu" && !starts_with(name, "HTP") && (t == GGML_BACKEND_DEVICE_TYPE_GPU || t == GGML_BACKEND_DEVICE_TYPE_IGPU)) return d;
    }
    return nullptr;
}

static std::string device_list() {
    std::string out;
    for (size_t i = 0; i < ggml_backend_dev_count(); i++) {
        ggml_backend_dev_t d = ggml_backend_dev_get(i);
        if (!out.empty()) out += "; ";
        out += ggml_backend_dev_name(d);
        const char * desc = ggml_backend_dev_description(d);
        if (desc && *desc) { out += " ("; out += desc; out += ")"; }
    }
    return out;
}

static ggml_backend_dev_t find_named(const char * want) {
    for (size_t i = 0; i < ggml_backend_dev_count(); i++) {
        ggml_backend_dev_t d = ggml_backend_dev_get(i);
        if (strcmp(ggml_backend_dev_name(d), want) == 0) return d;
    }
    return nullptr;
}

static void note(const std::string & line) {
    std::lock_guard<std::mutex> nl(g_notes_mu);
    g_notes += line;
    g_notes += '\n';
}

// One attempt on one device (nullptr = the CPU): the model, its vision file, its context.
// 3.0.49 took GenieX's Android numbers (a second NPU session for the vision encoder, a 1024-token step, flash
// attention) without the mechanism GenieX runs them with, and without a phone to try them: on Snapdragon 8 Elite
// Extreme Gen 6 (Hexagon v85) every reading then failed with "ggml-hex: fastrpc_mmap failed" (the NPU buffers did
// not map, at the first picture, where nothing else could be tried). 3.0.50: the mechanism with them (below). On the
// CPU, no other device is opened (3.0.49, kept: it reads as before).
static bool load_on(const LoadOptions & o, ggml_backend_dev_t dev, std::string & err) {
    free_all();
    static ggml_backend_dev_t devs[2] = {nullptr, nullptr};
    static ggml_backend_dev_t none[1] = {nullptr};
    llama_model_params mp = llama_model_default_params();
    if (dev) {
        devs[0] = dev;
        mp.devices = devs;
        mp.n_gpu_layers = 999;   // every layer on the device; what it cannot do stays on the CPU
    } else {
        // an empty list: left unset, llama.cpp opens every GPU-type device (the GPU, each NPU session) though
        // nothing goes there
        mp.devices = none;
        mp.n_gpu_layers = 0;     // the phone's CPU (its fast cores)
    }
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;   // the file is mapped, not copied into memory
    g_model = llama_model_load_from_file(o.model_path.c_str(), mp);
    if (!g_model) { err = "the model file could not be loaded (not a model this version reads, or damaged)"; return false; }

    // The ways to run the vision encoder and the context on this device, tried in order. On the NPU (3.0.50, as
    // GenieX's warmup_with_ubatch_fallback): a 1024-token step with flash attention first, its buffers mapped at
    // once by a warm-up (the NPU maps a buffer at its first use, so a map that fails comes out here, while another
    // way can still be tried, not at the first picture), then 512 with flash attention, then exactly 3.0.48's
    // settings (512, flash attention as llama.cpp decides, buffers mapped at the first picture), measured working on
    // Hexagon v85; a reading that still fails there is read on the CPU (LocalDeviceRunner). One NPU session for both
    // (no second session: one that cannot be released could hold the NPU's memory from the next way). The GPU and
    // the CPU: one way each, as 3.0.48 (the CPU: flash attention measured and kept).
    const bool npu = dev && starts_with(ggml_backend_dev_name(dev), "HTP");
    struct Way { int ubatch; llama_flash_attn_type fa; bool warm; };
    std::vector<Way> ways;
    if (npu) ways = {{1024, LLAMA_FLASH_ATTN_TYPE_ENABLED, true}, {512, LLAMA_FLASH_ATTN_TYPE_ENABLED, true}, {512, LLAMA_FLASH_ATTN_TYPE_AUTO, false}};
    else if (dev) ways = {{512, LLAMA_FLASH_ATTN_TYPE_AUTO, false}};
    else ways = {{512, LLAMA_FLASH_ATTN_TYPE_ENABLED, false}};
    auto drop = [] {
        if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
        if (g_mtmd) { mtmd_free(g_mtmd); g_mtmd = nullptr; }
    };
    std::string why;
    for (size_t w = 0; w < ways.size(); w++) {
        const Way & way = ways[w];
        drop();
        mtmd_context_params cp = mtmd_context_params_default();
        cp.use_gpu = dev != nullptr;
        cp.device = dev;
        cp.n_threads = o.n_threads;
        cp.print_timings = false;
        // on the NPU the vision encoder's buffers are mapped now (its warm-up graph is the largest picture); elsewhere
        // the first reading is the warm-up (on the GPU the warm-up graph's attention buffer can be too large: GenieX)
        cp.warmup = way.warm;
        cp.flash_attn_type = way.fa;
        if (o.image_min_tokens > 0) cp.image_min_tokens = o.image_min_tokens;
        if (o.image_max_tokens > 0) cp.image_max_tokens = o.image_max_tokens;
        std::string failed;
        try {
            g_mtmd = mtmd_init_from_file(o.mmproj_path.c_str(), g_model, cp);
            if (!g_mtmd) { free_all(); err = "the vision file could not be loaded (or it does not belong to this model)"; return false; }
            if (!mtmd_support_vision(g_mtmd)) { free_all(); err = "the vision file does not read pictures"; return false; }
            // models whose picture tokens attend to each other (Gemma 4 12B, 26B, 31B) read a whole picture in one
            // step: the step must hold the largest picture (1120 tokens unless a size was chosen)
            g_ubatch = way.ubatch;
            if (mtmd_decode_use_non_causal(g_mtmd, nullptr)) g_ubatch = std::max(g_ubatch, o.image_max_tokens > 0 ? o.image_max_tokens : 1120);
            g_batch = std::max(N_BATCH, g_ubatch);
            llama_context_params cx = llama_context_default_params();
            cx.n_ctx = (uint32_t) o.n_ctx;
            cx.n_batch = (uint32_t) g_batch;
            cx.n_ubatch = (uint32_t) g_ubatch;
            cx.n_threads = o.n_threads;
            cx.n_threads_batch = o.n_threads;
            cx.no_perf = true;
            cx.flash_attn_type = way.fa;
            g_ctx = llama_init_from_model(g_model, cx);
            if (!g_ctx) failed = "the context could not be made";
            else if (way.warm) {
                // a full step of tokens through the model: every buffer the step needs is mapped now
                const int n = std::min<int>(g_ubatch, (int) llama_n_ctx(g_ctx));
                llama_token tok = llama_vocab_bos(llama_model_get_vocab(g_model));
                if (tok == LLAMA_TOKEN_NULL) tok = 0;
                llama_batch b = llama_batch_init(n, 0, 1);
                for (int i = 0; i < n; i++) {
                    b.token[i] = tok; b.pos[i] = i; b.n_seq_id[i] = 1; b.seq_id[i][0] = 0; b.logits[i] = i == n - 1;
                }
                b.n_tokens = n;
                int rc = 0;
                try { rc = llama_decode(g_ctx, b); } catch (...) { llama_batch_free(b); throw; }
                llama_batch_free(b);
                llama_memory_clear(llama_get_memory(g_ctx), true);
                if (rc != 0) failed = "the warm-up step failed (" + std::to_string(rc) + ")";
            }
        } catch (const std::exception & x) {
            failed = x.what();
        }
        if (failed.empty()) {
            note(std::string("hsocr: model and vision on ") + (dev ? ggml_backend_dev_name(dev) : "CPU") +
                 " · step " + std::to_string(g_ubatch) + " · flash attention " + (way.fa == LLAMA_FLASH_ATTN_TYPE_ENABLED ? "on" : "auto") +
                 " · threads " + std::to_string(o.n_threads) + (w > 0 ? " · way " + std::to_string(w + 1) + " of " + std::to_string(ways.size()) : ""));
            return true;
        }
        note("hsocr: step " + std::to_string(way.ubatch) + ", flash attention " + (way.fa == LLAMA_FLASH_ATTN_TYPE_ENABLED ? "on" : "auto") +
             " did not work on " + (dev ? ggml_backend_dev_name(dev) : "CPU") + ": " + failed);
        if (!why.empty()) why += "; ";
        why += failed;
    }
    free_all();
    // the device's name first ("HTP0: …", "GPUOpenCL: …"): the app reads the model on the CPU after a device error
    err = std::string(dev ? ggml_backend_dev_name(dev) : "CPU") + ": " + (why.empty() ? "the model could not run on this device" : why);
    return false;
}

bool load(const LoadOptions & o, std::string & err) {
    std::lock_guard<std::mutex> lk(g_mu);
    snprintf(g_crash_note, sizeof(g_crash_note), "%s", o.crash_note.c_str());
    // the backends report their devices once, when they are first loaded: in the service's process that is now
    { std::lock_guard<std::mutex> nl(g_notes_mu); g_notes.clear(); g_collect = true; }
    struct StopCollect { ~StopCollect() { std::lock_guard<std::mutex> nl(g_notes_mu); g_collect = false; } } stop_collect;
    static bool backends = false;
    if (!backends) {
        llama_log_set(on_log, nullptr);
        mtmd_helper_log_set(on_log, nullptr);
        ggml_set_abort_callback(on_ggml_abort);
        // the Hexagon NPU's kernels (libggml-htp-v*.so) are in the app's library folder: llama.cpp gives the DSP that
        // path itself (an absolute path first, its own fallbacks after), the system's DSP search paths untouched
        if (!o.backend_dir.empty()) setenv("GGML_HEXAGON_LIBHTP_DIR", o.backend_dir.c_str(), 1);
        // the GPU keeps its compiled OpenCL programs here between runs
        if (!o.cache_dir.empty()) setenv("GGML_OPENCL_KERNEL_CACHE_DIR", o.cache_dir.c_str(), 1);
        // the CPU backend in its variants (baseline ARMv8, dot product + fp16, int8 matrix multiply…): the best
        // one this processor supports is chosen by its own features; the GPU and NPU backends when they are there
        if (!o.backend_dir.empty()) ggml_backend_load_all_from_path(o.backend_dir.c_str());
        else ggml_backend_load_all();
        llama_backend_init();
        backends = true;
    }
    free_all();
    if (ggml_backend_dev_count() == 0) { err = "no compute backend could be loaded"; return false; }

    // the devices to try, in order: the one asked for, then the CPU
    std::vector<std::pair<std::string, ggml_backend_dev_t>> order;
    if (o.device == "npu" || o.device == "auto") if (auto d = find_device("npu")) order.push_back({"npu", d});
    if (o.device == "gpu" || o.device == "auto") if (auto d = find_device("gpu")) order.push_back({"gpu", d});
    order.push_back({"cpu", nullptr});
    std::string why;
    bool ok = false;
    std::string used;
    for (const auto & [kind, dev] : order) {
        std::string e;
        try {
            ok = load_on(o, dev, e);
        } catch (const std::exception & x) {
            free_all();
            ok = false;
            e = x.what();
        }
        if (ok) { used = dev ? ggml_backend_dev_name(dev) : "CPU"; break; }
        LLM_LOG(LLM_WARN, "load on %s failed: %s", dev ? ggml_backend_dev_name(dev) : "CPU", e.c_str());
        if (!why.empty()) why += "; ";
        why += std::string(dev ? ggml_backend_dev_name(dev) : "CPU") + ": " + e;
        err = e;
    }
    if (!ok) return false;
    const bool asked_device = o.device == "gpu" || o.device == "npu";
    if (asked_device && used == "CPU" && why.empty()) why = o.device == "npu" ? "no NPU on this phone" : "no GPU backend on this phone";
    g_info.device = used + (why.empty() ? "" : " (" + why + ")");
    g_info.devices = device_list();
    llama_set_abort_callback(g_ctx, abort_cb, nullptr);
    hsocr_clip_set_abort_callback(abort_cb, nullptr);

    char arch[128] = {0};
    if (llama_model_meta_val_str(g_model, "general.architecture", arch, sizeof(arch)) > 0) g_info.arch = arch;
    const char * tmpl = llama_model_chat_template(g_model, nullptr);
    if (tmpl) g_info.chat_template = tmpl;
    try {
        g_tmpls = common_chat_templates_init(g_model, "");
    } catch (const std::exception & e) {
        g_tmpls.reset();
        LLM_LOG(LLM_WARN, "chat template not usable by the jinja engine: %s", e.what());
    }
    g_info.vision = true;
    g_info.cpu = cpu_description();
    { std::lock_guard<std::mutex> nl(g_notes_mu); g_info.notes = g_notes; }
    g_opt = o;
    LLM_LOG(LLM_INFO, "loaded %s (%s), ctx %d, threads %d", o.model_path.c_str(), g_info.arch.c_str(), o.n_ctx, o.n_threads);
    return true;
}

// The instruction in the model's own chat format: the picture first, then the instruction (the order vision
// models are trained on), and the assistant's turn opened. Templates llama.cpp does not know fall back to ChatML.
// The model's own chat template, run by llama.cpp's Jinja engine as llama-server runs it (Gemma 4's <|turn>,
// PaddleOCR-VL's "User: … Assistant:", Qwen's ChatML with its thinking switch…). The legacy formatter, which knows
// only a list of older templates, is the fallback when the Jinja engine cannot render the template.

static std::string format_prompt(const std::string & prompt, bool think_off) {
    const std::string user = std::string(mtmd_default_marker()) + prompt;
    g_stops.clear();
    if (g_tmpls) {
        try {
            common_chat_templates_inputs in;
            common_chat_msg msg;
            msg.role = "user";
            msg.content = user;
            in.messages.push_back(msg);
            in.add_generation_prompt = true;
            in.use_jinja = true;
            in.enable_thinking = !think_off;
            in.chat_template_kwargs["enable_thinking"] = think_off ? "false" : "true";
            common_chat_params p = common_chat_templates_apply(g_tmpls.get(), in);
            std::string text = p.prompt.str();
            g_stops = p.additional_stops;
            // a template that opens a thinking block the switch did not close: an empty one closes it
            if (think_off && g_info.chat_template.find("<think>") != std::string::npos &&
                text.rfind("</think>") == std::string::npos) text += "<think>\n\n</think>\n\n";
            if (!text.empty()) return text;
        } catch (const std::exception & e) {
            LLM_LOG(LLM_WARN, "chat template (jinja): %s — the legacy formatter is used", e.what());
        }
    }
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
    if (think_off && g_info.chat_template.find("<think>") != std::string::npos) text += "<think>\n\n</think>\n\n";
    return text;
}

// The rendered prompt, for the lab and the log
std::string debug_prompt(const std::string & prompt, bool think_off) {
    std::lock_guard<std::mutex> lk(g_mu);
    return format_prompt(prompt, think_off);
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
    g_vision_ms = 0;
    g_imgdec_ms = 0;
    if (mtmd_helper_eval_chunks(g_mtmd, g_ctx, chunks.ptr.get(), 0, 0, g_batch, true, &n_past) != 0) {
        if (g_cancel.load()) { st.finish = FINISH_CANCEL; st.encode_ms = now_ms() - t0; return true; }
        err = "the picture could not be read";
        return false;
    }
    st.encode_ms = now_ms() - t0;
    st.vision_ms = (double) g_vision_ms.load();
    st.image_decode_ms = (double) g_imgdec_ms.load();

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
        // a stop string of the template (written as text, not as an end token): the answer ends before it
        bool stopped = false;
        for (const std::string & stop : g_stops) {
            if (!stop.empty() && out.size() >= stop.size() && out.compare(out.size() - stop.size(), stop.size(), stop) == 0) {
                out.resize(out.size() - stop.size());
                stopped = true;
                break;
            }
        }
        if (stopped) { st.finish = FINISH_STOP; break; }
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
