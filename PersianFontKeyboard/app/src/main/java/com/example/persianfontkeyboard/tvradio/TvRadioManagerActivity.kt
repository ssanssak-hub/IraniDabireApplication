package com.example.persianfontkeyboard.tvradio

import android.app.AlertDialog
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.tvradio.TvRadioUpdates.State
import java.io.File
import java.text.DateFormat
import java.util.Date

/** دانلود، نصب دستی، به‌روزرسانی، تنظیمات و حذف ماژول تلویزیون و رادیو. */
class TvRadioManagerActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var openButton: Button
    private lateinit var checkButton: Button
    private lateinit var downloadButton: Button
    private lateinit var pauseButton: Button
    private lateinit var cancelButton: Button
    private lateinit var rollbackButton: Button
    private lateinit var removeButton: Button
    private var restartAsked = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = AppLang.t("پخش زنده شبکه‌های تلویزیونی و رادیویی", "Live TV and radio channels")
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        })
        fun text(s: String, size: Float = 14f) = TextView(this).apply { this.text = s; textSize = size; setPadding(0, dp(6), 0, dp(6)) }.also { root.addView(it) }
        fun button(s: String, action: () -> Unit) = Button(this).apply { this.text = s; isAllCaps = false; setOnClickListener { action() } }.also { root.addView(it) }
        fun switch(s: String, value: Boolean, save: (Boolean) -> Unit) = SwitchCompat(this).apply {
            this.text = s
            isChecked = value
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, on -> save(on); TvRadioUpdates.schedule(applicationContext) }
        }.also { root.addView(it) }

        text(title.toString(), 18f)
        text(AppLang.t("این بخش جداگانه دانلود می‌شود. بقیهٔ برنامه بدون آن کامل کار می‌کند.", "This part is downloaded separately. The rest of the app works fully without it."))
        status = text("", 15f)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }.also { root.addView(it) }

        openButton = button(AppLang.t("📺 باز کردن", "📺 Open")) { TvRadioModule.open(this) }
        checkButton = button(AppLang.t("🔍 بررسی نسخهٔ جدید", "🔍 Check for a new version")) { TvRadioUpdates.check(this) }
        downloadButton = button("") { startDownload() }
        pauseButton = button(AppLang.t("⏸ توقف", "⏸ Pause")) { TvRadioUpdates.pause() }
        cancelButton = button(AppLang.t("✕ لغو دانلود", "✕ Cancel download")) { TvRadioUpdates.cancel(this) }
        button(AppLang.t("📁 افزودن دستی فایل ماژول", "📁 Add the module file manually")) { pick() }
        rollbackButton = button(AppLang.t("↩ برگشت به نسخهٔ قبلی", "↩ Go back to the previous version")) {
            if (TvRadioModule.rollback(this)) refresh()
        }
        removeButton = button(AppLang.t("🗑 حذف ماژول", "🗑 Remove the module")) {
            AlertDialog.Builder(this)
                .setMessage(AppLang.t("ماژول حذف شود؟ علاقه‌مندی‌ها و تنظیمات شما می‌مانند.", "Remove the module? Your favourites and settings are kept."))
                .setPositiveButton(AppLang.t("حذف", "Remove")) { _, _ ->
                    TvRadioModule.uninstall(this)
                    TvRadioUpdates.schedule(applicationContext)
                    refresh()
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).show()
        }

        text(AppLang.t("تنظیمات", "Settings"), 16f)
        val p = TvRadioUpdates.prefs(this)
        switch(AppLang.t("بررسی خودکار نسخهٔ جدید", "Check for new versions automatically"), TvRadioUpdates.autoCheck(this)) { p.edit().putBoolean("auto_check", it).apply() }
        switch(AppLang.t("دانلود و نصب خودکار", "Download and install automatically"), TvRadioUpdates.autoDownload(this)) { p.edit().putBoolean("auto_download", it).apply() }
        switch(AppLang.t("دانلود خودکار فقط با وای‌فای", "Automatic download on Wi-Fi only"), TvRadioUpdates.wifiOnly(this)) { p.edit().putBoolean("wifi_only", it).apply() }
        switch(AppLang.t("اعلان نسخهٔ جدید", "Notify about new versions"), TvRadioUpdates.notifyNew(this)) { p.edit().putBoolean("notify", it).apply() }
        val days = intArrayOf(1, 3, 7)
        fun label() = AppLang.t("فاصلهٔ بررسی: هر ${TvRadioUpdates.intervalDays(this)} روز", "Check interval: every ${TvRadioUpdates.intervalDays(this)} day(s)")
        lateinit var interval: Button
        interval = button(label()) {
            val next = days[(days.indexOf(TvRadioUpdates.intervalDays(this)) + 1) % days.size]
            p.edit().putInt("interval_days", next).apply()
            interval.text = label()
            TvRadioUpdates.schedule(applicationContext)
        }
    }

    override fun onResume() {
        super.onResume()
        TvRadioUpdates.listener = { refresh() }
        refresh()
        if (TvRadioUpdates.state == State.IDLE) TvRadioUpdates.check(this)
    }

    override fun onPause() {
        TvRadioUpdates.listener = null
        super.onPause()
    }

    private fun mb(bytes: Long) = String.format("%.2f MB", bytes / 1048576.0)

    private fun refresh() {
        val installed = TvRadioModule.isInstalled(this)
        val state = TvRadioUpdates.state
        val remote = TvRadioUpdates.remote
        val lines = ArrayList<String>()
        lines += if (installed) AppLang.t("نصب‌شده: ", "Installed: ") + TvRadioModule.installedName(this) + " (${TvRadioModule.installedVersion(this)})"
        else AppLang.t("🔒 نصب نشده", "🔒 Not installed")
        if (!TvRadioModule.canVerify()) lines += AppLang.t("⚠ این نسخهٔ برنامه بدون کلید ماژول ساخته شده و نصب ممکن نیست.", "⚠ This build has no module key, so installing is not possible.")
        lines += when (state) {
            State.CHECKING -> AppLang.t("در حال بررسی…", "Checking…")
            State.AVAILABLE, State.PAUSED -> remote?.let { AppLang.t("نسخهٔ ${it.name} (${mb(it.size)})", "Version ${it.name} (${mb(it.size)})") + "\n" + it.changelog }.orEmpty()
            State.UP_TO_DATE -> AppLang.t("آخرین نسخه نصب است.", "You have the latest version.")
            State.DOWNLOADING -> AppLang.t("در حال دانلود ", "Downloading ") + mb(TvRadioUpdates.done) + " / " + mb(remote?.size ?: 0L)
            State.INSTALLING -> AppLang.t("در حال نصب…", "Installing…")
            State.INSTALLED -> AppLang.t("✅ نصب شد.", "✅ Installed.")
            State.ERROR -> "⚠ " + TvRadioUpdates.message
            State.IDLE -> ""
        }
        if (TvRadioUpdates.lastCheck(this) > 0) lines += AppLang.t("آخرین بررسی: ", "Last check: ") + DateFormat.getDateTimeInstance().format(Date(TvRadioUpdates.lastCheck(this)))
        status.text = lines.filter { it.isNotBlank() }.joinToString("\n")

        fun show(v: View, on: Boolean) { v.visibility = if (on) View.VISIBLE else View.GONE }
        val working = state == State.DOWNLOADING || state == State.INSTALLING || state == State.CHECKING
        show(progress, state == State.DOWNLOADING || state == State.PAUSED)
        progress.progress = remote?.let { (TvRadioUpdates.done * 1000 / it.size.coerceAtLeast(1)).toInt() } ?: 0
        show(openButton, installed && TvRadioModule.isReady())
        checkButton.isEnabled = !working
        val canDownload = remote != null && (state == State.AVAILABLE || state == State.PAUSED || (state == State.ERROR && (!installed || remote.version > TvRadioModule.installedVersion(this))))
        show(downloadButton, canDownload)
        downloadButton.text = if (TvRadioUpdates.partialBytes(this) > 0) AppLang.t("▶ ادامهٔ دانلود", "▶ Resume download") else AppLang.t("⬇ دانلود و نصب", "⬇ Download and install")
        show(pauseButton, state == State.DOWNLOADING)
        show(cancelButton, state == State.DOWNLOADING || state == State.PAUSED)
        show(rollbackButton, TvRadioModule.previousVersion(this) > 0 && !working)
        show(removeButton, installed && !working)
        if (TvRadioModule.needsRestart(this) && !restartAsked && !isFinishing) {
            restartAsked = true
            TvRadioModule.confirmRestart(this)
        }
    }

    private fun startDownload() {
        val metered = getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        if (metered && TvRadioUpdates.wifiOnly(this)) {
            AlertDialog.Builder(this)
                .setMessage(AppLang.t("به وای‌فای وصل نیستید. با اینترنت همراه دانلود شود؟", "You are not on Wi-Fi. Download using mobile data?"))
                .setPositiveButton(AppLang.t("دانلود", "Download")) { _, _ -> TvRadioUpdates.download(this) }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).show()
        } else TvRadioUpdates.download(this)
    }

    private fun pick() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK)
        } catch (_: Exception) {
            Toast.makeText(this, AppLang.t("انتخابگر فایل پیدا نشد.", "No file picker found."), Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode == PICK && resultCode == RESULT_OK) importFile(uri)
    }

    private fun importFile(uri: Uri) {
        val file = File(cacheDir, "tvradio-manual.zip")
        fun fail(e: Exception) = runOnUiThread {
            file.delete()
            AlertDialog.Builder(this)
                .setMessage(AppLang.t("این فایل نصب نشد: ", "This file was not installed: ") + (e.message ?: e.javaClass.simpleName))
                .setPositiveButton(AppLang.t("باشه", "OK"), null).show()
        }
        fun install() = Thread {
            try {
                TvRadioModule.install(applicationContext, file)
                TvRadioUpdates.schedule(applicationContext)
                file.delete()
                runOnUiThread {
                    Toast.makeText(this, AppLang.t("✅ نصب شد.", "✅ Installed."), Toast.LENGTH_LONG).show()
                    restartAsked = false
                    refresh()
                }
            } catch (e: Exception) {
                fail(e)
            }
        }.start()
        Thread {
            try {
                contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
                val version = TvRadioModule.versionOf(this, file)
                if (version < TvRadioModule.installedVersion(this)) runOnUiThread {
                    AlertDialog.Builder(this)
                        .setMessage(AppLang.t("این فایل قدیمی‌تر از نسخهٔ نصب‌شده است. نصب شود؟", "This file is older than the installed version. Install it?"))
                        .setPositiveButton(AppLang.t("نصب", "Install")) { _, _ -> install() }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).show()
                } else install()
            } catch (e: Exception) {
                fail(e)
            }
        }.start()
    }

    private companion object { const val PICK = 4731 }
}
