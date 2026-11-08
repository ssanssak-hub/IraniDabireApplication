package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Typeface
import com.example.persianfontkeyboard.FontManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** تعریف یک فیلد سفارشی دیکشنری: نام + نوع (text / number / list). */
data class CustomField(val name: String, val type: String = "text")

object CustomFieldsJson {
    private val gson = Gson()
    private val listType = object : TypeToken<List<CustomField>>() {}.type
    private val mapType = object : TypeToken<Map<String, String>>() {}.type

    val TYPES = listOf("text" to "متن", "number" to "عدد", "list" to "آرایه (با ویرگول)")
    val PRESETS = listOf(
        CustomField("ریشهٔ واژه", "text"),
        CustomField("مترادف", "list"),
        CustomField("متضاد", "list"),
        CustomField("مثال در جمله", "list")
    )

    fun typeTitle(t: String) = TYPES.firstOrNull { it.first == t }?.second ?: "متن"

    fun parseFields(s: String?): List<CustomField> {
        if (s.isNullOrBlank()) return emptyList()
        return try {
            (gson.fromJson<List<CustomField?>>(s, listType) ?: emptyList())
                .filterNotNull()
                .filter { !it.name.isNullOrBlank() }
                .map { CustomField(it.name.trim(), it.type ?: "text") }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun fieldsToJson(l: List<CustomField>): String = gson.toJson(l)

    fun parseValues(s: String?): Map<String, String> {
        if (s.isNullOrBlank()) return emptyMap()
        return try {
            gson.fromJson<Map<String, String>>(s, mapType) ?: emptyMap()
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun valuesToJson(m: Map<String, String>): String {
        val clean = m.filterValues { it.isNotBlank() }
        return if (clean.isEmpty()) "" else gson.toJson(clean)
    }
}

fun WordEntity.customValues(): Map<String, String> = CustomFieldsJson.parseValues(custom)

/** فونت‌های دانلودشدهٔ زبان‌ها (fontUrl در مجموعهٔ languages). */
object LanguageFonts {
    private val cache = HashMap<String, Typeface>()
    private const val MAX_BYTES = 15L * 1024 * 1024

    private fun dir(c: Context) = File(c.filesDir, "lang_fonts").apply { mkdirs() }
    private fun file(c: Context, id: String) = File(dir(c), "$id.font")

    fun isDownloaded(c: Context, id: String) = file(c, id).exists()

    fun downloaded(c: Context): List<String> =
        dir(c).listFiles()?.filter { it.name.endsWith(".font") }?.map { it.nameWithoutExtension } ?: emptyList()

    fun typeface(c: Context, id: String?): Typeface? {
        if (id.isNullOrBlank()) return null
        cache[id]?.let { return it }
        val f = file(c, id)
        if (!f.exists()) return null
        return try {
            Typeface.createFromFile(f).also { cache[id] = it }
        } catch (e: Exception) {
            null
        }
    }

    fun delete(c: Context, id: String) {
        file(c, id).delete()
        cache.remove(id)
    }

    suspend fun download(c: Context, id: String, url: String, onProgress: (Long, Long) -> Unit) =
        withContext(Dispatchers.IO) {
            if (!url.startsWith("https://")) throw IOException("فقط نشانی امن (https) پذیرفته می‌شود.")
            val tmp = File(dir(c), "$id.tmp")
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.instanceFollowRedirects = true
            try {
                if (conn.responseCode != 200) throw IOException("پاسخ سرور: ${conn.responseCode}")
                val total = conn.contentLengthLong
                if (total > MAX_BYTES) throw IOException("حجم فونت بیش از حد مجاز است.")
                conn.inputStream.use { input ->
                    java.io.FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(32 * 1024)
                        var sum = 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            sum += n
                            if (sum > MAX_BYTES) throw IOException("حجم فونت بیش از حد مجاز است.")
                            onProgress(sum, total)
                        }
                    }
                }
                // اعتبارسنجی: باید فونت معتبر باشد
                try {
                    Typeface.createFromFile(tmp)
                } catch (e: Exception) {
                    throw IOException("فایل دانلودشده فونت معتبر نیست.")
                }
                val dst = file(c, id)
                if (dst.exists()) dst.delete()
                if (!tmp.renameTo(dst)) throw IOException("ذخیرهٔ فونت ناموفق بود.")
                cache.remove(id)
            } finally {
                conn.disconnect()
                if (tmp.exists()) tmp.delete()
            }
        }
}

/** انتخاب فونت نمایش واژه: فونت دیکشنری ← فونت زبان (اگر دانلود شده) ← فونت پایهٔ برنامه. */
object FontResolver {
    private val cache = HashMap<String, Typeface>()

    /** (کلید، عنوان) گزینه‌های «فونت پیش‌فرض دیکشنری». */
    fun options(c: Context): List<Pair<String, String>> {
        val list = ArrayList<Pair<String, String>>()
        list.add("" to "فونت پیش‌فرض برنامه")
        list.add("system" to "فونت سیستم")
        for (f in try { FontManager.listBundledFonts(c) } catch (e: Exception) { emptyList() }) {
            list.add("asset:$f" to "فونت: ${FontManager.displayName(f)}")
        }
        for (id in LanguageFonts.downloaded(c)) {
            list.add("lang:$id" to "فونت زبان: ${LanguageCatalog.byId(id)?.fa ?: id}")
        }
        return list
    }

    fun byKey(c: Context, key: String?): Typeface? {
        if (key.isNullOrBlank()) return null
        return when {
            key == "system" -> Typeface.DEFAULT
            key.startsWith("asset:") -> cache[key] ?: try {
                (FontManager.createTypefaceOrNull(c, key.removePrefix("asset:")) ?: throw IllegalStateException("font")).also { cache[key] = it }
            } catch (e: Exception) {
                null
            }
            key.startsWith("lang:") -> LanguageFonts.typeface(c, key.removePrefix("lang:"))
            else -> null
        }
    }

    fun forWord(c: Context, w: WordEntity, dictFont: String?, base: Typeface): Typeface =
        byKey(c, dictFont) ?: LanguageFonts.typeface(c, w.language) ?: base
}
