package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.handwriting.HandwritingRender
import com.example.persianfontkeyboard.handwriting.HandwritingRepository
import com.example.persianfontkeyboard.handwriting.HandwritingShape
import com.example.persianfontkeyboard.handwriting.WordForms
import com.example.persianfontkeyboard.handwriting.WordInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** همهٔ آنچه برای ساختن کارت تصویری / PDF یک واژه لازم است. */
class ShareContent(
    val key: String,
    val term: String,
    val rtl: Boolean,
    /** «زبان · دبیره» */
    val meta: String,
    /** نگارش لاتین (فونت گوشی) */
    val latin: String,
    /** نگارش عربی/فارسی (فونت گوشی) */
    val arabic: String,
    /** نگارش با دبیرهٔ ایرانی (فونت پیش‌فرض اپلیکیشن) */
    val irani: String,
    /** واج‌نویسی لاتین (فونت گوشی) */
    val phonemic: String,
    /** آوانگاری (فونت گوشی) */
    val phonetic: String,
    val farsi: String,
    val english: String,
    val etymology: String,
    /** دست‌خطِ اسکن‌شدهٔ کاربر (شکل برداری) */
    val shape: HandwritingShape?
) {
    companion object {
        fun fromInfo(
            info: WordInfo,
            shape: HandwritingShape?,
            key: String,
            phonetic: String,
            etymology: String = ""
        ): ShareContent {
            val rtl = info.ancient?.rtl ?: !WordForms.hasLatin(info.term)
            val meta = listOf(info.languageName, info.scriptTitle).filter { it.isNotBlank() }.joinToString("  ·  ")
            fun other(v: String) = if (v == info.term) "" else v
            return ShareContent(
                key = key, term = info.term, rtl = rtl, meta = meta,
                latin = other(info.latin), arabic = other(info.arabic), irani = other(info.irani),
                phonemic = info.phonemic, phonetic = phonetic,
                farsi = info.farsi, english = info.english, etymology = etymology, shape = shape
            )
        }

        /** محتوای اشتراک برای واژه‌ای که در دیکشنری هست (دست‌خطش هم اگر دارد می‌آید). */
        suspend fun fromWord(ctx: Context, w: WordEntity): ShareContent {
            val info = WordForms.resolve(ctx, w.term, w.script, w.language, w)
            val shape = runCatching {
                val repo = HandwritingRepository.get(ctx)
                repo.forWord(w)?.let { repo.shapeOf(it) }
            }.getOrNull()
            return fromInfo(info, shape, w.id, w.phonetic, w.etymology)
        }
    }
}

/** فیلدهایی که کاربر می‌تواند برای کارت / PDF روشن یا خاموش کند. */
object ShareFields {
    const val META = "meta"
    const val TERM = "term"
    const val HANDWRITING = "handwriting"
    const val LATIN = "latin"
    const val ARABIC = "arabic"
    const val IRANI = "irani"
    const val PHONEMIC = "phonemic"
    const val PHONETIC = "phonetic"
    const val FARSI = "farsi"
    const val ENGLISH = "english"
    const val ETYMOLOGY = "etymology"

    /** ترتیب نمایش: واژه، دست‌خط، سپس معادل‌ها (لاتین، عربی، دبیرهٔ ایرانی)، بعد بقیه. */
    val ORDER = listOf(META, TERM, HANDWRITING, LATIN, ARABIC, IRANI, PHONEMIC, PHONETIC, FARSI, ENGLISH, ETYMOLOGY)
    val DEFAULTS = setOf(TERM, HANDWRITING, LATIN, ARABIC, IRANI, PHONEMIC, PHONETIC, FARSI, ENGLISH)

    fun title(k: String): String = when (k) {
        META -> AppLang.t("زبان و دبیره", "Language and script")
        TERM -> AppLang.t("واژه (با فونت پیش‌فرض اپلیکیشن)", "Word (with the app's default font)")
        HANDWRITING -> AppLang.t("دست‌خط واژه", "Word handwriting")
        LATIN -> AppLang.t("معادل به خط لاتین", "Latin script equivalent")
        ARABIC -> AppLang.t("معادل به خط عربی", "Arabic script equivalent")
        IRANI -> AppLang.t("معادل به دبیرهٔ ایرانی (با فونت اپلیکیشن)", "Iranian script equivalent (with the app font)")
        PHONEMIC -> AppLang.t("واج‌نویسی", "Phonetic spelling")
        PHONETIC -> AppLang.t("آوانگاری", "Transcription")
        FARSI -> AppLang.t("ترجمهٔ فارسی", "Persian translation")
        ENGLISH -> AppLang.t("ترجمهٔ انگلیسی", "English translation")
        ETYMOLOGY -> AppLang.t("ریشه‌شناسی", "Etymology")
        else -> k
    }

    fun label(k: String): String = when (k) {
        LATIN -> AppLang.t("لاتین", "Latin")
        ARABIC -> AppLang.t("عربی", "Arabic")
        IRANI -> AppLang.t("دبیرهٔ ایرانی", "Iranian script")
        PHONEMIC -> AppLang.t("واج‌نویسی", "Phonetic spelling")
        PHONETIC -> AppLang.t("آوانگاری", "Transcription")
        ETYMOLOGY -> AppLang.t("ریشه", "Root")
        else -> ""
    }
}

/** انتخاب‌های کاربر برای کارت تصویری یا PDF. اندازه‌ها درصدند (۵۰ تا ۲۰۰). */
data class ShareOptions(
    val fields: Set<String> = ShareFields.DEFAULTS,
    val termScale: Int = 100,
    val handwritingScale: Int = 100,
    val equivScale: Int = 100,
    val labels: Boolean = true
)

object ShareOptionsStore {
    const val KIND_CARD = "card"
    const val KIND_PDF = "pdf"
    private const val PREFS = "word_share_prefs"

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context, kind: String): ShareOptions {
        val sp = p(c)
        val f = sp.getStringSet("${kind}_fields", null)
        return ShareOptions(
            fields = f?.toSet() ?: ShareFields.DEFAULTS,
            termScale = sp.getInt("${kind}_term", 100).coerceIn(50, 200),
            handwritingScale = sp.getInt("${kind}_hw", 100).coerceIn(50, 200),
            equivScale = sp.getInt("${kind}_equiv", 100).coerceIn(50, 200),
            labels = sp.getBoolean("${kind}_labels", true)
        )
    }

    fun save(c: Context, kind: String, o: ShareOptions) {
        p(c).edit()
            .putStringSet("${kind}_fields", HashSet(o.fields))
            .putInt("${kind}_term", o.termScale)
            .putInt("${kind}_hw", o.handwritingScale)
            .putInt("${kind}_equiv", o.equivScale)
            .putBoolean("${kind}_labels", o.labels)
            .apply()
    }
}

/**
 * چیدمان مشترک کارت تصویری و PDF: واژه (فونت اپلیکیشن) ← دست‌خط اسکن‌شده ← معادل لاتین ← عربی ←
 * دبیرهٔ ایرانی (فونت اپلیکیشن) ← واج‌نویسی/آوانگاری (فونت گوشی) ← معنی‌ها.
 * همهٔ اندازه‌ها بر پایهٔ «واحد» u = عرض/۱۰۸۰ هستند.
 */
object WordSheet {

    class Palette(
        val main: Int,
        val sub: Int,
        val accent: Int,
        val ink: Int
    )

    val CARD = Palette(Color.WHITE, 0xFFE8DDBA.toInt(), 0xFFD9B45B.toInt(), Color.WHITE)
    val PDF = Palette(Color.BLACK, Color.rgb(70, 70, 70), Color.rgb(140, 100, 20), Color.BLACK)

    /** بلوک‌ها را از y=۰ می‌کشد و ارتفاع کل را برمی‌گرداند. */
    fun draw(
        canvas: Canvas,
        w: Float,
        c: ShareContent,
        o: ShareOptions,
        pal: Palette,
        glyph: Typeface
    ): Float {
        val u = w / 1080f
        val textW = (w - 200f * u).toInt()
        var y = 0f

        fun text(
            s: String, size: Float, color: Int, tf: Typeface, maxLines: Int,
            bold: Boolean = false, italic: Boolean = false,
            dir: android.text.TextDirectionHeuristic = TextDirectionHeuristics.FIRSTSTRONG_RTL
        ) {
            if (s.isBlank()) return
            val face = when {
                bold -> Typeface.create(tf, Typeface.BOLD)
                italic -> Typeface.create(tf, Typeface.ITALIC)
                else -> tf
            }
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; textSize = size * u; typeface = face
            }
            val layout = StaticLayout.Builder.obtain(s, 0, s.length, tp, textW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(dir)
                .setMaxLines(maxLines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.15f)
                .build()
            canvas.save()
            canvas.translate((w - textW) / 2f, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height
        }

        fun gap(px: Float) { y += px * u }

        val f = o.fields
        val equivSize = 66f * o.equivScale / 100f

        // ۱) زبان و دبیره
        if (ShareFields.META in f && c.meta.isNotBlank()) {
            text(c.meta, 36f, pal.accent, Typeface.DEFAULT, 1)
            gap(26f)
        }

        // ۲) واژه با فونت پیش‌فرض اپلیکیشن؛ اندازه تا جا شدن در عرض کم می‌شود
        if (ShareFields.TERM in f && c.term.isNotBlank()) {
            var size = 220f * o.termScale / 100f
            val probe = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = glyph }
            while (size > 56f) {
                probe.textSize = size * u
                if (probe.measureText(c.term) <= textW) break
                size -= 8f
            }
            text(
                c.term, size, pal.main, glyph, 3,
                dir = if (c.rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR
            )
            gap(24f)
        }

        // ۳) دست‌خط اسکن‌شدهٔ کاربر (برداری، نه عکس)
        val shape = c.shape
        if (ShareFields.HANDWRITING in f && shape != null && !shape.isEmpty) {
            val k = o.handwritingScale / 100f
            val maxW = textW * min(1f, max(0.3f, k))
            val maxH = 380f * u * k
            val sc = min(maxW / shape.w, maxH / shape.h)
            val dw = shape.w * sc
            val dh = shape.h * sc
            val left = (w - dw) / 2f
            HandwritingRender.draw(canvas, shape, RectF(left, y, left + dw, y + dh), pal.ink)
            y += dh
            gap(28f)
        }

        // جداکننده
        val hasEquiv = listOf(ShareFields.LATIN, ShareFields.ARABIC, ShareFields.IRANI).any { it in f }
        if (hasEquiv) {
            val line = Paint().apply { color = pal.accent; strokeWidth = 3f * u }
            canvas.drawLine(w * 0.3f, y, w * 0.7f, y, line)
            gap(34f)
        }

        // ۴) معادل‌ها: لاتین و عربی با فونت گوشی، دبیرهٔ ایرانی با فونت اپلیکیشن
        fun equiv(key: String, value: String, tf: Typeface, dir: android.text.TextDirectionHeuristic) {
            if (key !in f || value.isBlank()) return
            if (o.labels) {
                text(ShareFields.label(key), 30f, pal.accent, Typeface.DEFAULT, 1)
                gap(4f)
            }
            text(value, equivSize, pal.main, tf, 3, dir = dir)
            gap(22f)
        }
        equiv(ShareFields.LATIN, c.latin, Typeface.DEFAULT, TextDirectionHeuristics.FIRSTSTRONG_LTR)
        equiv(ShareFields.ARABIC, c.arabic, Typeface.DEFAULT, TextDirectionHeuristics.FIRSTSTRONG_RTL)
        equiv(ShareFields.IRANI, c.irani, glyph, TextDirectionHeuristics.FIRSTSTRONG_LTR)

        // ۵) واج‌نویسی و آوانگاری (لاتین، فونت گوشی)
        fun small(key: String, value: String, italic: Boolean) {
            if (key !in f || value.isBlank()) return
            if (o.labels) {
                text(ShareFields.label(key), 28f, pal.accent, Typeface.DEFAULT, 1)
                gap(2f)
            }
            text(value, equivSize * 0.78f, pal.sub, Typeface.DEFAULT, 2, italic = italic, dir = TextDirectionHeuristics.FIRSTSTRONG_LTR)
            gap(18f)
        }
        small(ShareFields.PHONEMIC, c.phonemic, false)
        small(ShareFields.PHONETIC, c.phonetic, true)

        // ۶) معنی‌ها
        if (ShareFields.FARSI in f && c.farsi.isNotBlank()) {
            text(c.farsi, 74f, pal.main, Typeface.DEFAULT, 3, bold = true)
            gap(18f)
        }
        if (ShareFields.ENGLISH in f && c.english.isNotBlank()) {
            text(c.english, 46f, pal.sub, Typeface.DEFAULT, 2)
            gap(14f)
        }
        if (ShareFields.ETYMOLOGY in f && c.etymology.isNotBlank()) {
            text(AppLang.t("ریشه: ", "Root: ") + c.etymology, 38f, pal.sub, Typeface.DEFAULT, 3)
            gap(10f)
        }
        return y
    }

    /** ارتفاع بلوک‌ها را (بدون کشیدن روی صفحه) اندازه می‌گیرد و خود Picture را برای کشیدن دوباره می‌دهد. */
    private fun record(w: Float, c: ShareContent, o: ShareOptions, pal: Palette, glyph: Typeface): Pair<Picture, Float> {
        val pic = Picture()
        val cv = pic.beginRecording(w.toInt(), 12000)
        val h = draw(cv, w, c, o, pal, glyph)
        pic.endRecording()
        return pic to h
    }

    fun renderCard(ctx: Context, c: ShareContent, o: ShareOptions): Bitmap {
        val glyph = AncientGlyphs.baseTypeface(ctx) ?: Typeface.DEFAULT
        val W = 1080
        val (pic, h) = record(W.toFloat(), c, o, CARD, glyph)
        val H = max(1350, (h + 300f).toInt()).coerceAtMost(11000)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), 0xFF14213D.toInt(), 0xFF3A2D5C.toInt(), Shader.TileMode.CLAMP)
        }
        cv.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bg)
        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CARD.accent; style = Paint.Style.STROKE; strokeWidth = 5f }
        cv.drawRoundRect(40f, 40f, W - 40f, H - 40f, 36f, 36f, frame)

        // محتوا وسط‌چین عمودی (جا برای نام برنامه پایین)
        val top = max(110f, (H - 130f - h) / 2f)
        cv.save()
        cv.translate(0f, top)
        pic.draw(cv)
        cv.restore()

        val foot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = CARD.accent; textSize = 36f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT
        }
        cv.drawText(AppLang.t("دبیره ایرانی  ·  فرهنگ واژگان", "Iranian Script  ·  Dictionary"), W / 2f, H - 80f, foot)
        return bmp
    }

    /** PDF تک‌صفحه‌ای (اگر محتوا بلند باشد، صفحه بلندتر می‌شود). */
    fun renderPdf(ctx: Context, c: ShareContent, o: ShareOptions, out: File) {
        val glyph = AncientGlyphs.baseTypeface(ctx) ?: Typeface.DEFAULT
        val pw = 595f
        val (pic, h) = record(pw, c, o, PDF, glyph)
        val u = pw / 1080f
        val ph = max(842f, h + 150f * u + 70f).coerceAtMost(14000f)
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pw.toInt(), ph.toInt(), 1).create())
            val cv = page.canvas
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 1.2f; color = Color.rgb(170, 140, 70)
            }
            cv.drawRoundRect(RectF(24f, 24f, pw - 24f, ph - 24f), 14f, 14f, border)
            val top = max(70f, (ph - 50f - h) / 2f)
            cv.save()
            cv.translate(0f, top)
            pic.draw(cv)
            cv.restore()
            val foot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY; textSize = 10f; textAlign = Paint.Align.CENTER
            }
            cv.drawText(AppLang.t("دبیره ایرانی  ·  فرهنگ واژگان", "Iranian Script  ·  Dictionary"), pw / 2f, ph - 36f, foot)
            doc.finishPage(page)
            FileOutputStream(out).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }
}

/** ساخت فایل و باز کردن پنجرهٔ اشتراک. */
object WordShare {

    private fun safe(key: String) = (key.hashCode().toLong() and 0xffffffffL).toString(16)

    suspend fun shareCard(ctx: Context, c: ShareContent, o: ShareOptions) {
        var outFile: File? = null
        val uri = withContext(Dispatchers.IO) {
            val bmp = WordSheet.renderCard(ctx, c, o)
            val dir = File(ctx.cacheDir, "word_cards").apply { mkdirs() }
            val f = File(dir, "word_card_${safe(c.key)}.png")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            outFile = f
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        }
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, listOf(c.term, c.farsi).filter { it.isNotBlank() }.joinToString(" — ") + AppLang.t("\n(دبیره ایرانی)", "\n(Iranian Script)"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val go = { ctx.startActivity(Intent.createChooser(i, AppLang.t("اشتراک کارت واژه", "Share word card")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        val act = com.example.persianfontkeyboard.print.PrintHelper.hostActivity(ctx)
        val of = outFile
        if (act != null && of != null) com.example.persianfontkeyboard.print.PrintHelper.showShareOrPrint(act, of) { go() } else go()
    }

    suspend fun sharePdf(ctx: Context, c: ShareContent, o: ShareOptions) {
        var outFile: File? = null
        val uri = withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
            val f = File(dir, "word_${safe(c.key)}.pdf")
            WordSheet.renderPdf(ctx, c, o, f)
            // نسخه‌ای در «پی‌دی‌اف‌های ذخیره‌شده» (و خودکار «فایل‌های من») هم می‌ماند
            com.example.persianfontkeyboard.library.sync.PdfSync.saveCopy(ctx, f, f.nameWithoutExtension)
            outFile = f
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        }
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, c.term)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val go = { ctx.startActivity(Intent.createChooser(i, AppLang.t("اشتراک PDF واژه", "Share word PDF")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        val act = com.example.persianfontkeyboard.print.PrintHelper.hostActivity(ctx)
        val of = outFile
        if (act != null && of != null) com.example.persianfontkeyboard.print.PrintHelper.showShareOrPrint(act, of) { go() } else go()
    }

    /**
     * پنجرهٔ انتخاب: کدام فیلدها نمایش داده شود و اندازهٔ واژه، دست‌خط و معادل‌ها؛
     * انتخاب‌ها برای دفعهٔ بعد به یاد سپرده می‌شود.
     * [content] لحظهٔ فشردن «ساخت» اجرا می‌شود تا همیشه تازه‌ترین مقدارها (مثلاً فرم نیمه‌کاره) بیاید.
     */
    fun showDialog(
        act: AppCompatActivity,
        kind: String,
        content: suspend () -> ShareContent?
    ) {
        val saved = ShareOptionsStore.load(act, kind)
        fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
            layoutDirection = AppLang.layoutDirection
        }
        col.addView(TextView(act).apply {
            text = AppLang.t("کدام بخش‌ها نمایش داده شود؟", "Which parts should be shown?")
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
        })
        val checks = LinkedHashMap<String, CheckBox>()
        for (k in ShareFields.ORDER) {
            val cb = CheckBox(act).apply {
                text = ShareFields.title(k)
                textSize = 13f
                    isChecked = k in saved.fields
            }
            checks[k] = cb
            col.addView(cb)
        }
        val labelsCb = CheckBox(act).apply {
            text = AppLang.t("عنوان کوچک بالای هر معادل (لاتین، عربی، …)", "Small heading above each equivalent (Latin, Arabic, …)")
            textSize = 12.5f
            isChecked = saved.labels
        }
        col.addView(labelsCb)

        col.addView(TextView(act).apply {
            text = AppLang.t("اندازه‌ها", "Sizes")
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(12), 0, 0)
        })

        fun slider(title: String, start: Int): () -> Int {
            val label = TextView(act).apply {
                textSize = 12f
                setPadding(0, dp(8), 0, 0)
            }
            val bar = SeekBar(act).apply {
                max = 150
                progress = (start - 50).coerceIn(0, 150)
            }
            fun refresh() { label.text = AppLang.t("$title: ${bar.progress + 50}٪", "$title: ${bar.progress + 50}%") }
            refresh()
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) = refresh()
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            col.addView(label)
            col.addView(bar)
            return { bar.progress + 50 }
        }
        val termScale = slider(AppLang.t("اندازهٔ واژه", "Word size"), saved.termScale)
        val hwScale = slider(AppLang.t("اندازهٔ دست‌خط", "Handwriting size"), saved.handwritingScale)
        val equivScale = slider(AppLang.t("اندازهٔ معادل‌ها (لاتین، عربی، دبیرهٔ ایرانی)", "Equivalents size (Latin, Arabic, Iranian script)"), saved.equivScale)

        val title = if (kind == ShareOptionsStore.KIND_PDF) AppLang.t("PDF برای اشتراک", "PDF to share") else AppLang.t("کارت تصویری برای اشتراک", "Image card to share")
        AlertDialog.Builder(act)
            .setTitle(title)
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton(AppLang.t("ساخت و اشتراک", "Create and share")) { _, _ ->
                val o = ShareOptions(
                    fields = checks.filterValues { it.isChecked }.keys.toSet(),
                    termScale = termScale(),
                    handwritingScale = hwScale(),
                    equivScale = equivScale(),
                    labels = labelsCb.isChecked
                )
                if (o.fields.isEmpty()) {
                    android.widget.Toast.makeText(act, AppLang.t("دست‌کم یک بخش را روشن کنید.", "Turn on at least one part."), android.widget.Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                ShareOptionsStore.save(act, kind, o)
                act.lifecycleScope.launch {
                    val c = runCatching { content() }.getOrNull()
                    if (c == null) {
                        android.widget.Toast.makeText(act, AppLang.t("اطلاعات واژه آماده نیست.", "The word information isn't ready."), android.widget.Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    runCatching {
                        if (kind == ShareOptionsStore.KIND_PDF) sharePdf(act, c, o) else shareCard(act, c, o)
                    }.onFailure {
                        android.widget.Toast.makeText(
                            act, AppLang.t("ساخت ممکن نشد: ${it.message ?: it.javaClass.simpleName}", "Creating wasn't possible: ${it.message ?: it.javaClass.simpleName}"), android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
