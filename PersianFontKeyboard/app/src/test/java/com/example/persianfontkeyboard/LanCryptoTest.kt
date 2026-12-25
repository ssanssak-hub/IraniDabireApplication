package com.example.persianfontkeyboard

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LanCryptoTest {
    private val key = ByteArray(32) { it.toByte() }

    @Test fun chunkRoundTripAndReplay() {
        val audio = ByteArray(1280) { (it % 100).toByte() }
        val wire = ByteArrayOutputStream().also { LanCrypto.writeChunk(it, key, 0L, audio) }.toByteArray()
        assertArrayEquals(audio, LanCrypto.readChunk(ByteArrayInputStream(wire), key, 0L))
        assertThrows(Exception::class.java) { LanCrypto.readChunk(ByteArrayInputStream(wire), key, 1L) }
    }
}
