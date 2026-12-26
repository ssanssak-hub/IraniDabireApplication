package com.example.persianfontkeyboard

import android.app.Activity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.persianfontkeyboard.assistant.DabirehWrite
import com.example.persianfontkeyboard.dictionary.OfflineTalarActivity
import com.example.persianfontkeyboard.dictionary.SavedMessagesActivity
import com.example.persianfontkeyboard.dictionary.TalarActivity
import com.example.persianfontkeyboard.dictionary.vr.VrHallActivity
import com.example.persianfontkeyboard.wordgame.learn.DabirehCore
import com.example.persianfontkeyboard.wordgame.learn.IraniLearnActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** روی خود اندروید: مبدل کار کند و صفحه‌های اصلی بدون بسته شدن برنامه باز شوند. */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @Test fun converterWorksOnAndroid() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("sIkut", DabirehCore.persianToKeys("سِکوت"))
        assertEquals("jaP mAn", DabirehCore.persianToKeys(DabirehCore.markYe("جای من")))
        assertTrue(DabirehWrite.forSpeech(ctx, "کتیبهٔ کورش بزرگ").isNotBlank())
    }

    private fun <T : Activity> open(screen: Class<T>) {
        ActivityScenario.launch(screen).use { Thread.sleep(3000) }
    }

    @Test fun scriptConverterOpens() = open(ScriptConverterActivity::class.java)
    @Test fun learnOpens() = open(IraniLearnActivity::class.java)
    @Test fun talarOpens() = open(TalarActivity::class.java)
    @Test fun offlineTalarOpens() = open(OfflineTalarActivity::class.java)
    @Test fun savedMessagesOpens() = open(SavedMessagesActivity::class.java)
    @Test fun vrHallOpens() = open(VrHallActivity::class.java)
}
