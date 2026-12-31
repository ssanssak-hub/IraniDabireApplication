package com.example.persianfontkeyboard.print

import org.junit.Assert.assertEquals
import org.junit.Test

class SvgImportTest {
    @Test(timeout = 5000)
    fun junkInPathDoesNotHang() {
        val r = LSvg.parse("""<svg><path d="M0 0 L10 10 #"/></svg>""")
        assertEquals(1, r.paths.size)
    }

    @Test
    fun viewBoxKeepsAspectRatio() {
        val r = LSvg.parse("""<svg width="200mm" height="100mm" viewBox="0 0 10 10"><line x1="0" y1="0" x2="10" y2="10"/></svg>""")
        val p = r.paths[0]
        assertEquals(50f, p.x(0), 0.01f)
        assertEquals(150f, p.x(1), 0.01f)
        assertEquals(100f, p.y(1), 0.01f)
    }
}
