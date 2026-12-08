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
 * - [directUrl]: اگر بخواهید نشانی مستقیم یک عکس (https) بدهید، اینجا بنویسید؛ بر [wikiTitle] برتری دارد.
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

/** عکس‌های کاربر، رکوردها و اندازهٔ برگزیدهٔ جورچین؛ همه روی همین گوشی ذخیره می‌شود. */
object PuzzleStore {
    private const val PREFS = "picture_puzzle"
    const val MIN_GRID = 3
    const val MAX_GRID = 6

    data class Best(val moves: Int, val ms: Long)

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun gridSize(c: Context): Int = p(c).getInt("grid", 3).coerceIn(MIN_GRID, MAX_GRID)
    fun setGridSize(c: Context, n: Int) { p(c).edit().putInt("grid", n.coerceIn(MIN_GRID, MAX_GRID)).apply() }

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
    }

    fun best(c: Context, id: String, n: Int): Best? {
        val s = p(c).getString("best_${id}_$n", null) ?: return null
        val a = s.split(":")
        if (a.size != 2) return null
        val m = a[0].toIntOrNull() ?: return null
        val t = a[1].toLongOrNull() ?: return null
        return Best(m, t)
    }

    /** رکورد را (کمترین حرکت، سپس کمترین زمان) ذخیره می‌کند؛ اگر رکورد تازه بود true برمی‌گرداند. */
    fun saveBest(c: Context, id: String, n: Int, moves: Int, ms: Long): Boolean {
        val old = best(c, id, n)
        val better = old == null || moves < old.moves || (moves == old.moves && ms < old.ms)
        if (better) p(c).edit().putString("best_${id}_$n", "$moves:$ms").apply()
        return better
    }
}
