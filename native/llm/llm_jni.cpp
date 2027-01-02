// 3.0.46: JNI of the local models' reading engine (llm_engine.h) for com.abdulrahman.hardsubocr.core.LlmNative.
// Texts go back as UTF-8 bytes (decoded in Kotlin): JNI's own strings are "modified UTF-8", which a model's
// answer with a character outside the BMP would not survive.
#include <jni.h>

#include <algorithm>
#include <string>
#include <vector>

#include "llm_engine.h"

static thread_local std::string t_err;

static std::string str(JNIEnv * env, jstring s) {
    if (!s) return {};
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string r = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return r;
}

static std::string utf8(JNIEnv * env, jbyteArray b) {
    if (!b) return {};
    const jsize n = env->GetArrayLength(b);
    std::string r((size_t) n, '\0');
    if (n > 0) env->GetByteArrayRegion(b, 0, n, reinterpret_cast<jbyte *>(&r[0]));
    return r;
}

static jbyteArray bytes(JNIEnv * env, const std::string & s) {
    jbyteArray a = env->NewByteArray((jsize) s.size());
    if (a && !s.empty()) env->SetByteArrayRegion(a, 0, (jsize) s.size(), reinterpret_cast<const jbyte *>(s.data()));
    return a;
}

extern "C" {

JNIEXPORT jstring JNICALL Java_com_abdulrahman_hardsubocr_core_LlmNative_nativeLoad(
        JNIEnv * env, jclass, jstring model, jstring mmproj, jstring backendDir, jint threads, jint nCtx, jint minTokens, jint maxTokens,
        jstring device, jstring cacheDir, jstring crashNote) {
    hsocr_llm::LoadOptions o;
    o.model_path = str(env, model);
    o.mmproj_path = str(env, mmproj);
    o.backend_dir = str(env, backendDir);
    o.n_threads = threads > 0 ? threads : 4;
    o.n_ctx = nCtx > 0 ? nCtx : 4096;
    o.image_min_tokens = minTokens;
    o.image_max_tokens = maxTokens;
    o.device = str(env, device);
    if (o.device.empty()) o.device = "cpu";
    o.cache_dir = str(env, cacheDir);
    o.crash_note = str(env, crashNote);
    std::string err;
    try {
        if (hsocr_llm::load(o, err)) return nullptr;
    } catch (const std::exception & e) {
        err = std::string("llama.cpp: ") + e.what();
    } catch (...) {
        err = "llama.cpp: unknown error";
    }
    return env->NewStringUTF(err.c_str());
}

JNIEXPORT jboolean JNICALL Java_com_abdulrahman_hardsubocr_core_LlmNative_nativeLoaded(JNIEnv *, jclass) {
    return hsocr_llm::loaded() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_com_abdulrahman_hardsubocr_core_LlmNative_nativeUnload(JNIEnv *, jclass) {
    hsocr_llm::unload();
}

JNIEXPORT void JNICALL Java_com_abdulrahman_hardsubocr_core_LlmNative_nativeCancel(JNIEnv *, jclass) {
    hsocr_llm::cancel();
}

// [architecture, chat template, CPU backend and its features, the device used, every device, llama.cpp's load report] as UTF-8
JNIEXPORT jobjectArray JNICALL Java_com_abdulrahman_hardsubocr_core_LlmNative_nativeInfo(JNIEnv * env, jclass) {
    const hsocr_llm::ModelInfo i = hsocr_llm::info();
    jclass bytesClass = env->FindClass("[B");
    jobjectArray a = env->NewObjectArray(6, bytesClass, nullptr);
    env->SetObjectArrayElement(a, 0, bytes(env, i.arch));
    env->SetObjectArrayElement(a, 1, bytes(env, i.chat_template));
    env->SetObjectArrayElement(a, 2, bytes(env, i.cpu));
    env->SetObjectArrayElement(a, 3, bytes(env, i.device));
    env->SetObjectArrayElement(a, 4, bytes(env, i.devices));
    env->SetObjectArrayElement(a, 5, bytes(env, i.notes));
    return a;
}

// The answer as UTF-8 (null on an error: nativeError). stats: image tokens, prompt tokens, answer tokens,
// encode ms, answer ms, finish (0 stop, 1 length, 2 repetition, 3 stopped), and (3.0.48, when the array holds them)
// the vision encoder's ms and the language model's ms on the picture's tokens.
JNIEXPORT jbyteArray JNICALL Java_com_abdulrahman_hardsubocr_core_LlmNative_nativeRead(
        JNIEnv * env, jclass, jbyteArray image, jbyteArray prompt, jint maxTokens, jboolean thinkOff, jintArray stats) {
    const jsize n = image ? env->GetArrayLength(image) : 0;
    if (n <= 0) { t_err = "no picture"; return nullptr; }
    std::vector<uint8_t> img((size_t) n);
    env->GetByteArrayRegion(image, 0, n, reinterpret_cast<jbyte *>(img.data()));
    std::string out;
    hsocr_llm::ReadStats st;
    bool ok = false;
    try {
        ok = hsocr_llm::read(img.data(), img.size(), utf8(env, prompt), maxTokens, thinkOff == JNI_TRUE, out, st, t_err);
    } catch (const std::exception & e) {
        t_err = std::string("llama.cpp: ") + e.what();
    } catch (...) {
        t_err = "llama.cpp: unknown error";
    }
    if (!ok) return nullptr;
    if (stats && env->GetArrayLength(stats) >= 6) {
        const jint v[8] = {st.image_tokens, st.prompt_tokens, st.out_tokens, (jint) st.encode_ms, (jint) st.gen_ms, st.finish,
                           (jint) st.vision_ms, (jint) st.image_decode_ms};
        env->SetIntArrayRegion(stats, 0, std::min<jsize>(8, env->GetArrayLength(stats)), v);
    }
    return bytes(env, out);
}

JNIEXPORT jstring JNICALL Java_com_abdulrahman_hardsubocr_core_LlmNative_nativeError(JNIEnv * env, jclass) {
    return env->NewStringUTF(t_err.c_str());
}

}  // extern "C"
