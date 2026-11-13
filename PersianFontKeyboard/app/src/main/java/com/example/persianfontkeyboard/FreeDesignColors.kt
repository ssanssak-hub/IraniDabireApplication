package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Color
import kotlin.math.floor

data class PenColorStyle(
    val kind: Kind,
    val color: Int = Color.WHITE,
    val palette: String = "",
    val phase: Float = 0f
) {
    enum class Kind { SOLID, RAINBOW, PALETTE, RANDOM }

    fun colorAt(dist: Float): Int = when (kind) {
        Kind.SOLID -> color
        Kind.RAINBOW -> FreeDesignColors.rainbowAt(dist + phase)
        Kind.PALETTE -> FreeDesignColors.paletteAt(FreeDesignColors.palette(palette), dist + phase)
        Kind.RANDOM -> FreeDesignColors.randomAt(dist + phase)
    }

    fun firstColor(): Int = colorAt(0f)

    fun isSolid(): Boolean = kind == Kind.SOLID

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
        ColorPalette("neon", AppLang.t("نئون", "Neon"), intArrayOf(0xFF39FF14.toInt(), 0xFF00F0FF.toInt(), 0xFFFF10F0.toInt(), 0xFFFFF01F.toInt())),
        ColorPalette("sunset", AppLang.t("غروب", "Sunset"), intArrayOf(0xFFFF4E50.toInt(), 0xFFF9D423.toInt(), 0xFFFF6A00.toInt(), 0xFFDD2476.toInt())),
        ColorPalette("ocean", AppLang.t("اقیانوس", "Ocean"), intArrayOf(0xFF00C6FF.toInt(), 0xFF0072FF.toInt(), 0xFF00E5C0.toInt(), 0xFF1A5BD6.toInt())),
        ColorPalette("candy", AppLang.t("آبنبات", "Candy"), intArrayOf(0xFFFF6FB5.toInt(), 0xFF7EE8FA.toInt(), 0xFFFFE066.toInt(), 0xFFB388FF.toInt(), 0xFF6EE7B7.toInt())),
        ColorPalette("fire", AppLang.t("آتش", "Fire"), intArrayOf(0xFFFFE259.toInt(), 0xFFFFA751.toInt(), 0xFFFF3D00.toInt(), 0xFFD50000.toInt())),
        ColorPalette("forest", AppLang.t("جنگل", "Forest"), intArrayOf(0xFF76FF03.toInt(), 0xFF2E9D3A.toInt(), 0xFF00C853.toInt(), 0xFFC0CA33.toInt())),
        ColorPalette("aurora", AppLang.t("شفق", "Aurora"), intArrayOf(0xFF00FFA3.toInt(), 0xFF03E1FF.toInt(), 0xFFB44CFF.toInt(), 0xFFDC1FFF.toInt())),
        ColorPalette("gold", AppLang.t("طلایی", "Golden"), intArrayOf(0xFFFFF3B0.toInt(), 0xFFFFD700.toInt(), 0xFFFFA000.toInt(), 0xFFE6A800.toInt())),
        ColorPalette("pastel", AppLang.t("پاستلی", "Pastel"), intArrayOf(0xFFFFB3C6.toInt(), 0xFFFFE5A0.toInt(), 0xFFB5EAD7.toInt(), 0xFFC7CEEA.toInt(), 0xFFFFDAC1.toInt())),
        ColorPalette("galaxy", AppLang.t("کهکشان", "Galaxy"), intArrayOf(0xFF7F00FF.toInt(), 0xFFE100FF.toInt(), 0xFF4A6BFF.toInt(), 0xFF00D4FF.toInt())),
        ColorPalette("berry", AppLang.t("توت", "Berry"), intArrayOf(0xFFFF2D75.toInt(), 0xFF9B0DBF.toInt(), 0xFF5B2EFF.toInt(), 0xFFFF6EC7.toInt())),
        ColorPalette("spring", AppLang.t("بهاری", "Spring"), intArrayOf(0xFFFF80AB.toInt(), 0xFFFFEB3B.toInt(), 0xFF69F0AE.toInt(), 0xFF40C4FF.toInt())),
        ColorPalette("ice", AppLang.t("یخی", "Icy"), intArrayOf(0xFF80D8FF.toInt(), 0xFF18FFFF.toInt(), 0xFF82B1FF.toInt(), 0xFFB2EBF2.toInt())),
        ColorPalette("persian", AppLang.t("پارسی", "Persian"), intArrayOf(0xFF14B8A6.toInt(), 0xFF2563EB.toInt(), 0xFFFACC15.toInt(), 0xFFDC2626.toInt())),
        ColorPalette("oceanDeep", AppLang.t("اعماق دریا", "Deep sea"), intArrayOf(0xFF00E5FF.toInt(), 0xFF00B0FF.toInt(), 0xFF00838F.toInt(), 0xFF004D40.toInt())),
        ColorPalette("cosmic", AppLang.t("کیهانی", "Cosmic"), intArrayOf(0xFF7C4DFF.toInt(), 0xFF00E5FF.toInt(), 0xFFF06292.toInt(), 0xFFFFD54F.toInt())),
        ColorPalette("magic", AppLang.t("جادویی", "Magical"), intArrayOf(0xFFB388FF.toInt(), 0xFFF8BBD0.toInt(), 0xFF9D4EDD.toInt(), 0xFFE040FB.toInt())),
        ColorPalette("nature", AppLang.t("طبیعت", "Nature"), intArrayOf(0xFF66BB6A.toInt(), 0xFF9CCC65.toInt(), 0xFFFFD54F.toInt(), 0xFFFF7043.toInt()))
    )

    fun palette(id: String): ColorPalette = palettes.firstOrNull { it.id == id } ?: palettes.first()

    val swatches: IntArray = intArrayOf(
        0xFFFFFFFF.toInt(), 0xFFE0E0E0.toInt(), 0xFF9E9E9E.toInt(), 0xFF424242.toInt(), 0xFF000000.toInt(), 0xFF795548.toInt(),
        0xFFFF1744.toInt(), 0xFFFF5252.toInt(), 0xFFFF6D00.toInt(), 0xFFFFAB00.toInt(), 0xFFFFEA00.toInt(), 0xFFC6FF00.toInt(),
        0xFF76FF03.toInt(), 0xFF00E676.toInt(), 0xFF1DE9B6.toInt(), 0xFF00E5FF.toInt(), 0xFF00B0FF.toInt(), 0xFF2979FF.toInt(),
        0xFF3D5AFE.toInt(), 0xFF651FFF.toInt(), 0xFFD500F9.toInt(), 0xFFF50057.toInt(), 0xFFFF80AB.toInt(), 0xFFB388FF.toInt(),
        0xFF8D6E63.toInt(), 0xFF2E7D32.toInt(), 0xFF006064.toInt(), 0xFF1A237E.toInt(), 0xFF880E4F.toInt(), 0xFFBF360C.toInt()
    )

    private const val RAINBOW_PERIOD = 480f
    private const val PALETTE_SEGMENT = 170f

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
        "stitch" to PenColorStyle.ofPalette("persian"),
        "drip" to PenColorStyle.ofPalette("berry"),
        "moon" to PenColorStyle.ofPalette("gold"),
        "spring" to PenColorStyle.ofPalette("ocean"),
        "lace" to PenColorStyle.ofPalette("pastel"),
        "sketch_blue" to PenColorStyle.ofPalette("ocean"),
        "zigzag" to PenColorStyle.ofPalette("persian"),
        "splatter" to PenColorStyle.ofPalette("candy"),
        "washi" to PenColorStyle.ofPalette("pastel"),
        "khatam" to PenColorStyle.ofPalette("persian"),
        "eslimi" to PenColorStyle.ofPalette("ocean"),
        "anim_rainbow" to PenColorStyle.rainbow(),
        "anim_aurora_flow" to PenColorStyle.ofPalette("aurora"),

        // ---------- ★ ۵۰ قلم متحرک تازه ----------
        // کیهانی
        "anim_galaxy_spiral" to PenColorStyle.ofPalette("cosmic"),
        "anim_star_cluster" to PenColorStyle.ofPalette("gold"),
        "anim_supernova" to PenColorStyle.ofPalette("fire"),
        "anim_nebula" to PenColorStyle.ofPalette("cosmic"),
        "anim_space_dust" to PenColorStyle.ofPalette("galaxy"),
        "anim_orbital_rings" to PenColorStyle.ofPalette("cosmic"),
        "anim_pulsar" to PenColorStyle.ofPalette("ice"),
        "anim_quasar" to PenColorStyle.ofPalette("gold"),
        "anim_asteroid_belt" to PenColorStyle.ofPalette("sunset"),
        "anim_eclipse" to PenColorStyle.ofPalette("gold"),
        // دریایی
        "anim_jellyfish" to PenColorStyle.ofPalette("pastel"),
        "anim_coral_reef" to PenColorStyle.ofPalette("sunset"),
        "anim_bioluminescence" to PenColorStyle.ofPalette("oceanDeep"),
        "anim_wave_crest" to PenColorStyle.ofPalette("ice"),
        "anim_sea_foam" to PenColorStyle.ofPalette("ice"),
        "anim_bubble_stream" to PenColorStyle.ofPalette("ocean"),
        "anim_water_spiral" to PenColorStyle.ofPalette("oceanDeep"),
        "anim_tide_pool" to PenColorStyle.ofPalette("ocean"),
        // گیاهی
        "anim_vine_growth" to PenColorStyle.ofPalette("forest"),
        "anim_bloom_burst" to PenColorStyle.ofPalette("spring"),
        "anim_pollen_drift" to PenColorStyle.ofPalette("gold"),
        "anim_moss_growth" to PenColorStyle.ofPalette("nature"),
        "anim_fern_curl" to PenColorStyle.ofPalette("forest"),
        "anim_bamboo_segments" to PenColorStyle.ofPalette("nature"),
        "anim_wheat_sway" to PenColorStyle.ofPalette("gold"),
        "anim_maple_leaves" to PenColorStyle.ofPalette("sunset"),
        // آتش و انرژی
        "anim_plasma_orb" to PenColorStyle.ofPalette("aurora"),
        "anim_lightning_chain" to PenColorStyle.ofPalette("ice"),
        "anim_lava_flow" to PenColorStyle.ofPalette("fire"),
        "anim_solar_wind" to PenColorStyle.ofPalette("gold"),
        "anim_energy_pulse" to PenColorStyle.ofPalette("aurora"),
        "anim_static_field" to PenColorStyle.ofPalette("ice"),
        "anim_ember_rise" to PenColorStyle.ofPalette("fire"),
        "anim_phoenix_feather" to PenColorStyle.ofPalette("fire"),
        // جادویی
        "anim_rune_glow" to PenColorStyle.ofPalette("magic"),
        "anim_fairy_dust" to PenColorStyle.ofPalette("pastel"),
        "anim_portal_swirl" to PenColorStyle.ofPalette("magic"),
        "anim_spell_circle" to PenColorStyle.ofPalette("magic"),
        "anim_enchant_ribbon" to PenColorStyle.ofPalette("pastel"),
        "anim_dragon_breath" to PenColorStyle.ofPalette("fire"),
        "anim_unicorn_sparkle" to PenColorStyle.ofPalette("spring"),
        "anim_mystic_smoke" to PenColorStyle.ofPalette("galaxy"),
        // هندسی
        "anim_rotating_cubes" to PenColorStyle.ofPalette("ice"),
        "anim_mobius_strip" to PenColorStyle.ofPalette("aurora"),
        "anim_fractal_echo" to PenColorStyle.ofPalette("galaxy"),
        "anim_lissajous" to PenColorStyle.ofPalette("berry"),
        "anim_spirograph" to PenColorStyle.ofPalette("neon"),
        "anim_pendulum" to PenColorStyle.ofPalette("gold"),
        "anim_vortex_tunnel" to PenColorStyle.ofPalette("galaxy"),
        "anim_kaleidoscope" to PenColorStyle.rainbow()
    )

    fun defaultFor(pen: DesignPen): PenColorStyle =
        defaults[pen.id] ?: PenColorStyle.solid(pen.preview)
}
