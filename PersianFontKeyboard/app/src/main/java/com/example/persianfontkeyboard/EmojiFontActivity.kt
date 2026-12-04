package com.example.persianfontkeyboard

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * «فونت‌های ایموجی»: بخشی مخصوص دانلود، به‌روزرسانی، انتخاب و حذف فونت ایموجی.
 *
 * فونت ایموجی فقط برای نمایش ایموجی‌ها (تالار گفتگو و نظرهای واژگان) استفاده می‌شود و روی هیچ‌کدام از
 * فونت‌های متن اثر ندارد. پیش‌فرض: فونت ایموجی خود اندروید/گوشی (نیازی به دانلود ندارد).
 * فهرست دانلود از پوشهٔ imoji-fonts مخزن خوانده می‌شود؛ کاربر می‌تواند فونت ایموجی را از گوشی هم اضافه کند.
 */
class EmojiFontActivity : AppCompatActivity() {

    private class Row(val key: String, val remote: EmojiFontManager.RemoteEmojiFont?, val local: EmojiFontManager.Entry?)

    private var catalog: List<EmojiFontManager.RemoteEmojiFont> = emptyList()
    private var busy = false
    private var statusMessage = ""
    private lateinit var body: LinearLayout
    private lateinit var statusView: TextView

    /** نوار و متن پیشرفت دانلود فونت ایموجی آیفون (فقط وقتی دانلود در جریان است ساخته می‌شوند). */
    private var iphoneBar: ProgressBar? = null
    private var iphoneText: TextView? = null
    private var iphonePolling = false
    /** از لحظهٔ زدن دکمه تا شروع واقعی دانلود روی نخ پس‌زمینه (تا کارت یک لحظه به «دانلود» برنگردد). */
    private var iphoneStarting = false
    /** بررسی نسخهٔ جدید فونت آیفون در Releases در جریان است. */
    private var iphoneChecking = false

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        importUris(uris ?: emptyList())
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int) = ThemeManager.themeColor(this, attr)
    private fun ui(block: () -> Unit) = runOnUiThread { if (!isFinishing && !isDestroyed) block() }
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = AppLang.layoutDirection

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundResource(android.R.color.transparent)
            contentDescription = AppLang.t("بستن", "Close")
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        bar.addView(TextView(this).apply {
            text = AppLang.t("فونت‌های ایموجی", "Emoji fonts")
            setTextColor(color(R.attr.appToolbarText))
            textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(8), 0, dp(8), 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(20))
        }
        root.addView(ScrollView(this).apply { addView(body, -1, -2) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.FONT_MANAGER)

        catalog = EmojiFontManager.cachedCatalog(this)
        render()
        checkCatalog(announce = false)
    }

    override fun onResume() {
        super.onResume()
        if (::body.isInitialized) render()
        // بررسی خودکار و بی‌صدای نسخهٔ جدید فونت آیفون (حداکثر هر ۶ ساعت)
        if (EmojiFontManager.shouldAutoCheckIphone(this)) checkIphoneUpdate(manual = false)
    }

    // ------------------------------------------------------------------ رسم صفحه

    private fun text(s: String, size: Float = 13f, secondary: Boolean = false, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = s
            textSize = size
            setTextColor(color(if (secondary) R.attr.appSecondaryText else R.attr.appText))
            textDirection = AppLang.textDirection
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
        }

    private fun button(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        setOnClickListener { if (!busy) onClick() }
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(color(R.attr.appSurface))
        }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    }

    private fun section(title: String) {
        body.addView(text(title, 14f, bold = true).apply { setPadding(0, dp(16), 0, dp(2)) })
    }

    private fun buttonRow(vararg b: Button): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for (x in b) addView(x, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun render() {
        body.removeAllViews()
        val selected = EmojiFontManager.selectedId(this)
        val sample = "😀 😍 👍 🎉 🔥 ❤️ 🇮🇷 🙏 👨‍👩‍👧 🌹"

        body.addView(text(AppLang.t(
            "فونت ایموجی فقط برای نمایش ایموجی‌ها در «تالار گفتگو» و «نظرهای واژگان» استفاده می‌شود و روی فونت متن‌ها اثری ندارد. " +
                "حتی اگر فونت برنامه یا فونتی که خودتان افزوده‌اید ایموجی داشته باشد، ایموجی‌ها همیشه با فونت ایموجیِ انتخاب‌شده نمایش داده می‌شوند. " +
                "پیش‌فرض، فونت ایموجی خود اندروید است و نیازی به دانلود ندارد.",
            "The emoji font is only used to show emoji in the “Public forum” and “Word comments”, and doesn't affect any text font. " +
                "Even if the app font or a font you added contains emoji, emoji are always drawn with the selected emoji font. " +
                "The default is Android's own emoji font and needs no download."
        ), 12f, secondary = true))

        // پیش‌نمایش فونت فعلی
        val preview = card()
        preview.addView(text(AppLang.t("پیش‌نمایش فونت انتخاب‌شده", "Preview of the selected font"), 12f, secondary = true))
        preview.addView(text(EmojiFontManager.displayName(this, selected), 13f, bold = true))
        val pv = TextView(this).apply {
            text = sample
            textSize = 26f
            typeface = Typeface.DEFAULT
            setPadding(0, dp(6), 0, dp(2))
        }
        preview.addView(pv)
        loadPreview(pv, selected, sample)
        body.addView(preview)

        // فونت سیستم
        val sys = card()
        sys.addView(text(EmojiFontManager.displayName(this, EmojiFontManager.SYSTEM_ID), 13.5f, bold = true))
        sys.addView(text(AppLang.t("پیش‌فرض؛ همان ایموجی‌هایی که گوشی شما نشان می‌دهد.", "Default; the same emoji your phone shows."), 11.5f, secondary = true))
        sys.addView(buttonRow(
            button(if (selected == EmojiFontManager.SYSTEM_ID) AppLang.t("✓ انتخاب‌شده", "✓ Selected") else AppLang.t("انتخاب", "Select")) {
                EmojiFontManager.select(this, EmojiFontManager.SYSTEM_ID); render()
            }
        ))
        body.addView(sys)

        // مخزن
        section(AppLang.t("دانلود و به‌روزرسانی از مخزن", "Download and update from the repository"))
        statusView = text(statusMessage, 12f, secondary = true)
        body.addView(statusView)
        body.addView(iphoneCard(selected))
        val last = EmojiFontManager.lastCheckAt(this)
        if (last > 0L) body.addView(text(AppLang.t("آخرین بررسی: ", "Last check: ") + TehranTime.short(last), 11f, secondary = true))
        body.addView(buttonRow(
            button(AppLang.t("بررسی نسخهٔ جدید", "Check for a new version")) { checkCatalog(announce = true) },
            button(AppLang.t("به‌روزرسانی همه", "Update all")) { updateAll() }
        ))
        for (row in buildRows()) body.addView(remoteCard(row, selected))
        if (catalog.isEmpty()) {
            body.addView(text(AppLang.t(
                "هنوز فهرستی دریافت نشده یا فونتی در مخزن نیست. با «بررسی نسخهٔ جدید» دوباره تلاش کنید.",
                "No list has been received yet, or the repository has no fonts. Try “Check for a new version”."
            ), 12f, secondary = true).apply { setPadding(0, dp(8), 0, 0) })
        }

        // فونت‌های من
        section(AppLang.t("فونت‌های ایموجیِ من (از گوشی)", "My emoji fonts (from the phone)"))
        val mine = EmojiFontManager.listUser(this)
        for (e in mine) body.addView(localCard(e, selected))
        body.addView(buttonRow(
            button(AppLang.t("افزودن فایل فونت از گوشی", "Add a font file from the phone")) { pickFiles.launch(arrayOf("*/*")) },
            button(AppLang.t("فونت‌های ایموجیِ گوشی", "Phone emoji fonts")) { showPhoneFonts() }
        ).apply { setPadding(0, dp(8), 0, 0) })
        body.addView(text(AppLang.t(
            "فقط فونت‌های مخصوص ایموجی (مثل NotoColorEmoji یا Twemoji) پذیرفته می‌شوند؛ فونت متنِ معمولی رد می‌شود.",
            "Only emoji-specific fonts (like NotoColorEmoji or Twemoji) are accepted; ordinary text fonts are rejected."
        ), 11f, secondary = true))

        // تنظیمات
        section(AppLang.t("به‌روزرسانی خودکار", "Automatic updates"))
        fun sw(label: String, initial: Boolean, onChange: (Boolean) -> Unit) {
            body.addView(SwitchCompat(this).apply {
                text = label
                textSize = 13f
                setTextColor(color(R.attr.appText))
                isChecked = initial
                setOnCheckedChangeListener { btn, on -> if (btn.isPressed) onChange(on) }
            }, LinearLayout.LayoutParams(-1, -2))
        }
        sw(AppLang.t("اعلان نسخهٔ جدید فونت‌های ایموجی", "Notify about new emoji font versions"), EmojiFontManager.isNotify(this)) {
            EmojiFontManager.setNotify(this, it); if (it) askNotificationPermission()
        }
        sw(AppLang.t("دانلود خودکار نسخهٔ جدید", "Auto-download the new version"), EmojiFontManager.isAuto(this)) {
            EmojiFontManager.setAuto(this, it); if (it) askNotificationPermission()
        }
        sw(AppLang.t("دانلود خودکار فقط با وای‌فای", "Auto-download only on Wi-Fi"), EmojiFontManager.isWifiOnly(this)) {
            EmojiFontManager.setWifiOnly(this, it)
        }
        body.addView(text(AppLang.t(
            "بررسی خودکار فقط برای فونت‌های ایموجیِ دانلودشده انجام می‌شود.",
            "Automatic checks only apply to downloaded emoji fonts."
        ), 11f, secondary = true))
    }

    private fun buildRows(): List<Row> {
        val out = LinkedHashMap<String, Row>()
        // فونت ایموجی آیفون کارت جداگانهٔ خودش را دارد؛ اینجا دوباره نمی‌آید
        for (r in catalog) {
            if (EmojiFontManager.isIphoneFile(r.file)) continue
            out[r.file.lowercase(Locale.ROOT)] = Row(r.file.lowercase(Locale.ROOT), r, EmojiFontManager.downloadedEntry(this, r.file))
        }
        for (e in EmojiFontManager.listDownloaded(this)) {
            if (EmojiFontManager.isIphoneFile(e.file)) continue
            val k = e.file.lowercase(Locale.ROOT)
            if (!out.containsKey(k)) out[k] = Row(k, null, e)
        }
        return out.values.toList()
    }

    // ------------------------------------------------------------------ فونت ایموجی آیفون

    /**
     * کارت «فونت ایموجی آیفون»: دکمهٔ دانلود با آدرس مستقیم. تا وقتی فونت نصب است دکمه غیرفعال می‌ماند
     * (دانلود دوباره فقط پس از حذف)؛ هنگام دانلود نوار پیشرفت و دکمهٔ لغو دارد.
     */
    private fun iphoneCard(selected: String): View {
        val c = card()
        val entry = EmojiFontManager.iphoneInstalled(this)
        val downloading = EmojiFontManager.isIphoneDownloading() || iphoneStarting
        iphoneBar = null
        iphoneText = null

        c.addView(text(AppLang.t("فونت ایموجی آیفون", "iPhone emoji font"), 13.5f, bold = true))
        c.addView(text(
            when {
                downloading -> AppLang.t("در حال دانلود…", "Downloading…")
                entry != null -> AppLang.t("✓ دانلود و نصب شده", "✓ Downloaded and installed") +
                    (sizeText(entry.size).takeIf { it.isNotBlank() }?.let { "  ·  $it" } ?: "")
                else -> AppLang.t("دانلود نشده؛ ایموجی‌ها به سبک آیفون نمایش داده می‌شوند.", "Not downloaded; emoji are shown in the iPhone style.")
            }, 11.5f, secondary = true
        ))

        if (entry != null && !downloading) {
            val pv = TextView(this).apply { textSize = 24f; setPadding(0, dp(4), 0, dp(2)) }
            c.addView(pv)
            loadPreview(pv, entry.id, "😀 😍 👍 🎉 ❤️ 🇮🇷")
        }

        when {
            downloading -> {
                val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    isIndeterminate = false
                }
                val tv = text("", 11.5f, secondary = true)
                iphoneBar = bar
                iphoneText = tv
                c.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
                c.addView(tv)
                c.addView(Button(this).apply {
                    text = AppLang.t("لغو دانلود", "Cancel download")
                    textSize = 12f
                    isAllCaps = false
                    setOnClickListener {
                        EmojiFontManager.cancelIphoneDownload()
                        isEnabled = false
                    }
                })
                updateIphoneProgress()
                startIphonePolling()
            }
            entry == null -> {
                c.addView(button(AppLang.t("دانلود فونت ایموجی آیفون", "Download iPhone emoji font")) { startIphoneDownload() })
            }
            else -> {
                val updateKnown = EmojiFontManager.iphoneUpdateKnown(this)
                if (updateKnown) {
                    c.addView(text(AppLang.t(
                        "🔔 نسخهٔ جدیدی از این فونت در Releases منتشر شده است.",
                        "🔔 A newer version of this font has been published in Releases."
                    ), 12f, bold = true))
                    c.addView(button(AppLang.t("به‌روزرسانی فونت ایموجی آیفون", "Update the iPhone emoji font")) { startIphoneDownload(replace = true) })
                } else {
                    c.addView(Button(this).apply {
                        text = AppLang.t("✓ دانلود شده", "✓ Downloaded")
                        textSize = 12f
                        isAllCaps = false
                        isEnabled = false
                    })
                    c.addView(text(AppLang.t(
                        "برای دانلود دوباره، ابتدا فونت را حذف کنید.",
                        "To download it again, delete the font first."
                    ), 11f, secondary = true))
                }
                val tagNow = EmojiFontManager.iphoneInstalledTag(this)
                if (tagNow.isNotEmpty()) {
                    c.addView(text(AppLang.t("نسخهٔ نصب‌شده: ", "Installed version: ") + tagNow, 11f, secondary = true))
                }
                c.addView(buttonRow(
                    button(if (selected == entry.id) AppLang.t("✓ انتخاب‌شده", "✓ Selected") else AppLang.t("انتخاب", "Select")) {
                        EmojiFontManager.select(this, entry.id); render()
                    },
                    button(AppLang.t("حذف", "Delete")) { confirmDelete(entry) }
                ))
                c.addView(button(
                    if (iphoneChecking) AppLang.t("در حال بررسی…", "Checking…")
                    else AppLang.t("🔄 بررسی نسخهٔ جدید", "🔄 Check for a new version")
                ) { if (!iphoneChecking) checkIphoneUpdate(manual = true) })
            }
        }
        return c
    }

    /** نوار و متن پیشرفت را از وضعیت مدیر فونت (نه از این صفحه) می‌خواند تا با چرخش صفحه هم درست بماند. */
    private fun updateIphoneProgress() {
        val (done, total) = EmojiFontManager.iphoneProgress()
        val bar = iphoneBar ?: return
        val tv = iphoneText ?: return
        if (total > 0L) {
            val pct = (done * 100 / total).toInt().coerceIn(0, 100)
            bar.isIndeterminate = false
            bar.progress = pct
            tv.text = TehranTime.faDigits("$pct%") + "  ·  " + sizeText(done) + AppLang.t(" از ", " of ") + sizeText(total)
        } else {
            bar.isIndeterminate = true
            tv.text = if (done > 0L) sizeText(done) else AppLang.t("در حال اتصال…", "Connecting…")
        }
    }

    /** تا پایان دانلود، هر کمی صفحه را تازه می‌کند؛ با پایان دانلود کل صفحه دوباره رسم می‌شود. */
    private fun startIphonePolling() {
        if (iphonePolling) return
        iphonePolling = true
        val tick = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) { iphonePolling = false; return }
                if (EmojiFontManager.isIphoneDownloading() || iphoneStarting) {
                    updateIphoneProgress()
                    body.postDelayed(this, 500)
                } else {
                    iphonePolling = false
                    render()
                }
            }
        }
        body.postDelayed(tick, 500)
    }

    /** بررسی Releases مخزن برای نسخهٔ جدید؛ [manual] = با دکمه (پیام نتیجه نشان داده می‌شود). */
    private fun checkIphoneUpdate(manual: Boolean) {
        if (iphoneChecking) return
        iphoneChecking = true
        if (manual) render()
        val app = applicationContext
        Thread {
            val info = try { EmojiFontManager.checkIphoneUpdate(app) } catch (_: Exception) { null }
            ui {
                iphoneChecking = false
                when {
                    info == null -> if (manual) toast(AppLang.t(
                        "بررسی نسخهٔ جدید ممکن نشد؛ اینترنت یا گیت‌هاب در دسترس نیست.",
                        "Couldn't check for a new version; the internet or GitHub isn't reachable."
                    ))
                    info.available -> {
                        if (manual) toast(AppLang.t("نسخهٔ جدید ${info.latest.tag} موجود است.", "A new version ${info.latest.tag} is available."))
                    }
                    else -> if (manual) toast(AppLang.t("فونت شما آخرین نسخه است ✓", "Your font is up to date ✓"))
                }
                render()
            }
        }.start()
    }

    private fun startIphoneDownload(replace: Boolean = false) {
        if (!replace && EmojiFontManager.iphoneInstalled(this) != null) {
            toast(AppLang.t("این فونت قبلاً دانلود شده است. برای دانلود دوباره، ابتدا آن را حذف کنید.", "This font is already downloaded. Delete it first to download it again."))
            render()
            return
        }
        if (EmojiFontManager.isIphoneDownloading() || iphoneStarting) {
            toast(AppLang.t("دانلود در حال انجام است.", "A download is already in progress."))
            return
        }
        if (EmojiFontManager.onMeteredNetwork(this)) {
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("دانلود با اینترنت همراه", "Download on mobile data"))
                .setMessage(AppLang.t(
                    "فونت ایموجی آیفون فایل پرحجمی است و اینترنت فعلی شما حجمی/سیمکارتی به نظر می‌رسد. بهتر است با وای‌فای دانلود کنید. ادامه می‌دهید؟",
                    "The iPhone emoji font is a large file and your current connection looks metered. Wi-Fi is better. Continue?"
                ))
                .setPositiveButton(AppLang.t("دانلود", "Download")) { _, _ -> runIphoneDownload(replace) }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled(MenuTarget.FONT_MANAGER)
        } else {
            runIphoneDownload(replace)
        }
    }

    private fun runIphoneDownload(replace: Boolean = false) {
        busy = true
        iphoneStarting = true
        val app = applicationContext
        Thread {
            val res = EmojiFontManager.downloadIphone(app, replace) { _, _ -> }
            ui {
                busy = false
                iphoneStarting = false
                when (res) {
                    is EmojiFontManager.InstallResult.Ok -> {
                        EmojiFontManager.select(this, res.entry.id)
                        toast(if (replace) AppLang.t("فونت ایموجی آیفون به‌روزرسانی شد", "The iPhone emoji font was updated")
                              else AppLang.t("فونت ایموجی آیفون دانلود، نصب و انتخاب شد", "The iPhone emoji font was downloaded, installed and selected"))
                    }
                    is EmojiFontManager.InstallResult.Fail -> toast(res.message)
                }
                render()
            }
        }.start()
        render()   // کارت را به حالت «در حال دانلود» می‌برد
    }

    private fun sizeText(bytes: Long): String =
        if (bytes <= 0L) "" else TehranTime.faDigits(String.format(Locale.US, "%.1f", bytes / 1048576.0)) + AppLang.t(" مگابایت", " MB")

    private fun remoteCard(row: Row, selected: String): View {
        val c = card()
        val name = row.remote?.family ?: row.local?.family ?: row.key
        val status = if (row.remote != null) EmojiFontManager.statusOf(row.local, row.remote) else EmojiFontManager.Status.UP_TO_DATE
        val statusText = when {
            row.local == null -> AppLang.t("نصب نشده", "Not installed")
            status == EmojiFontManager.Status.UPDATE_AVAILABLE -> AppLang.t("🔔 نسخهٔ جدید دارد", "🔔 Update available")
            else -> AppLang.t("✓ نصب و به‌روز", "✓ Installed and up to date")
        }
        val size = sizeText(row.remote?.size ?: row.local?.size ?: 0L)
        c.addView(text(name, 13.5f, bold = true))
        c.addView(text(listOf(statusText, size).filter { it.isNotBlank() }.joinToString("  ·  "), 11.5f, secondary = true))
        if (row.local != null) {
            val pv = TextView(this).apply { textSize = 24f; setPadding(0, dp(4), 0, dp(2)) }
            c.addView(pv)
            loadPreview(pv, row.local.id, "😀 😍 👍 🎉 ❤️ 🇮🇷")
        }
        val buttons = ArrayList<Button>()
        if (row.local == null && row.remote != null) {
            buttons.add(button(AppLang.t("دانلود", "Download")) { install(row.remote, selectAfter = true) })
        } else if (row.local != null) {
            if (status == EmojiFontManager.Status.UPDATE_AVAILABLE && row.remote != null) {
                buttons.add(button(AppLang.t("به‌روزرسانی", "Update")) { install(row.remote, selectAfter = false) })
            }
            buttons.add(button(if (selected == row.local.id) AppLang.t("✓ انتخاب‌شده", "✓ Selected") else AppLang.t("انتخاب", "Select")) {
                EmojiFontManager.select(this, row.local.id); render()
            })
            buttons.add(button(AppLang.t("حذف", "Delete")) { confirmDelete(row.local) })
        }
        if (buttons.isNotEmpty()) c.addView(buttonRow(*buttons.toTypedArray()))
        return c
    }

    private fun localCard(e: EmojiFontManager.Entry, selected: String): View {
        val c = card()
        c.addView(text(e.family, 13.5f, bold = true))
        c.addView(text(sizeText(e.size), 11.5f, secondary = true))
        val pv = TextView(this).apply { textSize = 24f; setPadding(0, dp(4), 0, dp(2)) }
        c.addView(pv)
        loadPreview(pv, e.id, "😀 😍 👍 🎉 ❤️ 🇮🇷")
        c.addView(buttonRow(
            button(if (selected == e.id) AppLang.t("✓ انتخاب‌شده", "✓ Selected") else AppLang.t("انتخاب", "Select")) {
                EmojiFontManager.select(this, e.id); render()
            },
            button(AppLang.t("حذف", "Delete")) { confirmDelete(e) }
        ))
        return c
    }

    /** Typeface را (که ممکن است رمزگشایی لازم داشته باشد) در پس‌زمینه می‌سازد و بعد روی نمونه می‌گذارد. */
    private fun loadPreview(tv: TextView, id: String, sample: String) {
        if (id == EmojiFontManager.SYSTEM_ID) {
            tv.typeface = Typeface.DEFAULT
            tv.text = sample
            return
        }
        val app = applicationContext
        Thread {
            val tf = EmojiFontManager.typefaceFor(app, id)
            ui { tv.typeface = tf; tv.text = sample }
        }.start()
    }

    // ------------------------------------------------------------------ عملیات

    private fun setStatus(msg: String) {
        statusMessage = msg
        if (::statusView.isInitialized) statusView.text = msg
    }

    private fun checkCatalog(announce: Boolean) {
        if (busy) return
        busy = true
        setStatus(AppLang.t("در حال بررسی مخزن…", "Checking the repository…"))
        val app = applicationContext
        Thread {
            var report: EmojiFontManager.CheckReport? = null
            var error = ""
            try { report = EmojiFontManager.check(app) } catch (e: Exception) { error = e.message ?: AppLang.t("بررسی ناموفق بود", "The check failed") }
            ui {
                busy = false
                val r = report
                if (r == null) {
                    setStatus(if (announce) error else "")
                    if (announce) toast(error)
                } else {
                    catalog = r.catalog
                    setStatus("")
                    render()
                    if (announce) toast(
                        if (r.updates.isEmpty()) AppLang.t("همهٔ فونت‌های ایموجی به‌روزند", "All emoji fonts are up to date")
                        else AppLang.t("${TehranTime.faDigits(r.updates.size.toString())} فونت نسخهٔ جدید دارد", "${r.updates.size} font(s) have a new version")
                    )
                }
            }
        }.start()
    }

    private fun install(remote: EmojiFontManager.RemoteEmojiFont, selectAfter: Boolean) {
        busy = true
        setStatus(AppLang.t("در حال دانلود «${remote.family}»…", "Downloading “${remote.family}”…"))
        val app = applicationContext
        Thread {
            val res = EmojiFontManager.downloadAndInstall(app, remote) { done, total ->
                val pct = if (total > 0) " ${(done * 100 / total).toInt()}%" else ""
                ui { setStatus(AppLang.t("در حال دانلود «${remote.family}»…$pct", "Downloading “${remote.family}”…$pct")) }
            }
            ui {
                busy = false
                setStatus("")
                when (res) {
                    is EmojiFontManager.InstallResult.Ok -> {
                        if (selectAfter) EmojiFontManager.select(this, res.entry.id)
                        toast(AppLang.t("«${remote.family}» نصب شد", "“${remote.family}” was installed"))
                    }
                    is EmojiFontManager.InstallResult.Fail -> toast(res.message)
                }
                render()
            }
        }.start()
    }

    private fun updateAll() {
        val todo = buildRows().filter { it.remote != null && it.local != null && EmojiFontManager.statusOf(it.local, it.remote) == EmojiFontManager.Status.UPDATE_AVAILABLE }
        if (todo.isEmpty()) {
            toast(AppLang.t("نسخهٔ جدیدی برای فونت‌های نصب‌شده نیست. اول «بررسی نسخهٔ جدید» را بزنید.", "No new version for the installed fonts. Tap “Check for a new version” first."))
            return
        }
        busy = true
        val app = applicationContext
        Thread {
            var ok = 0
            var firstError = ""
            for ((i, r) in todo.withIndex()) {
                ui { setStatus(AppLang.t("در حال به‌روزرسانی ${i + 1} از ${todo.size}…", "Updating ${i + 1} of ${todo.size}…")) }
                when (val res = EmojiFontManager.downloadAndInstall(app, r.remote!!) { _, _ -> }) {
                    is EmojiFontManager.InstallResult.Ok -> ok++
                    is EmojiFontManager.InstallResult.Fail -> if (firstError.isEmpty()) firstError = res.message
                }
            }
            ui {
                busy = false
                setStatus("")
                toast(if (firstError.isEmpty()) AppLang.t("$ok فونت به‌روزرسانی شد", "$ok font(s) updated") else firstError)
                render()
            }
        }.start()
    }

    private fun confirmDelete(e: EmojiFontManager.Entry) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف فونت ایموجی", "Delete emoji font"))
            .setMessage(
                if (e.source == EmojiFontManager.Source.DOWNLOADED)
                    AppLang.t("«${e.family}» حذف شود؟ هر زمان بخواهید می‌توانید دوباره دانلودش کنید. اگر همین فونت انتخاب بود، به فونت ایموجی اندروید برمی‌گردد.", "Delete “${e.family}”? You can download it again any time. If it was selected, the app goes back to Android's emoji font.")
                else
                    AppLang.t("«${e.family}» از برنامه حذف شود؟ (فایل اصلی روی گوشی دست‌نخورده می‌ماند)", "Remove “${e.family}” from the app? (The original file on your phone stays untouched)")
            )
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                toast(if (EmojiFontManager.delete(this, e.id)) AppLang.t("فونت حذف شد", "Font deleted") else AppLang.t("حذف ناموفق بود", "Deleting failed"))
                render()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled(MenuTarget.FONT_MANAGER)
    }

    // ------------------------------------------------------------------ افزودن از گوشی

    private fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        busy = true
        setStatus(AppLang.t("در حال افزودن فونت…", "Adding the font…"))
        val app = applicationContext
        Thread {
            var last: EmojiFontManager.Entry? = null
            var added = 0
            var firstError = ""
            for (u in uris) {
                when (val r = EmojiFontManager.importUser(app, u)) {
                    is EmojiFontManager.InstallResult.Ok -> { last = r.entry; added++ }
                    is EmojiFontManager.InstallResult.Fail -> if (firstError.isEmpty()) firstError = r.message
                }
            }
            ui { finishImport(last, added, firstError) }
        }.start()
    }

    private fun finishImport(last: EmojiFontManager.Entry?, added: Int, firstError: String) {
        busy = false
        setStatus("")
        if (last != null) EmojiFontManager.select(this, last.id)
        toast(
            when {
                added > 0 && firstError.isEmpty() -> AppLang.t("$added فونت ایموجی اضافه و انتخاب شد", "$added emoji font(s) added and selected")
                added > 0 -> AppLang.t("$added فونت اضافه شد؛ بعضی فایل‌ها معتبر نبودند ($firstError)", "$added font(s) added; some files weren't valid ($firstError)")
                else -> firstError.ifEmpty { AppLang.t("افزودن فونت ناموفق بود", "Adding the font failed") }
            }
        )
        render()
    }

    private fun showPhoneFonts() {
        busy = true
        setStatus(AppLang.t("در حال جست‌وجوی فونت‌های ایموجی گوشی…", "Searching for phone emoji fonts…"))
        val app = applicationContext
        Thread {
            val all = try { PhoneFonts.scan(app) } catch (_: Exception) { emptyList() }
            val hints = listOf("emoji", "twemoji", "color", "noto", "symbola", "openmoji", "fluent", "ایموجی")
            val found = all.filter { f -> hints.any { f.name.lowercase(Locale.ROOT).contains(it) } }
            ui {
                busy = false
                setStatus("")
                if (found.isEmpty()) {
                    toast(AppLang.t("فونت ایموجی‌ای در پوشه‌های گوشی پیدا نشد. از «افزودن فایل فونت از گوشی» استفاده کنید.", "No emoji font was found in the phone folders. Use “Add a font file from the phone”."))
                    return@ui
                }
                AlertDialog.Builder(this)
                    .setTitle(AppLang.t("فونت‌های ایموجیِ گوشی", "Phone emoji fonts"))
                    .setItems(found.map { it.name }.toTypedArray()) { _, i -> importPhoneFont(found[i]) }
                    .setNegativeButton(AppLang.t("بستن", "Close"), null)
                    .showStyled(MenuTarget.FONT_MANAGER)
            }
        }.start()
    }

    private fun importPhoneFont(font: PhoneFont) {
        busy = true
        setStatus(AppLang.t("در حال افزودن «${font.name}»…", "Adding “${font.name}”…"))
        val app = applicationContext
        Thread {
            val r = when {
                font.file != null -> EmojiFontManager.importUser(app, font.file)
                font.uri != null -> EmojiFontManager.importUser(app, font.uri)
                else -> EmojiFontManager.InstallResult.Fail(AppLang.t("فایل پیدا نشد", "File not found"))
            }
            ui {
                when (r) {
                    is EmojiFontManager.InstallResult.Ok -> finishImport(r.entry, 1, "")
                    is EmojiFontManager.InstallResult.Fail -> finishImport(null, 0, r.message)
                }
            }
        }.start()
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val perm = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(perm), 9032)
        }
    }
}
