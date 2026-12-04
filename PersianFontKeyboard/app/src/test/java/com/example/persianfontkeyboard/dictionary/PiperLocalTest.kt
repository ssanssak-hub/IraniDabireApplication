package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** آزمون پیداکردن پوشهٔ مدل sherpa-onnx (حتی داخل پوشهٔ بالایی بایگانی). */
class PiperLocalTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun locate_findsModelInsideTopFolder() {
        val top = tmp.newFolder("m", "vits-piper-fa_IR-gyro-medium")
        java.io.File(top, "fa_IR-gyro-medium.onnx").writeText("x")
        java.io.File(top, "tokens.txt").writeText("a 0")
        java.io.File(top, "espeak-ng-data").mkdirs()
        val f = PiperLocal.locate(tmp.root.resolve("m"))
        assertNotNull(f)
        assertEquals("fa_IR-gyro-medium.onnx", f!!.onnx.name)
        assertNotNull(f.data)
    }

    @Test
    fun locate_rejectsFolderWithoutTokens() {
        val d = tmp.newFolder("raw")
        java.io.File(d, "voice.onnx").writeText("x")
        assertNull(PiperLocal.locate(d))
    }
}
