// پل JNI ساده به whisper.cpp.
#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <string>

#include "whisper.h"

#define TAG "WhisperJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

struct Ctx {
    whisper_context *wctx = nullptr;
    std::atomic<bool> abort_flag{false};
    JNIEnv *env = nullptr;
    jobject callback = nullptr;
    jmethodID progress_mid = nullptr;
};

// پیش از هر بار اجرای انکودر صدا زده می‌شود؛ false یعنی «متوقف کن».
bool encoder_begin_cb(struct whisper_context *, struct whisper_state *, void *user_data) {
    auto *c = static_cast<Ctx *>(user_data);
    return !c->abort_flag.load();
}

void progress_cb(struct whisper_context *, struct whisper_state *, int progress, void *user_data) {
    auto *c = static_cast<Ctx *>(user_data);
    if (c->env != nullptr && c->callback != nullptr && c->progress_mid != nullptr) {
        c->env->CallVoidMethod(c->callback, c->progress_mid, static_cast<jint>(progress));
    }
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_persianfontkeyboard_WhisperNative_nInit(JNIEnv *env, jobject, jstring path) {
    const char *p = env->GetStringUTFChars(path, nullptr);
    struct whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    whisper_context *w = whisper_init_from_file_with_params(p, cparams);
    env->ReleaseStringUTFChars(path, p);
    if (w == nullptr) {
        LOGE("cannot load model");
        return 0;
    }
    auto *c = new Ctx();
    c->wctx = w;
    return reinterpret_cast<jlong>(c);
}

JNIEXPORT void JNICALL
Java_com_example_persianfontkeyboard_WhisperNative_nAbort(JNIEnv *, jobject, jlong handle) {
    auto *c = reinterpret_cast<Ctx *>(handle);
    if (c != nullptr) c->abort_flag.store(true);
}

JNIEXPORT void JNICALL
Java_com_example_persianfontkeyboard_WhisperNative_nFree(JNIEnv *, jobject, jlong handle) {
    auto *c = reinterpret_cast<Ctx *>(handle);
    if (c == nullptr) return;
    if (c->wctx != nullptr) whisper_free(c->wctx);
    delete c;
}

// خروجی: بایت‌های UTF-8 به شکل «شروع<TAB>پایان<TAB>متن» در هر خط (زمان‌ها به صدم ثانیه)؛ null یعنی خطا یا لغو.
JNIEXPORT jbyteArray JNICALL
Java_com_example_persianfontkeyboard_WhisperNative_nTranscribe(
        JNIEnv *env, jobject, jlong handle, jfloatArray samples, jstring lang,
        jint threads, jint beam, jstring prompt, jobject callback) {
    auto *c = reinterpret_cast<Ctx *>(handle);
    if (c == nullptr || c->wctx == nullptr) return nullptr;

    const jsize n = env->GetArrayLength(samples);
    jfloat *data = env->GetFloatArrayElements(samples, nullptr);

    const char *l = env->GetStringUTFChars(lang, nullptr);
    std::string language = l;
    env->ReleaseStringUTFChars(lang, l);

    std::string prompt_str;
    if (prompt != nullptr) {
        const char *pp = env->GetStringUTFChars(prompt, nullptr);
        prompt_str = pp;
        env->ReleaseStringUTFChars(prompt, pp);
    }

    whisper_full_params wp = whisper_full_default_params(
            beam > 1 ? WHISPER_SAMPLING_BEAM_SEARCH : WHISPER_SAMPLING_GREEDY);
    wp.n_threads = threads > 0 ? threads : 4;
    wp.language = language.c_str();
    wp.translate = false;
    wp.print_realtime = false;
    wp.print_progress = false;
    wp.print_timestamps = false;
    wp.print_special = false;
    wp.no_context = true;
    wp.single_segment = false;
    if (beam > 1) wp.beam_search.beam_size = beam;
    if (!prompt_str.empty()) wp.initial_prompt = prompt_str.c_str();

    wp.encoder_begin_callback = encoder_begin_cb;
    wp.encoder_begin_callback_user_data = c;

    if (callback != nullptr) {
        jclass k = env->GetObjectClass(callback);
        c->progress_mid = env->GetMethodID(k, "onProgress", "(I)V");
        c->callback = callback;
        c->env = env;
        wp.progress_callback = progress_cb;
        wp.progress_callback_user_data = c;
    }

    const int rc = whisper_full(c->wctx, wp, data, n);

    c->env = nullptr;
    c->callback = nullptr;
    c->progress_mid = nullptr;
    env->ReleaseFloatArrayElements(samples, data, JNI_ABORT);

    if (rc != 0) {
        LOGE("whisper_full failed: %d", rc);
        return nullptr;
    }

    std::string out;
    const int segments = whisper_full_n_segments(c->wctx);
    for (int i = 0; i < segments; i++) {
        const int64_t t0 = whisper_full_get_segment_t0(c->wctx, i);
        const int64_t t1 = whisper_full_get_segment_t1(c->wctx, i);
        const char *text = whisper_full_get_segment_text(c->wctx, i);
        std::string clean = text != nullptr ? text : "";
        for (char &ch : clean) {
            if (ch == '\t' || ch == '\n' || ch == '\r') ch = ' ';
        }
        out += std::to_string(t0);
        out += '\t';
        out += std::to_string(t1);
        out += '\t';
        out += clean;
        out += '\n';
    }

    jbyteArray result = env->NewByteArray(static_cast<jsize>(out.size()));
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(out.size()),
                            reinterpret_cast<const jbyte *>(out.data()));
    return result;
}

}  // extern "C"
