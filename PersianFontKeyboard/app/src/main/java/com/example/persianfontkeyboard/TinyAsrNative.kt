package com.example.persianfontkeyboard

/** اتصال JNI به tinyasr (کد C++ در src/main/cpp/tinyasr_jni.cpp)؛ موتور رونویسی مدل‌های .tzf. */
class TinyAsrNative {
    external fun nLoad(asr: String, vad: String, threads: Int): Long
    external fun nLastError(): String
    external fun nLangs(handle: Long): String
    external fun nTranscribe(handle: Long, samples: FloatArray, langs: String?, beam: Int): ByteArray?
    external fun nFree(handle: Long)

    companion object {
        /** آیا کتابخانهٔ بومی روی این دستگاه ساخته و بارگذاری شد؟ (فقط arm64، و فقط اگر libtinyasr.a هنگام بیلد بود) */
        val available: Boolean by lazy {
            try {
                System.loadLibrary("tinyasr_jni")
                true
            } catch (_: Throwable) {
                false
            }
        }
    }
}
