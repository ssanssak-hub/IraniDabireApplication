package com.example.persianfontkeyboard

import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** پنجره‌های «گزارش به‌روزرسانی»، «تنظیمات به‌روزرسانی خودکار» و «مخزن‌های من» برای صفحهٔ تلویزیون و رادیو. */
object TvrUpdateUi {

    private fun n(i: Int) = TehranTime.faDigits(i.toString())
    private fun toast(a: AppCompatActivity, s: String) = Toast.makeText(a, s, Toast.LENGTH_LONG).show()
    private fun dp(a: AppCompatActivity, v: Int) = (v * a.resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------ گزارش

    fun reportText(r: TvrUpdateReport): String =
        TvrReportLogic.text(r, AppLang.isEnglish, { n(it) }, TehranTime.short(r.time))

    /** پنجرهٔ گزارش؛ دکمهٔ «تاریخچه» گزارش‌های قبلی را نشان می‌دهد. */
    fun showReport(act: AppCompatActivity, r: TvrUpdateReport) {
        if (act.isFinishing || act.isDestroyed) return
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("📊 گزارش به‌روزرسانی", "📊 Update report"))
            .setMessage(reportText(r))
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .setNeutralButton(AppLang.t("تاریخچه", "History")) { _, _ -> showHistory(act) }
            .showStyled()
    }

    fun showLast(act: AppCompatActivity) {
        val r = TvrUpdateState.lastReport(act)
        if (r == null) toast(act, AppLang.t("هنوز گزارشی نیست؛ یک بار «به‌روزرسانی لینک کانال‌ها» را بزنید", "No report yet; run “Update channel links” once"))
        else showReport(act, r)
    }

    private fun showHistory(act: AppCompatActivity) {
        val list = TvrUpdateState.reports(act)
        if (list.isEmpty()) { toast(act, AppLang.t("تاریخچه خالی است", "The history is empty")); return }
        val labels = list.map {
            TehranTime.short(it.time) + " • " + (if (it.auto) AppLang.t("خودکار", "auto") else AppLang.t("دستی", "manual")) +
                " • ✨" + n(it.refreshedChannels)
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("تاریخچهٔ به‌روزرسانی‌ها", "Update history"))
            .setItems(labels.toTypedArray()) { _, i -> showReport(act, list[i]) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** گزارش به‌روزرسانی پس‌زمینه‌ای که کاربر هنوز ندیده است (یک بار). */
    fun showUnseenIfAny(act: AppCompatActivity) {
        val r = TvrUpdateState.unseen(act) ?: return
        TvrUpdateState.markSeen(act)
        showReport(act, r)
    }

    // ------------------------------------------------------------------ تنظیمات

    /** [updateNow] دکمهٔ «همین حالا به‌روزرسانی» را اجرا می‌کند؛ [changed] بعد از هر تغییر صدا زده می‌شود. */
    fun showSettings(act: AppCompatActivity, updateNow: () -> Unit, changed: () -> Unit = {}) {
        val app = act.applicationContext
        fun onOff(b: Boolean) = if (b) AppLang.t("روشن", "on") else AppLang.t("خاموش", "off")
        val q = TvrHealth.quarantinedCount(app)
        val last = TvrUpdateSettings.lastBackground(app)
        val labels = arrayOf(
            AppLang.t("🔄 به‌روزرسانی خودکار روزانه: ", "🔄 Daily automatic update: ") + onOff(TvrUpdateSettings.autoEnabled(app)),
            AppLang.t("📶 شبکه: ", "📶 Network: ") +
                (if (TvrUpdateSettings.wifiOnly(app)) AppLang.t("فقط وای‌فای", "Wi-Fi only") else AppLang.t("وای‌فای یا اینترنت موبایل", "Wi-Fi or mobile data")),
            AppLang.t("🗑 حذف خودکار لینک‌های مرده: ", "🗑 Auto-remove dead links: ") + onOff(TvrUpdateSettings.autoRemoveDead(app)),
            AppLang.t("🔢 حذف پس از این‌همه بار مرده‌بودن پشت‌سرهم: ", "🔢 Remove after this many dead results in a row: ") + n(TvrUpdateSettings.deadThreshold(app)),
            AppLang.t("♻ بازگرداندن لینک‌های کنارگذاشته‌شده (${n(q)})", "♻ Restore set-aside links (${n(q)})"),
            AppLang.t("🔄 همین حالا به‌روزرسانی", "🔄 Update now"),
            AppLang.t("📊 گزارش آخرین به‌روزرسانی", "📊 Last update report")
        )
        val msg = AppLang.t(
            "روزی یک بار (وقتی شبکه و باتری مناسب است) لینک‌ها جمع و آزموده می‌شوند. آخرین اجرای خودکار: ",
            "Once a day (with a suitable network and battery) the links are collected and tested. Last automatic run: "
        ) + (if (last > 0) TehranTime.short(last) else AppLang.t("هنوز اجرا نشده", "not yet")) +
            AppLang.t("\nهر به‌روزرسانی چند مگابایت اینترنت مصرف می‌کند؛ اگر نگران حجم هستید «فقط وای‌فای» را بزنید.", "\nEach update uses a few MB; choose “Wi-Fi only” if data is a concern.")
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("⚙ به‌روزرسانی خودکار و لینک‌های مرده", "⚙ Auto-update and dead links"))
            .setMessage(msg)
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> { TvrUpdateSettings.setAutoEnabled(app, !TvrUpdateSettings.autoEnabled(app)); TvrUpdateScheduler.onSettingsChanged(app); changed(); showSettings(act, updateNow, changed) }
                    1 -> { TvrUpdateSettings.setWifiOnly(app, !TvrUpdateSettings.wifiOnly(app)); TvrUpdateScheduler.onSettingsChanged(app); changed(); showSettings(act, updateNow, changed) }
                    2 -> { TvrUpdateSettings.setAutoRemoveDead(app, !TvrUpdateSettings.autoRemoveDead(app)); changed(); showSettings(act, updateNow, changed) }
                    3 -> {
                        val c = TvrUpdateSettings.THRESHOLD_CHOICES
                        val i = c.indexOf(TvrUpdateSettings.deadThreshold(app))
                        TvrUpdateSettings.setDeadThreshold(app, c[(i + 1) % c.size])
                        changed(); showSettings(act, updateNow, changed)
                    }
                    4 -> {
                        val k = TvrHealth.restoreQuarantined(app)
                        Thread {
                            TvrRepo.rebuild(app)
                            act.runOnUiThread { toast(act, AppLang.t("${n(k)} لینک برگردانده شد", "${n(k)} links restored")); changed(); showSettings(act, updateNow, changed) }
                        }.start()
                    }
                    5 -> updateNow()
                    6 -> showLast(act)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ مخزن دلخواه

    fun showRepos(act: AppCompatActivity, changed: () -> Unit) {
        val repos = TvrCustomRepos.all(act)
        if (repos.isEmpty()) { showAddRepo(act, changed); return }
        val labels = repos.map { (if (it.enabled) "✅ " else "⏸ ") + it.title }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🗂 مخزن‌های من (گیت‌هاب / هاگینگ‌فیس)", "🗂 My repositories (GitHub / Hugging Face)"))
            .setItems(labels.toTypedArray()) { _, i -> repoOptions(act, repos[i], changed) }
            .setNeutralButton(AppLang.t("➕ افزودن", "➕ Add")) { _, _ -> showAddRepo(act, changed) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun repoOptions(act: AppCompatActivity, r: TvrCustomRepo, changed: () -> Unit) {
        val labels = arrayOf(
            if (r.enabled) AppLang.t("⏸ توقف دنبال‌کردن", "⏸ Stop following") else AppLang.t("▶ دنبال‌کردن دوباره", "▶ Follow again"),
            AppLang.t("🗑 حذف مخزن", "🗑 Remove repository")
        )
        AlertDialog.Builder(act)
            .setTitle(r.title)
            .setItems(labels) { _, which ->
                if (which == 0) TvrCustomRepos.setEnabled(act, r.id, !r.enabled) else TvrCustomRepos.remove(act, r.id)
                changed()
                showRepos(act, changed)
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** آدرس مخزن را می‌گیرد، پیش از ذخیره می‌آزماید که فایل M3U دارد، و بعد همیشه دنبالش می‌کند. */
    fun showAddRepo(act: AppCompatActivity, changed: () -> Unit) {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(act, 20), dp(act, 8), dp(act, 20), dp(act, 4)) }
        box.addView(TextView(act).apply {
            text = AppLang.t(
                "آدرس مخزن گیت‌هاب یا هاگینگ‌فیس را بنویسید؛ مثل github.com/نام/مخزن یا یک پوشه/فایل داخل آن، یا huggingface.co/datasets/نام/مخزن. فایل‌های M3U آن در هر به‌روزرسانی دوباره خوانده می‌شود.",
                "Enter a GitHub or Hugging Face repository address, e.g. github.com/owner/repo (or a folder/file inside it) or huggingface.co/datasets/owner/repo. Its M3U files are re-read on every update."
            )
            textSize = 12f
        })
        val url = EditText(act).apply {
            hint = "https://github.com/owner/repo"
            setSingleLine(true)
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val title = EditText(act).apply { hint = AppLang.t("عنوان (اختیاری)", "Title (optional)"); setSingleLine(true) }
        box.addView(url)
        box.addView(title)
        val dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("➕ افزودن مخزن", "➕ Add a repository"))
            .setView(box)
            .setPositiveButton(AppLang.t("آزمایش و افزودن", "Test and add"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val spec = TvrRepoSpecLogic.parse(url.text.toString())
            if (spec == null) {
                toast(act, AppLang.t("آدرس معتبر گیت‌هاب یا هاگینگ‌فیس نیست", "That isn't a valid GitHub or Hugging Face address"))
                return@setOnClickListener
            }
            val btn = dlg.getButton(AlertDialog.BUTTON_POSITIVE)
            btn.isEnabled = false
            toast(act, AppLang.t("در حال آزمایش مخزن…", "Testing the repository…"))
            val app = act.applicationContext
            val name = title.text.toString()
            Thread {
                val probe = TvrCustomRepo("repo_test", spec, spec.defaultTitle(), true, 0L)
                val res = try { TvrCustomRepoFetcher.fetch(app, probe, true) } catch (e: Throwable) { null }
                act.runOnUiThread {
                    if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                    btn.isEnabled = true
                    if (res == null || res.channels.isEmpty()) {
                        toast(act, AppLang.t("کانال قابل‌پخشی پیدا نشد: ", "No playable channel found: ") + (res?.error ?: ""))
                        return@runOnUiThread
                    }
                    val added = TvrCustomRepos.add(app, spec, name)
                    if (added == null) {
                        toast(act, AppLang.t("این مخزن قبلاً اضافه شده است", "This repository was already added"))
                        return@runOnUiThread
                    }
                    dlg.dismiss()
                    toast(act, AppLang.t("مخزن اضافه شد: ${n(res.channels.size)} لینک در ${n(res.files)} فایل", "Repository added: ${n(res.channels.size)} links in ${n(res.files)} files"))
                    changed()
                }
            }.start()
        }
    }

    // ------------------------------------------------------------------ «این لینک خراب است» در فهرست

    /** از فهرست: لینک اول کانال خراب علامت می‌خورد و جایگزین سالم از منبع‌ها پیدا می‌شود. */
    fun flagFromList(act: AppCompatActivity, item: StreamItem, done: () -> Unit) {
        val app = act.applicationContext
        val bad = item.best.url
        val key = item.key
        toast(act, AppLang.t("علامت زده شد؛ در حال یافتن لینک جایگزین…", "Flagged; looking for a replacement link…"))
        Thread {
            val rep = try { TvrRepo.replaceBroken(app, key, bad) } catch (_: Throwable) { null }
            act.runOnUiThread {
                if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                toast(act, replacementMessage(rep))
                done()
            }
        }.start()
    }

    fun replacementMessage(rep: TvrRepo.Replacement?): String = when {
        rep == null || rep.item == null -> AppLang.t("یافتن جایگزین ناموفق بود (اینترنت یا VPN را بررسی کنید)", "Couldn't look for a replacement (check your internet or VPN)")
        rep.index < 0 -> AppLang.t("لینک علامت خورد، ولی لینک جایگزینی که جواب بدهد در منبع‌ها نبود", "The link was flagged, but no working replacement is in the sources")
        rep.verified -> AppLang.t("لینک سالم جایگزین پیدا شد", "A working replacement link was found")
        else -> AppLang.t("لینک جایگزین پیدا شد (تأیید نشد؛ ممکن است ورود لازم باشد)", "A replacement link was found (unverified; it may need a login)")
    }
}
