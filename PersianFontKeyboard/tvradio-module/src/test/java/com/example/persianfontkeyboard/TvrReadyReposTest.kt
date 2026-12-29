package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvrReadyReposTest {
    @Test
    fun allAreUniqueSingleFiles() {
        val specs = TvrReadyRepos.all.map { TvrRepoSpecLogic.parse(it.url) }
        assertTrue(specs.all { it != null && it.isFile })
        assertEquals(specs.size, specs.map { it!!.key }.toSet().size)
    }
}
