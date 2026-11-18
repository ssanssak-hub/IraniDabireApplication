package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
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
import androidx.appcompat.widget.SwitchCompat
import java.io.ByteArrayOutputStream

/**
 * سازندهٔ ایموجی داخل برنامه: متن یا دبیرهٔ باستانی (با فونت انتخاب‌شدهٔ برنامه) را به ایموجی سفارشی شفاف
 * ۲۵۶×۲۵۶ تبدیل می‌کند، یا یک عکس را از گالری برش مربع می‌دهد، و به یک پک محلی اضافه می‌کند.
 * پک ساخته‌شده مثل بقیهٔ پک‌ها در انتخاب‌گر هست و با ZIP قابل اشتراک است.
 */
class EmojiMakerActivity : AppCompatActivity() {

    private lateinit var box: EditText
    private lateinit var fallbackBox: EditText
    private lateinit var preview: ImageView
    private lateinit var targetBtn: Button
    private var textColor = 0
    private var bgColor = Color.parseColor("#FFD54F")
    private var bgShape = 1          // 0 بدون، 1 دایره، 2 مربع گرد
    private var outline = true
    private var targetPackId: String? = null
    private var newTitle = ""

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) addImage(uri) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int) = ThemeManager.themeColor(this, attr)
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = AppLang.layoutDirection
        textColor = TextColorManager.getColor(this)
        newTitle = AppLang.t("ایموجی‌های من", "My emoji")
        targetPackId = AnimEmojiStore.emojiPacks(this).lastOrNull { it.source == "local" }?.id

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(color(R.attr.appBackground)) }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8)); setBackgroundColor(color(R.attr.appToolbar))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel); setBackgroundResource(android.R.color.transparent)
            contentDescription = AppLang.t("بستن", "Close"); setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        bar.addView(TextView(this).apply {
            text = AppLang.t("ساخت ایموجی", "Emoji maker"); setTextColor(color(R.attr.appToolbarText)); textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD); setPadding(dp(8), 0, dp(8), 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(24)) }
        root.addView(ScrollView(this).apply { addView(body, -1, -2) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.FONT_MANAGER)

        fun label(s: String) = TextView(this).apply { text = s; textSize = 12f; setTextColor(color(R.attr.appSecondaryText)); setPadding(0, dp(10), 0, dp(2)) }
        fun swatches(colors: List<Int>, pick: (Int) -> Unit): View = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for (cl in colors) addView(View(this@EmojiMakerActivity).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cl); setStroke(dp(1), Color.GRAY) }
                setOnClickListener { pick(cl); refreshPreview() }
            }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(8) })
        }

        body.addView(TextView(this).apply {
            text = AppLang.t("متن یا نشانه‌های دبیره را بنویسید؛ با فونت انتخاب‌شدهٔ برنامه کشیده می‌شود.", "Type text or script signs; it's drawn with the app's selected font.")
            textSize = 12f; setTextColor(color(R.attr.appSecondaryText))
        })
        box = EditText(this).apply {
            hint = AppLang.t("متن (حداکثر ۸ نویسه)", "Text (max 8 characters)"); textSize = 18f; setSingleLine(true)
            filters = arrayOf(InputFilter.LengthFilter(16))
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) { refreshPreview() }
            })
        }
        body.addView(box)
        body.addView(label(AppLang.t("ایموجی جایگزین (برای کسانی که این پک را ندارند)", "Fallback emoji (for people without this pack)")))
        fallbackBox = EditText(this).apply { setText("🙂"); textSize = 18f; setSingleLine(true) }
        EmojiText.attachLive(fallbackBox)
        body.addView(fallbackBox)

        body.addView(label(AppLang.t("رنگ نوشته", "Text color")))
        body.addView(swatches(listOf(TextColorManager.getColor(this), Color.BLACK, Color.WHITE, Color.parseColor("#D32F2F"), Color.parseColor("#1976D2"), Color.parseColor("#388E3C"), Color.parseColor("#7B1FA2"))) { textColor = it })
        body.addView(label(AppLang.t("پس‌زمینه", "Background")))
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for ((i, t) in listOf(AppLang.t("بدون", "None"), AppLang.t("دایره", "Circle"), AppLang.t("مربع گرد", "Rounded")).withIndex()) {
                addView(Button(this@EmojiMakerActivity).apply { text = t; isAllCaps = false; textSize = 12f; setOnClickListener { bgShape = i; refreshPreview() } }, LinearLayout.LayoutParams(0, -2, 1f))
            }
        })
        body.addView(swatches(listOf(Color.parseColor("#FFD54F"), Color.parseColor("#81D4FA"), Color.parseColor("#A5D6A7"), Color.parseColor("#F48FB1"), Color.parseColor("#CE93D8"), Color.WHITE, Color.parseColor("#212121"))) { bgColor = it })
        body.addView(SwitchCompat(this).apply {
            text = AppLang.t("خط دور نوشته", "Outline"); setTextColor(color(R.attr.appText)); isChecked = outline
            setOnCheckedChangeListener { _, v -> outline = v; refreshPreview() }
        })

        preview = ImageView(this).apply {
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(color(R.attr.appSurface)) }
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        body.addView(preview, LinearLayout.LayoutParams(dp(180), dp(180)).apply { topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL })

        targetBtn = Button(this).apply { isAllCaps = false; textSize = 12f; setOnClickListener { chooseTarget() } }
        body.addView(targetBtn)
        body.addView(Button(this).apply { text = AppLang.t("افزودن این ایموجی به پک", "Add this emoji to the pack"); isAllCaps = false; setOnClickListener { addText() } })
        body.addView(Button(this).apply { text = AppLang.t("افزودن عکس از گالری (برش مربع)", "Add a photo from the gallery (square crop)"); isAllCaps = false; setOnClickListener { pickImage.launch("image/*") } })
        refreshTarget()
        refreshPreview()
    }

    private fun refreshTarget() {
        val name = targetPackId?.let { id -> AnimEmojiStore.pack(this, id)?.title } ?: (AppLang.t("پک جدید: ", "New pack: ") + newTitle)
        targetBtn.text = AppLang.t("پک مقصد: ", "Target pack: ") + name
    }

    private fun chooseTarget() {
        val locals = AnimEmojiStore.emojiPacks(this).filter { it.source == "local" }
        val names = locals.map { it.title } + AppLang.t("➕ پک جدید…", "➕ New pack…")
        AlertDialog.Builder(this).setTitle(AppLang.t("پک مقصد", "Target pack"))
            .setItems(names.toTypedArray()) { _, i ->
                if (i < locals.size) { targetPackId = locals[i].id; refreshTarget() }
                else {
                    val f = EditText(this).apply { setText(newTitle); setSingleLine(true) }
                    AlertDialog.Builder(this).setTitle(AppLang.t("نام پک جدید", "New pack name")).setView(f)
                        .setPositiveButton(AppLang.t("باشه", "OK")) { _, _ -> newTitle = f.text.toString().ifBlank { newTitle }; targetPackId = null; refreshTarget() }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled(MenuTarget.FONT_MANAGER)
                }
            }.showStyled(MenuTarget.FONT_MANAGER)
    }

    private fun renderText(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val text = box.text.toString().trim().take(8)
        if (bgShape != 0) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            if (bgShape == 1) c.drawCircle(size / 2f, size / 2f, size / 2f - 4, p) else c.drawRoundRect(RectF(6f, 6f, size - 6f, size - 6f), 52f, 52f, p)
        }
        if (text.isEmpty()) return bmp
        val tf = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textAlign = Paint.Align.CENTER; textSize = size * 0.62f }
        val maxW = size * 0.8f
        while (paint.measureText(text) > maxW && paint.textSize > 16f) paint.textSize -= 4f
        val y = size / 2f - (paint.ascent() + paint.descent()) / 2f
        if (outline) {
            val o = Paint(paint).apply {
                style = Paint.Style.STROKE; strokeWidth = paint.textSize * 0.08f; strokeJoin = Paint.Join.ROUND
                color = if (Color.luminance(textColor) > 0.5f) Color.BLACK else Color.WHITE
            }
            c.drawText(text, size / 2f, y, o)
        }
        paint.color = textColor
        c.drawText(text, size / 2f, y, paint)
        return bmp
    }

    private fun refreshPreview() { if (::preview.isInitialized) preview.setImageBitmap(renderText()) }

    private fun png(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    private fun addText() {
        if (box.text.isNullOrBlank()) { toast(AppLang.t("اول متن را بنویسید", "Type some text first")); return }
        save(png(renderText()))
    }

    private fun addImage(uri: Uri) {
        try {
            val src = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: throw IllegalStateException()
            val side = minOf(src.width, src.height)
            val sq = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            save(png(Bitmap.createScaledBitmap(sq, 256, 256, true)))
        } catch (_: Exception) {
            toast(AppLang.t("خواندن عکس ممکن نشد", "Couldn't read the image"))
        }
    }

    private fun save(bytes: ByteArray) {
        val p = AnimEmojiStore.appendItem(this, targetPackId, newTitle, bytes, "png", false, fallbackBox.text.toString().trim())
        if (p == null) { toast(AppLang.t("ذخیره ناموفق بود", "Saving failed")); return }
        targetPackId = p.id
        refreshTarget()
        toast(AppLang.t("به پک «${p.title}» اضافه شد (${p.items.size} ایموجی)", "Added to the pack “${p.title}” (${p.items.size} emoji)"))
    }
}
