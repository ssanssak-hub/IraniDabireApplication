package com.example.persianfontkeyboard.wordgame.puzzle

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class PuzzleGroup { IRAN, WORLD, MINE }

/**
 * یک تصویر جورچین.
 * - [wikiTitle]: عنوان مقالهٔ انگلیسی ویکی‌پدیا؛ تصویر اصلی همان مقاله خودکار پیدا و بارگیری می‌شود
 *   (پایدارتر از نوشتن نشانی فایل، چون نام فایل‌ها در ویکی‌انبار گاهی عوض می‌شود).
 * - [directUrl]: اگر بخواهید نشانی مستقیم یک عکس (https) بدهید، این‌جا بنویسید؛ بر [wikiTitle] برتری دارد.
 */
data class PuzzleImage(
    val id: String,
    val titleFa: String,
    val titleEn: String,
    val group: PuzzleGroup,
    val wikiTitle: String = "",
    val directUrl: String = ""
) {
    val isCustom: Boolean get() = group == PuzzleGroup.MINE
    fun title(): String = AppLang.t(titleFa, titleEn)
}

/** فهرست آثار باستانی ایران و جهان. برای افزودن اثر تازه فقط یک خط به فهرست بیفزایید. */
object PuzzleCatalog {
    val iran: List<PuzzleImage> = listOf(
        PuzzleImage("ir_persepolis", "تخت جمشید", "Persepolis", PuzzleGroup.IRAN, "Persepolis"),
        PuzzleImage("ir_pasargadae", "پاسارگاد", "Pasargadae", PuzzleGroup.IRAN, "Pasargadae"),
        PuzzleImage("ir_cyrus", "آرامگاه کوروش بزرگ", "Tomb of Cyrus", PuzzleGroup.IRAN, "Tomb of Cyrus"),
        PuzzleImage("ir_naqsh", "نقش رستم", "Naqsh-e Rustam", PuzzleGroup.IRAN, "Naqsh-e Rustam"),
        PuzzleImage("ir_taq", "طاق بستان", "Taq-e Bostan", PuzzleGroup.IRAN, "Taq-e Bostan"),
        PuzzleImage("ir_choghazanbil", "چغازنبیل", "Chogha Zanbil", PuzzleGroup.IRAN, "Chogha Zanbil"),
        PuzzleImage("ir_bisotun", "کتیبهٔ بیستون", "Behistun Inscription", PuzzleGroup.IRAN, "Behistun Inscription"),
        PuzzleImage("ir_bam", "ارگ بم", "Arg-e Bam", PuzzleGroup.IRAN, "Arg-e Bam"),
        PuzzleImage("ir_qabus", "برج گنبد قابوس", "Gonbad-e Qabus", PuzzleGroup.IRAN, "Gonbad-e Qabus")
    )

    val world: List<PuzzleImage> = listOf(
        PuzzleImage("w_giza", "اهرام جیزه (مصر)", "Giza pyramids (Egypt)", PuzzleGroup.WORLD, "Giza pyramid complex"),
        PuzzleImage("w_abusimbel", "معبد ابوسمبل (مصر)", "Abu Simbel (Egypt)", PuzzleGroup.WORLD, "Abu Simbel temples"),
        PuzzleImage("w_ishtar", "دروازهٔ ایشتار (بابل)", "Ishtar Gate (Babylon)", PuzzleGroup.WORLD, "Ishtar Gate"),
        PuzzleImage("w_parthenon", "پارتنون (یونان)", "Parthenon (Greece)", PuzzleGroup.WORLD, "Parthenon"),
        PuzzleImage("w_colosseum", "کولوسئوم (ایتالیا)", "Colosseum (Italy)", PuzzleGroup.WORLD, "Colosseum"),
        PuzzleImage("w_petra", "پترا (اردن)", "Petra (Jordan)", PuzzleGroup.WORLD, "Petra"),
        PuzzleImage("w_hagia", "ایاصوفیه (ترکیه)", "Hagia Sophia (Türkiye)", PuzzleGroup.WORLD, "Hagia Sophia"),
        PuzzleImage("w_stonehenge", "استون‌هنج (انگلستان)", "Stonehenge (England)", PuzzleGroup.WORLD, "Stonehenge"),
        PuzzleImage("w_taj", "تاج‌محل (هند)", "Taj Mahal (India)", PuzzleGroup.WORLD, "Taj Mahal"),
        PuzzleImage("w_angkor", "انگکور وات (کامبوج)", "Angkor Wat (Cambodia)", PuzzleGroup.WORLD, "Angkor Wat"),
        PuzzleImage("w_wall", "دیوار بزرگ چین", "Great Wall of China", PuzzleGroup.WORLD, "Great Wall of China"),
        PuzzleImage("w_machu", "ماچوپیچو (پرو)", "Machu Picchu (Peru)", PuzzleGroup.WORLD, "Machu Picchu"),
        PuzzleImage("w_chichen", "چیچن ایتسا (مکزیک)", "Chichen Itza (Mexico)", PuzzleGroup.WORLD, "Chichen Itza"),
        PuzzleImage("w_moai", "موآی (جزیرهٔ ایستر)", "Moai (Easter Island)", PuzzleGroup.WORLD, "Moai")
    )

    val all: List<PuzzleImage> get() = iran + world
}

/** عکس‌های کاربر، رکوردها، تنظیمات، بازی نیمه‌کاره و شمارنده‌ها؛ همه روی همین گوشی ذخیره می‌شود. */
object PuzzleStore {
    private const val PREFS = "picture_puzzle"

    /** کمترین و بیشترین تعداد تکه در هر سطر و ستون (۲×۲ تا ۱۲×۱۲). */
    const val MIN_GRID = 2
    const val MAX_GRID = 12

    // کلیدهای تنظیمات (روشن/خاموش)
    const val F_SOUND = "f_sound"
    const val F_ANIM = "f_anim"
    const val F_HAPTIC = "f_haptic"
    const val F_NUMBERS = "f_numbers"
    const val F_THUMB = "f_thumb"

    data class Best(val moves: Int, val ms: Long)

    /** بازی نیمه‌کاره (برای ادامه‌دادن بعد از بستن پنجره). */
    class Progress(
        val imageId: String,
        val n: Int,
        val perm: IntArray,
        val moves: Int,
        val elapsedMs: Long,
        val daily: Boolean,
        val model: PuzzleModel = PuzzleModel.SQUARE
    )

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ───────── تنظیمات ─────────
    fun flag(c: Context, key: String): Boolean = p(c).getBoolean(key, key != F_NUMBERS && key != F_THUMB)
    fun setFlag(c: Context, key: String, v: Boolean) { p(c).edit().putBoolean(key, v).apply() }

    fun gridSize(c: Context): Int = p(c).getInt("grid", 3).coerceIn(MIN_GRID, MAX_GRID)
    fun setGridSize(c: Context, n: Int) { p(c).edit().putInt("grid", n.coerceIn(MIN_GRID, MAX_GRID)).apply() }

    fun model(c: Context): PuzzleModel = PuzzleModel.of(p(c).getString("model", null))
    fun setModel(c: Context, m: PuzzleModel) { p(c).edit().putString("model", m.id).apply() }

    /** رکوردهای مدل مربع همان کلید قدیمی را دارند. */
    private fun bestKey(id: String, n: Int, m: PuzzleModel) =
        if (m == PuzzleModel.SQUARE) "best_${id}_$n" else "best_${id}_${m.id}_$n"

    // ───────── عکس‌های من ─────────
    fun customDir(c: Context): File = File(c.filesDir, "puzzle_custom").apply { mkdirs() }
    fun customFile(c: Context, id: String): File = File(customDir(c), "$id.jpg")

    private fun readRaw(c: Context): MutableList<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        try {
            val a = JSONArray(p(c).getString("custom", "[]") ?: "[]")
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(o.getString("id") to o.optString("title", ""))
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun writeRaw(c: Context, list: List<Pair<String, String>>) {
        val a = JSONArray()
        for ((id, t) in list) a.put(JSONObject().put("id", id).put("title", t))
        p(c).edit().putString("custom", a.toString()).apply()
    }

    fun customList(c: Context): List<PuzzleImage> =
        readRaw(c).filter { customFile(c, it.first).exists() }
            .map { (id, t) -> PuzzleImage(id, t.ifBlank { id }, t.ifBlank { id }, PuzzleGroup.MINE) }

    fun addCustom(c: Context, title: String): PuzzleImage {
        val id = "my_" + System.currentTimeMillis()
        val raw = readRaw(c)
        raw.add(id to title)
        writeRaw(c, raw)
        return PuzzleImage(id, title, title, PuzzleGroup.MINE)
    }

    fun renameCustom(c: Context, id: String, title: String) {
        writeRaw(c, readRaw(c).map { if (it.first == id) id to title else it })
    }

    fun removeCustom(c: Context, id: String) {
        writeRaw(c, readRaw(c).filter { it.first != id })
        customFile(c, id).delete()
        if (loadProgress(c)?.imageId == id) clearProgress(c)
    }

    fun findImage(c: Context, id: String): PuzzleImage? =
        PuzzleCatalog.all.firstOrNull { it.id == id } ?: customList(c).firstOrNull { it.id == id }

    // ───────── رکوردها ─────────
    fun best(c: Context, id: String, n: Int, m: PuzzleModel = PuzzleModel.SQUARE): Best? {
        val s = p(c).getString(bestKey(id, n, m), null) ?: return null
        val a = s.split(":")
        if (a.size != 2) return null
        val m = a[0].toIntOrNull() ?: return null
        val t = a[1].toLongOrNull() ?: return null
        return Best(m, t)
    }

    /** رکورد را (کمترین حرکت، سپس کمترین زمان) ذخیره می‌کند؛ اگر رکورد تازه بود true برمی‌گرداند. */
    fun saveBest(c: Context, id: String, n: Int, moves: Int, ms: Long, m: PuzzleModel = PuzzleModel.SQUARE): Boolean {
        val old = best(c, id, n, m)
        val better = old == null || moves < old.moves || (moves == old.moves && ms < old.ms)
        if (better) p(c).edit().putString(bestKey(id, n, m), "$moves:$ms").apply()
        return better
    }

    // ───────── شمارنده‌ها (برای رتبه‌بندی) ─────────
    fun solvedCount(c: Context): Int = p(c).getInt("solved_count", 0)
    fun bestPieces(c: Context): Int = p(c).getInt("best_pieces", 0)
    fun points(c: Context): Int = p(c).getInt("points", 0)

    fun addSolve(c: Context, pieces: Int, pts: Int) {
        val sp = p(c)
        sp.edit()
            .putInt("solved_count", sp.getInt("solved_count", 0) + 1)
            .putInt("best_pieces", maxOf(sp.getInt("best_pieces", 0), pieces))
            .putInt("points", sp.getInt("points", 0) + pts)
            .apply()
    }

    // ───────── جورچین روز ─────────
    fun dailyDone(c: Context, day: Long): Boolean = p(c).getLong("daily_done", -1L) == day
    fun setDailyDone(c: Context, day: Long) { p(c).edit().putLong("daily_done", day).apply() }

    // ───────── بازی نیمه‌کاره ─────────
    fun saveProgress(c: Context, pr: Progress) {
        val s = listOf(pr.imageId, pr.n, pr.moves, pr.elapsedMs, if (pr.daily) 1 else 0, pr.perm.joinToString(","), pr.model.id).joinToString("|")
        p(c).edit().putString("progress", s).apply()
    }

    fun loadProgress(c: Context): Progress? {
        val s = p(c).getString("progress", null) ?: return null
        val a = s.split("|")
        if (a.size != 6 && a.size != 7) return null   // ۶ بخش = ذخیرهٔ پیش از «مدل پازل»
        val n = a[1].toIntOrNull() ?: return null
        val moves = a[2].toIntOrNull() ?: return null
        val ms = a[3].toLongOrNull() ?: return null
        val perm = a[5].split(",").mapNotNull { it.toIntOrNull() }.toIntArray()
        val model = PuzzleModel.of(a.getOrNull(6))
        if (n < MIN_GRID || n > MAX_GRID || !model.isValid(n, perm)) return null
        return Progress(a[0], n, perm, moves, ms, a[4] == "1", model)
    }

    fun clearProgress(c: Context) { p(c).edit().remove("progress").apply() }
}
