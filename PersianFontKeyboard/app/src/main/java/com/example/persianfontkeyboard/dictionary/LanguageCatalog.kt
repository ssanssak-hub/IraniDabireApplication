package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.tasks.await

data class Language(
    val id: String,
    val fa: String,
    val en: String,
    val group: String,
    val rtl: Boolean,
    val script: String,
    val family: String = "",
    val period: String = "",
    val description: String = "",
    val fontUrl: String = "",
    val scripts: List<String> = emptyList()
)

/** سند زبان در Firestore (مجموعهٔ languages). همه‌چیز nullable است تا Gson (کش محلی) امن بماند. */
data class LangDoc(
    val id: String? = null,
    val fa: String? = null,
    val en: String? = null,
    val group: String? = null,
    val direction: String? = null,
    val script: String? = null,
    val family: String? = null,
    val period: String? = null,
    val description: String? = null,
    val fontUrl: String? = null,
    val scripts: List<String>? = null,
    val hidden: Boolean? = null
)

/** فهرست زبان‌ها (برگرفته از سند مشخصات). شناسه‌ها یکتا و پایدارند؛ در دیتابیس ذخیره می‌شوند. */
object LanguageCatalog {

    const val G_ANCIENT_IRAN = "زبان‌های باستانی ایران و فلات"
    const val G_NEAR_EAST = "بین‌النهرین و خاور نزدیک"
    const val G_SEMITIC_EGYPT = "سامی و مصری"
    const val G_MODERN_IRANIAN = "زبان‌های امروزی ایرانی"
    const val G_MODERN_OTHER = "غیرایرانیِ رایج در ایران"

    private const val CUNEIFORM = "میخی"
    private const val PERSO_ARABIC = "فارسی-عربی"

    private fun l(id: String, fa: String, en: String, g: String, rtl: Boolean, script: String) =
        Language(id, fa, en, g, rtl, script)

    private val base: List<Language> = listOf(
        l("old_persian", "پارسی باستان", "Old Persian", G_ANCIENT_IRAN, false, "میخی پارسی باستان"),
        l("middle_persian", "پارسی میانه / پهلوی", "Middle Persian", G_ANCIENT_IRAN, true, "پهلوی"),
        l("parthian", "پارتی / اشکانی", "Parthian", G_ANCIENT_IRAN, true, "پارتی سنگ‌نبشته‌ای"),
        l("sogdian", "سغدی", "Sogdian", G_ANCIENT_IRAN, true, "سغدی"),
        l("old_sogdian", "سغدی باستان", "Old Sogdian", G_ANCIENT_IRAN, true, "سغدی باستان"),
        l("khwarezmian", "خوارزمی", "Khwarezmian", G_ANCIENT_IRAN, true, "خوارزمی"),
        l("bactrian", "بلخی / باکتریایی", "Bactrian", G_ANCIENT_IRAN, false, "یونانی-بلخی"),
        l("scythian", "سکایی", "Scythian", G_ANCIENT_IRAN, true, ""),
        l("avestan", "اوستایی", "Avestan", G_ANCIENT_IRAN, true, "اوستایی"),
        l("median", "مادی", "Median", G_ANCIENT_IRAN, false, ""),
        l("elamite", "عیلامی", "Elamite", G_ANCIENT_IRAN, false, CUNEIFORM),
        l("kassite", "کاسی", "Kassite", G_ANCIENT_IRAN, false, CUNEIFORM),
        l("manichaean", "مانوی", "Manichaean", G_ANCIENT_IRAN, true, "مانوی"),
        l("elymaic", "الیمایی", "Elymaic", G_ANCIENT_IRAN, true, "الیمایی"),
        l("irani_dabireh", "زبان‌های ایرانی (دبیره ایرانی)", "Iranian languages (Irani Dabireh)", G_ANCIENT_IRAN, false, "دبیره ایرانی"),

        l("sumerian", "سومری", "Sumerian", G_NEAR_EAST, false, CUNEIFORM),
        l("akkadian", "اکدی", "Akkadian", G_NEAR_EAST, false, CUNEIFORM),
        l("babylonian", "بابلی", "Babylonian", G_NEAR_EAST, false, CUNEIFORM),
        l("assyrian", "آشوری", "Assyrian", G_NEAR_EAST, false, CUNEIFORM),
        l("hittite", "هیتی", "Hittite", G_NEAR_EAST, false, CUNEIFORM),
        l("urartian", "اورارتویی", "Urartian", G_NEAR_EAST, false, CUNEIFORM),
        l("phoenician", "فنیقی", "Phoenician", G_NEAR_EAST, true, "فنیقی"),
        l("ugaritic", "اوگاریتی", "Ugaritic", G_NEAR_EAST, false, "میخی اوگاریتی"),

        l("aramaic", "آرامی", "Aramaic", G_SEMITIC_EGYPT, true, "آرامی امپراتوری"),
        l("syriac", "سریانی", "Syriac", G_SEMITIC_EGYPT, true, "سریانی"),
        l("ancient_hebrew", "عبری باستان", "Ancient Hebrew", G_SEMITIC_EGYPT, true, "عبری"),
        l("arabic", "عربی", "Arabic", G_SEMITIC_EGYPT, true, "عربی"),
        l("ancient_egyptian", "مصری باستان", "Ancient Egyptian", G_SEMITIC_EGYPT, false, "هیروگلیف"),
        l("coptic", "قبطی", "Coptic", G_SEMITIC_EGYPT, false, "قبطی"),

        l("persian", "فارسی معیار", "Persian", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("kurdish_kurmanji", "کردی کرمانجی", "Kurdish Kurmanji", G_MODERN_IRANIAN, false, "لاتین"),
        l("kurdish_sorani", "کردی سورانی", "Kurdish Sorani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("zazaki", "زازاکی", "Zazaki", G_MODERN_IRANIAN, false, "لاتین"),
        l("gorani", "گورانی", "Gorani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("hawrami", "هورامی", "Hawrami", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("luri_bakhtiari", "لری بختیاری", "Bakhtiari Luri", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("luri_south", "لری جنوبی", "Southern Luri", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("laki", "لری لکی", "Luri Laki", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("baluchi", "بلوچی", "Baluchi", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("gilaki", "گیلکی", "Gilaki", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("mazandarani", "مازندرانی / طبری", "Mazandarani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("talysh", "تالشی", "Talysh", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("tati", "تاتی", "Tati", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("pashto", "پشتو", "Pashto", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("ossetian", "آسی / اوستی", "Ossetian", G_MODERN_IRANIAN, false, "سیریلیک"),
        l("sistani", "سیستانی", "Sistani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("natanzi", "نطنزی", "Natanzi", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("naini", "نائینی", "Naini", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("yazdi", "یزدی", "Yazdi", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("kermani", "کرمانی", "Kermani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("semnani", "سمنانی", "Semnani", G_MODERN_IRANIAN, true, PERSO_ARABIC),
        l("raji", "راجی", "Raji", G_MODERN_IRANIAN, true, PERSO_ARABIC),

        l("azerbaijani", "ترکی آذربایجانی", "Azerbaijani", G_MODERN_OTHER, true, PERSO_ARABIC),
        l("turkmen", "ترکمنی", "Turkmen", G_MODERN_OTHER, false, "لاتین"),
        l("qashqai", "قشقایی", "Qashqai", G_MODERN_OTHER, true, PERSO_ARABIC),
        l("khuzestani_arabic", "عربی خوزستانی", "Khuzestani Arabic", G_MODERN_OTHER, true, "عربی"),
        l("armenian", "ارمنی", "Armenian", G_MODERN_OTHER, false, "ارمنی"),
        l("neo_assyrian", "آشوری نو", "Neo-Aramaic Assyrian", G_MODERN_OTHER, true, "سریانی"),
        l("georgian", "گرجی", "Georgian", G_MODERN_OTHER, false, "گرجی")
    )

    @Volatile
    private var merged: List<Language> = base

    @Volatile
    private var remote: Map<String, LangDoc> = emptyMap()

    @Volatile
    private var loaded = false

    private val gson = Gson()
    private val baseIds: Set<String> = base.map { it.id }.toSet()

    /** فهرست نهایی: زبان‌های پیش‌فرض برنامه + ویرایش‌ها و زبان‌های جدیدِ Firestore (بدون مخفی‌ها). */
    val all: List<Language> get() = merged

    val groups: List<String> get() = merged.map { it.group }.distinct()

    private fun toLanguage(d: LangDoc, fallback: Language?): Language = Language(
        id = d.id ?: fallback?.id ?: "",
        fa = d.fa ?: fallback?.fa ?: (d.en ?: ""),
        en = d.en ?: fallback?.en ?: (d.fa ?: ""),
        group = d.group ?: fallback?.group ?: "سایر زبان‌ها",
        rtl = (d.direction ?: if (fallback?.rtl == false) "ltr" else "rtl") != "ltr",
        script = d.script ?: fallback?.script ?: "",
        family = d.family ?: fallback?.family ?: "",
        period = d.period ?: fallback?.period ?: "",
        description = d.description ?: fallback?.description ?: "",
        fontUrl = d.fontUrl ?: fallback?.fontUrl ?: "",
        scripts = d.scripts ?: fallback?.scripts ?: emptyList()
    )

    private fun rebuild() {
        val out = ArrayList<Language>()
        for (b in base) {
            val r = remote[b.id]
            if (r == null) out.add(b) else if (r.hidden != true) out.add(toLanguage(r, b))
        }
        for ((id, r) in remote) {
            if (id !in baseIds && r.hidden != true && !(r.fa ?: r.en).isNullOrBlank()) out.add(toLanguage(r, null))
        }
        merged = out
    }

    /** منشأ زبان: base = پیش‌فرض برنامه، override = پیش‌فرضِ ویرایش‌شده، custom = افزودهٔ ادمین. */
    fun origin(id: String): String = when {
        id in baseIds && remote.containsKey(id) -> "override"
        id in baseIds -> "base"
        else -> "custom"
    }

    /** زبان‌های پیش‌فرضی که ادمین مخفی کرده (برای نمایش دوبارهٔ آن‌ها). */
    fun hiddenLanguages(): List<Language> =
        remote.filter { it.value.hidden == true }.mapNotNull { (id, d) ->
            val fb = base.firstOrNull { it.id == id }
            if (fb == null && (d.fa ?: d.en).isNullOrBlank()) null else toLanguage(d, fb)
        }

    private fun prefs(c: Context) = c.getSharedPreferences("dictionary_prefs", Context.MODE_PRIVATE)

    /** کش محلی را یک‌بار می‌خواند (آفلاین هم فهرست کامل است). */
    @Synchronized
    fun init(c: Context) {
        if (loaded) return
        loaded = true
        val s = prefs(c).getString("languages_cache", null) ?: return
        try {
            val type = object : TypeToken<List<LangDoc>>() {}.type
            val list: List<LangDoc> = gson.fromJson(s, type) ?: emptyList()
            remote = list.filter { !it.id.isNullOrBlank() }.associateBy { it.id!! }
            rebuild()
        } catch (e: Exception) {
        }
    }

    /** از Firestore دریافت می‌کند؛ بدون force حداکثر هر ۶ ساعت یک‌بار. */
    suspend fun refresh(c: Context, force: Boolean = false): Boolean {
        init(c)
        val p = prefs(c)
        val last = p.getLong("languages_refreshed_at", 0L)
        if (!force && System.currentTimeMillis() - last < 6L * 60 * 60 * 1000) return false
        val snap = FirebaseFirestore.getInstance().collection("languages").get().await()
        val docs = snap.documents.map { d ->
            LangDoc(
                id = d.id,
                fa = d.getString("nativeName"),
                en = d.getString("name"),
                group = d.getString("group"),
                direction = d.getString("direction"),
                script = d.getString("defaultScript"),
                family = d.getString("family"),
                period = d.getString("period"),
                description = d.getString("description"),
                fontUrl = d.getString("fontUrl"),
                scripts = (d.get("scripts") as? List<*>)?.mapNotNull { it?.toString() },
                hidden = d.getBoolean("hidden")
            )
        }
        remote = docs.associateBy { it.id!! }
        p.edit().putString("languages_cache", gson.toJson(docs)).putLong("languages_refreshed_at", System.currentTimeMillis()).apply()
        rebuild()
        return true
    }

    private fun toMap(l: Language, hidden: Boolean): HashMap<String, Any> = hashMapOf(
        "name" to l.en,
        "nativeName" to l.fa,
        "group" to l.group,
        "direction" to (if (l.rtl) "rtl" else "ltr"),
        "defaultScript" to l.script,
        "family" to l.family,
        "period" to l.period,
        "description" to l.description,
        "fontUrl" to l.fontUrl,
        "scripts" to l.scripts,
        "hidden" to hidden,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    /** (ادمین) افزودن یا ویرایش یک زبان. */
    suspend fun save(c: Context, l: Language) {
        FirebaseFirestore.getInstance().collection("languages").document(l.id).set(toMap(l, false)).await()
        refresh(c, force = true)
    }

    /** (ادمین) مخفی‌کردن یک زبان پیش‌فرض (بدون پاک‌شدن واژه‌هایش). */
    suspend fun hide(c: Context, l: Language) {
        FirebaseFirestore.getInstance().collection("languages").document(l.id).set(toMap(l, true)).await()
        refresh(c, force = true)
    }

    /** (ادمین) حذف سند: زبان سفارشی پاک می‌شود، زبان پیش‌فرضِ ویرایش‌شده به حالت اولیه برمی‌گردد. */
    suspend fun deleteDoc(c: Context, id: String) {
        FirebaseFirestore.getInstance().collection("languages").document(id).delete().await()
        refresh(c, force = true)
    }

    fun byId(id: String?): Language? = all.firstOrNull { it.id == id }

    /**
     * شناسهٔ زبان را از متن آزاد پیدا می‌کند؛ مثلاً از «Old Persian - پارسی باستان».
     * اگر چند زبان جور شد، بلندترین نام برنده است (تا «Old Persian» بر «Persian» غلبه کند).
     */
    fun find(text: String?): Language? {
        if (text.isNullOrBlank()) return null
        byId(text.trim())?.let { return it }
        val t = TextNormalizer.normalize(text)
        var best: Language? = null
        var bestLen = 0
        for (lang in all) {
            for (name in listOf(lang.fa, lang.en)) {
                val n = TextNormalizer.normalize(name)
                if (n.isNotEmpty() && t.contains(n) && n.length > bestLen) {
                    best = lang
                    bestLen = n.length
                }
            }
        }
        return best
    }

    /** نام نمایشی زبان به زبان برنامه (فارسی یا انگلیسی)؛ اگر در فهرست نبود همان متن. */
    fun displayName(idOrText: String?): String =
        if (idOrText.isNullOrBlank()) "" else (find(idOrText)?.let { nameOf(it) } ?: idOrText)

    /** نام یک زبان به زبان برنامه. */
    fun nameOf(l: Language): String =
        com.example.persianfontkeyboard.AppLang.t(l.fa, l.en.ifBlank { l.fa })

    /** قالب سند: «English - فارسی» (همان که در Firestore ذخیره می‌شود). */
    fun label(id: String): String = byId(id)?.let { "${it.en} - ${it.fa}" } ?: id
}

object PartsOfSpeech {
    /** مقدارهای ذخیره‌شده (کلید)؛ همیشه فارسی می‌مانند تا داده‌های قدیمی و جستجو به‌هم نخورند. */
    val all = listOf(
        "اسم", "فعل", "صفت", "ضمیر", "قید", "حرف اضافه", "حرف ربط",
        "عدد", "پیشوند", "پسوند", "حرف ندا", "نام کس", "نام جا", "سایر"
    )

    private val en = mapOf(
        "اسم" to "Noun", "فعل" to "Verb", "صفت" to "Adjective", "ضمیر" to "Pronoun",
        "قید" to "Adverb", "حرف اضافه" to "Preposition", "حرف ربط" to "Conjunction",
        "عدد" to "Numeral", "پیشوند" to "Prefix", "پسوند" to "Suffix",
        "حرف ندا" to "Interjection", "نام کس" to "Personal name", "نام جا" to "Place name",
        "سایر" to "Other"
    )

    /** نام نمایشیِ یک نوع واژه به زبان برنامه. */
    fun label(pos: String): String =
        if (com.example.persianfontkeyboard.AppLang.isEnglish) (en[pos] ?: pos) else pos

    /** همهٔ نوع‌ها برای نمایش در فهرست (هم‌ترتیب با [all]). */
    val labels: List<String> get() = all.map { label(it) }
}
