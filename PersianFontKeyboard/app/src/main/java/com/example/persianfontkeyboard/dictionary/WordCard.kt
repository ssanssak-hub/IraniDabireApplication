package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.AncientGlyphs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** کارت تصویری یک واژه (دبیرهٔ باستانی + آوانگاری + معنی) برای اشتراک در شبکه‌های اجتماعی. */
object WordCard {
    private const val W = 1080
    private const val H = 1350
    private const val GOLD = 0xFFD9B45B.toInt()

    fun render(ctx: Context, w: WordEntity): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), 0xFF14213D.toInt(), 0xFF3A2D5C.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bg)

        // قاب طلایی
        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GOLD; style = Paint.Style.STROKE; strokeWidth = 5f }
        c.drawRoundRect(40f, 40f, W - 40f, H - 40f, 36f, 36f, frame)

        val glyph = AncientGlyphs.baseTypeface(ctx) ?: Typeface.DEFAULT
        val cx = W / 2f

        fun centered(text: String, size: Float, color: Int, tf: Typeface, y: Float, bold: Boolean = false) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; typeface = if (bold) Typeface.create(tf, Typeface.BOLD) else tf
                textAlign = Paint.Align.CENTER; textSize = size
            }
            c.drawText(text, cx, y, p)
        }

        fun block(text: String, size: Float, color: Int, y: Float, maxLines: Int, bold: Boolean = false): Float {
            if (text.isBlank()) return y
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; textSize = size
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, W - 200)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(maxLines)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .setLineSpacing(0f, 1.15f)
                .build()
            c.save()
            c.translate(100f, y)
            layout.draw(c)
            c.restore()
            return y + layout.height
        }

        // بالا: زبان و دبیره
        val meta = listOf(LanguageCatalog.displayName(w.language), w.script).filter { it.isNotBlank() }.joinToString("  ·  ")
        var y = block(meta, 38f, GOLD, 110f, 1)

        // واژهٔ اصلی با فونت دبیره؛ اندازه تا جا شدن در عرض کم می‌شود
        val main = if (w.showIranian && w.iranianWriting.isNotBlank()) w.iranianWriting else w.term
        var size = 240f
        val probe = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = glyph }
        while (size > 70f) {
            probe.textSize = size
            if (probe.measureText(main) <= W - 220f) break
            size -= 10f
        }
        val baseline = 500f
        centered(main, size, Color.WHITE, glyph, baseline)
        if (main != w.term && w.term.isNotBlank()) centered(w.term, 60f, 0xFFE8DDBA.toInt(), glyph, baseline + 100f)

        // خط جداکننده
        val line = Paint().apply { color = GOLD; strokeWidth = 3f }
        c.drawLine(W * 0.3f, 690f, W * 0.7f, 690f, line)

        // آوانگاری و معنی
        y = 750f
        if (w.phonetic.isNotBlank()) {
            centered(w.phonetic, 54f, 0xFFE8DDBA.toInt(), Typeface.create(Typeface.DEFAULT, Typeface.ITALIC), y)
            y += 80f
        }
        y = block(w.farsi, 78f, Color.WHITE, y, 3, bold = true) + 30f
        if (w.english.isNotBlank()) y = block(w.english, 46f, 0xFFCFD3E3.toInt(), y, 2) + 20f
        if (w.etymology.isNotBlank() && y < 1050f) block("ریشه: " + w.etymology, 38f, 0xFFB9BED6.toInt(), y + 10f, 3)

        // پایین: نام اپ
        centered("دبیره ایرانی  ·  فرهنگ واژگان", 36f, GOLD, Typeface.DEFAULT, H - 90f)
        return bmp
    }

    /** کارت را می‌سازد و پنجرهٔ اشتراک را باز می‌کند. */
    suspend fun share(ctx: Context, w: WordEntity) {
        val uri = withContext(Dispatchers.IO) {
            val bmp = render(ctx, w)
            val dir = File(ctx.cacheDir, "word_cards").apply { mkdirs() }
            val f = File(dir, "word_card_${(w.id.hashCode().toLong() and 0xffffffffL).toString(16)}.png")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        }
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "${w.term} — ${w.farsi}\n(دبیره ایرانی)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, "اشتراک کارت واژه").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
