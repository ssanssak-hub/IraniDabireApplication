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
 * بعد از وارد کردن رمز درست، ۱۰ دقیقه برای همهٔ دسته‌های قفل‌شده باز می‌ماند.
 * رمز و محدودیت‌های اشتباه‌زدن را همان [PinStore] مدیریت می‌کند؛ این‌جا رمز جداگانه‌ای ذخیره نمی‌شود.
 */
object SatParental {

    private const val PREFS = "sat_parental"
    private const val SESSION_MS = 10L * 60_000L

    @Volatile private var unlockedAt = 0L

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lockedCategories(ctx: Context): Set<String> = prefs(ctx).getStringSet("cats", emptySet())!!.toSet()

    private fun setLocked(ctx: Context, ids: Set<String>) = prefs(ctx).edit().putStringSet("cats", ids).apply()

    private fun sessionOpen() = System.currentTimeMillis() - unlockedAt < SESSION_MS

    /** آیا این کانال الان پشت قفل است؟ کانال ۱۸+ همیشه رمز می‌خواهد. */
    fun isLocked(ctx: Context, item: SatItem): Boolean =
        (item.info.adult || item.info.category.id in lockedCategories(ctx)) && !sessionOpen()

    // ------------------------------------------------------------------ کانال‌های ۱۸+ (فقط بزرگسالان، پیش‌فرض خاموش)

    /** آیا بزرگسال نمایش کانال‌های ۱۸+ را روشن کرده؟ (پیش‌فرض: خاموش) */
    fun adultEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("adult_on", false)

    private fun setAdult(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("adult_on", v).apply()

    /** کانال‌های ۱۸+ فقط تا ۱۰ دقیقه بعد از وارد کردن رمز برنامه در فهرست دیده می‌شوند. */
    fun adultVisible(ctx: Context): Boolean = adultEnabled(ctx) && sessionOpen()

    /**
     * روشن/خاموش‌کردن کانال‌های ۱۸+. روشن‌کردن هشدار سنی و رمز برنامه می‌خواهد؛ وقتی روشن است،
     * «نمایش با رمز» آن‌ها را ۱۰ دقیقه در فهرست نشان می‌دهد. [onChanged] بعد از هر تغییر صدا زده می‌شود.
     */
    fun showAdultSettings(act: AppCompatActivity, onChanged: () -> Unit) {
        if (adultEnabled(act)) {
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("🔞 کانال‌های ۱۸+", "🔞 18+ channels"))
                .setItems(arrayOf(
                    AppLang.t("🔓 نمایش با رمز (۱۰ دقیقه)", "🔓 Show with PIN (10 minutes)"),
                    AppLang.t("🚫 خاموش‌کردن کانال‌های ۱۸+", "🚫 Turn 18+ channels off")
                )) { _, which ->
                    when (which) {
                        0 -> unlock(act) { onChanged() }
                        1 -> { setAdult(act, false); onChanged() }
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
                    "• بعد از روشن‌شدن، هر بار برای دیدنشان باید رمز را وارد کنید (۱۰ دقیقه باز می‌ماند).\n" +
                    "• مسئولیت استفاده با خود کاربر است و قوانین کشور شما برعهدهٔ شماست.",
                "These channels contain adult content and are only for people aged 18 or over.\n" +
                    "• Turning them on needs the app PIN (one is created first if you have none).\n" +
                    "• Once on, you must enter the PIN each time to see them (stays open for 10 minutes).\n" +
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
            PinDialogs.setNewPin(act) { if (PinStore.hasPin(act)) { unlockedAt = System.currentTimeMillis(); onOk() } }
            return
        }
        PinDialogs.askCurrentPin(act) {
            unlockedAt = System.currentTimeMillis()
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
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
        // وقتی از قبل قفلی هست، تغییرش با رمز است (تا کودک نتواند قفل را بردارد)
        if (before.isNotEmpty() && !sessionOpen()) unlock(act) { show() } else show()
    }
}
