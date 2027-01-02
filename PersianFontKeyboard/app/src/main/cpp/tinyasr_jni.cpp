// پل JNI ساده به tinyasr (github.com/dkaraush/tinyasr، GPL-3.0-or-later): موتور رونویسی مدل‌های .tzf.
// فقط وقتی ساخته می‌شود که libtinyasr.a و tinyasr.h موجود باشند (CMakeLists.txt را ببینید).
#include <jni.h>
#include <android/log.h>

#include <cstdint>
#include <cstdio>
#include <string>
#include <vector>

#include "tinyasr.h"

#define TAG "TinyAsrJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

std::string g_error;

bool read_file(const char *path, std::vector<uint8_t> &out) {
    FILE *f = fopen(path, "rb");
    if (f == nullptr) return false;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    if (n <= 0) {
        fclose(f);
        return false;
    }
    out.resize(static_cast<size_t>(n));
    size_t got = fread(out.data(), 1, out.size(), f);
    fclose(f);
    return got == out.size();
}

}  // namespace

extern "C" {

// مدل (.tzf بازشده) و silero_vad.onnx را بارگذاری می‌کند؛ 0 = ناموفق (دلیل در nLastError).
JNIEXPORT jlong JNICALL
Java_com_example_persianfontkeyboard_TinyAsrNative_nLoad(JNIEnv *env, jobject, jstring asr, jstring vad, jint threads) {
    const char *a = env->GetStringUTFChars(asr, nullptr);
    const char *v = env->GetStringUTFChars(vad, nullptr);
    std::vector<uint8_t> asr_bytes, vad_bytes;
    bool ok = read_file(a, asr_bytes) && read_file(v, vad_bytes);
    env->ReleaseStringUTFChars(asr, a);
    env->ReleaseStringUTFChars(vad, v);
    if (!ok) {
        g_error = "cannot read model or VAD file";
        return 0;
    }
    char err[256] = {0};
    tinyasr_models *m = tinyasr_load(asr_bytes.data(), asr_bytes.size(), vad_bytes.data(), vad_bytes.size(), err, sizeof err);
    if (m == nullptr) {
        g_error = err;
        LOGE("tinyasr_load failed: %s", err);
        return 0;
    }
    if (threads > 1) tinyasr_set_threads(m, static_cast<uint32_t>(threads));
    g_error.clear();
    return reinterpret_cast<jlong>(m);
}

JNIEXPORT jstring JNICALL
Java_com_example_persianfontkeyboard_TinyAsrNative_nLastError(JNIEnv *env, jobject) {
    return env->NewStringUTF(g_error.c_str());
}

// زبان‌های مدل، با ویرگول جدا شده.
JNIEXPORT jstring JNICALL
Java_com_example_persianfontkeyboard_TinyAsrNative_nLangs(JNIEnv *env, jobject, jlong handle) {
    auto *m = reinterpret_cast<tinyasr_models *>(handle);
    std::string s;
    uint32_t n = tinyasr_lang_count(m);
    for (uint32_t i = 0; i < n; i++) {
        const char *l = tinyasr_lang(m, i);
        if (l == nullptr) continue;
        if (!s.empty()) s += ',';
        s += l;
    }
    return env->NewStringUTF(s.c_str());
}

// رونویسی یک فایل کامل. خروجی (UTF-8): خط اول = کد زبان تشخیص‌داده‌شده، سپس هر خط یک آرایهٔ JSON از کلمه‌ها.
// langs: کدهای زبان با ویرگول، یا null = همهٔ زبان‌های مدل (خودکار). beam: 0 = پیش‌فرض.
JNIEXPORT jbyteArray JNICALL
Java_com_example_persianfontkeyboard_TinyAsrNative_nTranscribe(JNIEnv *env, jobject, jlong handle, jfloatArray samples,
                                                              jstring langs, jint beam) {
    auto *m = reinterpret_cast<tinyasr_models *>(handle);
    if (m == nullptr) return nullptr;
    jsize n = env->GetArrayLength(samples);
    std::vector<float> pcm(static_cast<size_t>(n));
    env->GetFloatArrayRegion(samples, 0, n, pcm.data());

    const char *l = langs != nullptr ? env->GetStringUTFChars(langs, nullptr) : nullptr;
    tinyasr_file *f = tinyasr_file_new(m, l, static_cast<uint32_t>(beam < 0 ? 0 : beam));
    if (f == nullptr) {  // ساخت جلسه ناموفق (مثلاً زبان ناشناخته)؛ ادامه دادن برنامه را می‌بندد
        if (l != nullptr) env->ReleaseStringUTFChars(langs, l);
        return nullptr;
    }
    tinyasr_file_push(f, pcm.data(), pcm.size());
    tinyasr_file_finish(f);
    std::string body;
    if (f != nullptr) {
        while (const char *piece = tinyasr_file_next(f)) {
            body += piece;
            body += '\n';
        }
    }
    std::string out;
    const char *lang = f != nullptr ? tinyasr_file_lang(f) : nullptr;
    out += lang != nullptr ? lang : "";
    out += '\n';
    out += body;
    if (f != nullptr) tinyasr_file_free(f);
    if (l != nullptr) env->ReleaseStringUTFChars(langs, l);

    jbyteArray arr = env->NewByteArray(static_cast<jsize>(out.size()));
    if (arr != nullptr) env->SetByteArrayRegion(arr, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte *>(out.data()));
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_persianfontkeyboard_TinyAsrNative_nFree(JNIEnv *, jobject, jlong handle) {
    tinyasr_free(reinterpret_cast<tinyasr_models *>(handle));
}

}  // extern "C"
