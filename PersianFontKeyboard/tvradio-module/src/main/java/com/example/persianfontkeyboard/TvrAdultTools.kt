package com.example.persianfontkeyboard

import android.content.ClipboardManager
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File

/**
 * «🧰 ابزارهای ۱۸+»: پنج امکان اختیاری برای کانال‌های ۱۸+ (فقط وقتی بزرگسال حالت ۱۸+ را با رمز روشن کرده).
 * هیچ‌کدام اجباری نیست؛ همه در همین پنجره روشن/خاموش می‌شوند و پیش‌فرضِ کارهای اضافه «خاموش» است.
 *
 *  ۱) لیست‌های اینترنتی من: آدرس هر فایل M3U (مثلاً فایل خام گیت‌هاب خودتان)؛ با هر به‌روزرسانی خوانده می‌شود
 *     و اگر در دسترس نبود، نسخهٔ ذخیره‌شده و کانال‌های همراه برنامه پابرجا می‌مانند.
 *  ۲) چسباندن لیست: هر متنی (حتی خراب و چسبیده) تفکیک و ذخیره می‌شود ([TvrPasteParser]).
 *  ۳) تست همهٔ کانال‌های ۱۸+ و پنهان‌کردن اختیاریِ مرده‌ها.
 *  ۴) حریم خصوصی: ثبت‌نشدن در «اخیر»، جلوگیری از اسکرین‌شات، قفل با رفتن از برنامه ([TvrAdultPrivacy]).
 *  ۵) علاقه‌مندی‌های ۱۸+ جدا از علاقه‌مندی‌های عادی.
 */
object TvrAdultTools {

    private const val PREFS = "sat_adult_tools"
    const val GROUP = "XXX 18+"

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------------ تنظیمات

    /** کانال‌های همراه برنامه (assets/sat_adult_extra.m3u) استفاده شوند؟ پیش‌فرض روشن. */
    fun builtinExtra(c: Context): Boolean = p(c).getBoolean("builtin_extra", true)
    fun setBuiltinExtra(c: Context, v: Boolean) = p(c).edit().putBoolean("builtin_extra", v).apply()

    /** کانال‌های مردهٔ ۱۸+ (پس از «تست») از فهرست پنهان شوند؟ پیش‌فرض خاموش. */
    fun hideDeadAdult(c: Context): Boolean = p(c).getBoolean("hide_dead", false)
    fun setHideDeadAdult(c: Context, v: Boolean) = p(c).edit().putBoolean("hide_dead", v).apply()

    /** کانال‌های ۱۸+ در «آخرین دیده‌شده» ثبت نشوند. پیش‌فرض خاموش. */
    fun noHistory(c: Context): Boolean = p(c).getBoolean("no_history", false)
    fun setNoHistory(c: Context, v: Boolean) = p(c).edit().putBoolean("no_history", v).apply()

    /** اسکرین‌شات و تصویر در فهرست برنامه‌های اخیر برای صفحه‌های ۱۸+ بسته شود. پیش‌فرض خاموش. */
    fun secureScreen(c: Context): Boolean = p(c).getBoolean("secure_screen", false)
    fun setSecureScreen(c: Context, v: Boolean) = p(c).edit().putBoolean("secure_screen", v).apply()

    /** با رفتن از برنامه حالت ۱۸+ قفل شود و دوباره رمز بخواهد. پیش‌فرض خاموش. */
    fun lockOnLeave(c: Context): Boolean = p(c).getBoolean("lock_on_leave", false)
    fun setLockOnLeave(c: Context, v: Boolean) = p(c).edit().putBoolean("lock_on_leave", v).apply()

    /** علاقه‌مندی‌های ۱۸+ در فهرست جدا نشان داده شوند (نه کنار ⭐ عادی). پیش‌فرض خاموش. */
    fun separateFavs(c: Context): Boolean = p(c).getBoolean("separate_favs", false)
    fun setSeparateFavs(c: Context, v: Boolean) = p(c).edit().putBoolean("separate_favs", v).apply()

    // ------------------------------------------------------------------ لیست‌های اینترنتی (۱) و چسبانده‌شده (۲)

    fun remoteLists(c: Context): List<String> =
        p(c).getString("remote", "")!!.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    private fun setRemoteLists(c: Context, l: List<String>) = p(c).edit().putString("remote", l.distinct().joinToString("\n")).apply()

    fun addRemoteList(c: Context, url: String): Boolean {
        val u = url.trim()
        if (!Regex("(?i)^https?://\\S+$").matches(u)) return false
        setRemoteLists(c, remoteLists(c) + u)
        return true
    }

    fun removeRemoteList(c: Context, url: String) = setRemoteLists(c, remoteLists(c).filter { it != url })

    /** فایل کانال‌های چسبانده‌شده؛ در حافظهٔ خصوصی برنامه می‌ماند. */
    fun userFile(c: Context): File = File(c.applicationContext.filesDir, "sat_adult_user.m3u")

    fun userText(c: Context): String = try { userFile(c).takeIf { it.isFile }?.readText() ?: "" } catch (_: Exception) { "" }

    fun userChannelCount(c: Context): Int = TvrPasteParser.parse(userText(c)).channels.size

    fun clearUserChannels(c: Context) { try { userFile(c).delete() } catch (_: Exception) { } }

    /** نتیجهٔ [addPasted]: تعداد کانال تازه، کانال تکراری، لیست اینترنتی تازه. */
    class AddResult(val newChannels: Int, val duplicates: Int, val newLists: Int)

    /** متن چسبانده‌شده را تفکیک می‌کند؛ کانال‌ها در فایل کاربر و پلی‌لیست‌ها در لیست‌های اینترنتی ذخیره می‌شوند. */
    fun addPasted(c: Context, text: String): AddResult? {
        val r = TvrPasteParser.parse(text)
        if (r.isEmpty) return null
        val before = TvrPasteParser.parse(userText(c)).channels.map { it.url }.toSet()
        val fresh = r.channels.filter { it.url !in before }
        if (fresh.isNotEmpty()) userFile(c).writeText(TvrPasteParser.merge(userText(c), fresh, GROUP))
        val oldLists = remoteLists(c).toSet()
        val newLists = r.playlists.filter { it !in oldLists }
        if (newLists.isNotEmpty()) setRemoteLists(c, remoteLists(c) + newLists)
        return AddResult(fresh.size, r.channels.size - fresh.size, newLists.size)
    }

    // ------------------------------------------------------------------ منطق خالص برای نما

    /** کانال ۱۸+ مرده که کاربر خواسته پنهان شود؟ */
    fun shouldHideDead(c: Context, item: StreamItem): Boolean =
        item.info.adult && hideDeadAdult(c) && TvrHealth.itemState(c, item) == TvrHealth.DEAD

    // ------------------------------------------------------------------ پنجره‌ها

    private fun n(i: Int): String = if (AppLang.isEnglish) i.toString() else TehranTime.faDigits(i.toString())
    private fun tick(on: Boolean) = if (on) "✅ " else "⬜ "
    private fun toast(act: Context, s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()

    /**
     * پنجرهٔ اصلی. [reload] منبع‌ها را دوباره می‌خواند (پس از افزودن لیست/کانال)، [refresh] فقط فهرست روی صفحه را از نو می‌چیند.
     */
    fun showDialog(act: AppCompatActivity, reload: () -> Unit, refresh: () -> Unit) {
        if (!TvrParental.adultEnabled(act)) {
            toast(act, AppLang.t("اول «کانال‌های ۱۸+» را روشن کنید.", "Turn on “18+ channels” first."))
            TvrParental.showAdultSettings(act) { reload() }
            return
        }
        if (!TvrParental.adultVisible(act)) {
            TvrParental.unlock(act) { showDialog(act, reload, refresh) }
            return
        }
        val remote = remoteLists(act)
        val mine = userChannelCount(act)
        val labels = arrayOf(
            AppLang.t("📋 چسباندن لیست یا کانال (متن M3U)…", "📋 Paste a list or channels (M3U text)…"),
            AppLang.t("🌐 لیست‌های اینترنتی من (${n(remote.size)})…", "🌐 My online lists (${remote.size})…"),
            tick(builtinExtra(act)) + AppLang.t("📦 کانال‌های همراه برنامه", "📦 Channels built into the app"),
            AppLang.t("🩺 تست همهٔ کانال‌های ۱۸+ همین حالا", "🩺 Test all 18+ channels now"),
            tick(hideDeadAdult(act)) + AppLang.t("🙈 پنهان‌کردن کانال‌های مردهٔ ۱۸+ (پس از تست)", "🙈 Hide dead 18+ channels (after a test)"),
            AppLang.t("🔒 حریم خصوصی…", "🔒 Privacy…"),
            tick(separateFavs(act)) + AppLang.t("⭐ علاقه‌مندی‌های ۱۸+ جدا از علاقه‌مندی‌های عادی", "⭐ Keep 18+ favorites separate from normal favorites"),
            AppLang.t("🗑 پاک‌کردن کانال‌های چسبانده‌شده (${n(mine)})", "🗑 Delete pasted channels ($mine)")
        )
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🧰 ابزارهای ۱۸+ (همه اختیاری)", "🧰 18+ tools (all optional)"))
            .setItems(labels) { _, which ->
                val again = { showDialog(act, reload, refresh) }
                when (which) {
                    0 -> showPaste(act, "", reload, again)
                    1 -> showRemoteLists(act, reload, again)
                    2 -> { setBuiltinExtra(act, !builtinExtra(act)); reload(); again() }
                    3 -> runTest(act, refresh, again)
                    4 -> { setHideDeadAdult(act, !hideDeadAdult(act)); refresh(); again() }
                    5 -> showPrivacy(act, refresh, again)
                    6 -> { setSeparateFavs(act, !separateFavs(act)); refresh(); again() }
                    7 -> confirmClearUser(act, reload, again)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ---- ۲) چسباندن

    private fun showPaste(act: AppCompatActivity, prefill: String, reload: () -> Unit, back: () -> Unit) {
        val input = EditText(act).apply {
            hint = AppLang.t("متن M3U، یا نام و آدرس‌ها را اینجا بچسبانید (حتی اگر به‌هم چسبیده باشند)", "Paste M3U text, or names and URLs (even if glued together)")
            minLines = 6
            maxLines = 12
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            textDirection = android.view.View.TEXT_DIRECTION_LTR
            setText(prefill)
        }
        val pad = (16 * act.resources.displayMetrics.density).toInt()
        val box = FrameLayout(act).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("📋 چسباندن لیست", "📋 Paste a list"))
            .setView(box)
            .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ ->
                val r = try { addPasted(act, input.text.toString()) } catch (_: Exception) { null }
                if (r == null) {
                    toast(act, AppLang.t("آدرس پخشی پیدا نشد (باید با http یا https شروع شود).", "No stream URL found (it must start with http or https)."))
                } else {
                    toast(act, AppLang.t(
                        "${n(r.newChannels)} کانال تازه و ${n(r.newLists)} لیست اینترنتی تازه افزوده شد" + (if (r.duplicates > 0) " (${n(r.duplicates)} تکراری رد شد)" else "") + ".",
                        "${r.newChannels} new channel(s) and ${r.newLists} new online list(s) added" + (if (r.duplicates > 0) " (${r.duplicates} duplicate(s) skipped)" else "") + "."
                    ))
                    reload()
                }
                back()
            }
            .setNeutralButton(AppLang.t("از کلیپ‌بورد", "From clipboard")) { _, _ ->
                val clip = try {
                    (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(act)?.toString().orEmpty()
                } catch (_: Exception) { "" }
                if (clip.isBlank()) toast(act, AppLang.t("کلیپ‌بورد خالی است.", "The clipboard is empty."))
                showPaste(act, clip, reload, back)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> back() }
            .showStyled()
    }

    private fun confirmClearUser(act: AppCompatActivity, reload: () -> Unit, back: () -> Unit) {
        if (userChannelCount(act) == 0) { toast(act, AppLang.t("کانال چسبانده‌شده‌ای نیست.", "There are no pasted channels.")); back(); return }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("کانال‌های چسبانده‌شده پاک شوند؟", "Delete the pasted channels?"))
            .setMessage(AppLang.t("لیست‌های اینترنتی و بقیهٔ کانال‌ها دست‌نخورده می‌مانند.", "Online lists and other channels are kept."))
            .setPositiveButton(AppLang.t("پاک کن", "Delete")) { _, _ -> clearUserChannels(act); reload(); back() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> back() }
            .showStyled()
    }

    // ---- ۱) لیست‌های اینترنتی

    private fun showRemoteLists(act: AppCompatActivity, reload: () -> Unit, back: () -> Unit) {
        val urls = remoteLists(act)
        val labels = (urls.map { "🌐 " + it } + AppLang.t("➕ افزودن آدرس لیست…", "➕ Add a list URL…")).toTypedArray()
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🌐 لیست‌های اینترنتی من", "🌐 My online lists"))
            .setItems(labels) { _, which ->
                if (which == urls.size) {
                    askUrl(act, reload) { showRemoteLists(act, reload, back) }
                } else {
                    val u = urls[which]
                    AlertDialog.Builder(act)
                        .setTitle(AppLang.t("این لیست حذف شود؟", "Remove this list?"))
                        .setMessage(u)
                        .setPositiveButton(AppLang.t("حذف", "Remove")) { _, _ -> removeRemoteList(act, u); reload(); showRemoteLists(act, reload, back) }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> showRemoteLists(act, reload, back) }
                        .showStyled()
                }
            }
            .setNegativeButton(AppLang.t("بازگشت", "Back")) { _, _ -> back() }
            .showStyled()
    }

    private fun askUrl(act: AppCompatActivity, reload: () -> Unit, back: () -> Unit) {
        val input = EditText(act).apply {
            hint = "https://…/list.m3u"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            textDirection = android.view.View.TEXT_DIRECTION_LTR
        }
        val pad = (16 * act.resources.displayMetrics.density).toInt()
        val box = FrameLayout(act).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("آدرس فایل M3U", "M3U file URL"))
            .setView(box)
            .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ ->
                if (addRemoteList(act, input.text.toString())) reload()
                else toast(act, AppLang.t("آدرس باید با http یا https شروع شود.", "The URL must start with http or https."))
                back()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> back() }
            .showStyled()
    }

    // ---- ۳) تست

    private fun runTest(act: AppCompatActivity, refresh: () -> Unit, back: () -> Unit) {
        val items = TvrRepo.current.filter { it.info.adult }
        if (items.isEmpty()) { toast(act, AppLang.t("کانال ۱۸+ ای در فهرست نیست.", "There are no 18+ channels in the list.")); back(); return }
        var cancelled = false
        val status = TextView(act).apply {
            text = AppLang.t("در حال آزمون ${n(items.size)} کانال…", "Testing ${items.size} channels…")
            val pad = (20 * act.resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val progress = AlertDialog.Builder(act)
            .setTitle(AppLang.t("🩺 تست کانال‌های ۱۸+", "🩺 Testing 18+ channels"))
            .setView(status)
            .setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> cancelled = true }
            .showStyled()
        val app = act.applicationContext
        Thread {
            val r = try {
                TvrHealth.check(app, items, true, { cancelled || act.isFinishing || act.isDestroyed }, { done, total ->
                    act.runOnUiThread { status.text = AppLang.t("${n(done)} از ${n(total)} لینک آزموده شد…", "$done of $total links tested…") }
                })
            } catch (_: Throwable) { null }
            act.runOnUiThread {
                try { progress.dismiss() } catch (_: Throwable) { }
                if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                refresh()
                if (r == null) { toast(act, AppLang.t("آزمون انجام نشد.", "The test could not run.")); back(); return@runOnUiThread }
                val msg = when {
                    r.suspect -> AppLang.t("تقریباً همهٔ لینک‌ها باز نشدند؛ احتمالاً اینترنت یا VPN مشکل دارد، پس چیزی «مرده» ثبت نشد.", "Almost nothing opened; probably your internet or VPN, so nothing was marked dead.")
                    else -> AppLang.t("${n(r.ok)} لینک سالم، ${n(r.dead)} مرده، ${n(r.unknown)} نامعلوم.", "${r.ok} working, ${r.dead} dead, ${r.unknown} unknown.")
                }
                val b = AlertDialog.Builder(act)
                    .setTitle(AppLang.t("نتیجهٔ تست", "Test result"))
                    .setMessage(msg)
                    .setNegativeButton(AppLang.t("بستن", "Close")) { _, _ -> back() }
                if (r.dead > 0 && !hideDeadAdult(act)) {
                    b.setPositiveButton(AppLang.t("پنهان‌کردن مرده‌ها", "Hide dead ones")) { _, _ -> setHideDeadAdult(act, true); refresh(); back() }
                }
                b.showStyled()
            }
        }.start()
    }

    // ---- ۴) حریم خصوصی

    private fun showPrivacy(act: AppCompatActivity, refresh: () -> Unit, back: () -> Unit) {
        val labels = arrayOf(
            AppLang.t("🕘 کانال‌های ۱۸+ در «آخرین دیده‌شده» ثبت نشوند", "🕘 Don't record 18+ channels in “Recent”"),
            AppLang.t("📵 جلوگیری از اسکرین‌شات و پیش‌نمایش در برنامه‌های اخیر", "📵 Block screenshots and the recent-apps preview"),
            AppLang.t("🔒 با رفتن از برنامه، حالت ۱۸+ قفل شود", "🔒 Lock 18+ when I leave the app")
        )
        val checked = booleanArrayOf(noHistory(act), secureScreen(act), lockOnLeave(act))
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🔒 حریم خصوصی ۱۸+ (اختیاری)", "🔒 18+ privacy (optional)"))
            .setMultiChoiceItems(labels, checked) { _, i, on -> checked[i] = on }
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                setNoHistory(act, checked[0])
                setSecureScreen(act, checked[1])
                setLockOnLeave(act, checked[2])
                TvrAdultPrivacy.applySecure(act, checked[1] && TvrParental.adultVisible(act))
                refresh()
                back()
            }
            .setNeutralButton(AppLang.t("🗑 پاک‌کردن سابقهٔ ۱۸+", "🗑 Clear 18+ history")) { _, _ ->
                TvrStore.dropRecents(act) { key -> TvrRepo.find(key)?.info?.adult == true }
                refresh()
                toast(act, AppLang.t("سابقهٔ کانال‌های ۱۸+ پاک شد.", "18+ history cleared."))
                back()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel")) { _, _ -> back() }
            .showStyled()
    }
}
