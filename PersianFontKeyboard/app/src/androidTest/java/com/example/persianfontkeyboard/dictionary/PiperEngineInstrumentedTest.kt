package com.example.persianfontkeyboard.dictionary

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.persianfontkeyboard.translate.SherpaDiagnostics
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * آزمایش واقعی روی اندروید (امولاتور یا گوشی): کتابخانهٔ بومی داخل APK بار می‌شود و Piper فارسی صدای واقعی می‌سازد.
 * اجرا: gradle connectedDebugAndroidTest (در Actions: ورودی run_emulator_test + bundle_piper_model).
 *
 * آزمایش‌ها وقتی شرط لازم نیست (موتور در بیلد نیست، گوشی arm64 نیست، مدل همراه برنامه نیست) رد می‌شوند، نه شکست.
 */
@RunWith(AndroidJUnit4::class)
class PiperEngineInstrumentedTest {

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun engineIsNotVersion2() {
        assumeTrue("sherpa-onnx is not in this build", PiperLocal.libraryPresent())
        val v = SherpaDiagnostics.engineVersion()
        assertFalse("sherpa-onnx $v has no espeak-ng; Persian Piper would be silent", v?.startsWith("2.") == true)
    }

    @Test
    fun persianSentenceMakesRealAudio() {
        assumeTrue("sherpa-onnx is not in this build", PiperLocal.libraryPresent())
        assumeTrue("the native engine is arm64-only; this device has no arm64 support", Build.SUPPORTED_ABIS.any { it == "arm64-v8a" })
        PiperLocal.ensureBundled(ctx)
        assumeTrue("no bundled Piper model (run with bundle_piper_model=true)", PiperLocal.current(ctx) != null)

        val out = File(ctx.cacheDir, "instrumented_piper.wav")
        out.delete()
        val err = PiperLocal.synth(ctx, "سلام، این یک آزمایش است.", 1f, out)
        assertNull(err, err)
        assertTrue("the WAV file is missing or empty", out.isFile && out.length() > 4000)
    }

    @Test
    fun fullSelfTestReportsNoFailure() {
        assumeTrue("sherpa-onnx is not in this build", PiperLocal.libraryPresent())
        assumeTrue("the native engine is arm64-only; this device has no arm64 support", Build.SUPPORTED_ABIS.any { it == "arm64-v8a" })
        PiperLocal.ensureBundled(ctx)
        assumeTrue("no bundled Piper model (run with bundle_piper_model=true)", PiperLocal.installed(ctx).isNotEmpty())

        val report = PiperLocal.selfTest(ctx)
        android.util.Log.i("PiperSelfTest", report)
        // جملهٔ اصلی هر صدا باید سالم باشد (آوانگاری لاتین راه جایگزین دارد و اینجا حساب نمی‌شود)
        val mainLines = report.lines().filter { it.startsWith("جملهٔ") || it.startsWith("Persian sentence") || it.startsWith("Test sentence") || it.startsWith("جملهٔ آزمایشی") }
        assertTrue("no main test line found in the report:\n$report", mainLines.isNotEmpty())
        assertTrue("a main test sentence failed:\n$report", mainLines.none { it.contains("❌") })
    }
}
