package com.example.persianfontkeyboard.translate

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveEdgeOffsetTest {
    @Test fun offsetIsWindowMinusPosition() {
        assertEquals(12_000L, LiveEdgeOffsetMath.fromWindow(30_000L, 18_000L))
    }

    @Test fun positionPastWindowClampsToZero() {
        assertEquals(0L, LiveEdgeOffsetMath.fromWindow(30_000L, 31_000L))
    }

    @Test fun unknownWindowIsUnset() {
        assertEquals(LiveEdgeOffsetMath.UNSET, LiveEdgeOffsetMath.fromWindow(0L, 0L))
        assertEquals(LiveEdgeOffsetMath.UNSET, LiveEdgeOffsetMath.fromWindow(-5L, 10L))
    }
}
