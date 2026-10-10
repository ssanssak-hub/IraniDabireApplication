package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Color
import kotlin.math.floor

/**
 * سبک رنگ یک ضربه یا پس‌زمینه:
 *  - SOLID: تک‌رنگ
 *  - RAINBOW: رنگین‌کمان (رنگ با طی‌شدن مسیر عوض می‌شود)
 *  - PALETTE: چندرنگی حرفه‌ای (ترکیب‌های آمادهٔ نرم و هماهنگ)
 */
data class PenColorStyle(
    val kind: Kind,
    val color: Int = Color.WHITE,
    val palette: String = "",
    /** جابه‌جایی فاز رنگ در طول مسیر؛ فقط برای جریان‌یافتن رنگ در قلم‌های متحرک. */
    val phase: Float = 0f
) {
    enum class Kind { SOLID, RAINBOW, PALETTE, RANDOM }

    /** رنگ در فاصلهٔ dist پیکسل از ابتدای ضربه. */
    fun colorAt(dist: Float): Int = when (kind) {
        Kind.SOLID -> color
        Kind.RAINBOW -> FreeDesignColors.rainbowAt(dist + phase)
        Kind.PALETTE -> FreeDesignColors.paletteAt(FreeDesignColors.palette(palette), dist + phase)
        Kind.RANDOM -> FreeDesignColors.randomAt(dist)
    }

    /** رنگ نماینده برای ضربه‌های خیلی کوتاه. */
    fun firstColor(): Int = colorAt(0f)

    fun isSolid(): Boolean = kind == Kind.SOLID

    /** رنگ‌های گرادیان برای پس‌زمینه و آیکون‌ها. */
    fun gradientColors(): IntArray = when (kind) {
        Kind.SOLID -> intArrayOf(color, color)
        Kind.RAINBOW -> FreeDesignColors.rainbowStops()
        Kind.PALETTE -> FreeDesignColors.palette(palette).colors.copyOf()
        Kind.RANDOM -> FreeDesignColors.rainbowStops()
    }

    companion object {
        fun solid(color: Int) = PenColorStyle(Kind.SOLID, color)
        fun rainbow() = PenColorStyle(Kind.RAINBOW)
        fun ofPalette(id: String) = PenColorStyle(Kind.PALETTE, palette = id)
        fun random() = PenColorStyle(Kind.RANDOM)
    }
}

class ColorPalette(val id: String, val title: String, val colors: IntArray)

object FreeDesignColors {

    private const val PREFS = "free_design_prefs"
    private const val KEY_CUSTOM = "custom_colors"
    private const val MAX_CUSTOM = 18

    val palettes: List<ColorPalette> = listOf(
        ColorPalette("neon", "نئون", intArrayOf(0xFF39FF14.toInt(), 0xFF00F0FF.toInt(), 0xFFFF10F0.toInt(), 0xFFFFF01F.toInt())),
        ColorPalette("sunset", "غروب", intArrayOf(0xFFFF4E50.toInt(), 0xFFF9D423.toInt(), 0xFFFF6A00.toInt(), 0xFFDD2476.toInt())),
        ColorPalette("ocean", "اقیانوس", intArrayOf(0xFF00C6FF.toInt(), 0xFF0072FF.toInt(), 0xFF00E5C0.toInt(), 0xFF1A5BD6.toInt())),
        ColorPalette("candy", "آبنبات", intArrayOf(0xFFFF6FB5.toInt(), 0xFF7EE8FA.toInt(), 0xFFFFE066.toInt(), 0xFFB388FF.toInt(), 0xFF6EE7B7.toInt())),
        ColorPalette("fire", "آتش", intArrayOf(0xFFFFE259.toInt(), 0xFFFFA751.toInt(), 0xFFFF3D00.toInt(), 0xFFD50000.toInt())),
        ColorPalette("forest", "جنگل", intArrayOf(0xFF76FF03.toInt(), 0xFF2E9D3A.toInt(), 0xFF00C853.toInt(), 0xFFC0CA33.toInt())),
        ColorPalette("aurora", "شفق", intArrayOf(0xFF00FFA3.toInt(), 0xFF03E1FF.toInt(), 0xFFB44CFF.toInt(), 0xFFDC1FFF.toInt())),
        ColorPalette("gold", "طلایی", intArrayOf(0xFFFFF3B0.toInt(), 0xFFFFD700.toInt(), 0xFFFFA000.toInt(), 0xFFE6A800.toInt())),
        ColorPalette("pastel", "پاستلی", intArrayOf(0xFFFFB3C6.toInt(), 0xFFFFE5A0.toInt(), 0xFFB5EAD7.toInt(), 0xFFC7CEEA.toInt(), 0xFFFFDAC1.toInt())),
        ColorPalette("galaxy", "کهکشان", intArrayOf(0xFF7F00FF.toInt(), 0xFFE100FF.toInt(), 0xFF4A6BFF.toInt(), 0xFF00D4FF.toInt())),
        ColorPalette("berry", "توت", intArrayOf(0xFFFF2D75.toInt(), 0xFF9B0DBF.toInt(), 0xFF5B2EFF.toInt(), 0xFFFF6EC7.toInt())),
        ColorPalette("spring", "بهاری", intArrayOf(0xFFFF80AB.toInt(), 0xFFFFEB3B.toInt(), 0xFF69F0AE.toInt(), 0xFF40C4FF.toInt())),
        ColorPalette("ice", "یخی", intArrayOf(0xFF80D8FF.toInt(), 0xFF18FFFF.toInt(), 0xFF82B1FF.toInt(), 0xFFB2EBF2.toInt())),
        ColorPalette("persian", "پارسی", intArrayOf(0xFF14B8A6.toInt(), 0xFF2563EB.toInt(), 0xFFFACC15.toInt(), 0xFFDC2626.toInt()))
    )

    fun palette(id: String): ColorPalette = palettes.firstOrNull { it.id == id } ?: palettes.first()

    /** رنگ‌های آمادهٔ تک‌رنگ (شامل سفید، سیاه و خاکستری‌ها). */
    val swatches: IntArray = intArrayOf(
        0xFFFFFFFF.toInt(), 0xFFE0E0E0.toInt(), 0xFF9E9E9E.toInt(), 0xFF424242.toInt(), 0xFF000000.toInt(), 0xFF795548.toInt(),
        0xFFFF1744.toInt(), 0xFFFF5252.toInt(), 0xFFFF6D00.toInt(), 0xFFFFAB00.toInt(), 0xFFFFEA00.toInt(), 0xFFC6FF00.toInt(),
        0xFF76FF03.toInt(), 0xFF00E676.toInt(), 0xFF1DE9B6.toInt(), 0xFF00E5FF.toInt(), 0xFF00B0FF.toInt(), 0xFF2979FF.toInt(),
        0xFF3D5AFE.toInt(), 0xFF651FFF.toInt(), 0xFFD500F9.toInt(), 0xFFF50057.toInt(), 0xFFFF80AB.toInt(), 0xFFB388FF.toInt(),
        0xFF8D6E63.toInt(), 0xFF2E7D32.toInt(), 0xFF006064.toInt(), 0xFF1A237E.toInt(), 0xFF880E4F.toInt(), 0xFFBF360C.toInt()
    )

    // ---------- محاسبهٔ رنگ ----------

    private const val RAINBOW_PERIOD = 480f
    private const val PALETTE_SEGMENT = 170f

    /** رنگ تصادفیِ پایدار در هر بخش کوتاه مسیر؛ در تمام قلم‌ها قابل استفاده است. */
    fun randomAt(dist: Float): Int {
        val bucket = floor(dist.coerceAtLeast(0f) / 14f).toInt()
        val hue = ((bucket.toLong() * 137L + 31L) % 360L).toFloat()
        val sat = 0.78f + ((bucket * 17 % 20).coerceAtLeast(0) / 100f)
        return Color.HSVToColor(floatArrayOf(hue, sat.coerceAtMost(0.98f), 1f))
    }

    fun rainbowAt(dist: Float): Int {
        val h = ((dist % RAINBOW_PERIOD) / RAINBOW_PERIOD) * 360f
        return Color.HSVToColor(floatArrayOf(if (h < 0f) h + 360f else h, 0.88f, 1f))
    }

    fun rainbowStops(): IntArray = IntArray(8) { i ->
        Color.HSVToColor(floatArrayOf(i * 51f, 0.88f, 1f))
    }

    fun paletteAt(p: ColorPalette, dist: Float): Int {
        val n = p.colors.size
        if (n == 1) return p.colors[0]
        val t = dist / PALETTE_SEGMENT
        val fl = floor(t)
        val f0 = t - fl
        val f = f0 * f0 * (3f - 2f * f0)
        val i = fl.toInt()
        val a = p.colors[((i % n) + n) % n]
        val b = p.colors[(((i + 1) % n) + n) % n]
        return blend(a, b, f)
    }

    fun blend(a: Int, b: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
        return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), bl.coerceIn(0, 255))
    }

    // ---------- رنگ‌های دلخواه کاربر ----------

    fun customColors(context: Context): List<Int> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CUSTOM, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }
    }

    fun addCustomColor(context: Context, color: Int) {
        val opaque = color or 0xFF000000.toInt()
        val list = ArrayList(customColors(context))
        list.remove(opaque)
        list.add(0, opaque)
        while (list.size > MAX_CUSTOM) list.removeAt(list.lastIndex)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_CUSTOM, list.joinToString(",")).apply()
    }

    // ---------- رنگ پیش‌فرض هر قلم (همه رنگی‌اند) ----------

    private val defaults: Map<String, PenColorStyle> = mapOf(
        "marker" to PenColorStyle.rainbow(),
        "fine" to PenColorStyle.ofPalette("ocean"),
        "bold" to PenColorStyle.ofPalette("sunset"),
        "pencil" to PenColorStyle.solid(0xFFEF5350.toInt()),
        "soft_pencil" to PenColorStyle.solid(0xFF42A5F5.toInt()),
        "crayon" to PenColorStyle.ofPalette("candy"),
        "chalk" to PenColorStyle.ofPalette("pastel"),
        "charcoal" to PenColorStyle.ofPalette("galaxy"),
        "fountain" to PenColorStyle.ofPalette("persian"),
        "calligraphy" to PenColorStyle.ofPalette("gold"),
        "brush" to PenColorStyle.ofPalette("spring"),
        "watercolor" to PenColorStyle.ofPalette("aurora"),
        "oil" to PenColorStyle.ofPalette("fire"),
        "spray" to PenColorStyle.ofPalette("neon"),
        "airbrush" to PenColorStyle.ofPalette("berry"),
        "highlighter" to PenColorStyle.solid(0xFFFFEB3B.toInt()),
        "neon" to PenColorStyle.ofPalette("neon"),
        "glitter" to PenColorStyle.ofPalette("gold"),
        "rainbow" to PenColorStyle.rainbow(),
        "dotted" to PenColorStyle.ofPalette("spring"),
        "dashed" to PenColorStyle.ofPalette("persian"),
        "double" to PenColorStyle.ofPalette("candy"),
        "heart" to PenColorStyle.ofPalette("berry"),
        "star" to PenColorStyle.ofPalette("gold"),
        "flower" to PenColorStyle.ofPalette("spring"),
        "leaf" to PenColorStyle.ofPalette("forest"),
        "circle" to PenColorStyle.ofPalette("ocean"),
        "square" to PenColorStyle.ofPalette("galaxy"),
        "fur" to PenColorStyle.ofPalette("sunset"),
        "smoke" to PenColorStyle.ofPalette("aurora"),
        "fire" to PenColorStyle.ofPalette("fire"),
        "ice" to PenColorStyle.ofPalette("ice"),
        "inkblot" to PenColorStyle.ofPalette("galaxy"),
        "pixel" to PenColorStyle.ofPalette("neon"),
        "mosaic" to PenColorStyle.ofPalette("persian"),
        "ribbon" to PenColorStyle.ofPalette("candy"),
        "wave" to PenColorStyle.ofPalette("ocean"),
        "lightning" to PenColorStyle.ofPalette("gold"),
        "sparkle" to PenColorStyle.ofPalette("pastel"),
        "glow" to PenColorStyle.ofPalette("aurora"),
        // قلم‌های تازه
        "beads" to PenColorStyle.rainbow(),
        "neon_dots" to PenColorStyle.ofPalette("neon"),
        "fan" to PenColorStyle.ofPalette("candy"),
        "star_stamp" to PenColorStyle.ofPalette("berry"),
        "twinkle" to PenColorStyle.ofPalette("aurora"),
        "tube" to PenColorStyle.rainbow(),
        "candy_tube" to PenColorStyle.ofPalette("candy"),
        "sparkler" to PenColorStyle.ofPalette("berry"),
        "flat" to PenColorStyle.rainbow(),
        "rings" to PenColorStyle.ofPalette("neon"),
        "firework" to PenColorStyle.ofPalette("sunset"),
        "bubbles" to PenColorStyle.ofPalette("ice"),
        "glossy_heart" to PenColorStyle.ofPalette("berry"),
        "soft_glow" to PenColorStyle.ofPalette("aurora"),
        "stripes" to PenColorStyle.ofPalette("galaxy"),
        "flame" to PenColorStyle.ofPalette("fire"),
        "snow" to PenColorStyle.ofPalette("ice"),
        "confetti" to PenColorStyle.rainbow(),
        "chain" to PenColorStyle.ofPalette("gold"),
        "galaxy" to PenColorStyle.ofPalette("galaxy"),
        // قلم‌های تازه
        "stitch" to PenColorStyle.ofPalette("persian"),
        "drip" to PenColorStyle.ofPalette("berry"),
        "moon" to PenColorStyle.ofPalette("gold"),
        "spring" to PenColorStyle.ofPalette("ocean"),
        "lace" to PenColorStyle.ofPalette("pastel"),
        "sketch_blue" to PenColorStyle.ofPalette("ocean"),
        // قلم‌های ثابت تازه
        "zigzag" to PenColorStyle.ofPalette("persian"),
        "splatter" to PenColorStyle.ofPalette("candy"),
        "washi" to PenColorStyle.ofPalette("pastel"),
        "khatam" to PenColorStyle.ofPalette("persian"),
        "eslimi" to PenColorStyle.ofPalette("ocean"),
        // قلم‌های متحرک که رنگ چندگانهٔ پیش‌فرض دارند
        "anim_rainbow" to PenColorStyle.rainbow(),
        "anim_aurora_flow" to PenColorStyle.ofPalette("aurora")
    )

    fun defaultFor(pen: DesignPen): PenColorStyle =
        defaults[pen.id] ?: PenColorStyle.solid(pen.preview)
}
