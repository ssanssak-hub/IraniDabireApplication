package com.example.persianfontkeyboard.print

import android.content.Intent
import android.net.Uri

/** پاک‌سازی Intent برنامه‌های دیگر پیش از رسیدن به صفحهٔ چاپ. */
object ExternalPrintIntent {
    /**
     * فقط content:// برنامه‌های دیگر. file:// یا FileProvider خودمان می‌تواند به فایل‌های خصوصی برنامه برسد،
     * چون خواندن با دسترسی خود برنامه انجام می‌شود.
     */
    fun isAllowed(scheme: String?, authority: String?, pkg: String): Boolean {
        if (scheme != "content" || authority.isNullOrEmpty()) return false
        val host = authority.substringAfterLast('@') // content://0@authority
        return host != pkg && !host.startsWith("$pkg.")
    }

    @Suppress("DEPRECATION")
    fun clean(src: Intent, pkg: String): Intent {
        fun ok(u: Uri?) = u?.takeIf { isAllowed(it.scheme, it.authority, pkg) }
        val out = Intent(src.action)
        out.setDataAndType(ok(src.data), src.type)
        ok(try { src.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) } catch (_: Exception) { null })
            ?.let { out.putExtra(Intent.EXTRA_STREAM, it) }
        src.getStringExtra(Intent.EXTRA_TEXT)?.let { out.putExtra(Intent.EXTRA_TEXT, it) }
        return out
    }
}
