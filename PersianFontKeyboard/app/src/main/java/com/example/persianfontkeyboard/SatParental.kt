package com.example.persianfontkeyboard

import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.security.PinDialogs
import com.example.persianfontkeyboard.security.PinStore

/**
 * قفل والدین برای «تماشای آنلاین شبکه‌های ماهواره‌ای».
 *
 * دسته‌هایی که کاربر انتخاب می‌کند (مثلاً «کودک» یا «اخبار») فقط با «رمز برنامه» (همان رمز بخش امنیت) باز می‌شوند.
 * بعد از وارد کردن رمز درست، برای همهٔ دسته‌های قفل‌شده به‌اندازهٔ «مدت باز ماندن» باز می‌ماند؛ این مدت را کاربر
 * انتخاب می‌کند (پیش‌فرض ۱ ساعت) و بر پایهٔ ساعت خودِ گوشی کاربر شمرده می‌شود.
 * رمز و محدودیت‌های اشتباه‌زدن را همان [PinStore] مدیریت می‌کند؛ این‌جا رمز جداگانه‌ای ذخیره نمی‌شود.
 */
object SatParental {

    private const val PREFS = "sat_parental"
    /** مدت پیش‌فرض باز ماندن بعد از وارد کردن رمز: ۱ ساعت. */
    const val DEFAULT_SESSION_MIN = SatParentalMath.DEFAULT_SESSION_MIN

    /** گزینه‌های «مدت باز ماندن» به دقیقه. */
    val sessionChoicesMin: List<Int> = SatParentalMath.CHOICES_MIN

    @Volatile private var unlockedAt = -1L

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lockedCategories(ctx: Context): Set<String> = prefs(ctx).getStringSet("cats", emptySet())!!.toSet()

    private fun setLocked(ctx: Context, ids: Set<String>) = prefs(ctx).edit().putStringSet("cats", ids).apply()

    /** مدت باز ماندن (دقیقه)؛ پیش‌فرض ۶۰. */
    fun sessionMinutes(ctx: Context): Int = prefs(ctx).getInt("session_min", DEFAULT_SESSION_MIN).coerceIn(1, 1440)

    private fun setSessionMinutes(ctx: Context, v: Int) = prefs(ctx).edit().putInt("session_min", v.coerceIn(1, 1440)).apply()

    /** زمان آخرین ورود رمز (ساعت گوشی)؛ در حافظه و (برای بعد از بسته‌شدن برنامه) در تنظیمات نگه داشته می‌شود. */
    private fun unlockStamp(ctx: Context): Long {
        if (unlockedAt < 0L) unlockedAt = prefs(ctx).getLong("unlocked_at", 0L)
        return unlockedAt
    }

    private fun markUnlocked(ctx: Context) {
        unlockedAt = System.currentTimeMillis()
        prefs(ctx).edit().putLong("unlocked_at", unlockedAt).apply()
    }

    /** همین الان دوباره قفل شود. */
    fun lockNow(ctx: Context) {
        unlockedAt = 0L
        prefs(ctx).edit().putLong("unlocked_at", 0L).apply()
    }

    /** منطق خالص: آیا [now] داخل بازهٔ [unlockedAt] تا [unlockedAt]+[minutes] است؟ اگر ساعت به عقب برگردد قفل بسته می‌ماند. */
    fun isOpenAt(unlockedAt: Long, now: Long, minutes: Int): Boolean = SatParentalMath.isOpenAt(unlockedAt, now, minutes)

    private fun sessionOpen(ctx: Context) = isOpenAt(unlockStamp(ctx), System.currentTimeMillis(), sessionMinutes(ctx))

    /** «۱۰ دقیقه»، «۱ ساعت»، «۲ ساعت و ۳۰ دقیقه». */
    fun durationText(min: Int): String {
        val en = AppLang.isEnglish
        fun n(i: Int) = if (en) i.toString() else TehranTime.faDigits(i.toString())
        val h = min / 60
        val m = min % 60
        return when {
            h == 0 -> if (en) "$m minutes" else "${n(m)} دقیقه"
            m == 0 -> if (en) (if (h == 1) "1 hour" else "$h hours") else "${n(h)} ساعت"
            else -> if (en) "$h h $m min" else "${n(h)} ساعت و ${n(m)} دقیقه"
        }
    }

    /** پنجرهٔ انتخاب «مدت باز ماندن»؛ تغییرش رمز می‌خواهد (تا کودک نتواند مدت را زیاد کند). */
    fun showSessionDialog(act: AppCompatActivity, onChanged: () -> Unit) {
        val show = {
            val cur = sessionMinutes(act)
            val labels = sessionChoicesMin.map { durationText(it) }.toTypedArray()
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("⏱ مدت باز ماندن بعد از وارد کردن رمز", "⏱ How long it stays open after the PIN"))
                .setSingleChoiceItems(labels, sessionChoicesMin.indexOf(cur).let { if (it < 0) sessionChoicesMin.indexOf(DEFAULT_SESSION_MIN) else it }) { d, which ->
                    setSessionMinutes(act, sessionChoicesMin[which])
                    d.dismiss()
                    onChanged()
                }
                .setNeutralButton(AppLang.t("مدت دلخواه…", "Custom…")) { _, _ -> askCustomMinutes(act, onChanged) }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
        }
        if (PinStore.hasPin(act) && !sessionOpen(act)) unlock(act) { show() } else show()
    }

    private fun askCustomMinutes(act: AppCompatActivity, onChanged: () -> Unit) {
        val input = android.widget.EditText(act).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            hint = AppLang.t("دقیقه (۱ تا ۱۴۴۰)", "Minutes (1–1440)")
            setText(sessionMinutes(act).toString())
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("مدت دلخواه (دقیقه)", "Custom duration (minutes)"))
            .setView(input)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val v = input.text.toString().trim().toIntOrNull()
                if (v == null || v !in 1..1440) {
                    Toast.makeText(act, AppLang.t("عددی بین ۱ تا ۱۴۴۰ وارد کنید.", "Enter a number from 1 to 1440."), Toast.LENGTH_SHORT).show()
                } else {
                    setSessionMinutes(act, v)
                    onChanged()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** آیا این کانال الان پشت قفل است؟ کانال ۱۸+ همیشه رمز می‌خواهد. */
    fun isLocked(ctx: Context, item: SatItem): Boolean =
        (item.info.adult || item.info.category.id in lockedCategories(ctx)) && !sessionOpen(ctx)

    // ------------------------------------------------------------------ کانال‌های ۱۸+ (فقط بزرگسالان، پیش‌فرض خاموش)

    /** آیا بزرگسال نمایش کانال‌های ۱۸+ را روشن کرده؟ (پیش‌فرض: خاموش) */
    fun adultEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("adult_on", false)

    private fun setAdult(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("adult_on", v).apply()

    /** کانال‌های ۱۸+ فقط تا پایان «مدت باز ماندن» (پیش‌فرض ۱ ساعت) بعد از وارد کردن رمز برنامه در فهرست دیده می‌شوند. */
    fun adultVisible(ctx: Context): Boolean = adultEnabled(ctx) && sessionOpen(ctx)

    /**
     * روشن/خاموش‌کردن کانال‌های ۱۸+. روشن‌کردن هشدار سنی و رمز برنامه می‌خواهد؛ وقتی روشن است،
     * «نمایش با رمز» آن‌ها را به‌اندازهٔ «مدت باز ماندن» در فهرست نشان می‌دهد. [onChanged] بعد از هر تغییر صدا زده می‌شود.
     */
    fun showAdultSettings(act: AppCompatActivity, onChanged: () -> Unit) {
        if (adultEnabled(act)) {
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("🔞 کانال‌های ۱۸+", "🔞 18+ channels"))
                .setItems(arrayOf(
                    AppLang.t("🔓 نمایش با رمز (${durationText(sessionMinutes(act))})", "🔓 Show with PIN (${durationText(sessionMinutes(act))})"),
                    AppLang.t("⏱ مدت باز ماندن: ${durationText(sessionMinutes(act))}", "⏱ Stay-open time: ${durationText(sessionMinutes(act))}"),
                    AppLang.t("🔒 همین الان قفل شود", "🔒 Lock now"),
                    AppLang.t("🚫 خاموش‌کردن کانال‌های ۱۸+", "🚫 Turn 18+ channels off")
                )) { _, which ->
                    when (which) {
                        0 -> unlock(act) { onChanged() }
                        1 -> showSessionDialog(act) { onChanged() }
                        2 -> { lockNow(act); onChanged() }
                        3 -> { setAdult(act, false); onChanged() }
                    }
                }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
            return
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🔞 کانال‌های ۱۸+ (فقط بزرگسالان)", "🔞 18+ channels (adults only)"))
            .setMessage(AppLang.t(
                "این کانال‌ها محتوای مخصوص بزرگسالان دارند و فقط برای افراد ۱۸ سال به بالا هستند.\n" +
                    "• روشن‌کردن رمز برنامه می‌خواهد (اگر رمز ندارید، اول ساخته می‌شود).\n" +
                    "• بعد از روشن‌شدن، هر بار برای دیدنشان باید رمز را وارد کنید (پیش‌فرض ۱ ساعت باز می‌ماند؛ مدتش را خودتان تعیین می‌کنید).\n" +
                    "• مسئولیت استفاده با خود کاربر است و قوانین کشور شما برعهدهٔ شماست.",
                "These channels contain adult content and are only for people aged 18 or over.\n" +
                    "• Turning them on needs the app PIN (one is created first if you have none).\n" +
                    "• Once on, you must enter the PIN each time to see them (stays open for 1 hour by default; you choose the duration).\n" +
                    "• Use is your own responsibility, and your country's laws are yours to follow."
            ))
            .setPositiveButton(AppLang.t("من ۱۸ سال یا بیشتر دارم", "I am 18 or older")) { _, _ ->
                unlock(act) { setAdult(act, true); onChanged() }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** رمز را می‌پرسد و در صورت درست‌بودن [onOk] را اجرا می‌کند. اگر رمز برنامه ساخته نشده، اول ساخته می‌شود. */
    fun unlock(act: AppCompatActivity, onOk: () -> Unit) {
        if (!PinStore.hasPin(act)) {
            Toast.makeText(
                act,
                AppLang.t("برای قفل والدین اول یک رمز برنامه بسازید.", "Create an app PIN first for the parental lock."),
                Toast.LENGTH_LONG
            ).show()
            PinDialogs.setNewPin(act) { if (PinStore.hasPin(act)) { markUnlocked(act); onOk() } }
            return
        }
        PinDialogs.askCurrentPin(act) {
            markUnlocked(act)
            onOk()
        }
    }

    /** پنجرهٔ انتخاب دسته‌های قفل‌شده؛ تغییر وقتی قفلی فعال است رمز می‌خواهد. */
    fun showSettings(act: AppCompatActivity, onChanged: () -> Unit) {
        val cats = SatCategory.values().filter { it != SatCategory.OTHER }
        val before = lockedCategories(act)
        val checked = BooleanArray(cats.size) { cats[it].id in before }
        val show = {
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("🔒 قفل والدین", "🔒 Parental lock"))
                .setMultiChoiceItems(
                    cats.map { it.icon + " " + it.title(AppLang.isEnglish) }.toTypedArray(), checked
                ) { _, i, v -> checked[i] = v }
                .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                    val ids = cats.filterIndexed { i, _ -> checked[i] }.map { it.id }.toSet()
                    if (ids.isNotEmpty() && !PinStore.hasPin(act)) {
                        unlock(act) { setLocked(act, ids); onChanged() }
                    } else {
                        setLocked(act, ids)
                        onChanged()
                    }
                }
                .setNeutralButton(AppLang.t("⏱ مدت باز ماندن", "⏱ Stay-open time")) { _, _ -> showSessionDialog(act) { onChanged() } }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
        // وقتی از قبل قفلی هست، تغییرش با رمز است (تا کودک نتواند قفل را بردارد)
        if (before.isNotEmpty() && !sessionOpen(act)) unlock(act) { show() } else show()
    }
}


/** منطق خالص قفل والدین (بدون اندروید؛ با SatParentalTest آزموده می‌شود). */
object SatParentalMath {
    const val DEFAULT_SESSION_MIN = 60
    val CHOICES_MIN: List<Int> = listOf(10, 30, 60, 120, 240, 480, 720)

    /** آیا [now] داخل بازهٔ [unlockedAt] تا [unlockedAt]+[minutes] دقیقه است؟ اگر ساعت گوشی به عقب برگردد، قفل بسته می‌ماند. */
    fun isOpenAt(unlockedAt: Long, now: Long, minutes: Int): Boolean =
        unlockedAt > 0L && now >= unlockedAt && now - unlockedAt < minutes * 60_000L
}
