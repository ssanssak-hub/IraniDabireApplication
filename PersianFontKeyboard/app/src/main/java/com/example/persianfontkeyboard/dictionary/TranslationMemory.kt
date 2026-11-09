package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * حافظهٔ یادگیرندهٔ ترجمه (روی دستگاه).
 *
 *  • هر ترجمه‌ای که از دیکشنری آنلاین یا هوش مصنوعی بگیرید ذخیره می‌شود؛ دفعهٔ بعد فوری و آفلاین می‌آید.
 *  • اصلاح کاربر بالاترین اولویت را دارد و همیشه بر نتیجهٔ خودکار می‌چربد.
 *  • اصلاح‌های متنِ تشخیص‌داده‌شده (OCR) هم یاد گرفته می‌شود و دفعهٔ بعد خودکار اعمال می‌شود.
 *  • شمارندهٔ استفاده، منبعِ کارآمدتر را نشان می‌دهد.
 */
object TranslationMemory {

    class Entry(
        val key: String,
        var text: String,
        var fa: String,
        var en: String,
        var phonetic: String,
        var wordId: String,
        var origin: String,      // MEMORY | OFFLINE | ONLINE | AI | USER
        var uses: Int,
        var corrected: Boolean,
        var updatedAt: Long
    )

    private class State {
        val entries = HashMap<String, Entry>()
        val ocrFixes = HashMap<String, String>()
        val stats = HashMap<String, Int>()
    }

    private const val FILE = "translation_memory.json"
    private const val MAX_ENTRIES = 4000
    private val gson = Gson()
    private val lock = Any()
    private var state: State? = null

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, FILE)

    private fun st(ctx: Context): State {
        state?.let { return it }
        val s = State()
        try {
            val f = file(ctx)
            if (f.isFile) {
                val loaded: State? = gson.fromJson(f.readText(), object : TypeToken<State>() {}.type)
                if (loaded != null) {
                    s.entries.putAll(loaded.entries)
                    s.ocrFixes.putAll(loaded.ocrFixes)
                    s.stats.putAll(loaded.stats)
                }
            }
        } catch (_: Throwable) {
        }
        state = s
        return s
    }

    private fun persist(ctx: Context) {
        val s = state ?: return
        val json = try { gson.toJson(s) } catch (_: Throwable) { return }
        val f = file(ctx)
        Thread {
            try { f.writeText(json) } catch (_: Throwable) {}
        }.start()
    }

    fun key(scriptKey: String, text: String): String = scriptKey + "|" + TextNormalizer.normalize(text)

    fun lookup(ctx: Context, scriptKey: String, text: String): Entry? = synchronized(lock) {
        st(ctx).entries[key(scriptKey, text)]
    }

    /** ترجمهٔ خودکار را به خاطر می‌سپارد؛ اصلاح کاربر را هرگز با نتیجهٔ خودکار بازنویسی نمی‌کند. */
    fun remember(
        ctx: Context, scriptKey: String, text: String, fa: String, en: String,
        phonetic: String, wordId: String, origin: String
    ) {
        if (text.isBlank() || fa.isBlank()) return
        synchronized(lock) {
            val s = st(ctx)
            val k = key(scriptKey, text)
            val old = s.entries[k]
            if (old != null && old.corrected) return
            if (old == null) {
                s.entries[k] = Entry(k, text, fa, en, phonetic, wordId, origin, 1, false, System.currentTimeMillis())
            } else {
                old.fa = fa; old.en = en; old.phonetic = phonetic
                if (wordId.isNotBlank()) old.wordId = wordId
                old.origin = origin
                old.updatedAt = System.currentTimeMillis()
            }
            trim(s)
            persist(ctx)
        }
    }

    /** یک استفادهٔ موفق (کاربر ترجمه را پذیرفت/کپی کرد). */
    fun bump(ctx: Context, scriptKey: String, text: String) {
        synchronized(lock) {
            val e = st(ctx).entries[key(scriptKey, text)] ?: return
            e.uses += 1
            e.updatedAt = System.currentTimeMillis()
            persist(ctx)
        }
    }

    /** اصلاح دستی کاربر: از این به بعد همیشه همین ترجمه برمی‌گردد. */
    fun correct(ctx: Context, scriptKey: String, text: String, fa: String, en: String = "", phonetic: String = "") {
        if (text.isBlank() || fa.isBlank()) return
        synchronized(lock) {
            val s = st(ctx)
            val k = key(scriptKey, text)
            val old = s.entries[k]
            s.entries[k] = Entry(
                k, text, fa.trim(), en.ifBlank { old?.en ?: "" }, phonetic.ifBlank { old?.phonetic ?: "" },
                old?.wordId ?: "", "USER", (old?.uses ?: 0) + 1, true, System.currentTimeMillis()
            )
            s.stats["USER"] = (s.stats["USER"] ?: 0) + 1
            trim(s)
            persist(ctx)
        }
    }

    fun forget(ctx: Context, scriptKey: String, text: String) {
        synchronized(lock) {
            st(ctx).entries.remove(key(scriptKey, text))
            persist(ctx)
        }
    }

    // ───────────── اصلاح‌های OCR ─────────────

    private fun fixKey(t: String) = TextNormalizer.normalize(t)

    fun learnOcrFix(ctx: Context, wrong: String, right: String) {
        val w = fixKey(wrong)
        val r = right.trim()
        if (w.isEmpty() || r.isEmpty() || w == fixKey(r)) return
        synchronized(lock) {
            st(ctx).ocrFixes[w] = r
            persist(ctx)
        }
    }

    /** اصلاح‌های یادگرفته‌شده را روی هر واژهٔ متن اعمال می‌کند (کل عبارت هم بررسی می‌شود). */
    fun fixOcr(ctx: Context, text: String): String {
        synchronized(lock) {
            val fixes = st(ctx).ocrFixes
            if (fixes.isEmpty()) return text
            fixes[fixKey(text)]?.let { return it }
            val parts = text.split(Regex("(?<=\\s)|(?=\\s)"))
            return parts.joinToString("") { p -> if (p.isBlank()) p else fixes[fixKey(p)] ?: p }
        }
    }

    // ───────────── خروجی و ورودی فایل (اشتراک یادگیری) ─────────────

    class Snapshot(val entries: List<Entry>, val ocrFixes: Map<String, String>)

    /** نسخهٔ کپی‌شدهٔ همهٔ ترجمه‌ها و اصلاح‌های OCR برای ذخیره در فایل (شناسهٔ واژه‌های دیکشنری همراهش نمی‌رود). */
    fun snapshot(ctx: Context): Snapshot = synchronized(lock) {
        val s = st(ctx)
        Snapshot(
            s.entries.values.map {
                Entry(it.key, it.text, it.fa, it.en, it.phonetic, "", it.origin, it.uses, it.corrected, it.updatedAt)
            },
            HashMap(s.ocrFixes)
        )
    }

    /**
     * ادغام یادگیریِ فایل دیگران با یادگیری خودتان. قاعده‌ها:
     *  • اصلاح‌های دستی خودتان هرگز عوض نمی‌شود؛
     *  • ترجمهٔ تازه اضافه می‌شود؛ اصلاح دستیِ فایل جای ترجمهٔ خودکار شما را می‌گیرد؛
     *  • اصلاح OCR فقط اگر برای آن متن اصلاحی نداشته باشید اضافه می‌شود.
     * خروجی: (شمار ترجمه‌های اضافه/به‌روزشده، شمار اصلاح‌های OCR اضافه‌شده).
     */
    fun merge(ctx: Context, entries: List<Entry>, fixes: Map<String, String>): Pair<Int, Int> = synchronized(lock) {
        val s = st(ctx)
        var t = 0
        var f = 0
        val now = System.currentTimeMillis()
        for (e in entries) {
            if (e.text.isBlank() || e.fa.isBlank()) continue
            val scriptKey = e.key.substringBefore('|', "")
            if (scriptKey.isEmpty()) continue
            val k = key(scriptKey, e.text)
            val old = s.entries[k]
            val uses = e.uses.coerceIn(1, 50)
            when {
                old == null -> {
                    s.entries[k] = Entry(
                        k, e.text, e.fa, e.en, e.phonetic, "",
                        if (e.corrected) "USER" else "MEMORY", uses, e.corrected, now
                    )
                    t++
                }
                old.corrected -> Unit
                e.corrected -> {
                    old.fa = e.fa; old.en = e.en.ifBlank { old.en }; old.phonetic = e.phonetic.ifBlank { old.phonetic }
                    old.origin = "USER"; old.corrected = true; old.uses += uses; old.updatedAt = now
                    t++
                }
                else -> Unit
            }
        }
        for ((w, r) in fixes) {
            val kk = fixKey(w)
            if (kk.isEmpty() || r.isBlank() || s.ocrFixes.containsKey(kk)) continue
            s.ocrFixes[kk] = r.trim()
            f++
        }
        if (t > 0 || f > 0) {
            trim(s)
            persist(ctx)
        }
        t to f
    }

    // ───────────── آمار و مدیریت ─────────────

    fun count(stat: String, ctx: Context) {
        synchronized(lock) {
            val s = st(ctx)
            s.stats[stat] = (s.stats[stat] ?: 0) + 1
            if ((s.stats[stat] ?: 0) % 5 == 0) persist(ctx)
        }
    }

    fun summary(ctx: Context): String = synchronized(lock) {
        val s = st(ctx)
        val corrected = s.entries.values.count { it.corrected }
        val glyphs = com.example.persianfontkeyboard.GlyphLearning.stats(ctx)
        fun n(k: String) = s.stats[k] ?: 0
        "ترجمه‌های ذخیره‌شده: ${s.entries.size}\n" +
            "اصلاح‌های دستی شما: $corrected\n" +
            "اصلاح‌های متن تشخیص‌داده‌شده: ${s.ocrFixes.size}\n" +
            "نمونه‌های شکل نشانه (کتیبه): ${glyphs.first} در ${glyphs.second} دبیره\n\n" +
            "یافته‌ها به تفکیک منبع:\n" +
            "• حافظهٔ یادگیرنده: ${n("MEMORY")}\n" +
            "• دیکشنری آفلاین: ${n("OFFLINE")}\n" +
            "• دیکشنری آنلاین: ${n("ONLINE")}\n" +
            "• هوش مصنوعی: ${n("AI")}"
    }

    fun reset(ctx: Context) {
        synchronized(lock) {
            state = State()
            try { file(ctx).delete() } catch (_: Throwable) {}
        }
        com.example.persianfontkeyboard.GlyphLearning.reset(ctx)
    }

    private fun trim(s: State) {
        if (s.entries.size <= MAX_ENTRIES) return
        // اصلاح‌های کاربر و پراستفاده‌ها می‌مانند؛ کم‌استفاده‌ها و قدیمی‌ها حذف می‌شوند
        val keep = s.entries.values
            .sortedWith(compareByDescending<Entry> { it.corrected }.thenByDescending { it.uses }.thenByDescending { it.updatedAt })
            .take(MAX_ENTRIES - 400)
        s.entries.clear()
        for (e in keep) s.entries[e.key] = e
    }
}
