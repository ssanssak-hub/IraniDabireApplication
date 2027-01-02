package com.example.persianfontkeyboard

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.example.persianfontkeyboard.security.AppLock
import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.security.PinDialogs
import com.example.persianfontkeyboard.security.PinStore

/**
 * قفل والدین برای «پخش زنده شبکه‌های تلویزیونی و رادیویی».
 *
 * دسته‌هایی که کاربر انتخاب می‌کند (مثلاً «کودک» یا «اخبار») فقط با «رمز برنامه» (همان رمز بخش امنیت) باز می‌شوند.
 * بعد از وارد کردن رمز درست، برای همهٔ دسته‌های قفل‌شده به‌اندازهٔ «مدت باز ماندن» باز می‌ماند؛ این مدت را کاربر
 * انتخاب می‌کند (پیش‌فرض ۱ ساعت) و بر پایهٔ ساعت خودِ گوشی کاربر شمرده می‌شود.
 * دو حالت ویژه هم هست: «تا زمانی که خودم قفل کنم» (باز می‌ماند تا دکمهٔ قفل یا بسته‌شدن کامل برنامه) و
 * «نامحدود» (باز می‌ماند تا کاربر خودش دستی قفل کند، حتی با بسته و باز شدن برنامه).
 * رمز و محدودیت‌های اشتباه‌زدن را همان [PinStore] مدیریت می‌کند؛ این‌جا رمز جداگانه‌ای ذخیره نمی‌شود.
 */
object TvrParental {

    private const val PREFS = "sat_parental"
    /** مدت پیش‌فرض باز ماندن بعد از وارد کردن رمز: ۱ ساعت. */
    const val DEFAULT_SESSION_MIN = TvrParentalMath.DEFAULT_SESSION_MIN

    /** حالت‌های ویژهٔ «مدت باز ماندن» (به‌جای دقیقه). */
    const val UNLIMITED = TvrParentalMath.UNLIMITED
    const val UNTIL_LOCK = TvrParentalMath.UNTIL_LOCK

    /** گزینه‌های «مدت باز ماندن» به دقیقه. */
    val sessionChoicesMin: List<Int> = TvrParentalMath.CHOICES_MIN

    /** همهٔ گزینه‌های پنجره: دقیقه‌ها، سپس «تا قفل دستی» و «نامحدود». */
    private val allChoices: List<Int> = sessionChoicesMin + listOf(UNTIL_LOCK, UNLIMITED)

    @Volatile private var unlockedAt = -1L

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lockedCategories(ctx: Context): Set<String> = prefs(ctx).getStringSet("cats", emptySet())!!.toSet()

    private fun setLocked(ctx: Context, ids: Set<String>) = prefs(ctx).edit().putStringSet("cats", ids).apply()

    /** مدت باز ماندن (دقیقه)؛ پیش‌فرض ۶۰. مقدار [UNLIMITED] یا [UNTIL_LOCK] هم ممکن است. */
    fun sessionMinutes(ctx: Context): Int {
        val v = prefs(ctx).getInt("session_min", DEFAULT_SESSION_MIN)
        return if (v == UNLIMITED || v == UNTIL_LOCK) v else v.coerceIn(1, 1440)
    }

    private fun setSessionMinutes(ctx: Context, v: Int) {
        val ok = if (v == UNLIMITED || v == UNTIL_LOCK) v else v.coerceIn(1, 1440)
        prefs(ctx).edit().putInt("session_min", ok).apply()
    }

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
    fun isOpenAt(unlockedAt: Long, now: Long, minutes: Int): Boolean = TvrParentalMath.isOpenAt(unlockedAt, now, minutes)

    private fun sessionOpen(ctx: Context): Boolean {
        val mode = sessionMinutes(ctx)
        if (mode == UNTIL_LOCK) {
            // فقط پروندهٔ حافظه: با بسته‌شدن کامل برنامه (و از بین رفتن پردازش) دوباره قفل می‌شود
            return isOpenAt(unlockedAt, System.currentTimeMillis(), mode)
        }
        return isOpenAt(unlockStamp(ctx), System.currentTimeMillis(), mode)
    }

    /** «۱۰ دقیقه»، «۱ ساعت»، «۲ ساعت و ۳۰ دقیقه»، «تا قفل دستی»، «نامحدود». */
    fun durationText(min: Int): String {
        val en = AppLang.isEnglish
        if (min == UNLIMITED) return if (en) "Unlimited" else "نامحدود"
        if (min == UNTIL_LOCK) return if (en) "Until I lock it" else "تا زمانی که خودم قفل کنم"
        fun n(i: Int) = if (en) i.toString() else TehranTime.faDigits(i.toString())
        val h = min / 60
        val m = min % 60
        return when {
            h == 0 -> if (en) "$m minutes" else "${n(m)} دقیقه"
            m == 0 -> if (en) (if (h == 1) "1 hour" else "$h hours") else "${n(h)} ساعت"
            else -> if (en) "$h h $m min" else "${n(h)} ساعت و ${n(m)} دقیقه"
        }
    }

    private fun choiceLabel(v: Int): String = when (v) {
        UNTIL_LOCK -> AppLang.t(
            "🔓 تا زمانی که خودم قفل کنم (با بستن کامل برنامه هم قفل می‌شود)",
            "🔓 Until I lock it (also locks when the app is fully closed)"
        )
        UNLIMITED -> AppLang.t(
            "♾ نامحدود (فقط با قفل دستی بسته می‌شود؛ مراقب باشید)",
            "♾ Unlimited (closes only when you lock it manually; be careful)"
        )
        else -> durationText(v)
    }

    /** پنجرهٔ انتخاب «مدت باز ماندن»؛ تغییرش رمز می‌خواهد (تا کودک نتواند مدت را زیاد کند). */
    fun showSessionDialog(act: AppCompatActivity, onChanged: () -> Unit) {
        val show = {
            val cur = sessionMinutes(act)
            val labels = allChoices.map { choiceLabel(it) }.toTypedArray()
            val sel = allChoices.indexOf(cur).let { if (it < 0) allChoices.indexOf(DEFAULT_SESSION_MIN) else it }
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("⏱ مدت باز ماندن بعد از وارد کردن رمز", "⏱ How long it stays open after the PIN"))
                .setSingleChoiceItems(labels, sel) { d, which ->
                    setSessionMinutes(act, allChoices[which])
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
            val cur = sessionMinutes(act)
            setText((if (cur > 0) cur else DEFAULT_SESSION_MIN).toString())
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
    fun isLocked(ctx: Context, item: StreamItem): Boolean =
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
                    "• بعد از روشن‌شدن، هر بار برای دیدنشان باید رمز را وارد کنید (پیش‌فرض ۱ ساعت باز می‌ماند؛ مدتش را خودتان تعیین می‌کنید، حتی «نامحدود» یا «تا قفل دستی»).\n" +
                    "• مسئولیت استفاده با خود کاربر است و قوانین کشور شما برعهدهٔ شماست.",
                "These channels contain adult content and are only for people aged 18 or over.\n" +
                    "• Turning them on needs the app PIN (one is created first if you have none).\n" +
                    "• Once on, you must enter the PIN each time to see them (stays open for 1 hour by default; you choose the duration, even “Unlimited” or “Until I lock it”).\n" +
                    "• Use is your own responsibility, and your country's laws are yours to follow."
            ))
            .setPositiveButton(AppLang.t("من ۱۸ سال یا بیشتر دارم", "I am 18 or older")) { _, _ ->
                unlock(act) { setAdult(act, true); onChanged() }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** امضای setNewPin در APKهای قدیم و جدید فرق دارد (پارامتر duress)، پس با reflection صدا زده می‌شود. */
    private fun setNewPin(act: AppCompatActivity, onDone: () -> Unit) {
        val method = PinDialogs.javaClass.methods.first { it.name == "setNewPin" }
        if (method.parameterTypes.size == 3) method.invoke(PinDialogs, act, false, onDone)
        else method.invoke(PinDialogs, act, onDone)
    }

    /** رمز را می‌پرسد و در صورت درست‌بودن [onOk] را اجرا می‌کند. اگر رمز برنامه ساخته نشده، اول ساخته می‌شود. */
    fun unlock(act: AppCompatActivity, onOk: () -> Unit) {
        if (!PinStore.hasPin(act)) {
            Toast.makeText(
                act,
                AppLang.t("برای قفل والدین اول یک رمز برنامه بسازید.", "Create an app PIN first for the parental lock."),
                Toast.LENGTH_LONG
            ).show()
            setNewPin(act) { if (PinStore.hasPin(act)) { markUnlocked(act); onOk() } }
            return
        }
        val withPin = {
            PinDialogs.askCurrentPin(act) {
                markUnlocked(act)
                onOk()
            }
        }
        if (!biometricOn(act) || !AppLock.biometricAvailable(act)) {
            withPin()
            return
        }
        // اثر انگشت/چهره فقط اگر کاربر خودش روشنش کرده باشد؛ رمز همیشه در دسترس است
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                markUnlocked(act)
                onOk()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON || errorCode == BiometricPrompt.ERROR_LOCKOUT ||
                    errorCode == BiometricPrompt.ERROR_LOCKOUT_PERMANENT
                ) withPin()
            }
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(AppLang.t("قفل والدین", "Parental lock"))
            .setNegativeButtonText(AppLang.t("وارد کردن رمز", "Use PIN"))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        try {
            BiometricPrompt(act, ContextCompat.getMainExecutor(act), callback).authenticate(info)
        } catch (_: Exception) {
            withPin()
        }
    }

    private fun bioPrefs(c: Context) = c.applicationContext.getSharedPreferences("tvr_plus", Context.MODE_PRIVATE)

    fun biometricOn(c: Context): Boolean = bioPrefs(c).getBoolean("parent_bio", false)

    /** روشن‌کردن فقط با رمز برنامه؛ خاموش‌کردن آزاد است (سخت‌گیرتر می‌شود). */
    fun toggleBiometric(act: AppCompatActivity) {
        fun set(on: Boolean) {
            bioPrefs(act).edit().putBoolean("parent_bio", on).apply()
            Toast.makeText(
                act,
                if (on) AppLang.t("روشن شد؛ هر اثر انگشتِ ثبت‌شده در گوشی قفل را باز می‌کند", "On: any fingerprint enrolled on this phone opens the lock")
                else AppLang.t("خاموش شد", "Off"),
                Toast.LENGTH_LONG
            ).show()
        }
        if (biometricOn(act)) set(false)
        else if (!AppLock.biometricAvailable(act) || !PinStore.hasPin(act))
            Toast.makeText(act, AppLang.t("اول رمز برنامه و اثر انگشت گوشی را تنظیم کنید", "Set up the app PIN and phone biometrics first"), Toast.LENGTH_LONG).show()
        else PinDialogs.askCurrentPin(act) { set(true) }
    }

    /** پنجرهٔ انتخاب دسته‌های قفل‌شده؛ تغییر وقتی قفلی فعال است رمز می‌خواهد. */
    fun showSettings(act: AppCompatActivity, onChanged: () -> Unit) {
        val cats = StreamCategory.values().filter { it != StreamCategory.OTHER }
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


/** منطق خالص قفل والدین (بدون اندروید؛ با TvrParentalTest آزموده می‌شود). */
object TvrParentalMath {
    const val DEFAULT_SESSION_MIN = 60
    val CHOICES_MIN: List<Int> = listOf(10, 30, 60, 120, 240, 480, 720)

    /** مقدار ویژه: هیچ‌وقت خودکار قفل نمی‌شود (فقط قفل دستی). */
    const val UNLIMITED = -1

    /** مقدار ویژه: تا قفل دستی؛ با بسته‌شدن کامل برنامه هم قفل می‌شود (این را [TvrParental] اعمال می‌کند). */
    const val UNTIL_LOCK = -2

    /**
     * آیا [now] داخل بازهٔ [unlockedAt] تا [unlockedAt]+[minutes] دقیقه است؟ اگر ساعت گوشی به عقب برگردد، قفل بسته می‌ماند.
     * برای [UNLIMITED] و [UNTIL_LOCK] بازه پایان ندارد؛ فقط باید رمز یک بار زده شده باشد و ساعت به عقب نرفته باشد.
     */
    fun isOpenAt(unlockedAt: Long, now: Long, minutes: Int): Boolean {
        if (unlockedAt <= 0L || now < unlockedAt) return false
        if (minutes == UNLIMITED || minutes == UNTIL_LOCK) return true
        return now - unlockedAt < minutes * 60_000L
    }
}
