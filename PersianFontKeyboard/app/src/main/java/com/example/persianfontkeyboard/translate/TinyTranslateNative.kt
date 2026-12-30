package com.example.persianfontkeyboard.translate

/** اتصال JNI به tinytranslate (کد C++ در src/main/cpp/tinytranslate_jni.cpp). */
class TinyTranslateNative {
    external fun nCoreLoad(path: String): Long
    external fun nLoad(core: Long, srcLang: String, srcIn: String, tgtLang: String, tgtOut: String, threads: Int): Long
    external fun nLastError(): String
    external fun nTranslate(handle: Long, utf8: ByteArray, beam: Int, ctrl: Int): ByteArray?
    external fun nStreamNew(handle: Long, utf8: ByteArray, beam: Int, ctrl: Int): Long
    external fun nStreamNext(stream: Long): ByteArray?
    external fun nStreamFree(stream: Long)
    external fun nFree(handle: Long)
    external fun nCoreFree(handle: Long)

    companion object {
        /** فقط arm64، و فقط اگر libtinytranslate.a هنگام بیلد ساخته شده باشد. */
        val available: Boolean by lazy {
            try {
                System.loadLibrary("tinytranslate_jni")
                true
            } catch (_: Throwable) {
                false
            }
        }
    }
}
