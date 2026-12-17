package com.example.persianfontkeyboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Locale

/** Opens a stream in another installed player (VLC, MX Player, ...) as a last resort. */
object SatExternalPlayer {
    /** True if an app was launched (or the chooser opened). */
    fun open(ctx: Context, url: String, title: String, headers: Map<String, String>): Boolean {
        val path = url.lowercase(Locale.ROOT).substringBefore('?')
        val mime = when {
            path.endsWith(".m3u8") -> "application/x-mpegURL"
            path.endsWith(".mpd") -> "application/dash+xml"
            else -> "video/*"
        }
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), mime)
        i.putExtra("title", title)
        // MX Player understands a flat [name, value, name, value, ...] array
        val h = ArrayList<String>()
        for ((k, v) in headers) {
            val value = v.replace("\r", "").replace("\n", "").trim()
            if (k.isBlank() || value.isEmpty()) continue
            h.add(k.trim())
            h.add(value)
        }
        if (h.isNotEmpty()) i.putExtra("headers", h.toTypedArray())
        return try {
            ctx.startActivity(Intent.createChooser(i, title))
            true
        } catch (_: Throwable) {
            false
        }
    }
}
