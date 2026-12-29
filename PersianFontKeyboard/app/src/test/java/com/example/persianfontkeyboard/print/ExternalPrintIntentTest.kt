package com.example.persianfontkeyboard.print

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalPrintIntentTest {
    private val pkg = "irani.script.keyboards"
    private fun ok(scheme: String?, authority: String?) = ExternalPrintIntent.isAllowed(scheme, authority, pkg)

    @Test fun otherAppsContentIsAllowed() {
        assertTrue(ok("content", "com.android.providers.downloads.documents"))
        assertTrue(ok("content", "media"))
    }

    @Test fun privateFilesAreRefused() {
        assertFalse(ok("file", ""))
        assertFalse(ok(null, null))
        assertFalse(ok("content", "$pkg.fileprovider"))
        assertFalse(ok("content", "0@$pkg.fileprovider"))
    }
}
