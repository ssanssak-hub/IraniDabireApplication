package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import android.graphics.Typeface
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.handwriting.WordForms

/**
 * «خط» در سه بخش اسکن (ترجمه AR، عکس کتیبه، جستجو با عکس کتیبه) و در موتور رندر خودکار حروف.
 * علاوه بر دبیره‌های باستانی، دو خط عمومی دارد: لاتین و فارسی/عربی.
 *
 * شناسه ([id]) برای ذخیره در تنظیمات: نام دبیرهٔ باستانی (مثل OLD_PERSIAN) یا «latin» / «persian_arabic».
 */
class RenderScript private constructor(
    val id: String,
    val title: String,
    val rtl: Boolean,
    /** null = خط عمومی (لاتین یا فارسی/عربی). */
    val ancient: AncientScript?
) {
    val isAncient: Boolean get() = ancient != null
    val isLatin: Boolean get() = id == ID_LATIN
    val isPersianArabic: Boolean get() = id == ID_PA

    /** برای دبیره‌ها و موتورهایی که فقط عنوان فارسی «خط واژه» را می‌شناسند (مثل [WordForms]). */
    val scriptTitle: String get() = ancient?.title ?: when (id) {
        ID_LATIN -> WordForms.SCRIPT_LATIN
        else -> WordForms.SCRIPT_PERSIAN_ARABIC
    }

    /**
     * فونتِ درست این خط: دبیره‌های باستانی (و دبیرهٔ ایرانی) با فونت پایهٔ برنامه، لاتین و فارسی/عربی با فونت سیستم
     * (که برای عربی/فارسی خودش جایگزین مناسب دارد). [override] اگر داده شود (فونت دیکشنری یا فونت پیش‌فرض برنامه) برنده است.
     */
    fun typeface(ctx: Context, override: Typeface? = null): Typeface {
        if (override != null) return override
        return if (ancient != null) AncientGlyphs.baseTypeface(ctx.applicationContext) ?: Typeface.DEFAULT
        else Typeface.DEFAULT
    }

    override fun equals(other: Any?): Boolean = other is RenderScript && other.id == id
    override fun hashCode(): Int = id.hashCode()
    override fun toString(): String = title

    companion object {
        const val ID_LATIN = "latin"
        const val ID_PA = "persian_arabic"

        val LATIN: RenderScript by lazy { RenderScript(ID_LATIN, AppLang.t("لاتین", "Latin"), false, null) }
        val PERSIAN_ARABIC: RenderScript by lazy { RenderScript(ID_PA, AppLang.t("فارسی / عربی", "Persian / Arabic"), true, null) }

        private val ancientCache = HashMap<AncientScript, RenderScript>()

        fun of(a: AncientScript): RenderScript = synchronized(ancientCache) {
            ancientCache.getOrPut(a) { RenderScript(a.name, a.title, a.rtl, a) }
        }

        /** همهٔ خط‌ها: دبیره‌های باستانی، سپس لاتین و فارسی/عربی. */
        fun all(): List<RenderScript> = AncientScript.values().map { of(it) } + listOf(LATIN, PERSIAN_ARABIC)

        /** فقط دو خط عمومی. */
        fun generic(): List<RenderScript> = listOf(LATIN, PERSIAN_ARABIC)

        fun byId(id: String?): RenderScript? {
            if (id.isNullOrBlank()) return null
            if (id == ID_LATIN) return LATIN
            if (id == ID_PA) return PERSIAN_ARABIC
            return AncientScript.values().firstOrNull { it.name == id }?.let { of(it) }
        }

        /** عنوان «خط واژه» در دیکشنری (WordEntity.script) ← خط رندر؛ null = شناخته نشد. */
        fun byScriptTitle(title: String?): RenderScript? {
            if (title.isNullOrBlank()) return null
            AncientScript.values().firstOrNull { it.title == title }?.let { return of(it) }
            return when (title) {
                WordForms.SCRIPT_LATIN -> LATIN
                WordForms.SCRIPT_PERSIAN_ARABIC -> PERSIAN_ARABIC
                else -> null
            }
        }

        /**
         * خط یک واژه: اول از «خط» ثبت‌شده در دیکشنری، وگرنه از روی خود نویسه‌ها
         * (دبیره‌های باستانی، فارسی/عربی، لاتین). null = قابل رندر نیست.
         */
        fun forTerm(term: String, scriptTitle: String?): RenderScript? {
            byScriptTitle(scriptTitle)?.let { return it }
            val t = GlyphClusters.clean(term)
            if (t.isEmpty()) return null
            var i = 0
            while (i < t.length) {
                val cp = t.codePointAt(i)
                if (AncientGlyphs.isAncient(cp)) {
                    // بلوک عبری و … پهلوی کتابی؛ سایرین را موتورِ برنامه نمی‌شناسد پس همین‌جا یک دبیرهٔ باستانی برمی‌گردد
                    val owner = AncientScript.values().firstOrNull { sc ->
                        com.example.persianfontkeyboard.ScriptConverter.alphabet(sc).any { it.text.codePointAt(0) == cp }
                    }
                    if (owner != null) return of(owner)
                }
                i += Character.charCount(cp)
            }
            if (GlyphClusters.looksPersianArabic(t)) return PERSIAN_ARABIC
            if (GlyphClusters.looksLatin(t)) return LATIN
            return null
        }
    }
}
