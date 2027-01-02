package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechThresholdTest {
    @Test fun followsNoiseFloor() {
        assertEquals(1500, VoiceRecorder.speechThreshold(80))
        assertEquals(3600, VoiceRecorder.speechThreshold(1200))
        assertEquals(6000, VoiceRecorder.speechThreshold(Int.MAX_VALUE))
    }
}
