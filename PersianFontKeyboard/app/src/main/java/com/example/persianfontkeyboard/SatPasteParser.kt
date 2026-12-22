package com.example.persianfontkeyboard

/**
 * خواندن «هر متنی که کاربر می‌چسباند» و درآوردن کانال و پلی‌لیست از آن (بدون وابستگی به اندروید؛ با SatPasteParserTest آزموده می‌شود).
 *
 * متن چسبانده‌شده اغلب خراب است: همهٔ #EXTINFها در یک خط، نام چسبیده به آدرس
 * («Frenchlover TVhttp://…»)، آدرس چسبیده به نام کانال بعدی («…index.m3u8Adult tvhttp://…») یا نامی بی‌نشان #EXTINF.
 * این‌جا آدرس‌ها پیدا می‌شوند و نام هر کانال از متنِ پیش از آدرسش (پس از آخرین #EXTINF) برداشته می‌شود.
 * آدرسی که فایل پلی‌لیست باشد (.m3u یا get.php)، کانال حساب نمی‌شود و جداگانه برمی‌گردد.
 */
object SatPasteParser {

    class Entry(val name: String, val url: String)

    class Result(val channels: List<Entry>, val playlists: List<String>) {
        val isEmpty: Boolean get() = channels.isEmpty() && playlists.isEmpty()
    }

    private val URL = Regex("""(?i)(?:https?|udp)://[^\s<>"'#]+""")

    /** پایان آدرسی که نام کانال بعدی به آن چسبیده: «….m3u8Adult» ← «….m3u8». رقم ۸ بعد از m3u جزو پسوند است. */
    private val GLUED_AFTER_EXT = Regex("""(?i)\.(?:m3u8|m3u|mpd)(?=[A-Za-z\u0400-\u04FF\u0600-\u06FF])""")
    private val NEXT_SCHEME = Regex("""(?i)(?:https?|udp)://""")
    private val EXTINF_HEAD = Regex("""(?i)^\s*#EXTINF:\s*-?\d+(?:\.\d+)?""")
    private val ATTRS = Regex("""^(?:\s+[\w:.\-]+="[^"]*")+""")

    fun parse(text: String): Result {
        val src = text.replace('\r', '\n')
        val chans = LinkedHashMap<String, Entry>()
        val lists = LinkedHashSet<String>()
        var prevEnd = 0
        var searchFrom = 0
        while (searchFrom < src.length) {
            val m = URL.find(src, searchFrom) ?: break
            var url = m.value
            // دو آدرس بدون فاصله پشت هم: «…m3u8http://…»
            NEXT_SCHEME.find(url, 1)?.let { url = url.substring(0, it.range.first) }
            GLUED_AFTER_EXT.find(url)?.let { url = url.substring(0, it.range.last + 1) }
            val start = m.range.first
            val end = start + url.length
            val name = nameFrom(src.substring(prevEnd.coerceAtMost(start), start))
            if (isPlaylist(url)) {
                lists.add(url)
            } else if (!chans.containsKey(url)) {
                chans[url] = Entry(name.ifBlank { fallbackName(url) }, url)
            }
            prevEnd = end
            searchFrom = end
        }
        return Result(chans.values.toList(), lists.toList())
    }

    fun isPlaylist(url: String): Boolean {
        val u = url.lowercase()
        val path = u.substringBefore('?')
        return (path.endsWith(".m3u")) || u.contains("get.php") || path.endsWith(".txt")
    }

    /** نام کانال از متن میان آدرس قبلی و این آدرس. */
    private fun nameFrom(gap: String): String {
        var s = gap
        val i = s.lastIndexOf("#EXTINF", ignoreCase = true)
        if (i >= 0) {
            s = s.substring(i)
            s = EXTINF_HEAD.replace(s, "")
            s = ATTRS.replace(s, "")
        } else {
            // متن بی‌#EXTINF: آخرین خط غیرخالی که فرمان (#…) نباشد
            s = s.lines().map { it.trim() }.lastOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: ""
        }
        // خط‌های فرمان باقی‌مانده (#EXTGRP، #EXTM3U، …)
        s = s.lines().map { it.trim() }.lastOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: ""
        s = s.replace(Regex("(?i)#EXTM3U"), "")
        return s.trimStart(',', '.', ' ', '\t', '-', ':').trim().replace(Regex("\\s+"), " ").take(80)
    }

    private fun fallbackName(url: String): String {
        val host = url.substringAfter("://").substringBefore('/').substringBefore(':')
        val last = url.substringAfter("://").substringBefore('?').trimEnd('/').substringAfterLast('/')
        return if (last.isBlank() || last == host) host else "$host/$last"
    }

    /** فایل M3U تمیز با یک گروه ثابت (برای ذخیره و خواندن دوبارهٔ برنامه). */
    fun toM3u(channels: Collection<Entry>, group: String): String {
        val sb = StringBuilder("#EXTM3U\n")
        for (e in channels) {
            val n = e.name.replace('\n', ' ').replace('\r', ' ').replace('"', '\'').trim()
            sb.append("#EXTINF:-1 group-title=\"").append(group).append("\",").append(n).append('\n').append(e.url).append('\n')
        }
        return sb.toString()
    }

    /** ورودی‌های تازه را به متن M3U موجود اضافه می‌کند (بدون تکرار آدرس). */
    fun merge(existing: String, fresh: Collection<Entry>, group: String): String {
        val all = LinkedHashMap<String, Entry>()
        for (e in parse(existing).channels) all[e.url] = e
        for (e in fresh) all.putIfAbsent(e.url, e)
        return toM3u(all.values, group)
    }
}
