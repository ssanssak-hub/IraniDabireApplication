package com.example.persianfontkeyboard.translate

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * نام مدل «non-streaming» نباید جریانی حساب شود؛ پیش‌تر `contains("streaming")` آن را جریانی می‌گرفت و sherpa-onnx
 * (با سپردن مدل آفلاین به تشخیص‌گر Online) کل برنامه را می‌بست.
 */
class SherpaStreamingNameTest {

    @Test
    fun nonStreamingNamesAreOffline() {
        assertFalse(SherpaFiles.isStreamingName("sherpa-onnx-nemo-ctc-fa-shenava-rizeh-pizeh-v1.0-non-streaming-2026-06-26"))
        assertFalse(SherpaFiles.isStreamingName("model-nonstreaming-fa"))
        assertFalse(SherpaFiles.isStreamingName("model_non_streaming_fa"))
        assertFalse(SherpaFiles.isStreamingName("Sherpa-ONNX-Non-Streaming-Zipformer"))
        assertFalse(SherpaFiles.isStreamingName("sherpa-onnx-whisper-small"))
    }

    @Test
    fun streamingNamesAreStreaming() {
        assertTrue(SherpaFiles.isStreamingName("sherpa-onnx-streaming-zipformer-fa-2025"))
        assertTrue(SherpaFiles.isStreamingName("SHERPA-ONNX-STREAMING-PARAFORMER-BILINGUAL"))
    }
}
