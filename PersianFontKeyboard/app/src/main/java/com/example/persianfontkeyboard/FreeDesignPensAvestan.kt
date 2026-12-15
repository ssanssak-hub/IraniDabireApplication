package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * «قلم هوشمند اوستایی»: شکل هر حرف اوستایی (بلوک Unicode اوستایی، U+10B00 تا U+10B35) مستقیماً از
 * فونت پایهٔ برنامه (irani_dAbirI.ttf از راه [AncientGlyphs.baseTypeface]) گرفته می‌شود. هر حرف یک قلم دارد؛
 * پس نوار قلم همان انتخاب‌کنندهٔ حرف است و حرف انتخاب‌شده مثل بقیهٔ ضربه‌ها ذخیره می‌شود.
 *
 * «هوشمند» یعنی همان منطق قلم میخی هوشمند:
 *  - ضربه کوتاه یا یک لمس: حرف با اندازهٔ قلم و ایستاده مهر می‌شود.
 *  - کشیدن: عرض حرف هم‌اندازهٔ طول کشیدن می‌شود (نسبت‌های حرف حفظ می‌شود)، زاویه به مضرب ۱۵°
 *    قفل می‌شود و همیشه طوری چرخانده می‌شود که حرف وارونه نشود.
 *  - فشار قلم: دورخط حرف را ضخیم‌تر می‌کند.
 * همهٔ این‌ها از نقطه‌های ذخیره‌شدهٔ خود ضربه می‌آید؛ پس بعد از بازکردن دوبارهٔ طرح هم یکی‌اند.
 *
 * رسم از راه [FreeDesignPensNature2D] (نوع حامل [PenKind.WIND_LEAVES]) انجام می‌شود؛ فونت از [init] گرفته می‌شود
 * (از FreeDesignBrushAssets.init هنگام شروع طراحی آزاد).
 */
object FreeDesignPensAvestan {

    private const val PREFIX = "avestan_"
    private const val FIRST = 0x10B00
    private const val LAST = 0x10B35

    @Volatile private var face: Typeface? = null
    private val outlines = HashMap<Int, Path>()
    private val sizes = HashMap<Int, RectF>()

    fun init(context: Context) {
        if (face != null) return
        face = AncientGlyphs.baseTypeface(context.applicationContext)
    }

    private fun hex(cp: Int): String = String.format(Locale.US, "%X", cp)

    val pens: List<DesignPen> by lazy {
        (FIRST..LAST).map { cp ->
            DesignPen(
                PREFIX + hex(cp),
                AppLang.t("اوستایی U+${hex(cp)}", "Avestan U+${hex(cp)}"),
                PenKind.WIND_LEAVES,
                0xFF5D4037.toInt()
            )
        }
    }

    private fun cpOf(id: String): Int = id.substring(PREFIX.length).toIntOrNull(16) ?: -1

    fun owns(id: String): Boolean = id.startsWith(PREFIX) && cpOf(id) in FIRST..LAST

    /** نقش حرف با مرکز (۰،۰)؛ null اگر فونت هنوز آماده نیست یا حرف در آن نیست. */
    private fun outline(cp: Int): Path? {
        val tf = face ?: return null
        synchronized(outlines) {
            outlines[cp]?.let { return it }
            val s = String(Character.toChars(cp))
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.typeface = tf
            p.textSize = 100f
            if (Build.VERSION.SDK_INT >= 23 && !p.hasGlyph(s)) return null
            val path = Path()
            p.getTextPath(s, 0, s.length, 0f, 0f, path)
            val b = RectF()
            path.computeBounds(b, true)
            if (b.isEmpty) return null
            path.offset(-b.centerX(), -b.centerY())
            outlines[cp] = path
            sizes[cp] = RectF(-b.width() / 2f, -b.height() / 2f, b.width() / 2f, b.height() / 2f)
            return path
        }
    }

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, alpha: Int) {
        if (pts.isEmpty()) return
        val cp = cpOf(pen.id)
        val glyph = outline(cp) ?: return
        val b = synchronized(outlines) { sizes[cp] } ?: return
        val sz = size.coerceAtLeast(2f)

        val first = pts.first()
        val last = pts.last()
        val dx = last.x - first.x
        val dy = last.y - first.y
        val len = hypot(dx, dy)
        val stampH = sz * 5f

        var deg = 0f
        val scale: Float
        val cx: Float
        val cy: Float
        if (len < stampH * 0.6f) {
            // ضربهٔ کوتاه: مهر ایستاده با اندازهٔ قلم
            var sx = 0f
            var sy = 0f
            for (p in pts) {
                sx += p.x
                sy += p.y
            }
            cx = sx / pts.size
            cy = sy / pts.size
            scale = stampH / b.height().coerceAtLeast(1f)
        } else {
            // ضربهٔ بلند: عرض حرف = طول کشیدن، زاویه قفل‌شده به مضرب ۱۵°
            var a = (atan2(dy, dx) * 180.0 / PI).toFloat()
            if (a > 90f) a -= 180f
            if (a < -90f) a += 180f
            deg = (a / 15f).roundToInt() * 15f
            scale = len / b.width().coerceAtLeast(1f)
            cx = (first.x + last.x) / 2f
            cy = (first.y + last.y) / 2f
        }

        val m = Matrix()
        m.postScale(scale, scale)
        m.postRotate(deg)
        m.postTranslate(cx, cy)
        val out = Path()
        glyph.transform(m, out)

        var pr = 0f
        for (p in pts) pr += p.pressure.coerceIn(0f, 1f)
        pr /= pts.size

        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.style = Paint.Style.FILL
        fill.color = color
        fill.alpha = alpha.coerceIn(0, 255)
        canvas.drawPath(out, fill)

        val edge = Paint(Paint.ANTI_ALIAS_FLAG)
        edge.style = Paint.Style.STROKE
        edge.strokeJoin = Paint.Join.ROUND
        edge.strokeWidth = (sz * 0.06f * (0.5f + pr)).coerceAtLeast(0.6f)
        edge.color = color
        edge.alpha = alpha.coerceIn(0, 255)
        canvas.drawPath(out, edge)
    }
}
