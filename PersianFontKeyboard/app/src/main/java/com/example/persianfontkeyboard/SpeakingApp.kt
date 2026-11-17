package com.example.persianfontkeyboard

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.View
import android.view.accessibility.AccessibilityManager

/**
 * «اپلیکیشن سخنگو»: استفاده از TalkBack (صفحه‌خوان) خودِ گوشی.
 *
 * برنامه موتور صدای جداگانه‌ای ندارد؛ هر چیزی که باید خوانده شود به TalkBack سپرده می‌شود
 * (از راه رویدادهای دسترسی‌پذیری) و صدا، زبان و سرعت گفتار همان است که کاربر در تنظیمات گوشی
 * برای TalkBack گذاشته است. اگر TalkBack روشن نباشد، هیچ‌چیز خوانده نمی‌شود و هیچ هزینه‌ای هم ندارد.
 *
 * تنظیمات در «app_prefs» ذخیره می‌شوند (در پشتیبان‌گیری هم هستند).
 */
object SpeakingApp {

    private const val PREFS = "app_prefs"

    private const val K_ENABLED = "speaking_enabled"
    private const val K_KEYS = "speaking_keys"
    private const val K_WORDS = "speaking_words"
    private const val K_SCRIPT = "speaking_script"
    private const val K_MENU = "speaking_menu"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ───────────────────────── تنظیمات ─────────────────────────

    /** کلید اصلی: اعلام‌های اضافهٔ سخنگو (نتیجهٔ کلیدها، دبیره، منو و ...). پیش‌فرض روشن. */
    fun enabled(ctx: Context): Boolean = prefs(ctx).getBoolean(K_ENABLED, true)
    fun setEnabled(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_ENABLED, on).apply()

    /** اعلام نتیجهٔ هر کلید کیبورد (حرف نوشته‌شده، پاک شد، فاصله، خط جدید). پیش‌فرض روشن. */
    fun speakKeys(ctx: Context): Boolean = prefs(ctx).getBoolean(K_KEYS, true)
    fun setSpeakKeys(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_KEYS, on).apply()

    /** خواندن واژه‌ای که تازه تمام شده (پس از فاصله یا خط جدید). پیش‌فرض خاموش. */
    fun speakWords(ctx: Context): Boolean = prefs(ctx).getBoolean(K_WORDS, false)
    fun setSpeakWords(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_WORDS, on).apply()

    /** اعلام نام دبیره هنگام تغییر دبیرهٔ کیبورد. پیش‌فرض روشن. */
    fun speakScript(ctx: Context): Boolean = prefs(ctx).getBoolean(K_SCRIPT, true)
    fun setSpeakScript(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_SCRIPT, on).apply()

    /** اعلام نام آیتم منوی کناری پس از انتخاب. پیش‌فرض روشن. */
    fun speakMenu(ctx: Context): Boolean = prefs(ctx).getBoolean(K_MENU, true)
    fun setSpeakMenu(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_MENU, on).apply()

    // ───────────────────────── وضعیت TalkBack ─────────────────────────

    private fun manager(ctx: Context): AccessibilityManager? =
        ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager

    /**
     * آیا یک صفحه‌خوان (TalkBack یا مشابه) روشن است؟
     * ملاک «کاوش با لمس» است تا ابزارهایی مثل «Select to Speak» اشتباهاً صفحه‌خوان حساب نشوند.
     */
    fun isScreenReaderOn(ctx: Context): Boolean {
        val am = manager(ctx) ?: return false
        return try {
            am.isEnabled && am.isTouchExplorationEnabled
        } catch (_: Throwable) {
            false
        }
    }

    /** نام صفحه‌خوان‌های روشن (مثلاً «TalkBack»). اگر نام پیدا نشد ولی صفحه‌خوان روشن است، «TalkBack». */
    fun screenReaderNames(ctx: Context): List<String> {
        val am = manager(ctx) ?: return emptyList()
        val names = try {
            am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN)
                .filter { it.flags and AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE != 0 }
                .mapNotNull { runCatching { it.resolveInfo.loadLabel(ctx.packageManager).toString() }.getOrNull() }
                .filter { it.isNotBlank() }
        } catch (_: Throwable) {
            emptyList()
        }
        return if (names.isEmpty() && isScreenReaderOn(ctx)) listOf("TalkBack") else names
    }

    // ───────────────────────── خواندن با TalkBack ─────────────────────────

    /**
     * متن را به TalkBack می‌دهد تا بخواند. فقط وقتی کار می‌کند که صفحه‌خوان روشن باشد.
     * [force] = true: بدون توجه به کلید اصلی «سخنگو» (برای دکمه‌هایی که کاربر خودش می‌زند).
     */
    fun speak(view: View?, text: CharSequence, force: Boolean = false) {
        if (view == null || text.isBlank()) return
        val ctx = view.context
        if (!force && !enabled(ctx)) return
        if (!isScreenReaderOn(ctx)) return
        try {
            @Suppress("DEPRECATION")
            view.announceForAccessibility(text)
        } catch (_: Throwable) {
        }
    }

    // ───────────────────────── کیبورد ─────────────────────────

    private val wordBuffer = StringBuilder()

    /** توصیف یک کلید برای TalkBack (هنگام کاوش با لمس). */
    fun describeKey(model: CustomKeyboardView.KeyModel): String = when (model) {
        is CustomKeyboardView.KeyModel.Character -> {
            val base = describeChar(model.text)
            when (model.origin) {
                CustomKeyboardView.KeyModel.Character.Origin.FAVORITE -> AppLang.t("$base، از محبوب‌ها", "$base, from favorites")
                CustomKeyboardView.KeyModel.Character.Origin.RECENT -> AppLang.t("$base، از اخیر", "$base, from recent")
                else -> base
            }
        }
        is CustomKeyboardView.KeyModel.Marker -> model.label
        CustomKeyboardView.KeyModel.Blank -> ""
        CustomKeyboardView.KeyModel.Space -> AppLang.t("فاصله", "Space")
        CustomKeyboardView.KeyModel.Backspace -> AppLang.t("حذف", "Delete")
        CustomKeyboardView.KeyModel.Enter -> AppLang.t("خط جدید", "New line")
        CustomKeyboardView.KeyModel.SwitchScriptNext -> AppLang.t("رفتن به دبیرهٔ بعدی", "Go to the next script")
        CustomKeyboardView.KeyModel.SwitchScriptPrev -> AppLang.t("رفتن به دبیرهٔ قبلی", "Go to the previous script")
        CustomKeyboardView.KeyModel.Listen -> AppLang.t("موتور تبدیل صدا به متن؛ بگویید تا بنویسم", "Speech to text; speak and I'll write")
        CustomKeyboardView.KeyModel.Speak -> AppLang.t("موتور گفتار؛ خواندن متن", "Speech engine; read the text")
    }

    /**
     * نویسه‌های فارسی/عربی/لاتین/ارقام را خودِ TalkBack می‌خواند؛ برای نویسه‌های دبیره‌های باستانی که
     * صدای آماده ندارند، نام یونی‌کد (انگلیسی) هم اضافه می‌شود تا کاربر بداند کدام نویسه است.
     */
    private fun describeChar(text: String): String {
        if (text.isEmpty()) return ""
        return try {
            val cp = text.codePointAt(0)
            val script = Character.UnicodeScript.of(cp)
            val common = script == Character.UnicodeScript.ARABIC ||
                script == Character.UnicodeScript.LATIN ||
                script == Character.UnicodeScript.COMMON ||
                script == Character.UnicodeScript.INHERITED
            if (common) {
                text
            } else {
                val name = Character.getName(cp)?.lowercase()?.replace('_', ' ')
                if (name.isNullOrBlank()) text else "$text، $name"
            }
        } catch (_: Throwable) {
            text
        }
    }

    /** پس از هر کلیدی که درج/حذف می‌کند صدا زده می‌شود (از خود کیبورد). */
    fun onKey(view: View, model: CustomKeyboardView.KeyModel) {
        val ctx = view.context
        when (model) {
            is CustomKeyboardView.KeyModel.Character -> {
                wordBuffer.append(model.text)
                if (speakKeys(ctx)) speak(view, describeChar(model.text))
            }
            CustomKeyboardView.KeyModel.Space, CustomKeyboardView.KeyModel.Enter -> {
                val word = wordBuffer.toString()
                wordBuffer.setLength(0)
                if (model === CustomKeyboardView.KeyModel.Space) {
                    if (speakWords(ctx) && word.isNotBlank()) speak(view, word)
                    else if (speakKeys(ctx)) speak(view, AppLang.t("فاصله", "Space"))
                } else {
                    if (speakWords(ctx) && word.isNotBlank()) speak(view, AppLang.t("$word، خط جدید", "$word, new line"))
                    else if (speakKeys(ctx)) speak(view, AppLang.t("خط جدید", "New line"))
                }
            }
            CustomKeyboardView.KeyModel.Backspace -> {
                if (wordBuffer.isNotEmpty()) {
                    val last = wordBuffer.length
                    val cut = wordBuffer.codePointBefore(last)
                    wordBuffer.setLength(last - Character.charCount(cut))
                }
                if (speakKeys(ctx)) speak(view, AppLang.t("حذف شد", "Deleted"))
            }
            else -> Unit
        }
    }

    /** پس از تغییر دبیرهٔ کیبورد توسط کاربر. */
    fun onScriptChanged(view: View, scriptName: String, index: Int, total: Int) {
        wordBuffer.setLength(0)
        if (!speakScript(view.context)) return
        speak(view, AppLang.t("دبیرهٔ $scriptName، ${index + 1} از $total", "Script $scriptName, ${index + 1} of $total"))
    }

    // ───────────────────────── منو ─────────────────────────

    /** پس از انتخاب یک آیتم منوی کناری. */
    fun onMenuItem(view: View?, title: CharSequence) {
        view ?: return
        if (!speakMenu(view.context)) return
        speak(view, "$title")
    }
}
