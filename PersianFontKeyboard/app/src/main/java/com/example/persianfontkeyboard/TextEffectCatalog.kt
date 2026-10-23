package com.example.persianfontkeyboard

import android.content.Context

/**
 * ★ فهرست مرکزی و خودکارِ افکت‌های متن و زیرنویس ★
 *
 * همهٔ بخش‌هایی که افکت متن دارند فقط از اینجا (که از [SubtitleEffect] ساخته می‌شود) می‌خوانند:
 *
 *  ▪ افکت ورود زیرنویس در «ایجاد زیرنویس فیلم»
 *  ▪ افزودن افکت در «نوشتن روی عکس»
 *  ▪ افکت متن در «طراحی آزاد» (متن مستقل و متن نوشته‌شده)
 *  ▪ افکت متن آیتم‌ها در «تنظیمات منوی اصلی» (ثابت و متحرک)
 *  ▪ پیام خوش‌آمدگویی و «نام من» (انتخاب تصادفی)
 *
 * پس یک افکت که به [SubtitleEffect] اضافه یا از آن حذف شود، بدون هیچ تغییر دیگری در همهٔ این بخش‌ها
 * اعمال می‌شود. [sync] هم تغییرها را تشخیص می‌دهد: افکت‌های تازه با نشانهٔ «جدید» می‌آیند و
 * انتخاب‌های ذخیره‌شده‌ای که به افکتِ حذف‌شده اشاره می‌کردند به «بدون افکت» برمی‌گردند.
 */
object TextEffectCatalog {

    private const val PREFS = "text_effect_catalog"
    private const val KEY_KNOWN = "known_names"
    private const val KEY_FRESH = "fresh_names"

    /** نتیجهٔ مقایسهٔ فهرست فعلی با فهرست دفعهٔ قبل. */
    data class Diff(val added: List<SubtitleEffect>, val removed: List<String>) {
        val changed: Boolean get() = added.isNotEmpty() || removed.isNotEmpty()
    }

    /** همهٔ افکت‌ها (بدون «بدون افکت»). */
    fun all(): List<SubtitleEffect> = SubtitleEffect.values().filter { it != SubtitleEffect.NONE }

    /** «بدون افکت» + همهٔ افکت‌ها؛ برای فهرست‌های انتخاب. */
    fun allWithNone(): List<SubtitleEffect> = SubtitleEffect.values().toList()

    /** افکت‌های متحرک (ورود، لرزش، چکیدن، …). */
    fun motion(): List<SubtitleEffect> = all().filter { it.kind == FxKind.MOTION }

    /** جلوه‌های ثابت روی حروف (سایه، درخشش، …). */
    fun styles(): List<SubtitleEffect> = all().filter { it.kind == FxKind.STYLE }

    /** افکتِ نام‌داده‌شده؛ نام نامعتبر یا حذف‌شده → [SubtitleEffect.NONE]. */
    fun fromName(name: String?): SubtitleEffect =
        SubtitleEffect.values().firstOrNull { it.name == name } ?: SubtitleEffect.NONE

    fun exists(name: String?): Boolean = SubtitleEffect.values().any { it.name == name }

    /** افکت یک شناسهٔ قدیمی منو (مثل «tx:glow»)؛ در غیر این صورت null. */
    fun fromLegacyId(id: String?): SubtitleEffect? =
        if (id == null) null else SubtitleEffect.values().firstOrNull { it.legacyId == id }

    // ------------------------------------------------------------------
    // همگام‌سازی خودکار
    // ------------------------------------------------------------------

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * فهرست فعلی افکت‌ها را با دفعهٔ قبل مقایسه می‌کند و نتیجه را ذخیره می‌کند.
     * بار اول (بدون سابقه) هیچ افکتی «جدید» حساب نمی‌شود.
     */
    @Synchronized
    fun sync(context: Context): Diff {
        val p = prefs(context)
        val current = all().map { it.name }.toSet()
        val known = p.getStringSet(KEY_KNOWN, null)
        if (known == null) {
            p.edit().putStringSet(KEY_KNOWN, current).putStringSet(KEY_FRESH, emptySet()).apply()
            return Diff(emptyList(), emptyList())
        }
        val added = current - known
        val removed = known - current
        if (added.isEmpty() && removed.isEmpty()) return Diff(emptyList(), emptyList())
        val fresh = (p.getStringSet(KEY_FRESH, emptySet()) ?: emptySet()).intersect(current) + added
        p.edit().putStringSet(KEY_KNOWN, current).putStringSet(KEY_FRESH, fresh).apply()
        return Diff(added.map { fromName(it) }.filter { it != SubtitleEffect.NONE }, removed.toList())
    }

    /** آیا این افکت از آخرین تغییرِ فهرست تازه اضافه شده است؟ */
    fun isNew(context: Context, fx: SubtitleEffect): Boolean =
        prefs(context).getStringSet(KEY_FRESH, emptySet())?.contains(fx.name) == true

    /** پس از دیدنِ فهرست توسط کاربر، نشانهٔ «جدید» برداشته می‌شود. */
    fun markSeen(context: Context) {
        prefs(context).edit().putStringSet(KEY_FRESH, emptySet()).apply()
    }

    /** عنوان افکت برای فهرست‌ها؛ افکت تازه با نشانهٔ «جدید». */
    fun label(context: Context, fx: SubtitleEffect): String =
        if (isNew(context, fx)) "🆕 ${fx.displayName}" else fx.displayName

    /** نام‌های همهٔ افکت‌ها به همین ترتیب (برای دیالوگ‌های انتخاب). */
    fun labels(context: Context, list: List<SubtitleEffect>): Array<String> =
        list.map { label(context, it) }.toTypedArray()
}
