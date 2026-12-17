package com.example.persianfontkeyboard

import android.content.Context

/**
 * Per-link failure history. Two things are kept for each link:
 *  - a streak of consecutive failures (reset by a successful playback) that pushes bad links to the end,
 *  - lifetime counts per HTTP code (-1 = network error / timeout) for display.
 */
object SatLinkStats {
    private const val PREFS = "sat_link_stats"
    private const val WEEK_MS = 7L * 24 * 3600 * 1000
    private const val MAX_STREAK = 9

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(url: String) = SatFailLogCodec.keyOf(url)

    private fun parse(s: String?): LinkedHashMap<Int, Int> {
        val m = LinkedHashMap<Int, Int>()
        if (s.isNullOrBlank()) return m
        for (part in s.split(';')) {
            val kv = part.split('=')
            val c = kv.getOrNull(0)?.toIntOrNull() ?: continue
            val n = kv.getOrNull(1)?.toIntOrNull() ?: continue
            m[c] = n
        }
        return m
    }

    private fun format(m: Map<Int, Int>): String = m.entries.joinToString(";") { "${it.key}=${it.value}" }

    /** A failure of [url]; [code] is the HTTP status, or -1 for network errors/timeouts. */
    fun record(ctx: Context, url: String, code: Int) {
        try {
            val k = key(url)
            val p = sp(ctx)
            val hist = parse(p.getString("h.$k", null))
            hist[code] = (hist[code] ?: 0) + 1
            p.edit()
                .putInt("n.$k", (p.getInt("n.$k", 0) + 1).coerceAtMost(MAX_STREAK))
                .putLong("t.$k", System.currentTimeMillis())
                .putString("h.$k", format(hist))
                .apply()
        } catch (_: Throwable) {
        }
    }

    /** [url] played successfully: its failure streak ends (the lifetime counts stay). */
    fun ok(ctx: Context, url: String) {
        try {
            val k = key(url)
            val p = sp(ctx)
            if (p.getInt("n.$k", 0) != 0) p.edit().remove("n.$k").remove("t.$k").apply()
        } catch (_: Throwable) {
        }
    }

    /** 0..9: consecutive recent failures (older than a week count as 0). */
    fun penalty(ctx: Context, url: String): Int = try {
        val k = key(url)
        val p = sp(ctx)
        val n = p.getInt("n.$k", 0)
        if (n > 0 && System.currentTimeMillis() - p.getLong("t.$k", 0L) < WEEK_MS) n.coerceAtMost(MAX_STREAK) else 0
    } catch (_: Throwable) {
        0
    }

    /** " ⚠ 403×2 · 404×1" for link lists, or "" if the link never failed. */
    fun badge(ctx: Context, url: String): String = try {
        val hist = parse(sp(ctx).getString("h.${key(url)}", null))
        if (hist.isEmpty()) "" else
            " ⚠ " + hist.entries.joinToString(" · ") { (if (it.key < 0) "net" else it.key.toString()) + "×" + it.value }
    } catch (_: Throwable) {
        ""
    }
}

/** Link-choice preferences shared by the player and failover. */
object SatLinkPrefs {
    private const val PREFS = "sat_link_prefs"

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Prefer HLS links (live translation/dubbing only works on HLS). On by default. */
    fun hlsFirst(ctx: Context): Boolean = sp(ctx).getBoolean("hls_first", true)

    fun setHlsFirst(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean("hls_first", on).apply()
    }

    /**
     * If link [idx] isn't HLS but the channel has a healthy HLS link, returns that link's index;
     * otherwise [idx].
     */
    fun preferHls(ctx: Context, item: SatItem, idx: Int): Int {
        if (!hlsFirst(ctx)) return idx
        val vs = item.variants
        if (idx !in vs.indices || MovieFormat.isHls(vs[idx].url)) return idx
        for (i in vs.indices) {
            val u = vs[i].url
            if (!MovieFormat.isHls(u)) continue
            if (SatHealth.status(ctx, u) == SatHealth.DEAD) continue
            if (SatLinkStats.penalty(ctx, u) >= 3) continue
            return i
        }
        return idx
    }
}
