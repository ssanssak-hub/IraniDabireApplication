package com.example.persianfontkeyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class TvrPlusTest {
    @Test
    fun everyMenuItemIsInExactlyOneGroup() {
        assertEquals((0..30).toList(), TvrPlus.menuGroups.flatMap { it.toList() }.sorted())
    }
}
