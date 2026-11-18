package com.example.persianfontkeyboard

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

/**
 * «سامانه استیکر»: پک‌های استیکر ثابت و متحرک (مثل استیکرهای تلگرام).
 *
 * ساختار و سرور همان «سامانه شکلک‌ها» است: پک از «ربات مرکزی» (همان آدرس و کلید تنظیمات سامانه شکلک‌ها)
 * یا از فایل/ZIP/QR اضافه می‌شود و در همان انبار ([AnimEmojiStore]) ذخیره می‌شود، فقط با kind = "sticker"
 * تا در انتخاب‌گر ایموجی قاطی نشود. هر استیکر با لمس به برنامه‌های دیگر فرستاده یا در کلیپ‌بورد کپی می‌شود.
 */
class StickerSystemActivity : AppCompatActivity() {

    private lateinit var body: LinearLayout
    private lateinit var linkBox: EditText
    private var busy = false
    private var status = ""
    private var statusView: TextView? = null
    private val live = ArrayList<AnimEmojiDrawable>()

    private val scanLauncher = registerForActivityResult(ScanContract()) { r ->
        val t = r.contents
        if (!t.isNullOrBlank()) handleLink(t)
    }

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) askTitleAndImport(uris)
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
            text = AppLang.t("سامانه استیکر", "Sticker system")
            setTextColor(color(R.attr.appToolbarText)); textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD); setPadding(dp(8), 0, dp(8), 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(24)) }
        root.addView(ScrollView(this).apply { addView(body, -1, -2) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.FONT_MANAGER)
        render()
        intent?.data?.let { handleLink(it.toString()) }
    }

    override fun onPause() {
        super.onPause()
        live.forEach { it.stop() }
    }

    override fun onResume() {
        super.onResume()
        if (::body.isInitialized && !busy) render()
    }

    // ------------------------------------------------------------------ ابزار رابط

    private fun text(s: String, size: Float = 13f, secondary: Boolean = false, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size
        setTextColor(color(if (secondary) R.attr.appSecondaryText else R.attr.appText))
        textDirection = AppLang.textDirection
        if (bold) setTypeface(Typeface.DEFAULT_BOLD)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 12f; isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(color(R.attr.appSurface)) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    }

    private fun section(title: String) { body.addView(text(title, 14f, bold = true).apply { setPadding(0, dp(18), 0, dp(2)) }) }

    private fun row(vararg v: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for (x in v) addView(x, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun field(hint: String, value: String) = EditText(this).apply {
        this.hint = hint; setText(value); textSize = 13f; setSingleLine(true)
        textDirection = View.TEXT_DIRECTION_LTR
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
    }

    private fun sizeText(b: Long): String =
        if (b < 1024 * 1024) TehranTime.faDigits(((b + 1023) / 1024).toString()) + AppLang.t(" کیلوبایت", " KB")
        else TehranTime.faDigits(String.format(java.util.Locale.US, "%.1f", b / 1048576.0)) + AppLang.t(" مگابایت", " MB")

    // ------------------------------------------------------------------ صفحه

    private fun render() {
        live.forEach { it.stop() }; live.clear()
        body.removeAllViews()
        val packs = AnimEmojiStore.stickerPacks(this)

        body.addView(text(AppLang.t(
            "استیکرهای ثابت و متحرک مثل تلگرام: لینک پک استیکر (t.me/addstickers/…) را بچسبانید تا از ربات مرکزی دانلود شود؛ بعد روی هر استیکر بزنید و به هر برنامه‌ای بفرستید. ساختار و سرور همان «سامانه شکلک‌ها» است.",
            "Static and animated stickers like Telegram: paste a sticker pack link (t.me/addstickers/…) to download it from the central bot, then tap any sticker to send it to any app. The structure and server are the same as the “Emoji system”."
        ), 12f, secondary = true))
        statusView = text(status, 12f).also { body.addView(it) }
        val total = packs.sumOf { AnimEmojiStore.sizeOf(this, it.id) }
        body.addView(text(AppLang.t("فضای مصرفی استیکرها: ", "Space used by stickers: ") + sizeText(total), 11.5f, secondary = true))

        // ---- پک‌ها
        section(AppLang.t("پک‌های استیکر", "Sticker packs"))
        if (packs.isEmpty()) {
            body.addView(text(AppLang.t("هنوز پک استیکری اضافه نکرده‌اید.", "You haven't added any sticker pack yet."), 12.5f, secondary = true))
        }
        for (p in packs) body.addView(packCard(p))

        // ---- افزودن
        section(AppLang.t("افزودن پک استیکر", "Add a sticker pack"))
        linkBox = field("https://t.me/addstickers/…  |  https://github.com/…/pack.zip", "")
        body.addView(linkBox)
        body.addView(row(
            button(AppLang.t("دریافت پک (لینک)", "Get a pack (link)")) { if (!busy) handleLink(linkBox.text.toString()) },
            button(AppLang.t("افزودن از فایل‌ها", "Add from files")) { if (!busy) pickFiles.launch(arrayOf("*/*")) }
        ))
        body.addView(row(
            button(AppLang.t("اسکن QR پک", "Scan a pack QR")) {
                if (!busy) scanLauncher.launch(ScanOptions().apply {
                    setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    setPrompt(AppLang.t("QR پک را داخل کادر بگیرید", "Place the pack QR inside the frame"))
                    setBeepEnabled(false); setOrientationLocked(false)
                })
            },
            button(AppLang.t("چسباندن لینک", "Paste a link")) {
                val clip = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                if (clip.isBlank()) toast(AppLang.t("کلیپ‌بورد خالی است", "The clipboard is empty")) else handleLink(clip)
            }
        ))
        body.addView(text(AppLang.t(
            "قالب‌های پشتیبانی‌شده: WebP (ثابت/متحرک)، TGS و WEBM تلگرام، Lottie JSON، GIF، PNG، JPG، MP4 و ZIP (چند فایل = یک پک). آدرس ZIP گیت‌هاب هم پذیرفته می‌شود.",
            "Supported formats: WebP (static/animated), Telegram TGS and WEBM, Lottie JSON, GIF, PNG, JPG, MP4 and ZIP (several files = one pack). GitHub ZIP addresses are accepted too."
        ), 11f, secondary = true))

        // ---- ربات مرکزی
        section(AppLang.t("ربات مرکزی", "Central bot"))
        body.addView(text(AppLang.t(
            "آدرس و کلید ربات مرکزی با «سامانه شکلک‌ها» مشترک است (از همان‌جا قابل تغییر).",
            "The central bot address and key are shared with the “Emoji system” (change them there)."
        ), 11.5f, secondary = true))
        body.addView(text(AnimEmojiServer.base(this), 11.5f).apply { textDirection = View.TEXT_DIRECTION_LTR })
        body.addView(row(
            button(AppLang.t("آزمایش اتصال", "Test the connection")) {
                runIo(AppLang.t("در حال آزمایش…", "Testing…")) { AnimEmojiServer.ping(applicationContext) }
            },
            button(AppLang.t("تنظیمات سرور", "Server settings")) { startActivity(Intent(this, EmojiSystemActivity::class.java)) }
        ))
    }

    private fun packCard(p: AnimEmojiStore.Pack): View {
        val c = card()
        val kind = if (p.animated) AppLang.t("متحرک", "Animated") else AppLang.t("ثابت", "Static")
        val src = when (p.source) {
            "telegram" -> AppLang.t("تلگرام", "Telegram"); "server" -> AppLang.t("ربات مرکزی", "Central bot")
            "url" -> AppLang.t("آدرس ZIP (گیت‌هاب)", "ZIP link (GitHub)"); else -> AppLang.t("فایل", "Files")
        }
        c.addView(text(p.title, 13.5f, bold = true))
        c.addView(text("$kind · $src · " + TehranTime.faDigits(p.items.size.toString()) + AppLang.t(" استیکر", " stickers") + " · " + sizeText(AnimEmojiStore.sizeOf(this, p.id)) + (AnimEmojiLinks.linkFor(p)?.let { "\n$it" } ?: ""), 11.5f, secondary = true))
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(4)) }
        val wantAnim = AnimEmojiStore.animate(this)
        for (it in p.items.take(6)) {
            val dr = AnimEmojiDrawable(this, p.id, it.index, wantAnim)
            live.add(dr)
            strip.addView(ImageView(this).apply { setImageDrawable(dr); scaleType = ImageView.ScaleType.FIT_CENTER },
                LinearLayout.LayoutParams(dp(48), dp(48)))
            dr.start()
        }
        c.addView(strip)
        val btns = ArrayList<View>()
        btns.add(button(AppLang.t("باز کردن و ارسال", "Open and send")) { openPack(p) })
        if (p.source == "telegram" || p.source == "server") btns.add(button(AppLang.t("به‌روزرسانی", "Update")) { handleLink(p.id) })
        if (p.source == "url" && p.tag.startsWith("https://")) btns.add(button(AppLang.t("به‌روزرسانی", "Update")) { handleLink(p.tag) })
        AnimEmojiLinks.linkFor(p)?.let { link -> btns.add(button(AppLang.t("QR و لینک", "QR and link")) { showQr(p, link) }) }
        btns.add(button(AppLang.t("ارسال ZIP", "Send ZIP")) { AnimEmojiShare.sharePackZip(this, p.id) })
        btns.add(button(AppLang.t("حذف", "Delete")) {
            AlertDialog.Builder(this).setTitle(AppLang.t("حذف پک", "Delete pack"))
                .setMessage(AppLang.t("پک «${p.title}» حذف شود؟", "Delete the pack “${p.title}”?"))
                .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> AnimEmojiStore.delete(this, p.id); render() }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled(MenuTarget.FONT_MANAGER)
        })
        // دکمه‌ها دوتا‌دوتا در یک ردیف تا روی صفحهٔ کوچک جا شوند
        btns.chunked(2).forEach { c.addView(row(*it.toTypedArray())) }
        return c
    }

    // ------------------------------------------------------------------ نمایش و ارسال استیکرهای یک پک

    private fun openPack(p: AnimEmojiStore.Pack) {
        val drawables = ArrayList<AnimEmojiDrawable>()
        val wantAnim = AnimEmojiStore.animate(this)
        val cols = 4
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        p.items.chunked(cols).forEach { rowItems ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (item in rowItems) {
                val dr = AnimEmojiDrawable(this, p.id, item.index, wantAnim)
                drawables.add(dr)
                r.addView(ImageView(this).apply {
                    setImageDrawable(dr); scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                    setOnClickListener { sendOptions(p, item.index) }
                }, LinearLayout.LayoutParams(0, dp(76), 1f))
                dr.start()
            }
            // سلول‌های خالی آخرین ردیف
            repeat(cols - rowItems.size) { r.addView(View(this), LinearLayout.LayoutParams(0, dp(76), 1f)) }
            grid.addView(r, LinearLayout.LayoutParams(-1, -2))
        }
        val scroll = ScrollView(this).apply { addView(grid, -1, -2) }
        val dialog = AlertDialog.Builder(this)
            .setTitle(p.title)
            .setView(scroll)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled(MenuTarget.FONT_MANAGER)
        dialog.setOnDismissListener { drawables.forEach { it.stop() } }
    }

    private fun sendOptions(p: AnimEmojiStore.Pack, index: Int) {
        val targets = AnimEmojiShare.installedTargets(this)
        val labels = ArrayList<String>()
        labels.add(AppLang.t("ارسال (منوی اندروید)", "Send (Android share menu)"))
        labels.add(AppLang.t("کپی در کلیپ‌بورد", "Copy to the clipboard"))
        targets.forEach { labels.add(AppLang.t("ارسال مستقیم به ", "Send directly to ") + it.label) }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ارسال استیکر", "Send the sticker"))
            .setItems(labels.toTypedArray()) { _, i ->
                when (i) {
                    0 -> AnimEmojiShare.share(this, p.id, index)
                    1 -> AnimEmojiShare.copy(this, p.id, index)
                    else -> AnimEmojiShare.send(this, p.id, index, targets[i - 2].pkg)
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled(MenuTarget.FONT_MANAGER)
    }

    private fun showQr(p: AnimEmojiStore.Pack, link: String) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(16), dp(12), dp(16), dp(4)) }
        col.addView(ImageView(this).apply { setImageBitmap(AnimEmojiLinks.qr(link)) }, LinearLayout.LayoutParams(dp(240), dp(240)))
        col.addView(TextView(this).apply { text = link; textSize = 12f; textDirection = View.TEXT_DIRECTION_LTR; setPadding(0, dp(8), 0, 0); gravity = Gravity.CENTER })
        AlertDialog.Builder(this).setTitle(p.title).setView(col)
            .setPositiveButton(AppLang.t("اشتراک لینک", "Share link")) { _, _ ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), p.title))
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled(MenuTarget.FONT_MANAGER)
    }

    // ------------------------------------------------------------------ عملیات

    /** لینک/QR/متن چسبانده‌شده ← نصب پک استیکر (ربات مرکزی ← توکن شخصی). */
    private fun handleLink(text: String) {
        if (busy) return
        busy = true
        setStatus(AppLang.t("در حال افزودن پک…", "Adding the pack…"))
        val app = applicationContext
        Thread {
            val r = AnimEmojiLinks.installFromLink(app, text, AnimEmojiStore.KIND_STICKER) { d, t ->
                ui { setStatus(AppLang.t("در حال دانلود: ", "Downloading: ") + TehranTime.faDigits("$d/$t")) }
            }
            ui { finishImport(r) }
        }.start()
    }

    private fun runIo(msg: String, work: () -> String) {
        if (busy) return
        busy = true
        setStatus(msg)
        Thread {
            val out = try { work() } catch (e: Exception) { AppLang.t("ناموفق بود: ", "Failed: ") + (e.message ?: "") }
            ui { busy = false; setStatus(""); toast(out); render() }
        }.start()
    }

    private fun setStatus(s: String) { status = s; statusView?.text = s }

    private fun askTitleAndImport(uris: List<Uri>) {
        val box = field(AppLang.t("نام پک", "Pack name"), "")
        box.textDirection = AppLang.textDirection
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("نام پک", "Pack name"))
            .setView(box)
            .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ ->
                busy = true
                setStatus(AppLang.t("در حال افزودن فایل‌ها…", "Adding the files…"))
                val app = applicationContext
                val title = box.text.toString()
                Thread {
                    val r = AnimEmojiImporter.importFiles(app, uris, title, AnimEmojiStore.KIND_STICKER) { d, t ->
                        ui { setStatus(AppLang.t("در حال پردازش: ", "Processing: ") + TehranTime.faDigits("$d/$t")) }
                    }
                    ui { finishImport(r) }
                }.start()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled(MenuTarget.FONT_MANAGER)
    }

    private fun finishImport(r: AnimEmojiImporter.Result) {
        busy = false
        setStatus("")
        when (r) {
            is AnimEmojiImporter.Result.Ok -> toast(
                AppLang.t("پک «${r.pack.title}» اضافه شد (${r.pack.items.size} استیکر)", "Pack “${r.pack.title}” was added (${r.pack.items.size} stickers)") +
                    if (r.skipped > 0) AppLang.t("؛ ${r.skipped} مورد نشد", "; ${r.skipped} skipped") else ""
            )
            is AnimEmojiImporter.Result.Fail -> {
                // پیام خطا (با علت دقیق) در پنجره می‌آید تا مثل Toast زود ناپدید نشود؛ با «کپی» می‌شود برای پشتیبانی فرستاد
                AlertDialog.Builder(this)
                    .setTitle(AppLang.t("افزودن پک ناموفق بود", "Adding the pack failed"))
                    .setMessage(r.message)
                    .setPositiveButton(AppLang.t("باشه", "OK"), null)
                    .setNeutralButton(AppLang.t("کپی خطا", "Copy the error")) { _, _ ->
                        (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                            .setPrimaryClip(android.content.ClipData.newPlainText("error", r.message))
                    }
                    .showStyled(MenuTarget.FONT_MANAGER)
            }
        }
        render()
    }
}
