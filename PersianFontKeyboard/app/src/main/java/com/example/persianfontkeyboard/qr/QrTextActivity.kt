package com.example.persianfontkeyboard.qr

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.FontManager
import com.example.persianfontkeyboard.MediaExport
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.dictionary.AddEditWordActivity
import com.example.persianfontkeyboard.dictionary.AppKeyboardAttach
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.dictionary.MyDictionariesActivity
import com.example.persianfontkeyboard.showStyled
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * «متن به QR Code و برعکس».
 *
 *  • متن به QR: نوشتن با کیبورد اپلیکیشن (همهٔ دبیره‌ها) و هر فونت، متن‌های افزودهٔ اختیاری (فارسی/انگلیسی)،
 *    تنظیمات ظاهر QR و خروجی PNG / JPG / PDF / SVG (ذخیره یا اشتراک).
 *  • QR به متن: اسکن با دوربین، تصویر از گالری، تصویری که از برنامهٔ دیگر «اشتراک» می‌شود، یا کلیپ‌بورد.
 *    اگر QR لینک دیکشنری «دبیره ایرانی» باشد مستقیم به ورود فرهنگ واژگان می‌رود (همان موتور QR فرهنگ واژگان).
 */
class QrTextActivity : BaseDictActivity() {

    companion object {
        /** متن ویرایشگر اصلی که در کادر ورودی گذاشته می‌شود. */
        const val EXTRA_EDITOR_TEXT = "qr_editor_text"

        /** متن خوانده‌شده که برای درج در ویرایشگر اصلی برگردانده می‌شود. */
        const val EXTRA_RESULT_TEXT = "qr_result_text"

        /** اگر درست باشد دکمهٔ «درج در ویرایشگر اصلی» نشان داده می‌شود. */
        const val EXTRA_FOR_RESULT = "qr_for_result"

        /** ۰ متن به QR (پیش‌فرض)، ۱ QR به متن. */
        const val EXTRA_MODE = "qr_mode"

        private const val MODE_ENCODE = 0
        private const val MODE_DECODE = 1
    }

    override fun screenTitle(): String = AppLang.t("متن به QR Code و برعکس", "Text ⇄ QR Code")

    override fun menuTarget(): MenuTarget = MenuTarget.QR_CODE

    private lateinit var s: QrSettings
    private val handler = Handler(Looper.getMainLooper())
    private val regenRunnable = Runnable { regenerate() }
    private var verifyJob: Job? = null
    private var mode = MODE_ENCODE
    private var forResult = false

    // ساخت QR
    private lateinit var encodeSection: LinearLayout
    private lateinit var inputBox: EditText
    private lateinit var fontBtn: Button
    private lateinit var cbMadeBy: CheckBox
    private lateinit var cbNotice: CheckBox
    private lateinit var cbLink: CheckBox
    private lateinit var payloadView: TextView
    private lateinit var capLabel: TextView
    private lateinit var verifyLabel: TextView
    private lateinit var qrHolder: LinearLayout
    private lateinit var qrImage: ImageView
    private lateinit var settingsToggle: Button
    private lateinit var settingsBody: LinearLayout
    private lateinit var appKeyboard: AppKeyboardAttach
    private var matrix: QrEngine.QrMatrix? = null
    private var built: QrEngine.Built? = null

    /** متنِ دارای قلم/سبکِ ویرایشگر اصلی (برای نوشتهٔ زیر QR)؛ داده‌ی خودِ QR همان متن ساده است. */
    private var richSnap: CharSequence? = null
    private var richJob: Job? = null

    private fun richActive(): Boolean {
        val r = richSnap ?: return false
        return s.caption && inputBox.text.toString() == r.toString().take(3000)
    }

    /** زیرنویسِ بدونِ نوشتهٔ اصلی (ساخته‌شده با…، لینک، …) برای وقتی نوشتهٔ اصلی تصویرِ دارای قلم است. */
    private fun restCaptionFor(b: QrEngine.Built): CharSequence? {
        if (!s.caption) return null
        val full = QrEngine.styled(this, b, mainFace(), appFace())
        val first = b.pieces.firstOrNull()?.text?.length ?: 0
        return if (full.length > first) full.subSequence(first, full.length) else null
    }

    // خواندن QR
    private lateinit var decodeSection: LinearLayout
    private lateinit var resultCard: LinearLayout
    private lateinit var resultKind: TextView
    private lateinit var resultView: TextView
    private lateinit var resultActions: LinearLayout
    private var decodedFull = ""
    private var showClean = false

    private lateinit var modeEncBtn: Button
    private lateinit var modeDecBtn: Button

    private val scanLauncher = registerForActivityResult(ScanContract()) { r ->
        val t = r.contents
        if (!t.isNullOrEmpty()) showDecoded(t)
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) decodeUri(uri)
    }

    // ------------------------------------------------------------------ ساخت صفحه

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        s = QrPrefs.load(this)
        forResult = intent.getBooleanExtra(EXTRA_FOR_RESULT, false)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(buildModeBar())
        encodeSection = buildEncodeSection()
        decodeSection = buildDecodeSection()
        content.addView(encodeSection, lp(10))
        content.addView(decodeSection, lp(10))

        val start = intent.getStringExtra(EXTRA_EDITOR_TEXT).orEmpty()
        if (start.isNotBlank()) {
            inputBox.setText(start)
            inputBox.setSelection(inputBox.text.length)
        }
        richSnap = com.example.persianfontkeyboard.BrushTextEditor.takeQrRich()
        val wantDecode = intent.getIntExtra(EXTRA_MODE, MODE_ENCODE) == MODE_DECODE
        setMode(if (wantDecode) MODE_DECODE else MODE_ENCODE)
        regenerate()
        handleIncoming(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun buildModeBar(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        modeEncBtn = button(AppLang.t("متن به QR", "Text to QR")) { setMode(MODE_ENCODE) }
        modeDecBtn = button(AppLang.t("QR به متن", "QR to text")) { setMode(MODE_DECODE) }
        val hist = button("🕘", filled = false) { showHistory() }
        val w1 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        w1.marginEnd = dp(4)
        val w2 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        w2.marginEnd = dp(4)
        row.addView(modeEncBtn, w1)
        row.addView(modeDecBtn, w2)
        row.addView(hist, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return row
    }

    private fun styleModeButton(b: Button, active: Boolean) {
        b.backgroundTintList = ColorStateList.valueOf(color(if (active) R.attr.appAccent else R.attr.appSurface))
        b.setTextColor(if (active) color(R.attr.appOnAccent) else textColor())
    }

    private fun setMode(m: Int) {
        mode = m
        encodeSection.visibility = if (m == MODE_ENCODE) View.VISIBLE else View.GONE
        decodeSection.visibility = if (m == MODE_DECODE) View.VISIBLE else View.GONE
        styleModeButton(modeEncBtn, m == MODE_ENCODE)
        styleModeButton(modeDecBtn, m == MODE_DECODE)
        // کیبورد اپلیکیشن فقط برای نوشتن لازم است
        if (m == MODE_DECODE && appKeyboard.isAppKeyboardVisible()) appKeyboard.usePhoneKeyboard()
    }

    // ------------------------------------------------------------------ فونت‌ها

    /** فونت پیش‌فرض اپلیکیشن (فونت انتخاب‌شدهٔ برنامه). */
    private fun appFace(): Typeface = FontManager.createTypeface(this, FontManager.getSelectedFontFile(this))

    /** فونت متن کاربر: فونتی که در همین صفحه انتخاب کرده، وگرنه فونت پیش‌فرض اپلیکیشن. */
    private fun mainFace(): Typeface =
        FontManager.createTypefaceOrNull(this, s.fontFile.ifBlank { null }) ?: appFace()

    private fun applyInputFont() {
        val face = mainFace()
        inputBox.typeface = face
        AncientGlyphs.keepAncientFont(inputBox) { seg -> QrEngine.faceForRun(this, seg, face) }
    }

    private fun updateFontButton() {
        val name = if (s.fontFile.isBlank()) AppLang.t("پیش‌فرض اپلیکیشن", "App default") else FontManager.displayName(s.fontFile)
        fontBtn.text = AppLang.t("فونت: $name", "Font: $name")
    }

    private fun chooseFont() {
        val items = arrayOf(
            AppLang.t("انتخاب یا افزودن فونت…", "Choose or add a font…"),
            AppLang.t("برگشت به فونت پیش‌فرض اپلیکیشن", "Back to the app's default font")
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("فونت متن", "Text font"))
            .setItems(items) { _, i ->
                if (i == 0) {
                    // انتخاب فونت در اینجا فونت استودیوی عکس و فونت عمومی برنامه را عوض نمی‌کند
                    val snap = FontManager.snapshotSelection(this)
                    FontManager.showFontPickerDialog(this, false) { file ->
                        FontManager.restoreSelection(this, snap)
                        s.fontFile = file
                        settingsChanged()
                        applyInputFont()
                        updateFontButton()
                    }
                } else {
                    s.fontFile = ""
                    settingsChanged()
                    applyInputFont()
                    updateFontButton()
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ بخش «متن به QR»

    private fun buildEncodeSection(): LinearLayout {
        val sec = LinearLayout(this)
        sec.orientation = LinearLayout.VERTICAL

        sec.addView(
            label(AppLang.t("متن شما (به هر خط و دبیره‌ای بنویسید)", "Your text (write in any script)"), 12.5f, bold = true)
        )
        inputBox = input(AppLang.t("متن یا لینک را اینجا بنویسید…", "Type text or a link here…"), 5)
        inputBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(e: Editable?) = scheduleRegen()
        })
        sec.addView(inputBox, lp(6))

        // کیبورد اپلیکیشن (همهٔ خط‌ها و دبیره‌ها) یا کیبورد گوشی
        appKeyboard = AppKeyboardAttach(this, root, listOf(inputBox))
        sec.addView(appKeyboard.selector(), lp(6))

        fontBtn = button("", filled = false) { chooseFont() }
        fontBtn.textSize = 12f
        applyInputFont()
        updateFontButton()

        val tools = flowRow()
        tools.addView(fontBtn)
        tools.addView(button(AppLang.t("چسباندن", "Paste"), filled = false) { pasteIntoInput() })
        tools.addView(button(AppLang.t("قالب‌های آماده", "Templates"), filled = false) { showTemplates() })
        tools.addView(button(AppLang.t("پاک کردن", "Clear"), filled = false) { inputBox.setText("") })
        sec.addView(tools, lp(4))

        // متن‌های افزودهٔ اختیاری
        val foot = card()
        foot.addView(
            label(
                AppLang.t("افزودن به متن هنگام ساخت QR (اختیاری)", "Add to the text when making the QR (optional)"),
                12.5f, bold = true
            )
        )
        cbMadeBy = checkBox("", s.footMadeBy) { s.footMadeBy = it; onFooterChanged() }
        cbNotice = checkBox("", s.footNotice) { s.footNotice = it; onFooterChanged() }
        cbLink = checkBox("", s.footLink) { s.footLink = it; onFooterChanged() }
        foot.addView(cbMadeBy, lp(4))
        foot.addView(cbNotice, lp(2))
        foot.addView(cbLink, lp(2))
        foot.addView(label(AppLang.t("زبان این متن‌ها:", "Language of these texts:"), 12f, secondary = true), lp(8))
        val langRow = RadioGroup(this)
        langRow.orientation = LinearLayout.HORIZONTAL
        val rbFa = RadioButton(this)
        rbFa.id = View.generateViewId()
        rbFa.text = "فارسی"
        rbFa.setTextColor(textColor())
        val rbEn = RadioButton(this)
        rbEn.id = View.generateViewId()
        rbEn.text = "English"
        rbEn.setTextColor(textColor())
        langRow.addView(rbFa)
        langRow.addView(rbEn)
        langRow.check(if (s.footEnglish) rbEn.id else rbFa.id)
        langRow.setOnCheckedChangeListener { _, checkedId ->
            s.footEnglish = checkedId == rbEn.id
            refreshFooterTexts()
            onFooterChanged()
        }
        foot.addView(langRow, lp(0))
        foot.addView(
            label(
                AppLang.t(
                    "متن فارسی با فونت اپلیکیشن و متن انگلیسی و لینک با فونت پیش‌فرض گوشی نوشته می‌شود.",
                    "Persian text uses the app font; English text and the link use the phone's default font."
                ),
                11f, secondary = true
            ),
            lp(4)
        )
        refreshFooterTexts()
        sec.addView(foot, lp(10))

        // پیش‌نمایش متنی که در QR می‌رود
        sec.addView(label(AppLang.t("متنی که داخل QR می‌رود", "Text that goes into the QR"), 12f, secondary = true), lp(12))
        payloadView = TextView(this)
        payloadView.textSize = 15f
        payloadView.setTextColor(textColor())
        payloadView.setTextIsSelectable(true)
        payloadView.textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
        payloadView.setLineSpacing(0f, 1.25f)
        payloadView.background = roundBg(color(R.attr.appSurface), 0, 10)
        payloadView.setPadding(dp(12), dp(10), dp(12), dp(10))
        sec.addView(payloadView, lp(4))

        capLabel = label("", 11.5f, secondary = true)
        sec.addView(capLabel, lp(6))

        // خود QR
        qrHolder = LinearLayout(this)
        qrHolder.gravity = Gravity.CENTER
        qrHolder.background = roundBg(0xFFFFFFFF.toInt(), 0, 12)
        qrHolder.setPadding(dp(10), dp(10), dp(10), dp(10))
        qrHolder.visibility = View.GONE
        qrImage = ImageView(this)
        qrImage.adjustViewBounds = true
        qrImage.scaleType = ImageView.ScaleType.FIT_CENTER
        qrImage.contentDescription = AppLang.t("QR ساخته‌شده", "Generated QR")
        val side = minOf(resources.displayMetrics.widthPixels - dp(56), dp(380))
        qrHolder.addView(qrImage, LinearLayout.LayoutParams(side, LinearLayout.LayoutParams.WRAP_CONTENT))
        val holderLp = lp(10)
        holderLp.gravity = Gravity.CENTER_HORIZONTAL
        sec.addView(qrHolder, holderLp)

        verifyLabel = label("", 11.5f, secondary = true, center = true)
        sec.addView(verifyLabel, lp(6))

        // خروجی
        val actions = flowRow()
        actions.addView(button(AppLang.t("💾 ذخیره", "💾 Save")) { exportDialog(false) })
        actions.addView(button(AppLang.t("📤 اشتراک", "📤 Share"), filled = false) { exportDialog(true) })
        actions.addView(button(AppLang.t("کپی متن", "Copy text"), filled = false) { copyPayload() })
        sec.addView(actions, lp(10))

        // تنظیمات
        settingsToggle = button("", filled = false) { toggleSettings() }
        sec.addView(settingsToggle, lp(12))
        settingsBody = card()
        settingsBody.visibility = View.GONE
        sec.addView(settingsBody, lp(4))
        rebuildSettings()
        updateSettingsToggle()
        return sec
    }

    private fun checkBox(text: String, checked: Boolean, onChange: (Boolean) -> Unit): CheckBox {
        val cb = CheckBox(this)
        cb.text = text
        cb.textSize = 12.5f
        cb.setTextColor(textColor())
        cb.isChecked = checked
        cb.setOnCheckedChangeListener { _, v -> onChange(v) }
        return cb
    }

    private fun refreshFooterTexts() {
        cbMadeBy.text = QrEngine.madeByLine(s.footEnglish)
        cbNotice.text = QrEngine.noticeLine(s.footEnglish)
        cbLink.text = QrEngine.linkLabel(s.footEnglish) + "\n" + QrEngine.FONT_URL
    }

    private fun onFooterChanged() {
        settingsChanged()
    }

    private fun settingsChanged() {
        QrPrefs.save(this, s)
        scheduleRegen()
    }

    private fun scheduleRegen() {
        handler.removeCallbacks(regenRunnable)
        handler.postDelayed(regenRunnable, 220)
    }

    private fun pasteIntoInput() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val t = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this)?.toString().orEmpty() else ""
        if (t.isEmpty()) {
            toast(AppLang.t("کلیپ‌بورد خالی است.", "The clipboard is empty."))
            return
        }
        val a = inputBox.selectionStart.coerceAtLeast(0)
        val b = inputBox.selectionEnd.coerceAtLeast(0)
        inputBox.text.replace(minOf(a, b), maxOf(a, b), t)
    }

    private fun copyPayload() {
        val b = built
        if (b == null || inputBox.text.isBlank()) {
            toast(AppLang.t("ابتدا متنی بنویسید.", "Write some text first."))
            return
        }
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("qr text", b.text))
        toast(AppLang.t("متن کپی شد.", "Text copied."))
    }

    // ------------------------------------------------------------------ ساخت و نمایش QR

    private fun previewStyle() = QrEngine.Style(minOf(s.sizePx, 900), s.margin, s.fg, s.bg, s.shape)

    private fun captionFor(b: QrEngine.Built): CharSequence? =
        if (s.caption) QrEngine.styled(this, b, mainFace(), appFace()) else null

    private fun regenerate() {
        handler.removeCallbacks(regenRunnable)
        verifyJob?.cancel()
        val main = inputBox.text.toString()
        val b = QrEngine.build(main, s.footMadeBy, s.footNotice, s.footLink, s.footEnglish)
        built = b
        if (main.isBlank()) {
            matrix = null
            payloadView.text = AppLang.t("— هنوز متنی نوشته نشده —", "— No text yet —")
            qrHolder.visibility = View.GONE
            capLabel.text = ""
            verifyLabel.text = ""
            return
        }
        payloadView.text = QrEngine.styled(this, b, mainFace(), appFace())
        val payload = b.text
        val bytes = payload.toByteArray(Charsets.UTF_8).size
        try {
            val m = QrEngine.encode(payload, s.ecc)
            matrix = m
            val st = previewStyle()
            val qr = QrEngine.render(m, st)
            qrImage.setImageBitmap(QrEngine.compose(qr, captionFor(b), st, s.captionSize))
            richJob?.cancel()
            if (richActive()) {
                // نوشتهٔ زیر QR با قلم/سبک‌ها (هندسهٔ قلم‌ها پس‌زمینه‌ای ساخته می‌شود؛ پیش‌نمایشِ ساده تا آن موقع می‌ماند)
                val snap = richSnap!!
                val face = mainFace()
                val rest = restCaptionFor(b)
                val capIdx = s.captionSize
                richJob = lifecycleScope.launch {
                    val out = withContext(Dispatchers.Default) {
                        val q = QrEngine.render(m, st)
                        val pad = (q.width * 0.06f).toInt()
                        val cap = com.example.persianfontkeyboard.RichTextExport.renderCaption(
                            this@QrTextActivity, snap, face, QrEngine.captionTextSize(q.width, capIdx), st.fg, q.width - 2 * pad
                        )
                        try { QrEngine.composeRich(q, cap, rest, st, capIdx) } finally { cap.recycle() }
                    }
                    qrImage.setImageBitmap(out)
                }
            }
            qrHolder.visibility = View.VISIBLE
            capLabel.text = AppLang.t(
                "حجم: $bytes بایت • نسخهٔ QR: ${m.version} • سطح تصحیح خطا: ${m.eccName}",
                "Size: $bytes bytes • QR version: ${m.version} • Error correction: ${m.eccName}"
            )
            verify(qr)
        } catch (e: Exception) {
            matrix = null
            qrHolder.visibility = View.GONE
            verifyLabel.text = ""
            capLabel.text = AppLang.t(
                "این متن برای یک QR بیش از حد بلند است ($bytes بایت؛ بیشینه حدود ۲۹۰۰ بایت). متن را کوتاه کنید یا متن‌های افزوده را بردارید.",
                "This text is too long for one QR ($bytes bytes; the maximum is about 2900 bytes). Shorten it or remove the added texts."
            )
        }
    }

    /** QR ساخته‌شده را خودمان دوباره می‌خوانیم تا مطمئن شویم گوشی‌ها هم می‌خوانند. */
    private fun verify(qr: Bitmap) {
        verifyLabel.text = AppLang.t("در حال بررسی خوانده‌شدن QR…", "Checking that the QR is readable…")
        verifyJob = lifecycleScope.launch {
            val back = withContext(Dispatchers.Default) { QrEngine.decode(qr) }
            verifyLabel.text = if (back != null) {
                AppLang.t("✓ خواندن آزمایشی QR موفق بود.", "✓ Test read of the QR succeeded.")
            } else {
                AppLang.t(
                    "⚠ خواندن آزمایشی موفق نبود؛ تضاد رنگ‌ها را بیشتر یا حاشیه را بزرگ‌تر کنید.",
                    "⚠ The test read failed; increase the colour contrast or enlarge the margin."
                )
            }
        }
    }

    // ------------------------------------------------------------------ تنظیمات

    private fun toggleSettings() {
        settingsBody.visibility = if (settingsBody.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        updateSettingsToggle()
    }

    private fun updateSettingsToggle() {
        val open = settingsBody.visibility == View.VISIBLE
        settingsToggle.text = AppLang.t(
            if (open) "⚙ تنظیمات QR ▴" else "⚙ تنظیمات QR ▾",
            if (open) "⚙ QR settings ▴" else "⚙ QR settings ▾"
        )
    }

    private fun eccNames() = listOf(
        AppLang.t("خودکار", "Automatic"), "L (7%)", "M (15%)", "Q (25%)", "H (30%)"
    )

    private fun shapeNames() = listOf(
        AppLang.t("مربعی", "Square"), AppLang.t("نقطه‌ای", "Dots"), AppLang.t("گرد", "Rounded")
    )

    private fun captionSizeNames() = listOf(
        AppLang.t("کوچک", "Small"), AppLang.t("متوسط", "Medium"), AppLang.t("بزرگ", "Large")
    )

    private val sizeOptions = listOf(512, 768, 1024, 1536, 2048, 3072)
    private val marginOptions = listOf(0, 1, 2, 3, 4, 6, 8)

    private class ColorPreset(val fa: String, val en: String, val argb: Int)

    private val colorPresets = listOf(
        ColorPreset("سیاه", "Black", 0xFF000000.toInt()),
        ColorPreset("آبی تیره", "Navy", 0xFF0D47A1.toInt()),
        ColorPreset("سبز تیره", "Dark green", 0xFF1B5E20.toInt()),
        ColorPreset("قرمز تیره", "Dark red", 0xFFB71C1C.toInt()),
        ColorPreset("بنفش", "Purple", 0xFF4A148C.toInt()),
        ColorPreset("قهوه‌ای", "Brown", 0xFF3E2723.toInt()),
        ColorPreset("خاکستری", "Gray", 0xFF424242.toInt()),
        ColorPreset("سفید", "White", 0xFFFFFFFF.toInt()),
        ColorPreset("کرم", "Cream", 0xFFFFF8E1.toInt()),
        ColorPreset("آبی روشن", "Light blue", 0xFFE3F2FD.toInt())
    )

    private fun colorName(c: Int): String {
        if (Color.alpha(c) == 0) return AppLang.t("شفاف", "Transparent")
        val p = colorPresets.firstOrNull { it.argb == c }
        return if (p != null) AppLang.t(p.fa, p.en) else String.format(Locale.ROOT, "#%06X", c and 0xFFFFFF)
    }

    private fun settingRow(title: String, value: String, onClick: () -> Unit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(label(title, 12.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val b = button(value, filled = false) { onClick() }
        b.textSize = 12f
        row.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return row
    }

    private fun rebuildSettings() {
        settingsBody.removeAllViews()
        fun add(title: String, value: String, onClick: () -> Unit) {
            settingsBody.addView(settingRow(title, value, onClick), lp(2))
        }
        add(AppLang.t("سطح تصحیح خطا", "Error correction"), eccNames()[s.ecc]) {
            choose(AppLang.t("سطح تصحیح خطا", "Error correction"), eccNames(), s.ecc) { s.ecc = it; applySettings() }
        }
        add(AppLang.t("اندازهٔ تصویر خروجی", "Output image size"), "${s.sizePx} px") {
            choose(
                AppLang.t("اندازهٔ تصویر خروجی", "Output image size"),
                sizeOptions.map { "$it px" }, sizeOptions.indexOf(s.sizePx)
            ) { s.sizePx = sizeOptions[it]; applySettings() }
        }
        add(AppLang.t("حاشیهٔ QR (خانه)", "QR margin (cells)"), "${s.margin}") {
            choose(
                AppLang.t("حاشیهٔ QR (خانه)", "QR margin (cells)"),
                marginOptions.map { "$it" }, marginOptions.indexOf(s.margin)
            ) { s.margin = marginOptions[it]; applySettings() }
        }
        add(AppLang.t("سبک خانه‌ها", "Cell style"), shapeNames()[s.shape]) {
            choose(AppLang.t("سبک خانه‌ها", "Cell style"), shapeNames(), s.shape) { s.shape = it; applySettings() }
        }
        add(AppLang.t("رنگ QR", "QR colour"), colorName(s.fg)) {
            pickColor(AppLang.t("رنگ QR", "QR colour"), false) { s.fg = it; applySettings() }
        }
        add(AppLang.t("رنگ پس‌زمینه", "Background colour"), colorName(s.bg)) {
            pickColor(AppLang.t("رنگ پس‌زمینه", "Background colour"), true) { s.bg = it; applySettings() }
        }
        add(AppLang.t("نوشتن متن زیر QR", "Text under the QR"), if (s.caption) AppLang.t("روشن", "On") else AppLang.t("خاموش", "Off")) {
            s.caption = !s.caption
            applySettings()
        }
        add(AppLang.t("اندازهٔ متن زیر QR", "Size of the text under the QR"), captionSizeNames()[s.captionSize]) {
            choose(
                AppLang.t("اندازهٔ متن زیر QR", "Size of the text under the QR"),
                captionSizeNames(), s.captionSize
            ) { s.captionSize = it; applySettings() }
        }
        settingsBody.addView(
            button(AppLang.t("بازنشانی ظاهر QR", "Reset QR look"), filled = false) {
                s = QrPrefs.reset(this)
                applySettings()
            },
            lp(8)
        )
    }

    private fun applySettings() {
        QrPrefs.save(this, s)
        rebuildSettings()
        regenerate()
    }

    private fun choose(title: String, items: List<String>, current: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(items.toTypedArray(), current) { d, which ->
                onPick(which)
                d.dismiss()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun pickColor(title: String, allowTransparent: Boolean, onPick: (Int) -> Unit) {
        val names = ArrayList<String>()
        for (p in colorPresets) names.add(AppLang.t(p.fa, p.en))
        if (allowTransparent) names.add(AppLang.t("شفاف", "Transparent"))
        names.add(AppLang.t("رنگ دلخواه (HEX)…", "Custom colour (HEX)…"))
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(names.toTypedArray()) { _, i ->
                when {
                    i < colorPresets.size -> onPick(colorPresets[i].argb)
                    allowTransparent && i == colorPresets.size -> onPick(Color.TRANSPARENT)
                    else -> askHexColor(onPick)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun askHexColor(onPick: (Int) -> Unit) {
        val box = EditText(this)
        box.hint = "#RRGGBB"
        box.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("رنگ دلخواه", "Custom colour"))
            .setView(box)
            .setPositiveButton(AppLang.t("تأیید", "OK")) { _, _ ->
                try {
                    var t = box.text.toString().trim()
                    if (!t.startsWith("#")) t = "#$t"
                    onPick(Color.parseColor(t) or 0xFF000000.toInt())
                } catch (e: IllegalArgumentException) {
                    toast(AppLang.t("کد رنگ درست نیست؛ مثل #1565C0 بنویسید.", "That colour code isn't valid; write it like #1565C0."))
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ قالب‌های آماده

    private fun showTemplates() {
        val names = arrayOf(
            AppLang.t("لینک وب", "Web link"),
            "Wi-Fi",
            AppLang.t("شمارهٔ تلفن", "Phone number"),
            AppLang.t("پیامک", "SMS"),
            AppLang.t("ایمیل", "Email"),
            AppLang.t("مکان روی نقشه", "Map location")
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("قالب‌های آماده", "Templates"))
            .setItems(names) { _, i ->
                when (i) {
                    0 -> askFields(names[i], listOf(AppLang.t("نشانی (مثلاً example.com)", "Address (e.g. example.com)"))) { v ->
                        val u = v[0].trim()
                        if (u.isNotEmpty()) inputBox.setText(if (u.contains("://")) u else "https://$u")
                    }
                    1 -> askFields(names[i], listOf(AppLang.t("نام شبکه", "Network name"), AppLang.t("رمز (اگر ندارد خالی)", "Password (empty if none)"))) { v ->
                        val ssid = v[0].trim()
                        val pass = v[1]
                        if (ssid.isNotEmpty()) {
                            val type = if (pass.isEmpty()) "nopass" else "WPA"
                            inputBox.setText("WIFI:T:$type;S:${QrEngine.wifiEscape(ssid)};P:${QrEngine.wifiEscape(pass)};;")
                        }
                    }
                    2 -> askFields(names[i], listOf(AppLang.t("شماره", "Number"))) { v ->
                        val n = v[0].trim().replace(" ", "")
                        if (n.isNotEmpty()) inputBox.setText("tel:$n")
                    }
                    3 -> askFields(names[i], listOf(AppLang.t("شماره", "Number"), AppLang.t("متن پیامک", "Message"))) { v ->
                        val n = v[0].trim().replace(" ", "")
                        if (n.isNotEmpty()) inputBox.setText("SMSTO:$n:${v[1]}")
                    }
                    4 -> askFields(
                        names[i],
                        listOf(AppLang.t("نشانی ایمیل", "Email address"), AppLang.t("موضوع (اختیاری)", "Subject (optional)"), AppLang.t("متن (اختیاری)", "Body (optional)"))
                    ) { v ->
                        val addr = v[0].trim()
                        if (addr.isNotEmpty()) {
                            val q = ArrayList<String>()
                            if (v[1].isNotBlank()) q.add("subject=" + Uri.encode(v[1]))
                            if (v[2].isNotBlank()) q.add("body=" + Uri.encode(v[2]))
                            inputBox.setText("mailto:$addr" + if (q.isEmpty()) "" else "?" + q.joinToString("&"))
                        }
                    }
                    else -> askFields(names[i], listOf(AppLang.t("عرض جغرافیایی", "Latitude"), AppLang.t("طول جغرافیایی", "Longitude"))) { v ->
                        val la = v[0].trim()
                        val lo = v[1].trim()
                        if (la.isNotEmpty() && lo.isNotEmpty()) inputBox.setText("geo:$la,$lo")
                    }
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun askFields(title: String, hints: List<String>, onDone: (List<String>) -> Unit) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(8), dp(16), dp(4))
        val fields = ArrayList<EditText>()
        for (h in hints) {
            val e = input(h)
            fields.add(e)
            box.addView(e, lp(6))
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(AppLang.t("ساخت", "Create")) { _, _ -> onDone(fields.map { it.text.toString() }) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ خروجی

    private fun exportDialog(share: Boolean) {
        if (matrix == null || built == null) {
            toast(AppLang.t("ابتدا متنی بنویسید.", "Write some text first."))
            return
        }
        val formats = listOf("PNG", "JPG", "PDF", "SVG")
        AlertDialog.Builder(this)
            .setTitle(if (share) AppLang.t("اشتراک‌گذاری به‌صورت…", "Share as…") else AppLang.t("ذخیره به‌صورت…", "Save as…"))
            .setItems(formats.toTypedArray()) { _, i -> doExport(formats[i], share) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun mimeOf(fmt: String): String = when (fmt) {
        "PNG" -> "image/png"
        "JPG" -> "image/jpeg"
        "PDF" -> "application/pdf"
        else -> "image/svg+xml"
    }

    private fun doExport(fmt: String, share: Boolean) {
        val m = matrix ?: return
        val b = built ?: return
        val st = QrEngine.Style(s.sizePx, s.margin, s.fg, s.bg, s.shape)
        val caption = captionFor(b)
        val capSize = s.captionSize
        val cache = File(cacheDir, "shared")
        val rich = if (richActive()) richSnap else null
        val face = mainFace()
        val restCap = if (rich != null) restCaptionFor(b) else null
        lifecycleScope.launch {
            val file = withContext(Dispatchers.Default) {
                try {
                    buildExportFile(fmt, m, caption, st, capSize, cache, rich, face, restCap)
                } catch (e: Throwable) {
                    null
                }
            }
            if (file == null) {
                toast(AppLang.t("ساخت فایل ناموفق بود (شاید اندازه بیش از حد بزرگ است).", "Creating the file failed (the size may be too large)."))
                return@launch
            }
            QrPrefs.addHistory(this@QrTextActivity, inputBox.text.toString(), "enc")
            if (share) shareFile(file, mimeOf(fmt)) else saveFile(file, mimeOf(fmt))
        }
    }

    private fun buildExportFile(
        fmt: String, m: QrEngine.QrMatrix, caption: CharSequence?, st: QrEngine.Style, capSize: Int, dir: File,
        rich: CharSequence? = null, richFace: Typeface? = null, restCap: CharSequence? = null
    ): File {
        dir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "qr_" + stamp + "." + fmt.lowercase(Locale.ROOT))
        if (fmt == "SVG") {
            file.writeText(QrEngine.toSvg(m, st), Charsets.UTF_8)
            return file
        }
        val qr = QrEngine.render(m, st)
        val full = if (rich != null && richFace != null) {
            val pad = (qr.width * 0.06f).toInt()
            val cap = com.example.persianfontkeyboard.RichTextExport.renderCaption(
                this, rich, richFace, QrEngine.captionTextSize(qr.width, capSize), st.fg, qr.width - 2 * pad
            )
            try { QrEngine.composeRich(qr, cap, restCap, st, capSize) } finally { cap.recycle() }
        } else QrEngine.compose(qr, caption, st, capSize)
        when (fmt) {
            "PNG" -> FileOutputStream(file).use { full.compress(Bitmap.CompressFormat.PNG, 100, it) }
            "JPG" -> {
                val flat = QrEngine.flattenOnWhite(full)
                FileOutputStream(file).use { flat.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            }
            else -> {
                val flat = QrEngine.flattenOnWhite(full)
                QrEngine.writePdf(flat, file)
            }
        }
        return file
    }

    private fun saveFile(f: File, mime: String) {
        if (MediaExport.saveToDownloads(this, f, mime, "QR")) {
            toast(AppLang.t("ذخیره شد: دانلودها ← DabireIrani ← QR\n${f.name}", "Saved: Downloads → DabireIrani → QR\n${f.name}"))
            return
        }
        // اندروید قدیمی (پیش از ۱۰): پوشهٔ اختصاصی برنامه
        try {
            val dir = File(getExternalFilesDir(null), "QR")
            dir.mkdirs()
            val dst = File(dir, f.name)
            f.copyTo(dst, overwrite = true)
            toast(AppLang.t("ذخیره شد:\n${dst.absolutePath}", "Saved:\n${dst.absolutePath}"))
        } catch (e: Exception) {
            toast(AppLang.t("ذخیرهٔ فایل ناموفق بود.", "Saving the file failed."))
        }
    }

    private fun shareFile(f: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND)
            send.type = mime
            send.putExtra(Intent.EXTRA_STREAM, uri)
            send.clipData = ClipData.newRawUri("qr", uri)
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری QR", "Share QR")))
        } catch (e: Exception) {
            toast(AppLang.t("اشتراک‌گذاری ناموفق بود.", "Sharing failed."))
        }
    }

    // ------------------------------------------------------------------ بخش «QR به متن»

    private fun buildDecodeSection(): LinearLayout {
        val sec = LinearLayout(this)
        sec.orientation = LinearLayout.VERTICAL
        sec.addView(
            label(
                AppLang.t(
                    "QR را بخوانید تا متنش نمایش داده شود. QRهایی که از بیرون وارد برنامه می‌شوند (دوربین، گالری، «اشتراک» تصویر از برنامهٔ دیگر، کلیپ‌بورد) خوانده می‌شوند.",
                    "Read a QR to see its text. QRs coming into the app (camera, gallery, an image shared from another app, the clipboard) can be read."
                ),
                12f, secondary = true
            )
        )
        sec.addView(button(AppLang.t("📷 اسکن با دوربین", "📷 Scan with the camera")) { startScan() }, lp(8))
        sec.addView(
            button(AppLang.t("🖼 انتخاب تصویر QR از گالری", "🖼 Choose a QR image from the gallery"), filled = false) {
                pickImageLauncher.launch("image/*")
            },
            lp(6)
        )
        sec.addView(
            button(AppLang.t("📋 خواندن از کلیپ‌بورد (تصویر یا متن)", "📋 Read from the clipboard (image or text)"), filled = false) {
                readClipboard()
            },
            lp(6)
        )

        resultCard = card()
        resultCard.visibility = View.GONE
        resultCard.addView(label(AppLang.t("متن خوانده‌شده", "Text read from the QR"), 12.5f, bold = true))
        resultKind = label("", 11.5f, secondary = true)
        resultCard.addView(resultKind, lp(2))
        resultView = TextView(this)
        resultView.textSize = 16f
        resultView.setTextColor(textColor())
        resultView.setTextIsSelectable(true)
        resultView.textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
        resultView.setLineSpacing(0f, 1.25f)
        resultView.setPadding(0, dp(8), 0, dp(8))
        resultCard.addView(resultView, lp(6))
        resultActions = LinearLayout(this)
        resultActions.orientation = LinearLayout.VERTICAL
        resultCard.addView(resultActions, lp(4))
        sec.addView(resultCard, lp(14))
        return sec
    }

    private fun startScan() {
        scanLauncher.launch(
            ScanOptions().apply {
                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                setPrompt(AppLang.t("QR را داخل کادر بگیرید", "Place the QR inside the frame"))
                setBeepEnabled(false)
                setOrientationLocked(false)
            }
        )
    }

    private fun readClipboard() {
        val clip = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
        if (clip == null || clip.itemCount == 0) {
            toast(AppLang.t("کلیپ‌بورد خالی است.", "The clipboard is empty."))
            return
        }
        val item = clip.getItemAt(0)
        val u = item.uri
        if (u != null && clip.description.hasMimeType("image/*")) {
            decodeUri(u)
            return
        }
        val t = item.coerceToText(this)?.toString().orEmpty()
        if (t.isBlank()) toast(AppLang.t("چیزی برای خواندن نبود.", "Nothing to read.")) else showDecoded(t)
    }

    @Suppress("DEPRECATION")
    private fun handleIncoming(i: Intent?) {
        if (i == null) return
        if (i.action == Intent.ACTION_SEND && (i.type ?: "").startsWith("image/")) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                i.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) decodeUri(uri)
        }
    }

    private fun decodeUri(uri: Uri) {
        setMode(MODE_DECODE)
        toast(AppLang.t("در حال خواندن QR…", "Reading the QR…"))
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { QrEngine.loadBitmap(this@QrTextActivity, uri) }
            if (bmp == null) {
                toast(AppLang.t("این تصویر باز نشد.", "This image couldn't be opened."))
                return@launch
            }
            val text = withContext(Dispatchers.Default) { QrEngine.decode(bmp) }
            if (text == null) {
                toast(AppLang.t("QR در این تصویر پیدا نشد.", "No QR was found in this image."))
            } else {
                showDecoded(text)
            }
        }
    }

    private fun currentDecoded(): String =
        if (showClean) QrEngine.stripFooter(decodedFull).text else decodedFull

    private fun showDecoded(text: String, record: Boolean = true) {
        decodedFull = text
        showClean = false
        if (record) QrPrefs.addHistory(this, text, "dec")
        setMode(MODE_DECODE)
        renderResult()
    }

    private fun kindText(kind: QrEngine.Kind, text: String): String = when (kind) {
        QrEngine.Kind.DICTIONARY -> AppLang.t("لینک دیکشنری «دبیره ایرانی» (فرهنگ واژگان)", "“Iranian Script” dictionary link (Dictionary)")
        QrEngine.Kind.URL -> AppLang.t("لینک وب", "Web link")
        QrEngine.Kind.WIFI -> {
            val f = QrEngine.parseWifi(text)
            val name = f["S"].orEmpty()
            val pass = f["P"].orEmpty()
            AppLang.t(
                "شبکهٔ Wi-Fi — نام: $name" + (if (pass.isNotEmpty()) " • رمز: $pass" else " • بدون رمز"),
                "Wi-Fi network — name: $name" + (if (pass.isNotEmpty()) " • password: $pass" else " • no password")
            )
        }
        QrEngine.Kind.PHONE -> AppLang.t("شمارهٔ تلفن", "Phone number")
        QrEngine.Kind.EMAIL -> AppLang.t("ایمیل", "Email")
        QrEngine.Kind.SMS -> AppLang.t("پیامک", "SMS")
        QrEngine.Kind.GEO -> AppLang.t("مکان روی نقشه", "Map location")
        QrEngine.Kind.CONTACT -> AppLang.t("کارت مخاطب", "Contact card")
        QrEngine.Kind.TEXT -> AppLang.t("متن ساده", "Plain text")
    }

    private fun renderResult() {
        resultCard.visibility = View.VISIBLE
        val shown = currentDecoded()
        val stripped = QrEngine.stripFooter(decodedFull)
        val kind = QrEngine.kindOf(stripped.text)
        val face = if (s.decodeUseAppFont) appFace() else Typeface.DEFAULT
        resultView.text = QrEngine.styleDecoded(this, shown, face)
        resultKind.text = kindText(kind, stripped.text)

        resultActions.removeAllViews()
        fun addAction(text: String, filled: Boolean = false, onClick: () -> Unit) {
            resultActions.addView(button(text, filled = filled) { onClick() }, lp(6))
        }
        addAction(AppLang.t("کپی متن", "Copy text"), true) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("qr text", currentDecoded()))
            toast(AppLang.t("متن کپی شد.", "Text copied."))
        }
        addAction(AppLang.t("اشتراک متن", "Share text")) {
            val send = Intent(Intent.ACTION_SEND)
            send.type = "text/plain"
            send.putExtra(Intent.EXTRA_TEXT, currentDecoded())
            startActivity(Intent.createChooser(send, AppLang.t("اشتراک متن", "Share text")))
        }
        if (forResult) {
            addAction(AppLang.t("درج در ویرایشگر اصلی", "Insert into the main editor")) {
                setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT_TEXT, currentDecoded()))
                finish()
            }
        }
        addAction(AppLang.t("ساخت دوبارهٔ QR از این متن", "Make a QR from this text")) {
            inputBox.setText(currentDecoded())
            inputBox.setSelection(inputBox.text.length)
            setMode(MODE_ENCODE)
        }
        when (kind) {
            QrEngine.Kind.DICTIONARY -> addAction(AppLang.t("ورود به فرهنگ واژگان", "Import into the dictionary"), true) {
                startActivity(
                    Intent(this, MyDictionariesActivity::class.java)
                        .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_IMPORT_LINK)
                        .putExtra(MyDictionariesActivity.EXTRA_LINK, stripped.text.trim())
                )
            }
            QrEngine.Kind.URL, QrEngine.Kind.PHONE, QrEngine.Kind.EMAIL, QrEngine.Kind.SMS, QrEngine.Kind.GEO ->
                addAction(AppLang.t("باز کردن", "Open"), true) { openExternal(stripped.text.trim()) }
            else -> Unit
        }
        if (kind != QrEngine.Kind.DICTIONARY) {
            addAction(AppLang.t("افزودن به فرهنگ واژگان", "Add to the dictionary")) {
                val term = currentDecoded().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(80)
                startActivity(
                    Intent(this, AddEditWordActivity::class.java)
                        .putExtra(AddEditWordActivity.EXTRA_TERM, term)
                )
            }
        }
        if (stripped.changed) {
            addAction(
                if (showClean) AppLang.t("نمایش متن کامل (با متن‌های افزودهٔ دبیره)", "Show the full text (with the added Dabireh texts)")
                else AppLang.t("حذف متن‌های افزودهٔ دبیره", "Remove the added Dabireh texts")
            ) {
                showClean = !showClean
                renderResult()
            }
        }
        addAction(
            if (s.decodeUseAppFont) AppLang.t("نمایش با فونت گوشی", "Show with the phone font")
            else AppLang.t("نمایش با فونت اپلیکیشن", "Show with the app font")
        ) {
            s.decodeUseAppFont = !s.decodeUseAppFont
            QrPrefs.save(this, s)
            renderResult()
        }
    }

    private fun openExternal(link: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (e: ActivityNotFoundException) {
            toast(AppLang.t("برنامه‌ای برای باز کردن این مورد پیدا نشد.", "No app was found to open this."))
        } catch (e: Exception) {
            toast(AppLang.t("باز کردن ناموفق بود.", "Opening failed."))
        }
    }

    // ------------------------------------------------------------------ تاریخچه

    private fun showHistory() {
        val list = QrPrefs.history(this)
        if (list.isEmpty()) {
            toast(AppLang.t("تاریخچه خالی است.", "The history is empty."))
            return
        }
        val items = list.map { h ->
            (if (h.kind == "enc") "⬆ " else "⬇ ") + h.text.replace("\n", " ").take(44)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تاریخچه (⬆ ساخته‌شده، ⬇ خوانده‌شده)", "History (⬆ made, ⬇ read)"))
            .setItems(items.toTypedArray()) { _, i ->
                val h = list[i]
                if (h.kind == "enc") {
                    inputBox.setText(h.text)
                    inputBox.setSelection(inputBox.text.length)
                    setMode(MODE_ENCODE)
                } else {
                    showDecoded(h.text, record = false)
                }
            }
            .setNeutralButton(AppLang.t("پاک کردن همه", "Clear all")) { _, _ ->
                QrPrefs.clearHistory(this)
                toast(AppLang.t("تاریخچه پاک شد.", "History cleared."))
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }
}
