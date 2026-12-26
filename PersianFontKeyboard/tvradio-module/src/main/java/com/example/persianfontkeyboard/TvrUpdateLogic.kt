package com.example.persianfontkeyboard

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

/**
 * منطق خالصِ «به‌روزرسانی خودکار، حذف لینک مرده، مخزن دلخواه و گزارش» برای «پخش زنده شبکه‌های تلویزیونی و رادیویی».
 * (بدون وابستگی به اندروید؛ با TvrUpdateLogicTest آزموده می‌شود.)
 */

// ====================================================================== لینک مرده

object TvrDeadLogic {
    // همان مقدارهای TvrHealth.OK / UNKNOWN / DEAD (جدا نوشته شده تا این فایل به اندروید وابسته نباشد)
    const val OK = 1
    const val UNKNOWN = 0
    const val DEAD = -1

    /** «چند بار پشت‌سرهم مرده» پیش‌فرض. */
    const val DEFAULT_THRESHOLD = 3

    /** دو شکست که کمتر از این فاصله از هم باشند یک شکست حساب می‌شوند (چند بار تلاش در یک نشست = یک بار). */
    const val MIN_GAP_MS = 4L * 3600_000L

    /** مدت کنار گذاشتن لینک؛ بعد از آن یک شانس دوباره می‌گیرد (اگر باز مرده بود، دوباره کنار می‌رود). */
    const val QUARANTINE_MS = 7L * 24 * 3600_000L

    private const val MAX_STREAK = 50

    /**
     * شمارندهٔ «شکست پشت‌سرهم» بعد از یک سنجش تازه: جفت (شمارنده، زمان آخرین شکستِ شمرده‌شده).
     *  • سالم ← صفر؛ نامشخص ← بدون تغییر؛
     *  • مرده ← یکی بالا می‌رود، مگر اینکه شکست قبلی کمتر از [minGapMs] پیش شمرده شده باشد یا [count] نادرست باشد.
     */
    fun next(oldStatus: Int, oldStreak: Int, oldAt: Long, newStatus: Int, now: Long, count: Boolean = true, minGapMs: Long = MIN_GAP_MS): Pair<Int, Long> {
        if (newStatus == OK) return 0 to 0L
        if (newStatus != DEAD) return oldStreak to oldAt
        if (oldStatus == OK) return (if (count) 1 else 0) to (if (count) now else 0L)
        if (!count) return oldStreak to oldAt
        if (oldStreak > 0 && now - oldAt in 0 until minGapMs) return oldStreak to oldAt
        return (oldStreak + 1).coerceAtMost(MAX_STREAK) to now
    }

    /** آیا لینک الان «کنار گذاشته» است؟ */
    fun isQuarantined(streak: Int, at: Long, now: Long, threshold: Int): Boolean =
        threshold > 0 && streak >= threshold && now - at in 0 until QUARANTINE_MS

    /**
     * اگر تقریباً همهٔ لینک‌های یک سنجش دسته‌جمعی مرده درآمدند، مشکل از اینترنت (یا VPN) خودِ کاربر است نه لینک‌ها؛
     * نتیجهٔ «مرده» نباید ثبت شود تا لینک‌ها بی‌دلیل کنار گذاشته نشوند.
     */
    fun networkSuspect(ok: Int, dead: Int): Boolean {
        val total = ok + dead
        if (total >= 12 && ok == 0) return true
        return total >= 40 && dead * 100 >= total * 95
    }

    /**
     * کدام لینک‌ها به‌خاطر «مرده بودن» کنار گذاشته شوند؟ ورودی: برای هر لینک (به ترتیب) کلید کانال، وضعیت و کنارگذاشته‌بودن.
     * فقط وقتی لینکی کنار گذاشته می‌شود که همان کانال لینک دیگری با وضعیت غیرمرده داشته باشد (جایگزین)؛
     * وگرنه کانال بی‌لینک می‌شد. خروجی: اندیس لینک‌هایی که باید حذف شوند.
     */
    fun dropIndexes(keys: List<String>, statuses: List<Int>, quarantined: List<Boolean>): List<Int> {
        val alive = HashSet<String>()
        for (i in keys.indices) if (statuses[i] != DEAD && !quarantined[i]) alive.add(keys[i])
        val out = ArrayList<Int>()
        for (i in keys.indices) if (quarantined[i] && keys[i] in alive) out.add(i)
        return out
    }
}

// ====================================================================== گزارش

class TvrSourceStat(val title: String, val links: Int, val error: String?, val fromNetwork: Boolean) {
    fun toJson(): JSONObject = JSONObject().put("t", title).put("n", links).put("e", error ?: "").put("net", fromNetwork)

    companion object {
        fun fromJson(o: JSONObject) = TvrSourceStat(o.optString("t"), o.optInt("n"), o.optString("e").ifBlank { null }, o.optBoolean("net"))
    }
}

class TvrUpdateReport(
    val time: Long,
    /** به‌روزرسانی خودکار (پس‌زمینه یا هنگام ورود) بوده یا دکمهٔ دستی */
    val auto: Boolean,
    /** هیچ منبعی از اینترنت نیامد؛ فهرست ذخیره‌شده نمایش داده شد */
    val offline: Boolean,
    val sources: List<TvrSourceStat>,
    /** تعداد لینک‌های یکتای جمع‌شده از همهٔ منبع‌ها */
    val totalLinks: Int,
    val added: Int,
    val removed: Int,
    val tested: Int,
    val working: Int,
    val dead: Int,
    /** سنجش بی‌نتیجه بود چون اینترنت ناپایدار به نظر می‌رسید؛ نتیجهٔ مرده ثبت نشد */
    val suspect: Boolean,
    /** تعداد لینک‌های مرده‌ای که در این به‌روزرسانی از فهرست کنار گذاشته شد */
    val droppedLinks: Int,
    /** جمع لینک‌های کنارگذاشته‌شده (در قرنطینه) تا این لحظه */
    val quarantinedTotal: Int,
    val refreshedChannels: Int,
    val refreshedNames: List<String>
) {
    val failedSources: Int get() = sources.count { it.error != null }

    fun toJson(): JSONObject = JSONObject()
        .put("time", time).put("auto", auto).put("off", offline)
        .put("src", JSONArray().also { a -> sources.forEach { a.put(it.toJson()) } })
        .put("tot", totalLinks).put("add", added).put("rem", removed)
        .put("tst", tested).put("ok", working).put("dead", dead).put("sus", suspect)
        .put("drop", droppedLinks).put("quar", quarantinedTotal)
        .put("ref", refreshedChannels).put("names", JSONArray(refreshedNames))

    companion object {
        fun fromJson(o: JSONObject): TvrUpdateReport {
            val src = ArrayList<TvrSourceStat>()
            o.optJSONArray("src")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { src.add(TvrSourceStat.fromJson(it)) } }
            val names = ArrayList<String>()
            o.optJSONArray("names")?.let { a -> for (i in 0 until a.length()) names.add(a.optString(i)) }
            return TvrUpdateReport(
                o.optLong("time"), o.optBoolean("auto"), o.optBoolean("off"), src, o.optInt("tot"), o.optInt("add"), o.optInt("rem"),
                o.optInt("tst"), o.optInt("ok"), o.optInt("dead"), o.optBoolean("sus"), o.optInt("drop"), o.optInt("quar"),
                o.optInt("ref"), names
            )
        }

        const val MAX_HISTORY = 10

        /** گزارش تازه را سر فهرست می‌گذارد و فهرست را به [MAX_HISTORY] می‌رساند. */
        fun pushHistory(old: List<TvrUpdateReport>, r: TvrUpdateReport): List<TvrUpdateReport> = (listOf(r) + old).take(MAX_HISTORY)

        fun encodeList(l: List<TvrUpdateReport>): String = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()

        fun decodeList(text: String?): List<TvrUpdateReport> {
            if (text.isNullOrBlank()) return emptyList()
            return try {
                val a = JSONArray(text)
                (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { fromJson(it) } }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

object TvrReportLogic {

    /**
     * کانال‌هایی که «لینک سالمِ تازه» گرفتند: کانال در مجموعهٔ مسئله‌دار بود (لینک مرده یا کنارگذاشته‌شده داشت)،
     * بهترین لینکش پیش از آزمون سالم نبود و حالا سالم است. ترتیبِ [problem] حفظ می‌شود.
     */
    fun refreshed(problem: Collection<String>, preBest: Map<String, Int>, postBest: Map<String, Int>): List<String> =
        problem.filter { k -> postBest[k] == TvrDeadLogic.OK && (preBest[k] ?: TvrDeadLogic.UNKNOWN) != TvrDeadLogic.OK }

    /**
     * کانال‌هایی که باید آزموده شوند، به ترتیب اولویت و بدون تکرار: مسئله‌دارها (برای یافتن جایگزین)، علاقه‌مندی‌ها،
     * آخرین دیده‌شده‌ها، کانال‌هایی که بهترین لینکشان مرده است. سقف: [max].
     */
    fun selectKeys(problem: Collection<String>, favorites: Collection<String>, recents: Collection<String>, deadBest: Collection<String>, max: Int): List<String> {
        val out = LinkedHashSet<String>()
        for (src in listOf(problem, favorites, recents, deadBest)) {
            for (k in src) {
                if (out.size >= max) return out.toList()
                out.add(k)
            }
        }
        return out.toList()
    }

    private fun trunc(s: String, max: Int): String {
        val one = s.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        return if (one.length <= max) one else one.take(max - 1).trimEnd() + "…"
    }

    /**
     * متن پنجرهٔ گزارش. [num] ارقام را قالب می‌دهد (فارسی/لاتین)، [dateText] تاریخ‌وساعت آماده است.
     */
    fun text(r: TvrUpdateReport, en: Boolean, num: (Int) -> String, dateText: String): String {
        fun t(fa: String, e: String) = if (en) e else fa
        val sb = StringBuilder()
        sb.append("🕒 ").append(dateText)
        sb.append(" — ").append(if (r.auto) t("به‌روزرسانی خودکار", "automatic update") else t("به‌روزرسانی دستی", "manual update")).append("\n\n")
        if (r.offline) {
            sb.append("⚠ ").append(t("هیچ منبعی از اینترنت در دسترس نبود (اگر VPN دارید روشن/عوض کنید)؛ فهرست ذخیره‌شده نمایش داده شد.", "No source was reachable (try turning a VPN on or switching it); the saved list is shown.")).append("\n\n")
        }
        sb.append("📡 ").append(t("منبع‌ها (${num(r.sources.size)}):", "Sources (${num(r.sources.size)}):")).append("\n")
        if (r.sources.isEmpty()) sb.append("• ").append(t("منبع فعالی نیست", "No active source")).append("\n")
        for (s in r.sources) {
            if (s.error != null) {
                sb.append("❌ ").append(s.title).append(": ").append(t("خطا", "error")).append(" — ").append(trunc(s.error, 80)).append("\n")
            } else {
                sb.append("✅ ").append(s.title).append(": ").append(t("${num(s.links)} لینک", "${num(s.links)} links")).append("\n")
            }
        }
        sb.append("\n🔗 ").append(t("جمعاً ${num(r.totalLinks)} لینک یکتا", "${num(r.totalLinks)} unique links in total"))
        sb.append(t(" — ${num(r.added)} تازه، ${num(r.removed)} دیگر در منبع‌ها نیست", " — ${num(r.added)} new, ${num(r.removed)} no longer in the sources")).append("\n")
        if (r.tested > 0 || r.suspect) {
            sb.append("🩺 ").append(t("${num(r.tested)} لینک آزموده شد: ${num(r.working)} سالم، ${num(r.dead)} مرده", "${num(r.tested)} links tested: ${num(r.working)} working, ${num(r.dead)} dead")).append("\n")
        }
        if (r.suspect) {
            sb.append("⚠ ").append(t("تقریباً همهٔ لینک‌ها جواب ندادند؛ احتمالاً اینترنت یا VPN مشکل دارد، پس نتیجه ثبت نشد و لینکی کنار گذاشته نشد.", "Almost no link answered; your connection or VPN is probably at fault, so nothing was recorded and no link was set aside.")).append("\n")
        }
        if (r.droppedLinks > 0) {
            sb.append("🗑 ").append(t("${num(r.droppedLinks)} لینک مرده کنار گذاشته شد و لینک سالم جایش را گرفت", "${num(r.droppedLinks)} dead links were set aside and healthy ones took their place")).append("\n")
        }
        if (r.quarantinedTotal > 0) {
            sb.append("📦 ").append(t("کنارگذاشته‌شده‌ها تا الان: ${num(r.quarantinedTotal)} لینک (بعد از ۷ روز دوباره آزموده می‌شوند)", "Set aside so far: ${num(r.quarantinedTotal)} links (retested after 7 days)")).append("\n")
        }
        sb.append("✨ ").append(t("${num(r.refreshedChannels)} کانال لینک سالم تازه گرفت", "${num(r.refreshedChannels)} channels got a fresh healthy link"))
        if (r.refreshedNames.isNotEmpty()) {
            val shown = r.refreshedNames.take(12)
            sb.append(":\n").append(shown.joinToString("، ")).append(if (r.refreshedChannels > shown.size) " …" else "")
        }
        return sb.toString()
    }
}

// ====================================================================== مخزن دلخواه

/**
 * آدرس تحلیل‌شدهٔ یک مخزن گیت‌هاب یا هاگینگ‌فیس.
 * [kind]: github | models | datasets | spaces. [ref]: شاخه (خالی = پیش‌فرض). [path]: پوشه یا فایل داخل مخزن (خالی = کل مخزن).
 */
data class TvrRepoSpec(
    val kind: String,
    val owner: String,
    val name: String,
    val ref: String = "",
    val path: String = "",
    val isFile: Boolean = false
) {
    val isGithub: Boolean get() = kind == "github"
    val id: String get() = "$owner/$name"

    /** کلید یکتا برای جلوگیری از افزودن دوبارهٔ یک مخزن. */
    val key: String get() = listOf(kind, id.lowercase(Locale.ROOT), ref, path).joinToString("|")

    fun defaultTitle(): String {
        val base = (if (isGithub) "GitHub " else "Hugging Face ") + id
        return if (path.isNotBlank()) "$base/$path" else base
    }
}

object TvrRepoSpecLogic {
    const val MAX_FILES = 20
    const val MAX_FILE_BYTES = 12L * 1024 * 1024

    private val NAME = Regex("^[A-Za-z0-9._-]{1,100}$")
    private val REF = Regex("^[A-Za-z0-9._-]{1,100}$")
    private val ADULT = listOf("nsfw", "adult", "xxx", "porn", "sex")

    fun isPlaylistPath(path: String): Boolean {
        val l = path.lowercase(Locale.ROOT)
        return l.endsWith(".m3u") || l.endsWith(".m3u8")
    }

    private fun cleanName(s: String): String = s.removeSuffix(".git")

    private fun validSegments(path: List<String>): Boolean = path.none { it == ".." || it == "." || it.contains('\\') }

    /**
     * آدرس مخزن را می‌خواند. نمونه‌های پذیرفته‌شده:
     *  github.com/owner/repo، …/tree/شاخه[/پوشه]، …/blob/شاخه/فایل.m3u، raw.githubusercontent.com/owner/repo/شاخه/فایل،
     *  «owner/repo» (گیت‌هاب)، huggingface.co/[datasets|spaces/]owner/name[/tree|blob|resolve/شاخه/مسیر].
     * شاخه‌ای که در نامش «/» دارد پشتیبانی نمی‌شود (از مسیر نمی‌شود تشخیصش داد). نامعتبر ← null.
     */
    fun parse(input: String): TvrRepoSpec? {
        var s = input.trim().trim('"', '\'', '<', '>').trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        // «owner/repo» خالی ← گیت‌هاب
        if (Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$").matches(s) && !s.contains(".com") && !s.contains(".co/")) {
            val o = s.substringBefore('/')
            val n = cleanName(s.substringAfter('/'))
            return if (NAME.matches(o) && NAME.matches(n)) TvrRepoSpec("github", o, n) else null
        }
        if (!s.contains("://")) s = "https://$s"
        val uri = try { URI(s) } catch (_: Exception) { return null }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return null
        val segs = (uri.path ?: "").split('/').filter { it.isNotEmpty() }
        if (!validSegments(segs)) return null
        return when (host) {
            "github.com" -> parseGithub(segs)
            "raw.githubusercontent.com" -> parseRaw(segs)
            "huggingface.co", "hf.co" -> parseHf(segs)
            else -> null
        }
    }

    private fun parseGithub(segs: List<String>): TvrRepoSpec? {
        if (segs.size < 2) return null
        val owner = segs[0]
        val name = cleanName(segs[1])
        if (!NAME.matches(owner) || !NAME.matches(name)) return null
        // آدرس‌هایی مثل …/issues یا …/tree بدون شاخه: کل مخزن
        if (segs.size < 4 || (segs[2] != "tree" && segs[2] != "blob")) return TvrRepoSpec("github", owner, name)
        val mode = segs[2]
        val ref = segs[3]
        if (!REF.matches(ref)) return null
        val path = segs.drop(4).joinToString("/")
        return TvrRepoSpec("github", owner, name, ref, path, mode == "blob" || (path.isNotEmpty() && isPlaylistPath(path)))
    }

    private fun parseRaw(segs: List<String>): TvrRepoSpec? {
        if (segs.size < 4) return null
        val owner = segs[0]
        val name = cleanName(segs[1])
        val ref = segs[2]
        if (!NAME.matches(owner) || !NAME.matches(name) || !REF.matches(ref)) return null
        val path = segs.drop(3).joinToString("/")
        return TvrRepoSpec("github", owner, name, ref, path, true)
    }

    private fun parseHf(segsIn: List<String>): TvrRepoSpec? {
        var segs = segsIn
        var kind = "models"
        if (segs.isNotEmpty() && (segs[0] == "datasets" || segs[0] == "spaces")) {
            kind = segs[0]
            segs = segs.drop(1)
        }
        if (segs.size < 2) return null
        val owner = segs[0]
        val name = segs[1]
        if (!NAME.matches(owner) || !NAME.matches(name)) return null
        if (segs.size == 2) return TvrRepoSpec(kind, owner, name)
        val mode = segs[2]
        if ((mode != "tree" && mode != "blob" && mode != "resolve") || segs.size < 4) return null
        val ref = segs[3]
        if (!REF.matches(ref)) return null
        val path = segs.drop(4).joinToString("/")
        return TvrRepoSpec(kind, owner, name, ref, path, mode != "tree" || (path.isNotEmpty() && isPlaylistPath(path)))
    }

    private fun tokens(path: String): List<String> = path.lowercase(Locale.ROOT).split('/', '.', '_', '-', ' ')

    /**
     * فایل‌های پلی‌لیست این مخزن (از فهرست «مسیر، اندازه»): فقط M3U/M3U8، داخل [prefix]، کوچک‌تر از ۱۲ مگابایت،
     * بدون نام بزرگسالان (مگر [allowAdult]). مرتب: مسیر کم‌عمق‌تر اول؛ حداکثر [max].
     */
    fun pickAll(files: List<Pair<String, Long>>, prefix: String, max: Int = MAX_FILES, allowAdult: Boolean = false): List<Pair<String, Long>> {
        val p = prefix.trim('/')
        return files.filter { (path, size) ->
            isPlaylistPath(path) &&
                (p.isEmpty() || path == p || path.startsWith("$p/")) &&
                size in 0..MAX_FILE_BYTES &&
                (allowAdult || ADULT.none { it in tokens(path) })
        }.sortedWith(compareBy<Pair<String, Long>>({ it.first.count { c -> c == '/' } }, { it.first })).take(max)
    }

    private fun enc(path: String): String =
        path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    /** آدرس دانلود یک فایل گیت‌هاب (اصلی و آینه). */
    fun githubUrls(owner: String, repo: String, ref: String, path: String): List<String> {
        val p = enc(path)
        return listOf(
            "https://raw.githubusercontent.com/$owner/$repo/$ref/$p",
            "https://cdn.jsdelivr.net/gh/$owner/$repo@$ref/$p"
        )
    }

    /** آدرس دانلود یک فایل هاگینگ‌فیس در شاخهٔ [ref]. kind: models | datasets | spaces */
    fun hfUrl(kind: String, id: String, ref: String, path: String): String {
        val p = enc(path)
        val r = ref.ifBlank { "main" }
        return when (kind) {
            "datasets" -> "https://huggingface.co/datasets/$id/resolve/$r/$p"
            "spaces" -> "https://huggingface.co/spaces/$id/resolve/$r/$p"
            else -> "https://huggingface.co/$id/resolve/$r/$p"
        }
    }

    fun hfTreeApi(kind: String, id: String, ref: String): String =
        "https://huggingface.co/api/$kind/$id/tree/${ref.ifBlank { "main" }}?recursive=true"
}

/** یک مخزن دلخواه ذخیره‌شده: [id] برای جداسازی کش و گزارش. */
class TvrCustomRepo(
    val id: String,
    val spec: TvrRepoSpec,
    val title: String,
    val enabled: Boolean = true,
    val addedAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("on", enabled).put("at", addedAt)
        .put("kind", spec.kind).put("owner", spec.owner).put("name", spec.name)
        .put("ref", spec.ref).put("path", spec.path).put("file", spec.isFile)

    companion object {
        fun fromJson(o: JSONObject): TvrCustomRepo? {
            val id = o.optString("id")
            val owner = o.optString("owner")
            val name = o.optString("name")
            if (id.isBlank() || owner.isBlank() || name.isBlank()) return null
            val spec = TvrRepoSpec(o.optString("kind", "github"), owner, name, o.optString("ref"), o.optString("path"), o.optBoolean("file"))
            return TvrCustomRepo(id, spec, o.optString("title").ifBlank { spec.defaultTitle() }, o.optBoolean("on", true), o.optLong("at"))
        }

        fun encodeList(l: List<TvrCustomRepo>): String = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()

        fun decodeList(text: String?): List<TvrCustomRepo> {
            if (text.isNullOrBlank()) return emptyList()
            return try {
                val a = JSONArray(text)
                (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { fromJson(it) } }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
