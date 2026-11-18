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
import android.widget.CheckBox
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
import androidx.appcompat.widget.SwitchCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

/**
 * «سامانه شکلک‌ها»: فهرست پک‌های ایموجی ثابت و متحرک با تنظیماتشان.
 *  • ایموجی‌های ثابت: دسته‌های استاندارد (نمایش/پنهان‌کردن در انتخاب‌گر)، فونت ایموجی و پک‌های ثابتِ سفارشی.
 *  • ایموجی‌های متحرک: پک‌های TGS / Lottie / WebP / GIF؛ افزودن از تلگرام (لینک پک) یا از فایل،
 *    فعال/غیرفعال، به‌روزرسانی، اشتراک لینک و حذف. هیچ پک پیش‌فرضی همراه برنامه نیست.
 */
class EmojiSystemActivity : AppCompatActivity() {

    private lateinit var body: LinearLayout
    private lateinit var linkBox: EditText
    private var busy = false
    private var status = ""
    private var statusView: TextView? = null
    private val live = ArrayList<AnimEmojiDrawable>()
    private var repoMessage = ""

    private val scanLauncher = registerForActivityResult(ScanContract()) { r ->
        val t = r.contents
        if (!t.isNullOrBlank()) handleLink(t)
    }

    private val backupLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) runIo(AppLang.t("در حال ساخت پشتیبان…", "Making the backup…")) {
            val n = AnimEmojiLinks.backup(applicationContext, uri)
            AppLang.t("پشتیبان $n پک ساخته شد", "Backup of $n pack(s) created")
        }
    }

    private val restoreLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runIo(AppLang.t("در حال بازیابی…", "Restoring…")) {
            val n = AnimEmojiLinks.restore(applicationContext, uri)
            AppLang.t("$n پک بازیابی شد", "$n pack(s) restored")
        }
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
            text = AppLang.t("سامانه شکلک‌ها", "Emoji system")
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let { handleLink(it.toString()) }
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

    private fun sw(label: String, on: Boolean, change: (Boolean) -> Unit) {
        body.addView(SwitchCompat(this).apply {
            text = label; textSize = 13f; setTextColor(color(R.attr.appText)); isChecked = on
            setOnCheckedChangeListener { b, v -> if (b.isPressed) change(v) }
        }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun field(hint: String, value: String, secret: Boolean = false) = EditText(this).apply {
        this.hint = hint; setText(value); textSize = 13f; setSingleLine(true)
        textDirection = View.TEXT_DIRECTION_LTR
        inputType = InputType.TYPE_CLASS_TEXT or (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_URI)
    }

    // ------------------------------------------------------------------ صفحه

    private fun render() {
        live.forEach { it.stop() }; live.clear()
        body.removeAllViews()
        val packs = AnimEmojiStore.emojiPacks(this)
        val animated = packs.filter { it.animated }
        val statics = packs.filter { !it.animated }

        body.addView(text(AppLang.t(
            "ایموجی‌های متحرک و سفارشی مثل تلگرام: پک را از تلگرام یا فایل اضافه کنید و در دکمهٔ ایموجی (صفحهٔ «متحرک» کنار صفحهٔ ایموجی) داخل تالار گفتگو و نظرهای واژگان بفرستید. در برنامه‌های بدون این سامانه، فقط ایموجی جایگزین دیده می‌شود.",
            "Animated and custom emoji like Telegram: add a pack from Telegram or files and send it from the emoji button (the “Animated” page next to the emoji page) in the public forum and word comments. In apps without this system only the fallback emoji is shown."
        ), 12f, secondary = true))
        statusView = text(status, 12f).also { body.addView(it) }
        body.addView(text(AppLang.t("فضای مصرفی پک‌ها: ", "Space used by packs: ") + sizeText(AnimEmojiStore.totalSize(this)), 11.5f, secondary = true))

        // ---- ثابت
        section(AppLang.t("ایموجی‌های ثابت", "Static emoji"))
        val std = card()
        std.addView(text(AppLang.t("ایموجی‌های استاندارد (با فونت ایموجی)", "Standard emoji (with the emoji font)"), 13.5f, bold = true))
        std.addView(text(AppLang.t("فونت فعلی: ", "Current font: ") + EmojiFontManager.displayName(this, EmojiFontManager.selectedId(this)), 11.5f, secondary = true))
        val hidden = AnimEmojiStore.hiddenCategories(this)
        EmojiData.categories.forEachIndexed { i, c ->
            std.addView(CheckBox(this).apply {
                text = "${c.icon}  ${c.title}  (${TehranTime.faDigits(c.emojis.size.toString())})"
                textSize = 12.5f; setTextColor(color(R.attr.appText)); isChecked = i !in hidden
                setOnCheckedChangeListener { b, on -> if (b.isPressed) AnimEmojiStore.setCategoryHidden(this@EmojiSystemActivity, i, !on) }
            })
        }
        std.addView(row(button(AppLang.t("فونت‌های ایموجی", "Emoji fonts")) { startActivity(Intent(this, EmojiFontActivity::class.java)) }))
        body.addView(std)
        for (p in statics) body.addView(packCard(p))

        // ---- متحرک
        section(AppLang.t("ایموجی‌های متحرک", "Animated emoji"))
        if (animated.isEmpty()) {
            body.addView(text(AppLang.t("هنوز پک متحرکی اضافه نکرده‌اید.", "You haven't added any animated pack yet."), 12.5f, secondary = true))
        }
        for (p in animated) body.addView(packCard(p))

        // ---- پک‌های پیشنهادی از مخزن (بدون نیاز به توکن)
        section(AppLang.t("پک‌های پیشنهادی (مخزن)", "Suggested packs (repository)"))
        body.addView(text(AppLang.t("پک‌های آمادهٔ مخزن بدون توکن تلگرام دانلود می‌شوند و نسخهٔ جدیدشان تشخیص داده می‌شود.", "Ready-made repository packs download without a Telegram token and new versions are detected."), 11.5f, secondary = true))
        if (repoMessage.isNotBlank()) body.addView(text(repoMessage, 12f))
        body.addView(row(
            button(AppLang.t("بررسی مخزن", "Check the repository")) { checkRepo() },
            button(AppLang.t("به‌روزرسانی همه", "Update all")) { updateAllRepo() }
        ))
        val remote = AnimEmojiRepo.cachedCatalog()
        for (r in remote) body.addView(remoteCard(r))
        if (remote.isEmpty()) body.addView(text(AppLang.t("فهرستی دریافت نشده؛ «بررسی مخزن» را بزنید.", "No list received yet; tap “Check the repository”."), 12f, secondary = true))

        // ---- افزودن
        section(AppLang.t("افزودن پک", "Add a pack"))
        linkBox = field("https://t.me/addemoji/…  |  https://github.com/…/پک.zip", "")
        body.addView(linkBox)
        body.addView(row(
            button(AppLang.t("دریافت پک (لینک)", "Get a pack (link)")) { fromTelegram() },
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
            "آدرس ZIP گیت‌هاب هم پذیرفته می‌شود: آدرس فایل .zip را در کادر بالا بچسبانید و «دریافت پک (لینک)» را بزنید؛ فایل دانلود و خودکار باز می‌شود و ایموجی‌هایش یک پک می‌شوند. (blob/raw، releases و archive پشتیبانی می‌شود؛ حداکثر ۴۰ مگابایت)",
            "GitHub ZIP addresses are accepted too: paste the .zip file address above and tap “Get a pack (link)”; the file is downloaded and unpacked automatically into one pack. (blob/raw, releases and archive links work; max 40 MB)"
        ), 11f, secondary = true))
        body.addView(row(
            button(AppLang.t("🎨 ساخت ایموجی", "🎨 Emoji maker")) { startActivity(Intent(this, EmojiMakerActivity::class.java)) }
        ))
        body.addView(text(AppLang.t(
            "قالب‌های پشتیبانی‌شده: TGS و WEBM تلگرام، Lottie JSON، WebP (ثابت/متحرک)، GIF، APNG/PNG، JPG، MP4 و ZIP (چند فایل = یک پک). ویدیوها هنگام افزودن به WebP متحرک تبدیل می‌شوند. در اندرویدهای قدیمی‌تر از ۹، WebP/GIF فقط ثابت نشان داده می‌شود.",
            "Supported formats: Telegram TGS and WEBM, Lottie JSON, WebP (static/animated), GIF, APNG/PNG, JPG, MP4 and ZIP (several files = one pack). Videos are converted to animated WebP when added. On Android older than 9, WebP/GIF is shown static."
        ), 11f, secondary = true))

        // ---- تنظیمات
        section(AppLang.t("تنظیمات", "Settings"))
        sw(AppLang.t("نمایش متحرک (خاموش = همه ثابت)", "Animate (off = all static)"), AnimEmojiStore.animate(this)) { AnimEmojiStore.setAnimate(this, it) }
        sw(AppLang.t("متحرک بودن در انتخاب‌گر ایموجی", "Animate inside the emoji picker"), AnimEmojiStore.animateInPicker(this)) { AnimEmojiStore.setAnimateInPicker(this, it) }
        sw(AppLang.t("توقف حرکت در حالت صرفه‌جویی باتری", "Pause animation in battery saver"), AnimEmojiStore.pauseOnPowerSave(this)) { AnimEmojiStore.setPauseOnPowerSave(this, it) }
        sw(AppLang.t("تکرار بی‌پایان حرکت", "Loop forever"), AnimEmojiStore.loopForever(this)) { AnimEmojiStore.setLoopForever(this, it) }
        sw(AppLang.t("دانلود خودکار پکِ دیده‌شده در پیام دیگران (اول مخزن، بعد تلگرام با توکن)", "Auto-download a pack seen in others' messages (repository first, then Telegram with a token)"), AnimEmojiStore.autoFetch(this)) { AnimEmojiStore.setAutoFetch(this, it) }
        body.addView(row(
            button(AppLang.t("اندازه: ", "Size: ") + TehranTime.faDigits("${AnimEmojiStore.sizePercent(this)}%")) {
                val opts = listOf(100, 130, 160, 200)
                AlertDialog.Builder(this).setTitle(AppLang.t("اندازهٔ ایموجی سفارشی نسبت به متن", "Custom emoji size relative to the text"))
                    .setItems(opts.map { "$it%" }.toTypedArray()) { _, i -> AnimEmojiStore.setSizePercent(this, opts[i]); render() }.showStyled(MenuTarget.FONT_MANAGER)
            },
            button(AppLang.t("حداکثر همزمان: ", "Max at once: ") + TehranTime.faDigits(AnimEmojiStore.maxConcurrent(this).toString())) {
                val opts = listOf(4, 8, 12, 20, 40)
                AlertDialog.Builder(this).setTitle(AppLang.t("حداکثر ایموجی متحرکِ هم‌زمان", "Maximum simultaneously animated emoji"))
                    .setItems(opts.map { it.toString() }.toTypedArray()) { _, i -> AnimEmojiStore.setMaxConcurrent(this, opts[i]); render() }.showStyled(MenuTarget.FONT_MANAGER)
            }
        ))
        body.addView(row(
            button(AppLang.t("پشتیبان‌گیری از پک‌ها", "Back up packs")) { backupLauncher.launch("dabire_emoji_backup.zip") },
            button(AppLang.t("بازیابی پشتیبان", "Restore a backup")) { restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }
        ))
        body.addView(text(AppLang.t("توکن ربات تلگرام (برای گرفتن پک؛ از @BotFather بگیرید)", "Telegram bot token (to fetch packs; get it from @BotFather)"), 12f, secondary = true).apply { setPadding(0, dp(8), 0, 0) })
        val tokenBox = field("123456:ABC…", AnimEmojiStore.botToken(this), secret = true)
        body.addView(tokenBox)
        body.addView(text(AppLang.t("آدرس API تلگرام (اختیاری؛ برای پروکسی/آینه اگر تلگرام فیلتر است)", "Telegram API address (optional; for a proxy/mirror if Telegram is blocked)"), 12f, secondary = true).apply { setPadding(0, dp(6), 0, 0) })
        val apiBox = field("https://api.telegram.org", AnimEmojiStore.apiBase(this).takeIf { it != "https://api.telegram.org" } ?: "")
        body.addView(apiBox)
        body.addView(text(AppLang.t("آدرس پوشهٔ مخزن پک‌ها (اختیاری؛ باید catalog.json داشته باشد)", "Packs repository folder address (optional; needs a catalog.json)"), 12f, secondary = true).apply { setPadding(0, dp(6), 0, 0) })
        val repoBox = field(AnimEmojiRepo.DEFAULT_BASE, AnimEmojiStore.repoBase(this))
        body.addView(repoBox)
        body.addView(text(AppLang.t("آدرس ربات مرکزی (اختیاری؛ کاربر بدون توکن پک تلگرام را می‌گیرد — پوشهٔ central-bot)", "Central bot address (optional; users get Telegram packs without a token — the central-bot folder)"), 12f, secondary = true).apply { setPadding(0, dp(6), 0, 0) })
        val serverBox = field("https://…workers.dev", AnimEmojiStore.serverBase(this))
        body.addView(serverBox)
        val serverKeyBox = field(AppLang.t("کلید ربات مرکزی (اگر APP_KEY گذاشته‌اید)", "Central bot key (if you set an APP_KEY)"), AnimEmojiStore.serverKey(this), secret = true)
        body.addView(serverKeyBox)
        body.addView(row(button(AppLang.t("آزمایش اتصال", "Test the connection")) {
            AnimEmojiStore.setServerBase(this, serverBox.text.toString()); AnimEmojiStore.setServerKey(this, serverKeyBox.text.toString())
            runIo(AppLang.t("در حال آزمایش…", "Testing…")) { AnimEmojiServer.ping(applicationContext) }
        }))
        body.addView(row(
            button(AppLang.t("ذخیرهٔ توکن و آدرس", "Save token and address")) {
                AnimEmojiStore.setBotToken(this, tokenBox.text.toString()); AnimEmojiStore.setApiBase(this, apiBox.text.toString())
                AnimEmojiStore.setRepoBase(this, repoBox.text.toString())
                AnimEmojiStore.setServerBase(this, serverBox.text.toString()); AnimEmojiStore.setServerKey(this, serverKeyBox.text.toString())
                toast(AppLang.t("ذخیره شد", "Saved"))
            },
            button(AppLang.t("پاک‌کردن کش تصویر", "Clear the image cache")) { AnimEmojiRender.clearCaches(); toast(AppLang.t("کش پاک شد", "Cache cleared")) }
        ))

        // ---- راهنما
        section(AppLang.t("چطور پک تلگرام بسازم و اضافه کنم؟", "How do I make a Telegram pack and add it?"))
        body.addView(text(AppLang.t(
            "۱) در تلگرام به @Stickers پیام بدهید، /newemojipack را بزنید و ایموجی‌ها (تصویر، TGS یا WEBM) را بفرستید تا پک ساخته شود.\n" +
                "۲) در تلگرام به @BotFather بروید، /newbot را بزنید و توکن ربات خودتان را بگیرید؛ آن را بالا ذخیره کنید.\n" +
                "۳) لینک پک (t.me/addemoji/…) را در کادر «افزودن پک» بچسبانید و «دریافت از تلگرام» را بزنید.\n" +
                "اگر تلگرام در اینترنت شما فیلتر است، از فیلترشکن یا آدرس API جایگزین استفاده کنید.",
            "1) In Telegram message @Stickers, send /newemojipack and upload the emoji (images, TGS or WEBM) to create the pack.\n" +
                "2) Message @BotFather, send /newbot and get your own bot token; save it above.\n" +
                "3) Paste the pack link (t.me/addemoji/…) in the “Add a pack” box and tap “Get from Telegram”.\n" +
                "If Telegram is blocked on your connection, use a VPN or an alternative API address."
        ), 11.5f, secondary = true))
    }

    private fun packCard(p: AnimEmojiStore.Pack): View {
        val c = card()
        val kind = if (p.animated) AppLang.t("متحرک", "Animated") else AppLang.t("ثابت", "Static")
        val src = when (p.source) { "telegram" -> AppLang.t("تلگرام", "Telegram"); "repo" -> AppLang.t("مخزن", "Repository"); "server" -> AppLang.t("ربات مرکزی", "Central bot"); "url" -> AppLang.t("آدرس ZIP (گیت‌هاب)", "ZIP link (GitHub)"); else -> AppLang.t("فایل", "Files") }
        c.addView(text(p.title, 13.5f, bold = true))
        c.addView(text("$kind · $src · " + TehranTime.faDigits(p.items.size.toString()) + AppLang.t(" ایموجی", " emoji") + " · " + sizeText(AnimEmojiStore.sizeOf(this, p.id)) + (AnimEmojiLinks.linkFor(p)?.let { "\n$it" } ?: ""), 11.5f, secondary = true))
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(4)) }
        val wantAnim = AnimEmojiStore.animate(this)
        for (it in p.items.take(8)) {
            val dr = AnimEmojiDrawable(this, p.id, it.index, wantAnim)
            live.add(dr)
            strip.addView(ImageView(this).apply { setImageDrawable(dr); scaleType = ImageView.ScaleType.FIT_CENTER },
                LinearLayout.LayoutParams(dp(40), dp(40)))
            dr.start()
        }
        c.addView(strip)
        c.addView(SwitchCompat(this).apply {
            text = AppLang.t("نمایش در انتخاب‌گر", "Show in the picker"); textSize = 12.5f
            setTextColor(color(R.attr.appText)); isChecked = p.enabled
            setOnCheckedChangeListener { b, on -> if (b.isPressed) AnimEmojiStore.setEnabled(this@EmojiSystemActivity, p.id, on) }
        })
        val btns = ArrayList<View>()
        if (p.source == "telegram" || p.source == "server") btns.add(button(AppLang.t("به‌روزرسانی", "Update")) { handleLink(p.id) })
        if (p.source == "url" && p.tag.startsWith("https://")) btns.add(button(AppLang.t("به‌روزرسانی", "Update")) { handleLink(p.tag) })
        if (p.source == "repo") btns.add(button(AppLang.t("به‌روزرسانی", "Update")) { AnimEmojiRepo.cachedCatalog().firstOrNull { it.id == p.id }?.let { installRepo(it) } ?: checkRepo() })
        AnimEmojiLinks.linkFor(p)?.let { link -> btns.add(button(AppLang.t("QR و لینک", "QR and link")) { showQr(p, link) }) }
        btns.add(button(AppLang.t("ارسال ZIP", "Send ZIP")) { AnimEmojiShare.sharePackZip(this, p.id) })
        btns.add(button(AppLang.t("حذف", "Delete")) {
            AlertDialog.Builder(this).setTitle(AppLang.t("حذف پک", "Delete pack"))
                .setMessage(AppLang.t("پک «${p.title}» حذف شود؟ ایموجی‌های آن در پیام‌ها فقط به‌صورت ایموجی جایگزین دیده می‌شوند.", "Delete the pack “${p.title}”? Its emoji will only show as the fallback emoji in messages."))
                .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> AnimEmojiStore.delete(this, p.id); render() }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled(MenuTarget.FONT_MANAGER)
        })
        c.addView(row(*btns.toTypedArray()))
        return c
    }

    // ------------------------------------------------------------------ عملیات

    private fun remoteCard(r: AnimEmojiRepo.RemotePack): View {
        val c = card()
        val st = AnimEmojiRepo.statusOf(this, r)
        c.addView(text(r.title, 13.5f, bold = true))
        val stText = when (st) {
            AnimEmojiRepo.Status.NOT_INSTALLED -> AppLang.t("نصب نشده", "Not installed")
            AnimEmojiRepo.Status.UPDATE_AVAILABLE -> AppLang.t("🔔 نسخهٔ جدید دارد", "🔔 Update available")
            AnimEmojiRepo.Status.UP_TO_DATE -> AppLang.t("✓ نصب و به‌روز", "✓ Installed and up to date")
        }
        val mb = if (r.size > 0) TehranTime.faDigits(String.format(java.util.Locale.US, "%.1f", r.size / 1048576.0)) + AppLang.t(" مگابایت", " MB") else ""
        val cnt = if (r.count > 0) TehranTime.faDigits(r.count.toString()) + AppLang.t(" ایموجی", " emoji") else ""
        c.addView(text(listOf(stText, cnt, mb).filter { it.isNotBlank() }.joinToString("  ·  "), 11.5f, secondary = true))
        if (st != AnimEmojiRepo.Status.UP_TO_DATE) {
            c.addView(row(button(if (st == AnimEmojiRepo.Status.NOT_INSTALLED) AppLang.t("دانلود", "Download") else AppLang.t("به‌روزرسانی", "Update")) { installRepo(r) }))
        }
        return c
    }

    private fun checkRepo() {
        if (busy) return
        busy = true
        setStatus(AppLang.t("در حال بررسی مخزن…", "Checking the repository…"))
        val app = applicationContext
        Thread {
            var err = ""
            try { AnimEmojiRepo.fetchCatalog(app) } catch (e: Exception) { err = e.message ?: "" }
            ui { busy = false; setStatus(""); repoMessage = err; render() }
        }.start()
    }

    private fun installRepo(r: AnimEmojiRepo.RemotePack) {
        if (busy) return
        busy = true
        setStatus(AppLang.t("در حال دانلود «${r.title}»…", "Downloading “${r.title}”…"))
        val app = applicationContext
        Thread {
            val res = AnimEmojiRepo.install(app, r)
            ui { repoMessage = ""; finishImport(res) }
        }.start()
    }

    private fun updateAllRepo() {
        val todo = AnimEmojiRepo.cachedCatalog().filter { AnimEmojiRepo.statusOf(this, it) == AnimEmojiRepo.Status.UPDATE_AVAILABLE }
        if (todo.isEmpty()) { toast(AppLang.t("نسخهٔ جدیدی برای پک‌های نصب‌شده نیست", "No new version for the installed packs")); return }
        if (busy) return
        busy = true
        val app = applicationContext
        Thread {
            var ok = 0
            for ((i, r) in todo.withIndex()) {
                ui { setStatus(AppLang.t("در حال به‌روزرسانی ${i + 1} از ${todo.size}…", "Updating ${i + 1} of ${todo.size}…")) }
                if (AnimEmojiRepo.install(app, r) is AnimEmojiImporter.Result.Ok) ok++
            }
            ui { busy = false; setStatus(""); toast(AppLang.t("$ok پک به‌روزرسانی شد", "$ok pack(s) updated")); render() }
        }.start()
    }

    private fun sizeText(b: Long): String =
        if (b < 1024 * 1024) TehranTime.faDigits(((b + 1023) / 1024).toString()) + AppLang.t(" کیلوبایت", " KB")
        else TehranTime.faDigits(String.format(java.util.Locale.US, "%.1f", b / 1048576.0)) + AppLang.t(" مگابایت", " MB")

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

    /** لینک/QR/متن چسبانده‌شده ← نصب پک. */
    private fun handleLink(text: String) {
        if (busy) return
        busy = true
        setStatus(AppLang.t("در حال افزودن پک…", "Adding the pack…"))
        val app = applicationContext
        Thread {
            val r = AnimEmojiLinks.installFromLink(app, text) { d, t -> ui { setStatus(AppLang.t("در حال دانلود: ", "Downloading: ") + TehranTime.faDigits("$d/$t")) } }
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

    private fun fromTelegram() {
        if (busy) return
        handleLink(linkBox.text.toString())   // مخزن ← ربات مرکزی ← توکن شخصی
    }

    private fun importTelegram(input: String) {
        if (busy) return
        busy = true
        setStatus(AppLang.t("در حال اتصال به تلگرام…", "Connecting to Telegram…"))
        val app = applicationContext
        Thread {
            val r = AnimEmojiImporter.importTelegram(app, input) { d, t ->
                ui { setStatus(AppLang.t("در حال دانلود پک: ", "Downloading the pack: ") + TehranTime.faDigits("$d/$t")) }
            }
            ui { finishImport(r) }
        }.start()
    }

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
                    val r = AnimEmojiImporter.importFiles(app, uris, title) { d, t ->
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
                AppLang.t("پک «${r.pack.title}» اضافه شد (${r.pack.items.size} ایموجی)", "Pack “${r.pack.title}” was added (${r.pack.items.size} emoji)") +
                    if (r.skipped > 0) AppLang.t("؛ ${r.skipped} مورد نشد", "; ${r.skipped} skipped") else ""
            )
            is AnimEmojiImporter.Result.Fail -> toast(r.message)
        }
        render()
    }
}
