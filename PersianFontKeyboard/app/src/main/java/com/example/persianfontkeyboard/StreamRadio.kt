package com.example.persianfontkeyboard

import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * منطق خالص «رادیو» در تماشای آنلاین (بدون وابستگی به اندروید؛ با TvrRadioTest آزموده می‌شود).
 *
 * دو دسته داریم: «رادیو» (فقط صدا) و «رادیو تصویری» (رادیو نما؛ پخش تصویر از استودیوی رادیو).
 */
object StreamRadio {
    const val GROUP = "Radio"
    const val GROUP_VISUAL = "Visual radio"

    /** آدرس ساختگی منبعی که فهرستش از صفحه‌های «ایران‌صدا» ساخته می‌شود. */
    const val IRANSEDA_URL = "iranseda://channels"
    private const val SEDA = "https://radio.iranseda.ir"
    private const val PLAYER = "https://player.iranseda.ir/live-player/?VALID=TRUE&CH="

    private val RADIO_WORD = Regex("""\bradio|رادیو""")
    /** «Radio-Canada»، «Radio Televizija» و مانند این‌ها نام شبکهٔ تلویزیونی‌اند، نه رادیو */
    private val TV_BRAND = Regex("""radio ?(canada|televi|télévi|y televisi|e televis)""")
    private val AUDIO_EXT = listOf(".mp3", ".aac", ".ogg", ".opus", ".m4a")

    /** دستهٔ رادیوییِ کانال، یا null اگر رادیو نیست. [nameNorm] همان [StreamClassifier.norm] نام است. */
    fun category(ch: StreamChannel, nameNorm: String): StreamCategory? {
        for (part in ch.group.split(';', ',', '/', '|')) {
            when (StreamClassifier.norm(part)) {
                "visual radio", "radio visual", "رادیو تصویری", "رادیو نما" -> return StreamCategory.RADIO_VISUAL
                "radio", "radios", "radio stations", "رادیو" -> return StreamCategory.RADIO
            }
        }
        if (!RADIO_WORD.containsMatchIn(nameNorm) || TV_BRAND.containsMatchIn(nameNorm)) return null
        val path = ch.url.substringBefore('?').lowercase(Locale.ROOT).trimEnd('/', ';')
        // رادیویی که در فهرست تلویزیونی آمده و لینکش فایل صوتی نیست، پخش تصویری دارد
        return if (AUDIO_EXT.any { path.endsWith(it) }) StreamCategory.RADIO else StreamCategory.RADIO_VISUAL
    }

    /**
     * از فهرست تلوبیون (تلویزیون و رادیو با هم) فقط رادیوها را نگه می‌دارد و نام فارسی (tvg-name)
     * را جای شناسهٔ لاتین بعد از ویرگول می‌گذارد.
     */
    fun telewebionRadios(text: String): String {
        val r = StreamM3u.parse(text)
        val names = Regex("""tvg-name="([^"]*)"[^\n]*,([^,\n]*)$""", RegexOption.MULTILINE)
            .findAll(text.replace("\r", "")).associate { it.groupValues[2].trim() to it.groupValues[1].trim() }
        return playlist(r.channels.filter { it.group.equals(GROUP, true) }.map {
            Station(names[it.rawName].orEmpty().ifBlank { it.rawName }, it.url, it.logo, GROUP)
        })
    }

    data class Station(val name: String, val url: String, val logo: String, val group: String)

    fun playlist(list: List<Station>): String {
        val sb = StringBuilder("#EXTM3U\n")
        for (s in list) {
            sb.append("#EXTINF:-1 tvg-logo=\"").append(s.logo.replace("\"", "%22")).append("\" group-title=\"").append(s.group)
                .append("\",").append(s.name.replace('\n', ' ')).append('\n').append(s.url).append('\n')
        }
        return sb.toString()
    }

    // ------------------------------------------------------------------ ایران‌صدا

    class SedaEntry(val id: String, val name: String, val logo: String)

    private val SEDA_ID = Regex("""live/\?VALID=TRUE&(?:amp;)?ch=(\d+)""")
    private val SEDA_NAME = Regex("""<h4[^>]*>(.*?)</h4>""", RegexOption.DOT_MATCHES_ALL)
    private val SEDA_LOGO = Regex("""<img class="logo[^"]*" src="\.\./([^"]+)"""")
    private val OG_VIDEO = Regex("""property="og:video:url"\s+content="([^"]+)"""")
    private val TAGS = Regex("""<!--.*?-->|<[^>]+>""", RegexOption.DOT_MATCHES_ALL)

    private fun clean(s: String) = TAGS.replace(s, " ").replace("&amp;", "&").replace("&zwnj;", "\u200c")
        .replace('ي', 'ی').replace('ك', 'ک').replace(Regex("\\s+"), " ").trim()

    /** کانال‌های یک صفحهٔ «radiolist» ایران‌صدا. */
    fun parseSedaList(html: String): List<SedaEntry> =
        html.split("<article class=\"col-plus-lg-4").drop(1).mapNotNull { a ->
            val id = SEDA_ID.find(a)?.groupValues?.get(1) ?: return@mapNotNull null
            val name = SEDA_NAME.find(a)?.let { clean(it.groupValues[1]) }.orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val logo = SEDA_LOGO.find(a)?.let { "$SEDA/" + it.groupValues[1].replace("&amp;", "&") }.orEmpty()
            SedaEntry(id, name, logo)
        }

    fun parseSedaStream(html: String): String? =
        OG_VIDEO.find(html)?.groupValues?.get(1)?.replace("&amp;", "&")?.takeIf { it.startsWith("http") }

    fun sedaName(name: String, visual: Boolean): String = when {
        visual -> if (name.contains("رادیو نما") || name.contains("رادیونما")) name else "رادیو نما $name"
        name.contains("رادیو") -> name
        else -> "رادیو $name"
    }

    /**
     * پلی‌لیست رادیوهای سراسری، استانی و تصویریِ ایران‌صدا. [get] متن یک صفحه را می‌دهد (خطا = استثنا).
     * اگر هیچ لینکی پیدا نشود استثنا می‌دهد تا نسخهٔ ذخیره‌شدهٔ قبلی بماند.
     */
    fun iransedaPlaylist(get: (String) -> String): String {
        val entries = ArrayList<Pair<SedaEntry, Boolean>>()
        var first: Exception? = null
        for ((kind, visual) in listOf("radio" to false, "ostani" to false, "nama" to true)) {
            try {
                parseSedaList(get("$SEDA/radiolist/?VALID=TRUE&t=$kind")).forEach { entries.add(it to visual) }
            } catch (e: Exception) {
                if (first == null) first = e
                // اگر همان صفحهٔ اول باز نشد، سایت در دسترس نیست؛ بیهوده معطل نمی‌شویم
                if (kind == "radio") throw e
            }
        }
        val pool = Executors.newFixedThreadPool(4)
        val out = try {
            pool.invokeAll(entries.map { (en, visual) ->
                Callable {
                    val url = try { parseSedaStream(get(PLAYER + en.id)) } catch (_: Exception) { null }
                    url?.let { Station(sedaName(en.name, visual), it, en.logo, if (visual) GROUP_VISUAL else GROUP) }
                }
            }).mapNotNull { it.get() }
        } finally {
            pool.shutdown()
        }
        if (out.isEmpty()) throw first ?: IllegalStateException("no radio stream found")
        return playlist(out)
    }
}
