// پل JNI به tinytranslate (github.com/dkaraush/tinytranslate، Apache-2.0): ترجمهٔ آفلاین با بسته‌های .ttpack.
// فقط وقتی ساخته می‌شود که libtinytranslate.a و tinytranslate.h موجود باشند (CMakeLists.txt را ببینید).
// متن به‌صورت بایت‌های UTF-8 رد و بدل می‌شود (NewStringUTF با ایموجی‌ها سازگار نیست).
#include <jni.h>
#include <android/log.h>

#include <string>

#include "tinytranslate.h"

#define TAG "TinyTransJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

std::string g_error;

struct Utf {
    JNIEnv *env;
    jstring s;
    const char *c;
    Utf(JNIEnv *e, jstring str) : env(e), s(str), c(e->GetStringUTFChars(str, nullptr)) {}
    ~Utf() { if (c != nullptr) env->ReleaseStringUTFChars(s, c); }
};

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_persianfontkeyboard_translate_TinyTranslateNative_nCoreLoad(JNIEnv *env, jobject, jstring path) {
    Utf p(env, path);
    char err[256] = {0};
    tinytranslate_core *core = tinytranslate_core_load_file(p.c, err, sizeof err);
    if (core == nullptr) {
        g_error = err;
        LOGE("core load failed: %s", err);
    }
    return reinterpret_cast<jlong>(core);
}

JNIEXPORT jlong JNICALL
Java_com_example_persianfontkeyboard_translate_TinyTranslateNative_nLoad(
        JNIEnv *env, jobject, jlong core, jstring srcLang, jstring srcIn, jstring tgtLang, jstring tgtOut, jint threads) {
    Utf a(env, srcLang), b(env, srcIn), c(env, tgtLang), d(env, tgtOut);
    char err[256] = {0};
    tinytranslate_translator *tr = tinytranslate_load_file(
            reinterpret_cast<tinytranslate_core *>(core), a.c, b.c, c.c, d.c, err, sizeof err);
    if (tr == nullptr) {
        g_error = err;
        LOGE("load failed: %s", err);
        return 0;
    }
    if (threads > 1) tinytranslate_set_threads(tr, static_cast<uint32_t>(threads));
    return reinterpret_cast<jlong>(tr);
}

JNIEXPORT jstring JNICALL
Java_com_example_persianfontkeyboard_translate_TinyTranslateNative_nLastError(JNIEnv *env, jobject) {
    return env->NewStringUTF(g_error.c_str());
}

JNIEXPORT jbyteArray JNICALL
Java_com_example_persianfontkeyboard_translate_TinyTranslateNative_nTranslate(
        JNIEnv *env, jobject, jlong handle, jbyteArray text, jint beam, jint ctrl) {
    auto *tr = reinterpret_cast<tinytranslate_translator *>(handle);
    if (tr == nullptr || text == nullptr) return nullptr;
    jsize n = env->GetArrayLength(text);
    if (n == 0) return env->NewByteArray(0);  // طول ۰ در C یعنی «رشتهٔ NUL-terminated»
    std::string in(static_cast<size_t>(n), '\0');
    env->GetByteArrayRegion(text, 0, n, reinterpret_cast<jbyte *>(&in[0]));
    size_t len = 0;
    char *out = tinytranslate_translate(tr, in.data(), in.size(), 0, static_cast<uint32_t>(beam),
                                        static_cast<uint16_t>(ctrl), &len);
    if (out == nullptr) return nullptr;
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(len));
    if (arr != nullptr) env->SetByteArrayRegion(arr, 0, static_cast<jsize>(len), reinterpret_cast<const jbyte *>(out));
    tinytranslate_string_free(out);
    return arr;
}

JNIEXPORT jlong JNICALL
Java_com_example_persianfontkeyboard_translate_TinyTranslateNative_nStreamNew(
        JNIEnv *env, jobject, jlong handle, jbyteArray text, jint beam, jint ctrl) {
    auto *tr = reinterpret_cast<tinytranslate_translator *>(handle);
    if (tr == nullptr || text == nullptr) return 0;
    jsize n = env->GetArrayLength(text);
    if (n == 0) return 0;
    std::string in(static_cast<size_t>(n), '\0');
    env->GetByteArrayRegion(text, 0, n, reinterpret_cast<jbyte *>(&in[0]));
    return reinterpret_cast<jlong>(tinytranslate_stream_new(
            tr, in.data(), in.size(), 0, static_cast<uint32_t>(beam), static_cast<uint16_t>(ctrl)));
}

// متن تجمعی تا این گام؛ null = پایان
JNIEXPORT jbyteArray JNICALL
Java_com_example_persianfontkeyboard_translate_TinyTranslateNative_nStreamNext(JNIEnv *env, jobject, jlong stream) {
    const char *out = tinytranslate_stream_next(reinterpret_cast<tinytranslate_stream *>(stream));
    if (out == nullptr) return nullptr;
    jsize len = static_cast<jsize>(std::char_traits<char>::length(out));
    jbyteArray arr = env->NewByteArray(len);
    if (arr != nullptr) env->SetByteArrayRegion(arr, 0, len, reinterpret_cast<const jbyte *>(out));
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_persianfontkeyboard_translate_TinyTranslateNative_nStreamFree(JNIEnv *, jobject, jlong stream) {
    tinytranslate_stream_free(reinterpret_cast<tinytranslate_stream *>(stream));
}

JNIEXPORT void JNICALL
Java_com_example_persianfontkeyboard_translate_TinyTranslateNative_nFree(JNIEnv *, jobject, jlong handle) {
    tinytranslate_free(reinterpret_cast<tinytranslate_translator *>(handle));
}

JNIEXPORT void JNICALL
Java_com_example_persianfontkeyboard_translate_TinyTranslateNative_nCoreFree(JNIEnv *, jobject, jlong handle) {
    tinytranslate_core_free(reinterpret_cast<tinytranslate_core *>(handle));
}

}  // extern "C"
