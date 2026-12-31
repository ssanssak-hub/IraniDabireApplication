package com.example.persianfontkeyboard.print

import org.junit.Assert.assertEquals
import org.junit.Test

class MeshCavityTest {
    private fun cube(lo: Float, hi: Float, inward: Boolean): FloatArray {
        val f = "023 031 457 476 015 054 267 273 046 062 137 175".split(' ')
        val out = ArrayList<Float>()
        for (tri in f) {
            val ids = tri.map { it - '0' }
            for (i in if (inward) ids.reversed() else ids) {
                for (bit in 0 until 3) out.add(if ((i shr bit) and 1 == 1) hi else lo)
            }
        }
        return out.toFloatArray()
    }

    @Test
    fun repairKeepsCavity() {
        val m = Mesh(cube(0f, 10f, false) + cube(2f, 8f, true), "hollow")
        assertEquals(1000.0 - 216.0, MeshRepair.repair(m, false).after.volume, 0.01)
    }
}
