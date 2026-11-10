package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.BlurMaskFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/**
 * کاتالوگ قلم‌های طراحی آزاد (شبیه KidsDoodle و گسترده‌تر).
 * هر قلم فقط روی بوم نقاشی اثر می‌گذارد؛ حروف دبیره لایهٔ جدا هستند.
 */
data class DesignPen(
    val id: String,
    val title: String,
    val kind: PenKind,
    val preview: Int
)

enum class PenKind {
    MARKER, FINE, BOLD, PENCIL, SOFT_PENCIL, CRAYON, CHALK, CHARCOAL,
    FOUNTAIN, CALLIGRAPHY, BRUSH, WATERCOLOR, OIL, SPRAY, AIRBRUSH,
    HIGHLIGHTER, NEON, GLITTER, RAINBOW, DOTTED, DASHED, DOUBLE,
    HEART, STAR, FLOWER, LEAF, CIRCLE, SQUARE, FUR, SMOKE, FIRE,
    ICE, INKBLOT, PIXEL, MOSAIC, RIBBON, WAVE, LIGHTNING, SPARKLE, GLOW, ERASER,
    BEADS, NEON_DOTS, FAN_BRUSH, STRIPES, STAR_STAMP, TWINKLE, TUBE, SPARKLER, FLAT_BRUSH,
    RINGS, FIREWORK, BUBBLES, GLOSSY_HEART, SOFT_GLOW, FLAME, SNOW, CONFETTI, CHAIN, GALAXY,
    INK_WASH, GOLD_LEAF, DOT_MATRIX, PETAL, CLOUD, COMET, GEM, EMBOSS,
    STITCH, SKETCH, DRIP, MOON, REED, SPRING, LACE,
    LINE_BRUSH, PATTERN_BRUSH, TILE_TEXTURE, SKETCHY, SKETCHY_LINE, SKETCH_BRUSH,
    NEON_NECKLACE, SHAPE_BRUSH, EMBOSS_BRUSH,
    INK_BURST, PRISM_TRAIL, BUBBLE_FOAM, SAKURA_TRAIL, COMET_DUST,
    COLOR_BEAM,
    ZIGZAG, ROPE, WASHI_TAPE, HATCH, SPLATTER, KHATAM, ESLIMI,
    FIREFLY, RIPPLE, AURORA_FLOW, DANDELION, HEARTBEAT,

    // ---------- ★ ۵۰ قلم متحرک تازه ----------
    // کیهانی و فضایی
    GALAXY_SPIRAL, STAR_CLUSTER, SUPERNOVA, NEBULA, SPACE_DUST,
    ORBITAL_RINGS, PULSAR, QUASAR, ASTEROID_BELT, ECLIPSE,
    // دریایی و آب
    JELLYFISH, CORAL_REEF, BIOLUMINESCENCE, WAVE_CREST, SEA_FOAM,
    BUBBLE_STREAM, WATER_SPIRAL, TIDE_POOL,
    // گیاهی و طبیعی
    VINE_GROWTH, BLOOM_BURST, POLLEN_DRIFT, MOSS_GROWTH, FERN_CURL,
    BAMBOO_SEGMENTS, WHEAT_SWAY, MAPLE_LEAVES,
    // آتش و انرژی
    PLASMA_ORB, LIGHTNING_CHAIN, LAVA_FLOW, SOLAR_WIND, ENERGY_PULSE,
    STATIC_FIELD, EMBER_RISE, PHOENIX_FEATHER,
    // جادویی و اسطوره‌ای
    RUNE_GLOW, FAIRY_DUST, PORTAL_SWIRL, SPELL_CIRCLE, ENCHANTED_RIBBON,
    DRAGON_BREATH, UNICORN_SPARKLE, MYSTIC_SMOKE,
    // هندسی و انتزاعی
    ROTATING_CUBES, MOBIUS_STRIP, FRACTAL_ECHO, LISSAJOUS_CURVE, SPIROGRAPH,
    PENDULUM, VORTEX_TUNNEL, KALEIDOSCOPE,
    // قلم‌های جلوهٔ ویژه با نسخهٔ ثابت و متحرک
    REALISTIC_FIRE, ELECTRIC_ARC, ELECTRIC_SPARK, BLAST_BURST, FRACTURE,
    SHATTER_GLASS, PYRO_FOUNTAIN, VOLCANIC_ERUPTION, FIREWORK_TRAIL, PLASMA_JET,
    CRACKED_EARTH, SHOCKWAVE, ARC_FLASH, MAGMA_SPLASH, ROCKET_SPARK, CINDER_STORM,
    WATER_FOUNTAIN, SMOKE_PLUME, THUNDER_BOLT, IMPACT_CRATER,

    // ---------- قلم‌های تازه (FreeDesignPensNew) ----------
    DNA_HELIX, CONSTELLATION, SOUND_WAVE, LIQUID_METAL, CIRCUIT_TRACE,
    RIBBON_TWIST, MUSIC_NOTES, SCALE_SHIMMER,
    BARBED_WIRE, FILM_STRIP, CHECKER_RIBBON, CROSS_STITCH, BUNTING, TRAIN_TRACK,

    // ---------- ده قلم تازه (FreeDesignPensTen) ----------
    AURORA_VEIL, CRYSTAL_SHARDS, ORIGAMI_FOLD, LANTERN_STRING, MANDALA_STAMP,
    BUTTERFLY_TRAIL, TAZHIB_FILIGREE, HOLO_GRID, RAINDROP_GLASS, MOON_PHASES,

    // ---------- قلم‌های سه‌بعدی متحرک (FreeDesignPens3D) ----------
    P3D_TUBE, P3D_CHROME, P3D_RIBBON, P3D_SPRING, P3D_BEADS, P3D_CUBES,

    // ---------- ۴۰ قلم سه‌بعدی دیگر (FreeDesignPens3DMore) ----------
    P3D_GEN,

    // ---------- ۱۵ قلم حرفهٔ واقع‌نما (FreeDesignPensPro) ----------
    PRO_WET_INK, PRO_GOUACHE, PRO_PASTEL, PRO_METAL_FOIL, PRO_LIGHT_PAINT,
    PRO_WOOD_BURN, PRO_FROST_ETCH, PRO_SATIN_STITCH, PRO_GAS_NEON, PRO_SEQUIN,
    PRO_DEWDROP, PRO_LASER_ETCH, PRO_INK_BLEED, PRO_SAND_ART, PRO_FIBER_OPTIC,

    // ---------- ۱۴ قلم حرفه‌ای نسل اول (FreeDesignPensProLegacy) ----------
    PROL_WET_INK, PROL_GOUACHE, PROL_PASTEL, PROL_METAL_FOIL, PROL_LIGHT_PAINT,
    PROL_WOOD_BURN, PROL_FROST_ETCH, PROL_SATIN_STITCH, PROL_GAS_NEON, PROL_SEQUIN,
    PROL_DEWDROP, PROL_LASER_ETCH, PROL_INK_BLEED, PROL_SAND_ART,

    // ---------- ۱۰ قلم پیشرفتهٔ واقع‌نما، ثابت و متحرک (FreeDesignPensElite) ----------
    ELITE_IMPASTO, ELITE_STAINED_GLASS, ELITE_TORN_PAPER, ELITE_FEATHER_QUILL,
    ELITE_BULB_STRING, ELITE_MARBLE_VEIN, ELITE_KNIT_YARN, ELITE_BLUEPRINT,
    ELITE_WAX_DRIP, ELITE_GRAFFITI_DRIP
}

object FreeDesignPens {

    private val builtInPens: List<DesignPen> = listOf(
        DesignPen("eraser", "پاک‌کن", PenKind.ERASER, 0xFFB0BEC5.toInt()),
        DesignPen("marker", "ماژیک", PenKind.MARKER, 0xFF1C2536.toInt()),
        DesignPen("fine", "روان‌نویس", PenKind.FINE, 0xFF1565C0.toInt()),
        DesignPen("bold", "ماژیک پهن", PenKind.BOLD, 0xFF0D47A1.toInt()),
        DesignPen("beads", "مهره براق", PenKind.BEADS, 0xFFFF4081.toInt()),
        DesignPen("neon_dots", "نقطه نئونی", PenKind.NEON_DOTS, 0xFF39FF14.toInt()),
        DesignPen("fan", "قلم‌موی بادبزنی", PenKind.FAN_BRUSH, 0xFFFF5252.toInt()),
        DesignPen("star_stamp", "ستاره‌باران", PenKind.STAR_STAMP, 0xFFFF4DD2.toInt()),
        DesignPen("twinkle", "ستارهٔ درخشان", PenKind.TWINKLE, 0xFF82B1FF.toInt()),
        DesignPen("tube", "لولهٔ رنگین‌کمان", PenKind.TUBE, 0xFF00C853.toInt()),
        DesignPen("candy_tube", "بادکنکی", PenKind.TUBE, 0xFFFF6FB5.toInt()),
        DesignPen("sparkler", "جرقه", PenKind.SPARKLER, 0xFFFFE082.toInt()),
        DesignPen("color_beam", "پرتو رنگین", PenKind.COLOR_BEAM, 0xFFFF80AB.toInt()),
        DesignPen("beams", "پرتوها", PenKind.COLOR_BEAM, 0xFF80DEEA.toInt()),
        DesignPen("prism_trail", "رد منشوری", PenKind.PRISM_TRAIL, 0xFFB388FF.toInt()),
        DesignPen("comet_dust", "غبار دنباله‌دار", PenKind.COMET_DUST, 0xFFFFD180.toInt()),
        DesignPen("flat", "تکه‌رنگ", PenKind.FLAT_BRUSH, 0xFFFFA000.toInt()),
        DesignPen("rings", "حلقه‌ها", PenKind.RINGS, 0xFF00E5FF.toInt()),
        DesignPen("firework", "آتش‌بازی", PenKind.FIREWORK, 0xFFFFB74D.toInt()),
        DesignPen("bubbles", "حباب", PenKind.BUBBLES, 0xFF4FC3F7.toInt()),
        DesignPen("glossy_heart", "قلب براق", PenKind.GLOSSY_HEART, 0xFFE53935.toInt()),
        DesignPen("soft_glow", "نور نرم", PenKind.SOFT_GLOW, 0xFF69F0AE.toInt()),
        DesignPen("stripes", "رگه‌ها", PenKind.STRIPES, 0xFF7C4DFF.toInt()),
        DesignPen("flame", "شعله", PenKind.FLAME, 0xFFFF6D00.toInt()),
        DesignPen("snow", "برف", PenKind.SNOW, 0xFF80D8FF.toInt()),
        DesignPen("confetti", "کاغذ رنگی", PenKind.CONFETTI, 0xFFFFC107.toInt()),
        DesignPen("chain", "زنجیر", PenKind.CHAIN, 0xFFFFD54F.toInt()),
        DesignPen("galaxy", "کهکشان", PenKind.GALAXY, 0xFFB388FF.toInt()),
        DesignPen("pencil", "مداد", PenKind.PENCIL, 0xFF5D4037.toInt()),
        DesignPen("soft_pencil", "مداد نرم", PenKind.SOFT_PENCIL, 0xFF6D4C41.toInt()),
        DesignPen("crayon", "مدادشمعی", PenKind.CRAYON, 0xFFE53935.toInt()),
        DesignPen("chalk", "گچ", PenKind.CHALK, 0xFFECEFF1.toInt()),
        DesignPen("charcoal", "زغال", PenKind.CHARCOAL, 0xFF212121.toInt()),
        DesignPen("fountain", "خودنویس", PenKind.FOUNTAIN, 0xFF1A237E.toInt()),
        DesignPen("calligraphy", "خوشنویسی", PenKind.CALLIGRAPHY, 0xFF3E2723.toInt()),
        DesignPen("brush", "قلم‌مو", PenKind.BRUSH, 0xFF4E342E.toInt()),
        DesignPen("watercolor", "آبرنگ", PenKind.WATERCOLOR, 0xFF26A69A.toInt()),
        DesignPen("oil", "رنگ روغن", PenKind.OIL, 0xFF8D6E63.toInt()),
        DesignPen("spray", "اسپری", PenKind.SPRAY, 0xFF00838F.toInt()),
        DesignPen("airbrush", "ایربراش", PenKind.AIRBRUSH, 0xFF5C6BC0.toInt()),
        DesignPen("highlighter", "هایلایتر", PenKind.HIGHLIGHTER, 0xFFFFEB3B.toInt()),
        DesignPen("neon", "نئون", PenKind.NEON, 0xFF00E5FF.toInt()),
        DesignPen("glitter", "اکلیل", PenKind.GLITTER, 0xFFFFD54F.toInt()),
        DesignPen("rainbow", "رنگین‌کمان", PenKind.RAINBOW, 0xFFE91E63.toInt()),
        DesignPen("dotted", "نقطه‌چین", PenKind.DOTTED, 0xFF6A1B9A.toInt()),
        DesignPen("dashed", "خط‌چین", PenKind.DASHED, 0xFF37474F.toInt()),
        DesignPen("double", "دوخط", PenKind.DOUBLE, 0xFF0277BD.toInt()),
        DesignPen("heart", "قلب", PenKind.HEART, 0xFFD32F2F.toInt()),
        DesignPen("star", "ستاره", PenKind.STAR, 0xFFF9A825.toInt()),
        DesignPen("flower", "گل", PenKind.FLOWER, 0xFFEC407A.toInt()),
        DesignPen("leaf", "برگ", PenKind.LEAF, 0xFF2E7D32.toInt()),
        DesignPen("circle", "دایره", PenKind.CIRCLE, 0xFF0288D1.toInt()),
        DesignPen("square", "مربع", PenKind.SQUARE, 0xFF455A64.toInt()),
        DesignPen("fur", "مویی", PenKind.FUR, 0xFF6D4C41.toInt()),
        DesignPen("smoke", "دود", PenKind.SMOKE, 0xFF90A4AE.toInt()),
        DesignPen("fire", "آتش", PenKind.FIRE, 0xFFFF6D00.toInt()),
        DesignPen("ice", "یخ", PenKind.ICE, 0xFF4FC3F7.toInt()),
        DesignPen("inkblot", "جوهر", PenKind.INKBLOT, 0xFF311B92.toInt()),
        DesignPen("pixel", "پیکسل", PenKind.PIXEL, 0xFF00C853.toInt()),
        DesignPen("mosaic", "موزاییک", PenKind.MOSAIC, 0xFF00897B.toInt()),
        DesignPen("ribbon", "روبان", PenKind.RIBBON, 0xFFC2185B.toInt()),
        DesignPen("wave", "موج", PenKind.WAVE, 0xFF0277BD.toInt()),
        DesignPen("lightning", "رعد", PenKind.LIGHTNING, 0xFFFFD600.toInt()),
        DesignPen("sparkle", "درخشش", PenKind.SPARKLE, 0xFFFFF59D.toInt()),
        DesignPen("glow", "هاله‌نور", PenKind.GLOW, 0xFF82B1FF.toInt()),
        DesignPen("ink_wash", "مرکب شسته", PenKind.INK_WASH, 0xFF263238.toInt()),
        DesignPen("gold_leaf", "ورق طلا", PenKind.GOLD_LEAF, 0xFFFFC107.toInt()),
        DesignPen("dot_matrix", "نقطه‌نگار", PenKind.DOT_MATRIX, 0xFF00BCD4.toInt()),
        DesignPen("petal", "گلبرگ", PenKind.PETAL, 0xFFE91E63.toInt()),
        DesignPen("cloud", "ابر", PenKind.CLOUD, 0xFFB0BEC5.toInt()),
        DesignPen("comet", "دنباله‌دار", PenKind.COMET, 0xFF80D8FF.toInt()),
        DesignPen("gem", "جواهر", PenKind.GEM, 0xFF7C4DFF.toInt()),
        DesignPen("emboss", "برجسته", PenKind.EMBOSS, 0xFF795548.toInt()),
        DesignPen("ink_blue", "جوهر آبی", PenKind.INKBLOT, 0xFF1E88E5.toInt()),
        DesignPen("ink_crimson", "جوهر سرخ", PenKind.INKBLOT, 0xFFC62828.toInt()),
        DesignPen("ink_turquoise", "جوهر فیروزه", PenKind.INK_WASH, 0xFF00A7A0.toInt()),
        DesignPen("gold_glitter", "طلای اکلیلی", PenKind.GLITTER, 0xFFFFC107.toInt()),
        DesignPen("silver_glitter", "نقره‌ای اکلیلی", PenKind.GLITTER, 0xFFE0E0E0.toInt()),
        DesignPen("rose_glow", "درخشش رز", PenKind.GLOW, 0xFFFF80AB.toInt()),
        DesignPen("blue_glow", "درخشش آبی", PenKind.GLOW, 0xFF40C4FF.toInt()),
        DesignPen("violet_neon", "نئون بنفش", PenKind.NEON, 0xFFE040FB.toInt()),
        DesignPen("lime_neon", "نئون لیمویی", PenKind.NEON, 0xFFB2FF59.toInt()),
        DesignPen("gold_ribbon", "روبان طلایی", PenKind.RIBBON, 0xFFFFB300.toInt()),
        DesignPen("violet_ribbon", "روبان بنفش", PenKind.RIBBON, 0xFF8E24AA.toInt()),
        DesignPen("coral_wave", "موج مرجانی", PenKind.WAVE, 0xFFFF7043.toInt()),
        DesignPen("mint_wave", "موج نعنایی", PenKind.WAVE, 0xFF64FFDA.toInt()),
        DesignPen("diamond_gem", "الماس", PenKind.GEM, 0xFF90CAF9.toInt()),
        DesignPen("ruby_gem", "یاقوت", PenKind.GEM, 0xFFE53935.toInt()),
        DesignPen("ice_frost", "یخ بلوری", PenKind.ICE, 0xFFB3E5FC.toInt()),
        DesignPen("ember_fire", "اخگر", PenKind.FIRE, 0xFFFF3D00.toInt()),
        DesignPen("cloud_soft", "ابر نرم", PenKind.CLOUD, 0xFFCFD8DC.toInt()),
        DesignPen("comet_gold", "دنباله‌دار طلایی", PenKind.COMET, 0xFFFFD54F.toInt()),
        DesignPen("petal_lavender", "گلبرگ یاسی", PenKind.PETAL, 0xFFCE93D8.toInt()),
        DesignPen("leaf_sage", "برگ مریم‌گلی", PenKind.LEAF, 0xFF9CCC65.toInt()),
        DesignPen("star_white", "ستاره سفید", PenKind.STAR, 0xFFFFFDE7.toInt()),
        DesignPen("sparkle_gold", "درخشش طلایی", PenKind.SPARKLE, 0xFFFFE082.toInt()),
        // قلم‌های تازه
        DesignPen("reed", "قلم نی", PenKind.REED, 0xFF212121.toInt()),
        DesignPen("reed_ink", "قلم نی لاجورد", PenKind.REED, 0xFF1A237E.toInt()),
        DesignPen("reed_gold", "قلم نی طلایی", PenKind.REED, 0xFFC99700.toInt()),
        DesignPen("stitch", "بخیه", PenKind.STITCH, 0xFFE53935.toInt()),
        DesignPen("stitch_gold", "بخیه طلایی", PenKind.STITCH, 0xFFFFC107.toInt()),
        DesignPen("sketch", "طرح‌زنی", PenKind.SKETCH, 0xFF37474F.toInt()),
        DesignPen("zigzag", "زیگزاگ", PenKind.ZIGZAG, 0xFF00897B.toInt()),
        DesignPen("zigzag_coral", "زیگزاگ مرجانی", PenKind.ZIGZAG, 0xFFFF7043.toInt()),
        DesignPen("rope", "طناب", PenKind.ROPE, 0xFFA1887F.toInt()),
        DesignPen("rope_navy", "طناب سرمه‌ای", PenKind.ROPE, 0xFF283593.toInt()),
        DesignPen("washi", "چسب کاغذی", PenKind.WASHI_TAPE, 0xFFF48FB1.toInt()),
        DesignPen("washi_mint", "چسب نعنایی", PenKind.WASHI_TAPE, 0xFF4DB6AC.toInt()),
        DesignPen("hatch", "هاشور", PenKind.HATCH, 0xFF455A64.toInt()),
        DesignPen("hatch_red", "هاشور قرمز", PenKind.HATCH, 0xFFC62828.toInt()),
        DesignPen("splatter", "پاشش رنگ", PenKind.SPLATTER, 0xFFE91E63.toInt()),
        DesignPen("splatter_ink", "پاشش جوهر", PenKind.SPLATTER, 0xFF1A237E.toInt()),
        DesignPen("khatam", "خاتم", PenKind.KHATAM, 0xFF00796B.toInt()),
        DesignPen("khatam_gold", "خاتم زرین", PenKind.KHATAM, 0xFFC99700.toInt()),
        DesignPen("eslimi", "اسلیمی", PenKind.ESLIMI, 0xFF1565C0.toInt()),
        DesignPen("eslimi_gold", "اسلیمی طلایی", PenKind.ESLIMI, 0xFFB8860B.toInt()),
        // قلم‌های متحرک قبلی
        DesignPen("anim_fire", "متحرک: آتش", PenKind.FLAME, 0xFFFF5722.toInt()),
        DesignPen("anim_magic", "متحرک: جادویی", PenKind.PRISM_TRAIL, 0xFFE040FB.toInt()),
        DesignPen("anim_smoke", "متحرک: دود", PenKind.SMOKE, 0xFF80CBC4.toInt()),
        DesignPen("anim_galaxy", "متحرک: کهکشانی", PenKind.GALAXY, 0xFF9C27B0.toInt()),
        DesignPen("anim_ice", "متحرک: یخی", PenKind.ICE, 0xFF80D8FF.toInt()),
        DesignPen("anim_water", "متحرک: آبی", PenKind.WAVE, 0xFF039BE5.toInt()),
        DesignPen("anim_shadow", "متحرک: سایه", PenKind.SOFT_GLOW, 0xFF616161.toInt()),
        DesignPen("anim_acid", "متحرک: اسیدی", PenKind.INK_BURST, 0xFF76FF03.toInt()),
        DesignPen("anim_metal", "متحرک: فلزی", PenKind.GEM, 0xFFB0BEC5.toInt()),
        DesignPen("anim_sparks", "متحرک: جرقه", PenKind.SPARKLER, 0xFFFF9800.toInt()),
        DesignPen("anim_rainbow", "متحرک: رنگین‌کمانی", PenKind.RAINBOW, 0xFFFF4081.toInt()),
        DesignPen("anim_snowflake", "متحرک: دانه‌برف", PenKind.SNOW, 0xFF81D4FA.toInt()),
        DesignPen("anim_bubbles", "متحرک: حباب", PenKind.BUBBLES, 0xFF4FC3F7.toInt()),
        DesignPen("anim_clouds", "متحرک: ابرها", PenKind.CLOUD, 0xFFECEFF1.toInt()),
        DesignPen("anim_soft_snow", "متحرک: برف نرم", PenKind.SNOW, 0xFFFFFFFF.toInt()),
        DesignPen("anim_rain", "متحرک: باران", PenKind.DOT_MATRIX, 0xFF4FC3F7.toInt()),
        DesignPen("anim_gold_dust", "متحرک: گرد طلایی", PenKind.GLITTER, 0xFFFFC107.toInt()),
        DesignPen("anim_starfall", "متحرک: ستاره‌باران", PenKind.STAR_STAMP, 0xFFFFE082.toInt()),
        DesignPen("anim_star_dust", "متحرک: غبار ستاره", PenKind.STAR, 0xFFFFF176.toInt()),
        DesignPen("anim_twinkle", "متحرک: سوسو", PenKind.TWINKLE, 0xFFFFF59D.toInt()),
        DesignPen("anim_sparkles", "متحرک: درخشش", PenKind.SPARKLE, 0xFFFFE082.toInt()),
        DesignPen("anim_glitter_rain", "متحرک: باران اکلیل", PenKind.GLITTER, 0xFFE1BEE7.toInt()),
        DesignPen("anim_fireworks", "متحرک: آتش‌بازی", PenKind.FIREWORK, 0xFFFFAB40.toInt()),
        DesignPen("anim_confetti", "متحرک: کاغذ‌رنگی", PenKind.CONFETTI, 0xFFFFD54F.toInt()),
        DesignPen("anim_hearts", "متحرک: قلب‌ها", PenKind.GLOSSY_HEART, 0xFFFF4081.toInt()),
        DesignPen("anim_blossom", "متحرک: شکوفه", PenKind.FLOWER, 0xFFF48FB1.toInt()),
        DesignPen("anim_petals", "متحرک: گلبرگ", PenKind.PETAL, 0xFFCE93D8.toInt()),
        DesignPen("anim_sakura", "متحرک: ساکورا", PenKind.SAKURA_TRAIL, 0xFFF8BBD0.toInt()),
        DesignPen("anim_flower_rain", "متحرک: باران گل", PenKind.PETAL, 0xFFFF80AB.toInt()),
        DesignPen("anim_comet", "متحرک: دنباله‌دار", PenKind.COMET, 0xFFFFD180.toInt()),
        DesignPen("anim_magic_dust", "متحرک: غبار جادو", PenKind.COMET_DUST, 0xFFB388FF.toInt()),
        DesignPen("anim_leaves", "متحرک: برگ‌ها", PenKind.LEAF, 0xFF66BB6A.toInt()),
        DesignPen("anim_moonlight", "متحرک: مهتاب", PenKind.MOON, 0xFFE1F5FE.toInt()),
        DesignPen("anim_rings", "متحرک: حلقه‌ها", PenKind.RINGS, 0xFF00E5FF.toInt()),
        DesignPen("anim_neon_sign", "متحرک: نئون تبلیغاتی", PenKind.NEON, 0xFFFF10F0.toInt()),
        DesignPen("anim_plasma", "متحرک: پلاسما", PenKind.COLOR_BEAM, 0xFF00F0FF.toInt()),
        DesignPen("anim_plasma_ball", "متحرک: توپ پلاسما", PenKind.NEON, 0xFF9D4EDD.toInt()),
        DesignPen("anim_nebula", "متحرک: سحابی", PenKind.GALAXY, 0xFF7F00FF.toInt()),
        DesignPen("anim_black_hole", "متحرک: سیاه‌چاله", PenKind.INK_BURST, 0xFF1A0033.toInt()),
        DesignPen("anim_wormhole", "متحرک: کرم‌چاله", PenKind.SPRING, 0xFF651FFF.toInt()),
        DesignPen("anim_meteor", "متحرک: شهاب‌سنگ", PenKind.COMET, 0xFFFF6F00.toInt()),
        DesignPen("anim_solar_flare", "متحرک: شعلهٔ خورشیدی", PenKind.COLOR_BEAM, 0xFFFFB300.toInt()),
        DesignPen("anim_aurora_borealis", "متحرک: شفق شمالی", PenKind.PRISM_TRAIL, 0xFF00FFA3.toInt()),
        DesignPen("anim_thunder", "متحرک: رعد و برق", PenKind.LIGHTNING, 0xFF00B0FF.toInt()),
        DesignPen("anim_volcano", "متحرک: آتش‌فشان", PenKind.FLAME, 0xFFFF1744.toInt()),
        DesignPen("anim_matrix", "متحرک: ماتریکس", PenKind.DOT_MATRIX, 0xFF00FF41.toInt()),
        DesignPen("anim_holographic", "متحرک: هولوگرافیک", PenKind.PRISM_TRAIL, 0xFF00F0FF.toInt()),
        DesignPen("anim_cyberpunk", "متحرک: سایبرپانک", PenKind.NEON, 0xFFFF00AA.toInt()),
        DesignPen("anim_glitch", "متحرک: گلیچ", PenKind.DOT_MATRIX, 0xFFFF0055.toInt()),
        DesignPen("anim_nuclear", "متحرک: هسته‌ای", PenKind.SOFT_GLOW, 0xFF76FF03.toInt()),
        DesignPen("anim_firefly", "متحرک: کرم شب‌تاب", PenKind.FIREFLY, 0xFFCDDC39.toInt()),
        DesignPen("anim_ripple", "متحرک: حلقهٔ آب", PenKind.RIPPLE, 0xFF4DD0E1.toInt()),
        DesignPen("anim_aurora_flow", "متحرک: شفق روان", PenKind.AURORA_FLOW, 0xFF00E5A0.toInt()),
        DesignPen("anim_dandelion", "متحرک: قاصدک", PenKind.DANDELION, 0xFFFFFFFF.toInt()),
        DesignPen("anim_heartbeat", "متحرک: ضربان قلب", PenKind.HEARTBEAT, 0xFFFF1744.toInt()),
        DesignPen("anim_khatam", "متحرک: خاتم چرخان", PenKind.KHATAM, 0xFFFFC107.toInt()),
        DesignPen("anim_eslimi", "متحرک: اسلیمی نفس‌کش", PenKind.ESLIMI, 0xFFFFD54F.toInt()),
        DesignPen("anim_splatter", "متحرک: پاشش جوهر", PenKind.SPLATTER, 0xFF7C4DFF.toInt()),
        DesignPen("anim_zigzag", "متحرک: زیگزاگ برقی", PenKind.ZIGZAG, 0xFFFFEA00.toInt()),
        DesignPen("anim_rope", "متحرک: طناب چرخان", PenKind.ROPE, 0xFFFF8A65.toInt()),
        DesignPen("sketch_blue", "طرح‌زنی آبی", PenKind.SKETCH, 0xFF1E88E5.toInt()),
        DesignPen("drip", "چکه رنگ", PenKind.DRIP, 0xFFD81B60.toInt()),
        DesignPen("drip_teal", "چکه فیروزه‌ای", PenKind.DRIP, 0xFF00897B.toInt()),
        DesignPen("moon", "هلال ماه", PenKind.MOON, 0xFFFFD54F.toInt()),
        DesignPen("moon_silver", "هلال نقره‌ای", PenKind.MOON, 0xFFCFD8DC.toInt()),
        DesignPen("spring", "فنر", PenKind.SPRING, 0xFF00ACC1.toInt()),
        DesignPen("spring_silver", "فنر نقره‌ای", PenKind.SPRING, 0xFFB0BEC5.toInt()),
        DesignPen("lace", "گیپور", PenKind.LACE, 0xFFF48FB1.toInt()),
        DesignPen("lace_ivory", "گیپور عاجی", PenKind.LACE, 0xFFFFF8E1.toInt()),
        DesignPen("kids_line_brush", "قلم خطی KidsDoodle", PenKind.LINE_BRUSH, 0xFF263238.toInt()),
        DesignPen("kids_pattern_brush", "قلم الگویی KidsDoodle", PenKind.PATTERN_BRUSH, 0xFF42A5F5.toInt()),
        DesignPen("kids_tile_texture", "بافت کاشی KidsDoodle", PenKind.TILE_TEXTURE, 0xFF26A69A.toInt()),
        DesignPen("kids_sketchy", "اسکیچی KidsDoodle", PenKind.SKETCHY, 0xFF37474F.toInt()),
        DesignPen("kids_sketchy_line", "خط اسکیچی KidsDoodle", PenKind.SKETCHY_LINE, 0xFF546E7A.toInt()),
        DesignPen("kids_sketch", "طرح‌زنی KidsDoodle", PenKind.SKETCH_BRUSH, 0xFF5D4037.toInt()),
        DesignPen("kids_neon_necklace", "گردنبند نئون KidsDoodle", PenKind.NEON_NECKLACE, 0xFFE040FB.toInt()),
        DesignPen("kids_shape", "شکل‌زن KidsDoodle", PenKind.SHAPE_BRUSH, 0xFFFF7043.toInt()),
        DesignPen("kids_emboss", "برجسته KidsDoodle", PenKind.EMBOSS_BRUSH, 0xFF795548.toInt()),
        DesignPen("ink_burst", "انفجار جوهر", PenKind.INK_BURST, 0xFF5E35B1.toInt()),
        DesignPen("prism_trail_new", "رد منشوری تازه", PenKind.PRISM_TRAIL, 0xFF00BCD4.toInt()),
        DesignPen("bubble_foam", "کف حبابی", PenKind.BUBBLE_FOAM, 0xFF29B6F6.toInt()),
        DesignPen("sakura_trail_new", "رد شکوفه تازه", PenKind.SAKURA_TRAIL, 0xFFEC407A.toInt()),
        DesignPen("comet_dust_new", "غبار دنباله‌دار تازه", PenKind.COMET_DUST, 0xFF7E57C2.toInt()),

        // ============================================================
        // ★★★ ۵۰ قلم متحرک تازه — نسل جدید حرکت پیوسته زمان‌محور ★★★
        // ============================================================

        // ---------- کیهانی و فضایی (۱۰) ----------
        DesignPen("anim_galaxy_spiral", "متحرک: کهکشان مارپیچی", PenKind.GALAXY_SPIRAL, 0xFFB388FF.toInt()),
        DesignPen("anim_star_cluster", "متحرک: خوشهٔ ستاره", PenKind.STAR_CLUSTER, 0xFFFFF59D.toInt()),
        DesignPen("anim_supernova", "متحرک: ابرنواختر", PenKind.SUPERNOVA, 0xFFFF6E40.toInt()),
        DesignPen("anim_nebula", "متحرک: سحابی رنگی", PenKind.NEBULA, 0xFF7C4DFF.toInt()),
        DesignPen("anim_space_dust", "متحرک: غبار کیهانی", PenKind.SPACE_DUST, 0xFF80D8FF.toInt()),
        DesignPen("anim_orbital_rings", "متحرک: حلقه‌های مداری", PenKind.ORBITAL_RINGS, 0xFF00E5FF.toInt()),
        DesignPen("anim_pulsar", "متحرک: تپ‌اختر", PenKind.PULSAR, 0xFF00E5FF.toInt()),
        DesignPen("anim_quasar", "متحرک: اختروش", PenKind.QUASAR, 0xFFFFD54F.toInt()),
        DesignPen("anim_asteroid_belt", "متحرک: کمربند سیارک", PenKind.ASTEROID_BELT, 0xFFA1887F.toInt()),
        DesignPen("anim_eclipse", "متحرک: خورشیدگرفتگی", PenKind.ECLIPSE, 0xFFFFB300.toInt()),

        // ---------- دریایی و آب (۸) ----------
        DesignPen("anim_jellyfish", "متحرک: عروس دریایی", PenKind.JELLYFISH, 0xFFCE93D8.toInt()),
        DesignPen("anim_coral_reef", "متحرک: مرجان", PenKind.CORAL_REEF, 0xFFFF7043.toInt()),
        DesignPen("anim_bioluminescence", "متحرک: زیست‌تابی", PenKind.BIOLUMINESCENCE, 0xFF00E5FF.toInt()),
        DesignPen("anim_wave_crest", "متحرک: تاج موج", PenKind.WAVE_CREST, 0xFF4FC3F7.toInt()),
        DesignPen("anim_sea_foam", "متحرک: کف دریا", PenKind.SEA_FOAM, 0xFFE1F5FE.toInt()),
        DesignPen("anim_bubble_stream", "متحرک: جریان حباب", PenKind.BUBBLE_STREAM, 0xFF81D4FA.toInt()),
        DesignPen("anim_water_spiral", "متحرک: مارپیچ آب", PenKind.WATER_SPIRAL, 0xFF0097A7.toInt()),
        DesignPen("anim_tide_pool", "متحرک: حوض جزرومد", PenKind.TIDE_POOL, 0xFF26C6DA.toInt()),

        // ---------- گیاهی و طبیعی (۸) ----------
        DesignPen("anim_vine_growth", "متحرک: پیچک رویا", PenKind.VINE_GROWTH, 0xFF66BB6A.toInt()),
        DesignPen("anim_bloom_burst", "متحرک: شکوفهٔ انفجاری", PenKind.BLOOM_BURST, 0xFFF06292.toInt()),
        DesignPen("anim_pollen_drift", "متحرک: گرده‌افشانی", PenKind.POLLEN_DRIFT, 0xFFFFE082.toInt()),
        DesignPen("anim_moss_growth", "متحرک: خزهٔ سبز", PenKind.MOSS_GROWTH, 0xFF7CB342.toInt()),
        DesignPen("anim_fern_curl", "متحرک: سرخس پیچان", PenKind.FERN_CURL, 0xFF2E7D32.toInt()),
        DesignPen("anim_bamboo_segments", "متحرک: بامبو", PenKind.BAMBOO_SEGMENTS, 0xFF9CCC65.toInt()),
        DesignPen("anim_wheat_sway", "متحرک: گندم‌زار", PenKind.WHEAT_SWAY, 0xFFFFD54F.toInt()),
        DesignPen("anim_maple_leaves", "متحرک: برگ افرا", PenKind.MAPLE_LEAVES, 0xFFFF7043.toInt()),

        // ---------- آتش و انرژی (۸) ----------
        DesignPen("anim_plasma_orb", "متحرک: گوی پلاسما", PenKind.PLASMA_ORB, 0xFF00F0FF.toInt()),
        DesignPen("anim_lightning_chain", "متحرک: زنجیرهٔ رعد", PenKind.LIGHTNING_CHAIN, 0xFF00B0FF.toInt()),
        DesignPen("anim_lava_flow", "متحرک: رود گدازه", PenKind.LAVA_FLOW, 0xFFFF3D00.toInt()),
        DesignPen("anim_solar_wind", "متحرک: باد خورشیدی", PenKind.SOLAR_WIND, 0xFFFFC107.toInt()),
        DesignPen("anim_energy_pulse", "متحرک: پالس انرژی", PenKind.ENERGY_PULSE, 0xFF00FFA3.toInt()),
        DesignPen("anim_static_field", "متحرک: میدان الکتریکی", PenKind.STATIC_FIELD, 0xFF80D8FF.toInt()),
        DesignPen("anim_ember_rise", "متحرک: خیزش اخگر", PenKind.EMBER_RISE, 0xFFFF6D00.toInt()),
        DesignPen("anim_phoenix_feather", "متحرک: پر ققنوس", PenKind.PHOENIX_FEATHER, 0xFFFF1744.toInt()),

        // ---------- جادویی و اسطوره‌ای (۸) ----------
        DesignPen("anim_rune_glow", "متحرک: رون درخشان", PenKind.RUNE_GLOW, 0xFFB388FF.toInt()),
        DesignPen("anim_fairy_dust", "متحرک: غبار پری", PenKind.FAIRY_DUST, 0xFFF8BBD0.toInt()),
        DesignPen("anim_portal_swirl", "متحرک: گرداب دروازه", PenKind.PORTAL_SWIRL, 0xFF9D4EDD.toInt()),
        DesignPen("anim_spell_circle", "متحرک: دایرهٔ جادو", PenKind.SPELL_CIRCLE, 0xFFE040FB.toInt()),
        DesignPen("anim_enchant_ribbon", "متحرک: روبان جادویی", PenKind.ENCHANTED_RIBBON, 0xFFCE93D8.toInt()),
        DesignPen("anim_dragon_breath", "متحرک: نفس اژدها", PenKind.DRAGON_BREATH, 0xFFFF3D00.toInt()),
        DesignPen("anim_unicorn_sparkle", "متحرک: درخشش تک‌شاخ", PenKind.UNICORN_SPARKLE, 0xFFFF80AB.toInt()),
        DesignPen("anim_mystic_smoke", "متحرک: دود اسرارآمیز", PenKind.MYSTIC_SMOKE, 0xFF9575CD.toInt()),

        // ---------- هندسی و انتزاعی (۸) ----------
        DesignPen("anim_rotating_cubes", "متحرک: مکعب‌های چرخان", PenKind.ROTATING_CUBES, 0xFF80CBC4.toInt()),
        DesignPen("anim_mobius_strip", "متحرک: نوار موبیوس", PenKind.MOBIUS_STRIP, 0xFF64FFDA.toInt()),
        DesignPen("anim_fractal_echo", "متحرک: پژواک فراکتال", PenKind.FRACTAL_ECHO, 0xFF7C4DFF.toInt()),
        DesignPen("anim_lissajous", "متحرک: لیساسیو", PenKind.LISSAJOUS_CURVE, 0xFFFF4081.toInt()),
        DesignPen("anim_spirograph", "متحرک: اسپیروگراف", PenKind.SPIROGRAPH, 0xFF00E5FF.toInt()),
        DesignPen("anim_pendulum", "متحرک: آونگ", PenKind.PENDULUM, 0xFFFFB74D.toInt()),
        DesignPen("anim_vortex_tunnel", "متحرک: تونل گردابی", PenKind.VORTEX_TUNNEL, 0xFF7E57C2.toInt()),
        DesignPen("anim_kaleidoscope", "متحرک: کالیدوسکوپ", PenKind.KALEIDOSCOPE, 0xFFFF80AB.toInt()),
        // جلوه‌های ویژهٔ تازه؛ هر جلوه نسخهٔ ثابت و متحرک دارد
        DesignPen("realistic_fire", "آتش طبیعی", PenKind.REALISTIC_FIRE, 0xFFFF5722.toInt()),
        DesignPen("anim_realistic_fire", "متحرک: آتش طبیعی", PenKind.REALISTIC_FIRE, 0xFFFF5722.toInt()),
        DesignPen("electric_arc", "قوس الکتریکی", PenKind.ELECTRIC_ARC, 0xFF64E8FF.toInt()),
        DesignPen("anim_electric_arc", "متحرک: قوس الکتریکی", PenKind.ELECTRIC_ARC, 0xFF64E8FF.toInt()),
        DesignPen("electric_spark", "جرقهٔ الکتریکی", PenKind.ELECTRIC_SPARK, 0xFFFFE66D.toInt()),
        DesignPen("anim_electric_spark", "متحرک: جرقهٔ الکتریکی", PenKind.ELECTRIC_SPARK, 0xFFFFE66D.toInt()),
        DesignPen("blast_burst", "انفجار", PenKind.BLAST_BURST, 0xFFFF7A24.toInt()),
        DesignPen("anim_blast_burst", "متحرک: انفجار", PenKind.BLAST_BURST, 0xFFFF7A24.toInt()),
        DesignPen("fracture", "ترک برداشتن", PenKind.FRACTURE, 0xFFB9D7E8.toInt()),
        DesignPen("anim_fracture", "متحرک: ترک برداشتن", PenKind.FRACTURE, 0xFFB9D7E8.toInt()),
        DesignPen("shatter_glass", "شکستن شیشه", PenKind.SHATTER_GLASS, 0xFFB8F1FF.toInt()),
        DesignPen("anim_shatter_glass", "متحرک: شکستن شیشه", PenKind.SHATTER_GLASS, 0xFFB8F1FF.toInt()),
        DesignPen("pyro_fountain", "فوارهٔ آتش و جرقه", PenKind.PYRO_FOUNTAIN, 0xFFFFB347.toInt()),
        DesignPen("anim_pyro_fountain", "متحرک: فوارهٔ آتش و جرقه", PenKind.PYRO_FOUNTAIN, 0xFFFFB347.toInt()),
        DesignPen("volcanic_eruption", "فوران آتشفشانی", PenKind.VOLCANIC_ERUPTION, 0xFFFF3D00.toInt()),
        DesignPen("anim_volcanic_eruption", "متحرک: فوران آتشفشانی", PenKind.VOLCANIC_ERUPTION, 0xFFFF3D00.toInt()),
        DesignPen("firework_trail", "رد فشفشه", PenKind.FIREWORK_TRAIL, 0xFFFFD54F.toInt()),
        DesignPen("anim_firework_trail", "متحرک: رد فشفشه", PenKind.FIREWORK_TRAIL, 0xFFFFD54F.toInt()),
        DesignPen("plasma_jet", "فوران پلاسما", PenKind.PLASMA_JET, 0xFF55DFFF.toInt()),
        DesignPen("anim_plasma_jet", "متحرک: فوران پلاسما", PenKind.PLASMA_JET, 0xFF55DFFF.toInt()),
        DesignPen("cracked_earth", "ترک زمین", PenKind.CRACKED_EARTH, 0xFFFF9A55.toInt()),
        DesignPen("anim_cracked_earth", "متحرک: ترک زمین", PenKind.CRACKED_EARTH, 0xFFFF9A55.toInt()),
        DesignPen("shockwave", "موج ضربه", PenKind.SHOCKWAVE, 0xFF80DEFF.toInt()),
        DesignPen("anim_shockwave", "متحرک: موج ضربه", PenKind.SHOCKWAVE, 0xFF80DEFF.toInt()),
        DesignPen("arc_flash", "درخشش قوس برق", PenKind.ARC_FLASH, 0xFFB8F7FF.toInt()),
        DesignPen("anim_arc_flash", "متحرک: درخشش قوس برق", PenKind.ARC_FLASH, 0xFFB8F7FF.toInt()),
        DesignPen("magma_splash", "پاشش مواد مذاب", PenKind.MAGMA_SPLASH, 0xFFFF3D00.toInt()),
        DesignPen("anim_magma_splash", "متحرک: پاشش مواد مذاب", PenKind.MAGMA_SPLASH, 0xFFFF3D00.toInt()),
        DesignPen("rocket_spark", "جرقهٔ موشکی", PenKind.ROCKET_SPARK, 0xFFFFD180.toInt()),
        DesignPen("anim_rocket_spark", "متحرک: جرقهٔ موشکی", PenKind.ROCKET_SPARK, 0xFFFFD180.toInt()),
        DesignPen("cinder_storm", "طوفان اخگر", PenKind.CINDER_STORM, 0xFFFF6D00.toInt()),
        DesignPen("anim_cinder_storm", "متحرک: طوفان اخگر", PenKind.CINDER_STORM, 0xFFFF6D00.toInt()),
        DesignPen("water_fountain", "فوارهٔ آب", PenKind.WATER_FOUNTAIN, 0xFF40C4FF.toInt()),
        DesignPen("anim_water_fountain", "متحرک: فوارهٔ آب", PenKind.WATER_FOUNTAIN, 0xFF40C4FF.toInt()),
        DesignPen("smoke_plume", "ستون دود", PenKind.SMOKE_PLUME, 0xFF9E9E9E.toInt()),
        DesignPen("anim_smoke_plume", "متحرک: ستون دود", PenKind.SMOKE_PLUME, 0xFF9E9E9E.toInt()),
        DesignPen("thunder_bolt", "صاعقهٔ منشعب", PenKind.THUNDER_BOLT, 0xFFFFF176.toInt()),
        DesignPen("anim_thunder_bolt", "متحرک: صاعقهٔ منشعب", PenKind.THUNDER_BOLT, 0xFFFFF176.toInt()),
        DesignPen("impact_crater", "دهانهٔ برخورد", PenKind.IMPACT_CRATER, 0xFFBCAAA4.toInt()),
        DesignPen("anim_impact_crater", "متحرک: دهانهٔ برخورد", PenKind.IMPACT_CRATER, 0xFFBCAAA4.toInt()),

        // ---------- قلم‌های تازه: هر کدام نسخهٔ ثابت و متحرک ----------
        DesignPen("dna_helix", "مارپیچ DNA", PenKind.DNA_HELIX, 0xFF26C6DA.toInt()),
        DesignPen("anim_dna_helix", "متحرک: مارپیچ DNA", PenKind.DNA_HELIX, 0xFF26C6DA.toInt()),
        DesignPen("constellation", "صورت فلکی", PenKind.CONSTELLATION, 0xFF82B1FF.toInt()),
        DesignPen("anim_constellation", "متحرک: صورت فلکی", PenKind.CONSTELLATION, 0xFF82B1FF.toInt()),
        DesignPen("sound_wave", "موج صوتی", PenKind.SOUND_WAVE, 0xFFFF4081.toInt()),
        DesignPen("anim_sound_wave", "متحرک: موج صوتی", PenKind.SOUND_WAVE, 0xFFFF4081.toInt()),
        DesignPen("liquid_metal", "فلز مایع", PenKind.LIQUID_METAL, 0xFF90A4AE.toInt()),
        DesignPen("anim_liquid_metal", "متحرک: فلز مایع", PenKind.LIQUID_METAL, 0xFF90A4AE.toInt()),
        DesignPen("circuit_trace", "مدار الکترونیکی", PenKind.CIRCUIT_TRACE, 0xFF00E676.toInt()),
        DesignPen("anim_circuit_trace", "متحرک: مدار الکترونیکی", PenKind.CIRCUIT_TRACE, 0xFF00E676.toInt()),
        DesignPen("ribbon_twist", "روبان پیچان", PenKind.RIBBON_TWIST, 0xFFE91E63.toInt()),
        DesignPen("anim_ribbon_twist", "متحرک: روبان پیچان", PenKind.RIBBON_TWIST, 0xFFE91E63.toInt()),
        DesignPen("music_notes", "نت‌های موسیقی", PenKind.MUSIC_NOTES, 0xFF7C4DFF.toInt()),
        DesignPen("anim_music_notes", "متحرک: نت‌های موسیقی", PenKind.MUSIC_NOTES, 0xFF7C4DFF.toInt()),
        DesignPen("scale_shimmer", "فلس براق", PenKind.SCALE_SHIMMER, 0xFF00ACC1.toInt()),
        DesignPen("anim_scale_shimmer", "متحرک: فلس براق", PenKind.SCALE_SHIMMER, 0xFF00ACC1.toInt()),
        // قلم‌های ثابت تازه
        DesignPen("barbed_wire", "سیم خاردار", PenKind.BARBED_WIRE, 0xFF78909C.toInt()),
        DesignPen("film_strip", "نوار فیلم", PenKind.FILM_STRIP, 0xFF455A64.toInt()),
        DesignPen("checker_ribbon", "نوار شطرنجی", PenKind.CHECKER_RIBBON, 0xFF212121.toInt()),
        DesignPen("cross_stitch", "ضربدری‌دوزی", PenKind.CROSS_STITCH, 0xFFD81B60.toInt()),
        DesignPen("bunting", "پرچم‌های جشن", PenKind.BUNTING, 0xFFFF7043.toInt()),
        DesignPen("train_track", "ریل قطار", PenKind.TRAIN_TRACK, 0xFF8D6E63.toInt()),
        // ★ ده قلم تازه: نسخهٔ ثابت و نسخهٔ متحرک
        DesignPen("aurora_veil", "پردهٔ شفق", PenKind.AURORA_VEIL, 0xFF00E5A0.toInt()),
        DesignPen("anim_aurora_veil", "متحرک: پردهٔ شفق", PenKind.AURORA_VEIL, 0xFF00E5A0.toInt()),
        DesignPen("crystal_shards", "شاخه‌های بلور", PenKind.CRYSTAL_SHARDS, 0xFF4FC3F7.toInt()),
        DesignPen("anim_crystal_shards", "متحرک: شاخه‌های بلور", PenKind.CRYSTAL_SHARDS, 0xFF4FC3F7.toInt()),
        DesignPen("origami_fold", "اوریگامی", PenKind.ORIGAMI_FOLD, 0xFFFF7043.toInt()),
        DesignPen("anim_origami_fold", "متحرک: اوریگامی", PenKind.ORIGAMI_FOLD, 0xFFFF7043.toInt()),
        DesignPen("lantern_string", "ریسهٔ فانوس", PenKind.LANTERN_STRING, 0xFFFF8F00.toInt()),
        DesignPen("anim_lantern_string", "متحرک: ریسهٔ فانوس", PenKind.LANTERN_STRING, 0xFFFF8F00.toInt()),
        DesignPen("mandala_stamp", "ماندالا", PenKind.MANDALA_STAMP, 0xFF7E57C2.toInt()),
        DesignPen("anim_mandala_stamp", "متحرک: ماندالا", PenKind.MANDALA_STAMP, 0xFF7E57C2.toInt()),
        DesignPen("butterfly_trail", "پروانه‌ها", PenKind.BUTTERFLY_TRAIL, 0xFFEC407A.toInt()),
        DesignPen("anim_butterfly_trail", "متحرک: پروانه‌ها", PenKind.BUTTERFLY_TRAIL, 0xFFEC407A.toInt()),
        DesignPen("tazhib_filigree", "تذهیب زرین", PenKind.TAZHIB_FILIGREE, 0xFFFFC107.toInt()),
        DesignPen("anim_tazhib_filigree", "متحرک: تذهیب زرین", PenKind.TAZHIB_FILIGREE, 0xFFFFC107.toInt()),
        DesignPen("holo_grid", "شبکهٔ هولوگرام", PenKind.HOLO_GRID, 0xFF00E5FF.toInt()),
        DesignPen("anim_holo_grid", "متحرک: شبکهٔ هولوگرام", PenKind.HOLO_GRID, 0xFF00E5FF.toInt()),
        DesignPen("raindrop_glass", "قطرهٔ شیشه", PenKind.RAINDROP_GLASS, 0xFF4DD0E1.toInt()),
        DesignPen("anim_raindrop_glass", "متحرک: قطرهٔ شیشه", PenKind.RAINDROP_GLASS, 0xFF4DD0E1.toInt()),
        DesignPen("moon_phases", "ماه‌های هلالی", PenKind.MOON_PHASES, 0xFFFFF59D.toInt()),
        DesignPen("anim_moon_phases", "متحرک: ماه‌های هلالی", PenKind.MOON_PHASES, 0xFFFFF59D.toInt()),
        // ★ قلم‌های سه‌بعدی متحرک (شناسه با anim_3d_ شروع می‌شود)
        DesignPen("anim_3d_tube", "سه‌بعدی: لولهٔ براق", PenKind.P3D_TUBE, 0xFFE53935.toInt()),
        DesignPen("anim_3d_chrome", "سه‌بعدی: کروم آینه‌ای", PenKind.P3D_CHROME, 0xFF90A4AE.toInt()),
        DesignPen("anim_3d_ribbon", "سه‌بعدی: روبان پیچان", PenKind.P3D_RIBBON, 0xFF7C4DFF.toInt()),
        DesignPen("anim_3d_spring", "سه‌بعدی: فنر", PenKind.P3D_SPRING, 0xFF00BFA5.toInt()),
        DesignPen("anim_3d_beads", "سه‌بعدی: مهرهٔ کروی", PenKind.P3D_BEADS, 0xFFFF6D00.toInt()),
        DesignPen("anim_3d_cubes", "سه‌بعدی: مکعب چرخان", PenKind.P3D_CUBES, 0xFF29B6F6.toInt())
    ) + FreeDesignPensPro.pens + FreeDesignPensProLegacy.pens + FreeDesignPens3DMore.pens + FreeDesignPens3DPro.pens +
        FreeDesignPensElite.pens + FreeDesignPens3DElite.pens + FreeDesignPens3DUltra.pens + FreeDesignPens3DNature.pens +
        FreeDesignPens3DStatic.pens

    // قلم‌های افزوده/ویرایش‌شده و حذف‌شده در زمان اجرا؛ تغییرات در SharedPreferences ذخیره می‌شوند.
    private const val CATALOG_PREFS = "free_design_pen_catalog"
    private const val CATALOG_KEY = "catalog_v1"
    private val catalogLock = Any()
    private val overrides = LinkedHashMap<String, DesignPen>()
    private val removedIds = LinkedHashSet<String>()
    private val catalogListeners = CopyOnWriteArrayList<() -> Unit>()
    @Volatile private var catalogInitialized = false
    @Volatile private var catalogSnapshot: List<DesignPen> = builtInPens

    /** کاتالوگ واحدی که هم طراحی آزاد و هم تم متحرک مصرف می‌کنند. */
    val all: List<DesignPen>
        get() = catalogSnapshot

    /** باید در شروع Activity/تم فراخوانی شود تا تغییرات ذخیره‌شده بازیابی شوند. */
    fun initialize(context: Context) {
        if (catalogInitialized) return
        synchronized(catalogLock) {
            if (catalogInitialized) return
            runCatching {
                val raw = context.applicationContext
                    .getSharedPreferences(CATALOG_PREFS, Context.MODE_PRIVATE)
                    .getString(CATALOG_KEY, null) ?: return@runCatching
                val root = JSONObject(raw)
                val removed = root.optJSONArray("removed") ?: JSONArray()
                for (i in 0 until removed.length()) removedIds.add(removed.optString(i))
                val items = root.optJSONArray("overrides") ?: JSONArray()
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val title = item.optString("title")
                    val kind = runCatching { PenKind.valueOf(item.optString("kind")) }.getOrNull()
                    if (id.startsWith("anim_") && title.isNotBlank() && kind != null && kind != PenKind.ERASER) {
                        overrides[id] = DesignPen(id, title, kind, item.optInt("preview"))
                    }
                }
            }
            rebuildCatalogLocked()
            catalogInitialized = true
        }
    }

    /** افزودن قلم متحرک یا جایگزینی مشخصات قلمی با همان شناسه. */
    fun upsertAnimatedPen(context: Context, pen: DesignPen): Boolean {
        if (!pen.id.startsWith("anim_") || pen.kind == PenKind.ERASER || pen.title.isBlank()) return false
        initialize(context)
        synchronized(catalogLock) {
            overrides[pen.id] = pen
            removedIds.remove(pen.id)
            persistLocked(context)
            rebuildCatalogLocked()
        }
        notifyCatalogChanged()
        return true
    }

    /** حذف قلم متحرک از کاتالوگ مشترک. حذف قلم پیش‌فرض نیز در این دستگاه ذخیره می‌شود. */
    fun removeAnimatedPen(context: Context, id: String): Boolean {
        if (!id.startsWith("anim_")) return false
        initialize(context)
        synchronized(catalogLock) {
            val existed = catalogSnapshot.any { it.id == id }
            if (!existed) return false
            overrides.remove(id)
            removedIds.add(id)
            // همیشه حداقل یک قلم متحرک باقی بماند تا تم قابل رسم باشد.
            if (builtInPens.count { it.id.startsWith("anim_") && it.id !in removedIds } +
                overrides.values.count { it.id.startsWith("anim_") && it.id !in removedIds } == 0) {
                removedIds.remove(id)
                return false
            }
            persistLocked(context)
            rebuildCatalogLocked()
        }
        notifyCatalogChanged()
        return true
    }

    fun addCatalogListener(listener: () -> Unit) { catalogListeners.addIfAbsent(listener) }
    fun removeCatalogListener(listener: () -> Unit) { catalogListeners.remove(listener) }

    private fun rebuildCatalogLocked() {
        val merged = LinkedHashMap<String, DesignPen>()
        builtInPens.forEach { if (it.id !in removedIds && !merged.containsKey(it.id)) merged[it.id] = it }
        overrides.forEach { (id, pen) -> if (id !in removedIds) merged[id] = pen }
        catalogSnapshot = merged.values.toList()
    }

    private fun persistLocked(context: Context) {
        val root = JSONObject()
        val removed = JSONArray()
        removedIds.forEach { removed.put(it) }
        val items = JSONArray()
        overrides.values.forEach { pen ->
            items.put(JSONObject().put("id", pen.id).put("title", pen.title)
                .put("kind", pen.kind.name).put("preview", pen.preview))
        }
        root.put("removed", removed).put("overrides", items)
        context.applicationContext.getSharedPreferences(CATALOG_PREFS, Context.MODE_PRIVATE)
            .edit().putString(CATALOG_KEY, root.toString()).apply()
    }

    private fun notifyCatalogChanged() {
        catalogListeners.forEach { listener -> runCatching { listener() } }
    }

    val default: DesignPen get() = all.firstOrNull { it.id == "marker" } ?: builtInPens.first { it.id == "marker" }

    private val removedAliases: Map<String, String> = mapOf(
        "anim_magma" to "anim_fire",
        "anim_lava" to "anim_fire",
        "anim_storm" to "anim_thunder",
        "anim_electric" to "anim_thunder",
        "anim_love" to "anim_hearts",
        "anim_love_burst" to "anim_hearts",
        "anim_cosmic_dust" to "anim_magic_dust",
        "anim_energy" to "anim_magic_dust",
        "anim_quantum" to "anim_magic",
        "anim_ice_crystal" to "anim_ice",
        "anim_diamond_dust" to "anim_metal",
        "anim_hyperspace" to "anim_plasma",
        "anim_aurora" to "anim_aurora_borealis",
        "anim_ember" to "anim_fireworks",
        "anim_light" to "anim_solar_flare",
        "anim_supernova" to "anim_fireworks",
        "anim_nebula_cloud" to "anim_nebula"
    )

    fun byId(id: String): DesignPen {
        val real = removedAliases[id] ?: id
        return all.firstOrNull { it.id == real } ?: default
    }

    @Volatile
    var animClockMs: Long = -1L

    internal fun isLive(): Boolean = animClockMs >= 0L

    internal fun animSeconds(): Float =
        if (animClockMs < 0L) 0f else (animClockMs % 1_000_000L) / 1000f

    fun animSeedStep(pen: DesignPen): Long {
        if (pen.id == "anim_glitch" || pen.id == "anim_matrix") return 45L
        return when (pen.kind) {
            PenKind.FLAME, PenKind.FIRE, PenKind.LIGHTNING, PenKind.SPARKLER, PenKind.FIREWORK,
            PenKind.INK_BURST, PenKind.SPLATTER, PenKind.ZIGZAG,
            PenKind.LIGHTNING_CHAIN, PenKind.LAVA_FLOW, PenKind.STATIC_FIELD,
            PenKind.PHOENIX_FEATHER, PenKind.DRAGON_BREATH, PenKind.REALISTIC_FIRE,
            PenKind.ELECTRIC_ARC, PenKind.ELECTRIC_SPARK, PenKind.BLAST_BURST,
            PenKind.FRACTURE, PenKind.SHATTER_GLASS, PenKind.PYRO_FOUNTAIN,
            PenKind.VOLCANIC_ERUPTION, PenKind.FIREWORK_TRAIL, PenKind.PLASMA_JET,
            PenKind.CRACKED_EARTH, PenKind.SHOCKWAVE, PenKind.ARC_FLASH, PenKind.MAGMA_SPLASH,
            PenKind.ROCKET_SPARK, PenKind.CINDER_STORM, PenKind.WATER_FOUNTAIN, PenKind.SMOKE_PLUME,
            PenKind.THUNDER_BOLT, PenKind.IMPACT_CRATER -> 45L
            PenKind.SNOW, PenKind.CLOUD, PenKind.SMOKE, PenKind.BUBBLES, PenKind.PETAL,
            PenKind.LEAF, PenKind.SAKURA_TRAIL, PenKind.MOON, PenKind.SOFT_GLOW,
            PenKind.GALAXY, PenKind.FLOWER, PenKind.RINGS, PenKind.BUBBLE_FOAM,
            PenKind.NEBULA, PenKind.SPACE_DUST, PenKind.MYSTIC_SMOKE,
            PenKind.SEA_FOAM, PenKind.TIDE_POOL, PenKind.POLLEN_DRIFT -> 180L
            PenKind.FIREFLY, PenKind.RIPPLE, PenKind.AURORA_FLOW, PenKind.DANDELION,
            PenKind.HEARTBEAT, PenKind.ROPE, PenKind.KHATAM, PenKind.ESLIMI,
            PenKind.GALAXY_SPIRAL, PenKind.STAR_CLUSTER, PenKind.SUPERNOVA,
            PenKind.ORBITAL_RINGS, PenKind.PULSAR, PenKind.QUASAR, PenKind.ASTEROID_BELT,
            PenKind.ECLIPSE, PenKind.JELLYFISH, PenKind.CORAL_REEF, PenKind.BIOLUMINESCENCE,
            PenKind.WAVE_CREST, PenKind.BUBBLE_STREAM, PenKind.WATER_SPIRAL,
            PenKind.VINE_GROWTH, PenKind.BLOOM_BURST, PenKind.MOSS_GROWTH,
            PenKind.FERN_CURL, PenKind.BAMBOO_SEGMENTS, PenKind.WHEAT_SWAY, PenKind.MAPLE_LEAVES,
            PenKind.PLASMA_ORB, PenKind.SOLAR_WIND, PenKind.ENERGY_PULSE, PenKind.EMBER_RISE,
            PenKind.RUNE_GLOW, PenKind.FAIRY_DUST, PenKind.PORTAL_SWIRL, PenKind.SPELL_CIRCLE,
            PenKind.ENCHANTED_RIBBON, PenKind.UNICORN_SPARKLE,
            PenKind.ROTATING_CUBES, PenKind.MOBIUS_STRIP, PenKind.FRACTAL_ECHO,
            PenKind.LISSAJOUS_CURVE, PenKind.SPIROGRAPH, PenKind.PENDULUM,
            PenKind.VORTEX_TUNNEL, PenKind.KALEIDOSCOPE,
            PenKind.DNA_HELIX, PenKind.CONSTELLATION, PenKind.SOUND_WAVE, PenKind.LIQUID_METAL,
            PenKind.CIRCUIT_TRACE, PenKind.RIBBON_TWIST, PenKind.MUSIC_NOTES,
            PenKind.SCALE_SHIMMER,
            PenKind.PRO_WET_INK, PenKind.PRO_GOUACHE, PenKind.PRO_PASTEL, PenKind.PRO_METAL_FOIL,
            PenKind.PRO_LIGHT_PAINT, PenKind.PRO_WOOD_BURN, PenKind.PRO_FROST_ETCH,
            PenKind.PRO_SATIN_STITCH, PenKind.PRO_GAS_NEON, PenKind.PRO_SEQUIN, PenKind.PRO_DEWDROP,
            PenKind.PRO_LASER_ETCH, PenKind.PRO_INK_BLEED, PenKind.PRO_SAND_ART,
            PenKind.PRO_FIBER_OPTIC,
            PenKind.PROL_WET_INK, PenKind.PROL_GOUACHE, PenKind.PROL_PASTEL, PenKind.PROL_METAL_FOIL,
            PenKind.PROL_LIGHT_PAINT, PenKind.PROL_WOOD_BURN, PenKind.PROL_FROST_ETCH,
            PenKind.PROL_SATIN_STITCH, PenKind.PROL_GAS_NEON, PenKind.PROL_SEQUIN,
            PenKind.PROL_DEWDROP, PenKind.PROL_LASER_ETCH, PenKind.PROL_INK_BLEED,
            PenKind.PROL_SAND_ART -> 3_600_000L
            else -> 90L
        }
    }

    fun draw(
        canvas: Canvas,
        points: List<StrokePoint>,
        pen: DesignPen,
        color: Int,
        size: Float,
        alpha: Int,
        rng: Random
    ) {
        if (points.isEmpty()) return
        val a = alpha.coerceIn(0, 255)
        when (pen.kind) {
            PenKind.ERASER -> {
                val p = strokePaint(Color.BLACK, 255, size * 1.6f, Paint.Cap.ROUND)
                p.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                canvas.drawPath(smoothPath(points), p)
            }
            PenKind.MARKER, PenKind.FINE, PenKind.BOLD -> {
                val w = size * when (pen.kind) {
                    PenKind.FINE -> 0.45f
                    PenKind.BOLD -> 1.85f
                    else -> 1f
                }
                strokePaint(color, a, w, Paint.Cap.ROUND).let {
                    canvas.drawPath(smoothPath(points), it)
                }
            }
            PenKind.PENCIL, PenKind.SOFT_PENCIL -> {
                val layers = if (pen.kind == PenKind.SOFT_PENCIL) 5 else 3
                val base = strokePaint(color, (a * 0.28f).toInt().coerceAtLeast(20), size * 0.55f, Paint.Cap.ROUND)
                for (i in 0 until layers) {
                    val ox = (i - layers / 2f) * size * 0.08f
                    val oy = (layers / 2f - i) * size * 0.05f
                    canvas.save()
                    canvas.translate(ox, oy)
                    canvas.drawPath(smoothPath(points), base)
                    canvas.restore()
                }
            }
            PenKind.CRAYON -> {
                val p = strokePaint(color, (a * 0.55f).toInt(), size * 1.15f, Paint.Cap.ROUND)
                p.strokeJoin = Paint.Join.ROUND
                canvas.drawPath(jitterPath(points, size * 0.18f, rng), p)
            }
            PenKind.CHALK -> {
                val p = strokePaint(color, (a * 0.4f).toInt(), size * 1.3f, Paint.Cap.ROUND)
                canvas.drawPath(jitterPath(points, size * 0.35f, rng), p)
                val dust = Paint(p)
                dust.strokeWidth = size * 0.35f
                dust.alpha = (a * 0.2f).toInt()
                for (pt in sample(points, size * 0.7f)) {
                    canvas.drawCircle(pt.x + rng.nextFloat() * size - size / 2, pt.y + rng.nextFloat() * size - size / 2, size * 0.12f, dust)
                }
            }
            PenKind.CHARCOAL -> {
                val p = strokePaint(color, (a * 0.7f).toInt(), size * 1.4f, Paint.Cap.ROUND)
                p.maskFilter = BlurMaskFilter(size * 0.35f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(smoothPath(points), p)
                p.maskFilter = null
                p.strokeWidth = size * 0.5f
                p.alpha = a
                canvas.drawPath(smoothPath(points), p)
            }
            PenKind.FOUNTAIN -> {
                val path = Path()
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last == null) {
                        path.moveTo(pt.x, pt.y)
                    } else {
                        val spd = hypot((pt.x - last.x).toDouble(), (pt.y - last.y).toDouble()).toFloat()
                        val w = (size * (1.4f - (spd / 18f).coerceIn(0f, 1f))).coerceAtLeast(size * 0.25f)
                        val paint = strokePaint(color, a, w, Paint.Cap.ROUND)
                        canvas.drawLine(last.x, last.y, pt.x, pt.y, paint)
                    }
                    prev = pt
                }
            }
            PenKind.CALLIGRAPHY -> {
                val p = strokePaint(color, a, size * 1.2f, Paint.Cap.SQUARE)
                p.strokeJoin = Paint.Join.MITER
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val ang = atan2(pt.y - last.y, pt.x - last.x)
                        val ox = cos(ang + 0.7f) * size * 0.45f
                        val oy = sin(ang + 0.7f) * size * 0.45f
                        canvas.drawLine(last.x - ox, last.y - oy, pt.x + ox, pt.y + oy, p)
                    }
                    prev = pt
                }
            }
            PenKind.BRUSH -> {
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val spd = hypot((pt.x - last.x).toDouble(), (pt.y - last.y).toDouble()).toFloat()
                        val w = size * (1.6f - (spd / 22f).coerceIn(0f, 1.1f))
                        canvas.drawLine(last.x, last.y, pt.x, pt.y, strokePaint(color, a, w, Paint.Cap.ROUND))
                    }
                    prev = pt
                }
            }
            PenKind.WATERCOLOR -> {
                val p = fillPaint(color, (a * 0.22f).toInt())
                p.maskFilter = BlurMaskFilter(size * 0.8f, BlurMaskFilter.Blur.NORMAL)
                for (pt in sample(points, size * 0.45f)) {
                    canvas.drawCircle(pt.x, pt.y, size * (0.7f + rng.nextFloat() * 0.5f), p)
                }
            }
            PenKind.OIL -> {
                val p = strokePaint(color, (a * 0.85f).toInt(), size * 1.6f, Paint.Cap.ROUND)
                p.maskFilter = BlurMaskFilter(size * 0.2f, BlurMaskFilter.Blur.SOLID)
                canvas.drawPath(smoothPath(points), p)
            }
            PenKind.SPRAY, PenKind.AIRBRUSH -> {
                val radius = if (pen.kind == PenKind.AIRBRUSH) size * 1.8f else size * 1.3f
                val count = if (pen.kind == PenKind.AIRBRUSH) 14 else 22
                val p = fillPaint(color, if (pen.kind == PenKind.AIRBRUSH) (a * 0.12f).toInt() else (a * 0.28f).toInt())
                for (pt in sample(points, size * 0.35f)) {
                    repeat(count) {
                        val dx = (rng.nextFloat() - 0.5f) * radius * 2
                        val dy = (rng.nextFloat() - 0.5f) * radius * 2
                        if (dx * dx + dy * dy <= radius * radius) {
                            canvas.drawCircle(pt.x + dx, pt.y + dy, if (pen.kind == PenKind.AIRBRUSH) size * 0.18f else size * 0.08f, p)
                        }
                    }
                }
            }
            PenKind.HIGHLIGHTER -> {
                val p = strokePaint(color, (a * 0.35f).toInt().coerceAtLeast(40), size * 2.4f, Paint.Cap.SQUARE)
                canvas.drawPath(smoothPath(points), p)
            }
            PenKind.NEON, PenKind.GLOW -> {
                val glow = strokePaint(color, (a * 0.45f).toInt(), size * 2.8f, Paint.Cap.ROUND)
                glow.maskFilter = BlurMaskFilter(size * 1.1f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(smoothPath(points), glow)
                val core = strokePaint(Color.WHITE, a, size * 0.55f, Paint.Cap.ROUND)
                canvas.drawPath(smoothPath(points), core)
                val inner = strokePaint(color, a, size * 0.9f, Paint.Cap.ROUND)
                canvas.drawPath(smoothPath(points), inner)
            }
            PenKind.GLITTER, PenKind.SPARKLE -> {
                canvas.drawPath(smoothPath(points), strokePaint(color, (a * 0.7f).toInt(), size * 0.7f, Paint.Cap.ROUND))
                val spark = fillPaint(0xFFFFF59D.toInt(), a)
                for (pt in sample(points, size * 0.8f)) {
                    if (rng.nextFloat() > 0.35f) {
                        val s = size * (0.15f + rng.nextFloat() * 0.35f)
                        drawStar(canvas, pt.x + (rng.nextFloat() - 0.5f) * size, pt.y + (rng.nextFloat() - 0.5f) * size, s, spark)
                    }
                }
            }
            PenKind.RAINBOW -> {
                val total = pathLength(points).coerceAtLeast(1f)
                var acc = 0f
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val d = hypot((pt.x - last.x).toDouble(), (pt.y - last.y).toDouble()).toFloat()
                        val hue = (acc / total) * 360f
                        val c = Color.HSVToColor(a, floatArrayOf(hue, 0.85f, 1f))
                        canvas.drawLine(last.x, last.y, pt.x, pt.y, strokePaint(c, a, size, Paint.Cap.ROUND))
                        acc += d
                    }
                    prev = pt
                }
            }
            PenKind.DOTTED -> {
                val p = fillPaint(color, a)
                for (pt in sample(points, size * 1.15f)) canvas.drawCircle(pt.x, pt.y, size * 0.38f, p)
            }
            PenKind.DASHED -> {
                val p = strokePaint(color, a, size * 0.7f, Paint.Cap.BUTT)
                p.pathEffect = DashPathEffect(floatArrayOf(size * 2.2f, size * 1.4f), 0f)
                canvas.drawPath(smoothPath(points), p)
            }
            PenKind.DOUBLE -> {
                val p = strokePaint(color, a, size * 0.45f, Paint.Cap.ROUND)
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val ang = atan2(pt.y - last.y, pt.x - last.x)
                        val ox = cos(ang + Math.PI / 2).toFloat() * size * 0.45f
                        val oy = sin(ang + Math.PI / 2).toFloat() * size * 0.45f
                        canvas.drawLine(last.x + ox, last.y + oy, pt.x + ox, pt.y + oy, p)
                        canvas.drawLine(last.x - ox, last.y - oy, pt.x - ox, pt.y - oy, p)
                    }
                    prev = pt
                }
            }
            PenKind.HEART, PenKind.STAR, PenKind.FLOWER, PenKind.LEAF, PenKind.CIRCLE, PenKind.SQUARE -> {
                val p = fillPaint(color, a)
                for (pt in sample(points, size * 1.6f)) {
                    when (pen.kind) {
                        PenKind.HEART -> drawHeart(canvas, pt.x, pt.y, size * 0.7f, p)
                        PenKind.STAR -> drawStar(canvas, pt.x, pt.y, size * 0.7f, p)
                        PenKind.FLOWER -> drawFlower(canvas, pt.x, pt.y, size * 0.7f, p)
                        PenKind.LEAF -> drawLeaf(canvas, pt.x, pt.y, size * 0.8f, p)
                        PenKind.CIRCLE -> canvas.drawCircle(pt.x, pt.y, size * 0.45f, p)
                        else -> canvas.drawRect(pt.x - size * 0.4f, pt.y - size * 0.4f, pt.x + size * 0.4f, pt.y + size * 0.4f, p)
                    }
                }
            }
            PenKind.FUR -> {
                val p = strokePaint(color, a, size * 0.18f, Paint.Cap.ROUND)
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val ang = atan2(pt.y - last.y, pt.x - last.x)
                        val len = size * (0.6f + rng.nextFloat())
                        val a1 = ang + 1.2f + (rng.nextFloat() - 0.5f)
                        canvas.drawLine(pt.x, pt.y, pt.x + cos(a1) * len, pt.y + sin(a1) * len, p)
                    }
                    prev = pt
                }
            }
            PenKind.SMOKE -> {
                val p = fillPaint(color, (a * 0.14f).toInt())
                p.maskFilter = BlurMaskFilter(size * 0.9f, BlurMaskFilter.Blur.NORMAL)
                for (pt in sample(points, size * 0.5f)) {
                    canvas.drawCircle(pt.x, pt.y - size * 0.2f, size * (0.6f + rng.nextFloat()), p)
                }
            }
            PenKind.FIRE -> {
                for (pt in sample(points, size * 0.4f)) {
                    val hues = floatArrayOf(12f, 28f, 48f)
                    val h = hues[rng.nextInt(hues.size)]
                    val c = Color.HSVToColor(a, floatArrayOf(h, 0.95f, 1f))
                    val p = fillPaint(c, (a * 0.55f).toInt())
                    p.maskFilter = BlurMaskFilter(size * 0.4f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(pt.x + (rng.nextFloat() - 0.5f) * size * 0.4f, pt.y - rng.nextFloat() * size, size * (0.3f + rng.nextFloat() * 0.5f), p)
                }
            }
            PenKind.ICE -> {
                val p = strokePaint(color, a, size * 0.18f, Paint.Cap.ROUND)
                val fill = fillPaint(color, (a * 0.25f).toInt())
                for (pt in sample(points, size * 0.9f)) {
                    canvas.drawCircle(pt.x, pt.y, size * 0.35f, fill)
                    repeat(4) {
                        val ang = it * Math.PI / 2 + rng.nextFloat() * 0.4
                        canvas.drawLine(pt.x, pt.y, pt.x + cos(ang).toFloat() * size, pt.y + sin(ang).toFloat() * size, p)
                    }
                }
            }
            PenKind.INKBLOT -> {
                val p = fillPaint(color, (a * 0.55f).toInt())
                for (pt in sample(points, size * 1.1f)) {
                    canvas.drawCircle(pt.x, pt.y, size * (0.5f + rng.nextFloat() * 0.6f), p)
                    repeat(5) {
                        canvas.drawCircle(
                            pt.x + (rng.nextFloat() - 0.5f) * size * 1.4f,
                            pt.y + (rng.nextFloat() - 0.5f) * size * 1.4f,
                            size * rng.nextFloat() * 0.28f,
                            p
                        )
                    }
                }
            }
            PenKind.PIXEL, PenKind.MOSAIC -> {
                val cell = if (pen.kind == PenKind.PIXEL) (size * 0.7f).coerceAtLeast(4f) else (size * 1.1f).coerceAtLeast(6f)
                val p = fillPaint(color, a)
                for (pt in sample(points, cell)) {
                    val x = (pt.x / cell).toInt() * cell
                    val y = (pt.y / cell).toInt() * cell
                    canvas.drawRect(x, y, x + cell - 1, y + cell - 1, p)
                }
            }
            PenKind.RIBBON -> {
                val p = fillPaint(color, (a * 0.7f).toInt())
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val ang = atan2(pt.y - last.y, pt.x - last.x)
                        val ox = cos(ang + Math.PI / 2).toFloat() * size * 0.7f
                        val oy = sin(ang + Math.PI / 2).toFloat() * size * 0.7f
                        canvas.drawOval(RectF(pt.x - ox, pt.y - oy, pt.x + ox, pt.y + oy), p)
                    }
                    prev = pt
                }
            }
            PenKind.WAVE -> {
                val p = strokePaint(color, a, size * 0.7f, Paint.Cap.ROUND)
                val path = Path()
                var dist = 0f
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last == null) path.moveTo(pt.x, pt.y) else {
                        val d = hypot((pt.x - last.x).toDouble(), (pt.y - last.y).toDouble()).toFloat()
                        dist += d
                        val ang = atan2(pt.y - last.y, pt.x - last.x)
                        val amp = size * 0.9f
                        val ox = cos(ang + Math.PI / 2).toFloat() * sin(dist / size) * amp
                        val oy = sin(ang + Math.PI / 2).toFloat() * sin(dist / size) * amp
                        path.lineTo(pt.x + ox, pt.y + oy)
                    }
                    prev = pt
                }
                canvas.drawPath(path, p)
            }
            PenKind.LIGHTNING -> {
                val p = strokePaint(color, a, size * 0.45f, Paint.Cap.SQUARE)
                var prev: StrokePoint? = null
                for (pt in points) {
                    val last = prev
                    if (last != null) {
                        val jx = (rng.nextFloat() - 0.5f) * size * 1.6f
                        val jy = (rng.nextFloat() - 0.5f) * size * 1.6f
                        canvas.drawLine(last.x, last.y, pt.x + jx, pt.y + jy, p)
                    }
                    prev = pt
                }
            }
            PenKind.BEADS, PenKind.NEON_DOTS, PenKind.FAN_BRUSH, PenKind.STRIPES, PenKind.STAR_STAMP,
            PenKind.TWINKLE, PenKind.TUBE, PenKind.SPARKLER, PenKind.FLAT_BRUSH, PenKind.RINGS,
            PenKind.FIREWORK, PenKind.BUBBLES, PenKind.GLOSSY_HEART, PenKind.SOFT_GLOW, PenKind.FLAME,
            PenKind.SNOW, PenKind.CONFETTI, PenKind.CHAIN, PenKind.GALAXY,
            PenKind.INK_WASH, PenKind.GOLD_LEAF, PenKind.DOT_MATRIX, PenKind.PETAL,
            PenKind.CLOUD, PenKind.COMET, PenKind.GEM, PenKind.EMBOSS,
            PenKind.STITCH, PenKind.SKETCH, PenKind.DRIP, PenKind.MOON, PenKind.REED,
            PenKind.SPRING, PenKind.LACE,
            PenKind.LINE_BRUSH, PenKind.PATTERN_BRUSH, PenKind.TILE_TEXTURE,
            PenKind.SKETCHY, PenKind.SKETCHY_LINE, PenKind.SKETCH_BRUSH,
            PenKind.NEON_NECKLACE, PenKind.SHAPE_BRUSH, PenKind.EMBOSS_BRUSH,
            PenKind.INK_BURST, PenKind.PRISM_TRAIL, PenKind.BUBBLE_FOAM,
            PenKind.SAKURA_TRAIL, PenKind.COMET_DUST, PenKind.COLOR_BEAM,
            PenKind.ZIGZAG, PenKind.ROPE, PenKind.WASHI_TAPE, PenKind.HATCH,
            PenKind.SPLATTER, PenKind.KHATAM, PenKind.ESLIMI, PenKind.FIREFLY,
            PenKind.RIPPLE, PenKind.AURORA_FLOW, PenKind.DANDELION, PenKind.HEARTBEAT,

            PenKind.GALAXY_SPIRAL, PenKind.STAR_CLUSTER, PenKind.SUPERNOVA, PenKind.NEBULA,
            PenKind.SPACE_DUST, PenKind.ORBITAL_RINGS, PenKind.PULSAR, PenKind.QUASAR,
            PenKind.ASTEROID_BELT, PenKind.ECLIPSE,
            PenKind.JELLYFISH, PenKind.CORAL_REEF, PenKind.BIOLUMINESCENCE, PenKind.WAVE_CREST,
            PenKind.SEA_FOAM, PenKind.BUBBLE_STREAM, PenKind.WATER_SPIRAL, PenKind.TIDE_POOL,
            PenKind.VINE_GROWTH, PenKind.BLOOM_BURST, PenKind.POLLEN_DRIFT, PenKind.MOSS_GROWTH,
            PenKind.FERN_CURL, PenKind.BAMBOO_SEGMENTS, PenKind.WHEAT_SWAY, PenKind.MAPLE_LEAVES,
            PenKind.PLASMA_ORB, PenKind.LIGHTNING_CHAIN, PenKind.LAVA_FLOW, PenKind.SOLAR_WIND,
            PenKind.ENERGY_PULSE, PenKind.STATIC_FIELD, PenKind.EMBER_RISE, PenKind.PHOENIX_FEATHER,
            PenKind.RUNE_GLOW, PenKind.FAIRY_DUST, PenKind.PORTAL_SWIRL, PenKind.SPELL_CIRCLE,
            PenKind.ENCHANTED_RIBBON, PenKind.DRAGON_BREATH, PenKind.UNICORN_SPARKLE, PenKind.MYSTIC_SMOKE,
            PenKind.ROTATING_CUBES, PenKind.MOBIUS_STRIP, PenKind.FRACTAL_ECHO,
            PenKind.LISSAJOUS_CURVE, PenKind.SPIROGRAPH, PenKind.PENDULUM,
            PenKind.VORTEX_TUNNEL, PenKind.KALEIDOSCOPE,
            PenKind.REALISTIC_FIRE, PenKind.ELECTRIC_ARC, PenKind.ELECTRIC_SPARK,
            PenKind.BLAST_BURST, PenKind.FRACTURE, PenKind.SHATTER_GLASS,
            PenKind.PYRO_FOUNTAIN, PenKind.VOLCANIC_ERUPTION, PenKind.FIREWORK_TRAIL,
            PenKind.PLASMA_JET, PenKind.CRACKED_EARTH, PenKind.SHOCKWAVE, PenKind.ARC_FLASH,
            PenKind.MAGMA_SPLASH, PenKind.ROCKET_SPARK, PenKind.CINDER_STORM, PenKind.WATER_FOUNTAIN,
            PenKind.SMOKE_PLUME, PenKind.THUNDER_BOLT, PenKind.IMPACT_CRATER -> FreeDesignPensExtra.draw(canvas, points, pen.kind, color, size, a, rng)

            PenKind.DNA_HELIX, PenKind.CONSTELLATION, PenKind.SOUND_WAVE, PenKind.LIQUID_METAL,
            PenKind.CIRCUIT_TRACE, PenKind.RIBBON_TWIST, PenKind.MUSIC_NOTES, PenKind.SCALE_SHIMMER,
            PenKind.BARBED_WIRE, PenKind.FILM_STRIP, PenKind.CHECKER_RIBBON, PenKind.CROSS_STITCH,
            PenKind.BUNTING, PenKind.TRAIN_TRACK -> FreeDesignPensNew.draw(canvas, points, pen.kind, color, size, a, rng)

            PenKind.AURORA_VEIL, PenKind.CRYSTAL_SHARDS, PenKind.ORIGAMI_FOLD, PenKind.LANTERN_STRING,
            PenKind.MANDALA_STAMP, PenKind.BUTTERFLY_TRAIL, PenKind.TAZHIB_FILIGREE, PenKind.HOLO_GRID,
            PenKind.RAINDROP_GLASS, PenKind.MOON_PHASES -> FreeDesignPensTen.draw(canvas, points, pen.kind, color, size, a, rng)

            PenKind.P3D_TUBE, PenKind.P3D_CHROME, PenKind.P3D_RIBBON, PenKind.P3D_SPRING,
            PenKind.P3D_BEADS, PenKind.P3D_CUBES -> FreeDesignPens3D.draw(canvas, points, pen.kind, color, size, a, rng)

            PenKind.P3D_GEN -> FreeDesignPens3DMore.draw(canvas, points, pen, color, size, a, rng)

            // ★ ۱۵ قلم حرفه‌ای واقع‌نما (PRO)
            PenKind.PRO_WET_INK, PenKind.PRO_GOUACHE, PenKind.PRO_PASTEL, PenKind.PRO_METAL_FOIL,
            PenKind.PRO_LIGHT_PAINT, PenKind.PRO_WOOD_BURN, PenKind.PRO_FROST_ETCH,
            PenKind.PRO_SATIN_STITCH, PenKind.PRO_GAS_NEON, PenKind.PRO_SEQUIN, PenKind.PRO_DEWDROP,
            PenKind.PRO_LASER_ETCH, PenKind.PRO_INK_BLEED, PenKind.PRO_SAND_ART,
            PenKind.PRO_FIBER_OPTIC -> FreeDesignPensPro.draw(canvas, points, pen.kind, color, size, a, rng)

            // ★ ۱۴ قلم حرفه‌ای نسل اول (PROL)
            PenKind.PROL_WET_INK, PenKind.PROL_GOUACHE, PenKind.PROL_PASTEL,
            PenKind.PROL_METAL_FOIL, PenKind.PROL_LIGHT_PAINT, PenKind.PROL_WOOD_BURN,
            PenKind.PROL_FROST_ETCH, PenKind.PROL_SATIN_STITCH, PenKind.PROL_GAS_NEON,
            PenKind.PROL_SEQUIN, PenKind.PROL_DEWDROP, PenKind.PROL_LASER_ETCH,
            PenKind.PROL_INK_BLEED, PenKind.PROL_SAND_ART ->
                FreeDesignPensProLegacy.draw(canvas, points, pen.kind, color, size, a, rng)

            // ★ ۱۰ قلم پیشرفتهٔ واقع‌نما (ELITE) — هر کدام نسخهٔ ثابت و متحرک
            PenKind.ELITE_IMPASTO, PenKind.ELITE_STAINED_GLASS, PenKind.ELITE_TORN_PAPER,
            PenKind.ELITE_FEATHER_QUILL, PenKind.ELITE_BULB_STRING, PenKind.ELITE_MARBLE_VEIN,
            PenKind.ELITE_KNIT_YARN, PenKind.ELITE_BLUEPRINT, PenKind.ELITE_WAX_DRIP,
            PenKind.ELITE_GRAFFITI_DRIP -> FreeDesignPensElite.draw(canvas, points, pen.kind, color, size, a, rng)
        }
    }

    fun drawStyled(
        canvas: Canvas,
        points: List<StrokePoint>,
        pen: DesignPen,
        baseStyle: PenColorStyle,
        size: Float,
        alpha: Int,
        rng: Random
    ) {
        if (points.isEmpty()) return
        // مرکز کل ضربه برای چرخش لمسی قلم‌های سه‌بعدی؛ رنگ‌های گرادیان ضربه را تکه‌تکه می‌کشند
        // و هر تکه باید دور همان مرکز بچرخد.
        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE
        for (p in points) {
            if (p.x < x0) x0 = p.x
            if (p.x > x1) x1 = p.x
            if (p.y < y0) y0 = p.y
            if (p.y > y1) y1 = p.y
        }
        val prevCenter = Mini3D.rotCenter.get()
        Mini3D.rotCenter.set(floatArrayOf((x0 + x1) / 2f, (y0 + y1) / 2f))
        try {
            drawStyledImpl(canvas, points, pen, baseStyle, size, alpha, rng)
        } finally {
            Mini3D.rotCenter.set(prevCenter)
        }
    }

    private fun drawStyledImpl(
        canvas: Canvas,
        points: List<StrokePoint>,
        pen: DesignPen,
        baseStyle: PenColorStyle,
        size: Float,
        alpha: Int,
        rng: Random
    ) {
        if (points.isEmpty()) return
        val style = if (isLive() && !baseStyle.isSolid() && baseStyle.kind != PenColorStyle.Kind.RANDOM) {
            baseStyle.copy(phase = animSeconds() * 90f)
        } else baseStyle
        if (pen.kind == PenKind.ERASER) {
            draw(canvas, points, pen, Color.BLACK, size, alpha, rng)
            return
        }
        val eff = if (pen.kind == PenKind.RAINBOW) byId("marker") else pen
        if (style.isSolid() || points.size < 3) {
            draw(canvas, points, eff, style.firstColor(), if (pen.id == "beams") size * 0.48f else size, alpha, rng)
            return
        }
        val a = alpha.coerceIn(0, 255)
        val chunks = splitChunks(points, chunkLength(eff.kind, if (pen.id == "beams") size * 0.48f else size), style)
        val base = rng.nextInt()
        val passes = passCount(eff.kind)
        for (pass in 0 until passes) {
            for ((idx, ch) in chunks.withIndex()) {
                val r = Random(base + idx)
                if (passes == 1) {
                    draw(canvas, ch.first, eff, ch.second, if (pen.id == "beams") size * 0.48f else size, a, r)
                } else {
                    drawPass(canvas, ch.first, eff.kind, ch.second, if (pen.id == "beams") size * 0.48f else size, a, r, pass)
                }
            }
        }
    }

    private fun passCount(kind: PenKind): Int = when (kind) {
        PenKind.NEON, PenKind.GLOW -> 2
        else -> FreeDesignPensExtra.passCount(kind)
    }

    private fun drawPass(
        canvas: Canvas,
        pts: List<StrokePoint>,
        kind: PenKind,
        color: Int,
        size: Float,
        a: Int,
        rng: Random,
        pass: Int
    ) {
        if (kind == PenKind.NEON || kind == PenKind.GLOW) {
            if (pass == 0) {
                val glow = strokePaint(color, (a * 0.45f).toInt(), size * 2.8f, Paint.Cap.ROUND)
                glow.maskFilter = BlurMaskFilter(size * 1.1f, BlurMaskFilter.Blur.NORMAL)
                canvas.drawPath(smoothPath(pts), glow)
            } else {
                canvas.drawPath(smoothPath(pts), strokePaint(Color.WHITE, a, size * 0.55f, Paint.Cap.ROUND))
                canvas.drawPath(smoothPath(pts), strokePaint(color, a, size * 0.9f, Paint.Cap.ROUND))
            }
        } else {
            FreeDesignPensExtra.draw(canvas, pts, kind, color, size, a, rng, pass)
        }
    }

    private fun chunkLength(kind: PenKind, size: Float): Float {
        val extraStep = FreeDesignPensExtra.stampStep(kind, size)
        if (extraStep > 0f) return maxOf(extraStep, 26f)
        if (FreeDesignPens3D.isPen3D(kind)) return maxOf(size * 2f, 30f)
        return when (kind) {
            PenKind.DOTTED, PenKind.DASHED, PenKind.HEART, PenKind.STAR, PenKind.FLOWER, PenKind.LEAF,
            PenKind.CIRCLE, PenKind.SQUARE, PenKind.GLITTER, PenKind.SPARKLE, PenKind.PIXEL,
            PenKind.MOSAIC, PenKind.FUR, PenKind.LIGHTNING -> maxOf(size * 1.6f, 26f)
            PenKind.FAN_BRUSH, PenKind.STRIPES, PenKind.FLAT_BRUSH -> maxOf(size * 0.8f, 14f)
            else -> (size * 0.45f).coerceIn(5f, 12f)
        }
    }

    private fun splitChunks(
        points: List<StrokePoint>,
        chunkLen: Float,
        style: PenColorStyle
    ): List<Pair<List<StrokePoint>, Int>> {
        val total = pathLength(points)
        var len = chunkLen.coerceAtLeast(3f)
        if (total / len > 220f) len = total / 220f
        val out = ArrayList<Pair<List<StrokePoint>, Int>>()
        var cur = ArrayList<StrokePoint>()
        cur.add(points[0])
        var acc = 0f
        var startDist = 0f
        var dist = 0f
        for (i in 1 until points.size) {
            val p = points[i]
            val q = points[i - 1]
            val d = hypot((p.x - q.x).toDouble(), (p.y - q.y).toDouble()).toFloat()
            dist += d
            acc += d
            cur.add(p)
            if (acc >= len) {
                out.add(cur to style.colorAt(startDist + acc / 2f))
                cur = ArrayList()
                cur.add(p)
                startDist = dist
                acc = 0f
            }
        }
        if (cur.size >= 2 || out.isEmpty()) out.add(cur to style.colorAt(startDist + acc / 2f))
        return out
    }

    internal fun strokePaint(color: Int, alpha: Int, width: Float, cap: Paint.Cap) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.alpha = alpha.coerceIn(0, 255)
        style = Paint.Style.STROKE
        strokeWidth = width.coerceAtLeast(0.8f)
        strokeCap = cap
        strokeJoin = Paint.Join.ROUND
    }

    internal fun fillPaint(color: Int, alpha: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.alpha = alpha.coerceIn(0, 255)
        style = Paint.Style.FILL
    }

    internal fun smoothPath(points: List<StrokePoint>): Path {
        val path = Path()
        if (points.isEmpty()) return path
        path.moveTo(points[0].x, points[0].y)
        if (points.size == 1) {
            path.lineTo(points[0].x + 0.15f, points[0].y)
            return path
        }
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            path.quadTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
        }
        path.lineTo(points.last().x, points.last().y)
        return path
    }

    private fun jitterPath(points: List<StrokePoint>, amp: Float, rng: Random): Path {
        val j = points.map {
            StrokePoint(it.x + (rng.nextFloat() - 0.5f) * amp, it.y + (rng.nextFloat() - 0.5f) * amp, it.t, it.pressure)
        }
        return smoothPath(j)
    }

    internal fun sample(points: List<StrokePoint>, step: Float): List<StrokePoint> {
        if (points.isEmpty()) return emptyList()
        val out = ArrayList<StrokePoint>()
        var last = points[0]
        out.add(last)
        val s = step.coerceAtLeast(2f)
        for (pt in points) {
            if (hypot((pt.x - last.x).toDouble(), (pt.y - last.y).toDouble()) >= s) {
                out.add(pt)
                last = pt
            }
        }
        if (out.last() !== points.last()) out.add(points.last())
        return out
    }

    internal fun pathLength(points: List<StrokePoint>): Float {
        var n = 0f
        for (i in 1 until points.size) {
            n += hypot((points[i].x - points[i - 1].x).toDouble(), (points[i].y - points[i - 1].y).toDouble()).toFloat()
        }
        return n
    }

    internal fun drawStar(canvas: Canvas, x: Float, y: Float, r: Float, paint: Paint) {
        val path = Path()
        for (i in 0 until 10) {
            val ang = Math.toRadians(-90.0 + i * 36.0)
            val rad = if (i % 2 == 0) r else r * 0.4f
            val px = x + cos(ang).toFloat() * rad
            val py = y + sin(ang).toFloat() * rad
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    internal fun drawHeart(canvas: Canvas, x: Float, y: Float, r: Float, paint: Paint) {
        val path = Path()
        path.moveTo(x, y + r * 0.35f)
        path.cubicTo(x - r * 1.2f, y - r * 0.35f, x - r * 0.5f, y - r * 1.1f, x, y - r * 0.35f)
        path.cubicTo(x + r * 0.5f, y - r * 1.1f, x + r * 1.2f, y - r * 0.35f, x, y + r * 0.35f)
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawFlower(canvas: Canvas, x: Float, y: Float, r: Float, paint: Paint) {
        for (i in 0 until 5) {
            val ang = i * Math.PI * 2 / 5
            canvas.drawCircle(x + cos(ang).toFloat() * r * 0.45f, y + sin(ang).toFloat() * r * 0.45f, r * 0.38f, paint)
        }
        canvas.drawCircle(x, y, r * 0.28f, paint)
    }

    private fun drawLeaf(canvas: Canvas, x: Float, y: Float, r: Float, paint: Paint) {
        val path = Path()
        path.moveTo(x, y - r)
        path.quadTo(x + r, y, x, y + r)
        path.quadTo(x - r, y, x, y - r)
        path.close()
        canvas.drawPath(path, paint)
        val vein = Paint(paint)
        vein.style = Paint.Style.STROKE
        vein.strokeWidth = 1.5f
        vein.alpha = (paint.alpha * 0.7f).toInt()
        canvas.drawLine(x, y - r * 0.7f, x, y + r * 0.7f, vein)
    }
}

data class StrokePoint(
    val x: Float,
    val y: Float,
    val t: Long,
    val pressure: Float = 1f
)

data class DesignStroke(
    val points: MutableList<StrokePoint>,
    val penId: String,
    val color: Int,
    val size: Float,
    val alpha: Int,
    val seed: Int,
    val startTime: Long,
    val group: Int = 0,
    val layerId: Int = 0,
    val style: PenColorStyle = PenColorStyle.solid(color),
    /** شناسهٔ گروه اتصال؛ قطعه‌های هم‌گروه (با قلم‌های مختلف) با هم جابه‌جا می‌شوند. ۰ = متصل نیست. */
    var link: Int = 0,
    /** متریالِ اعمال‌شده روی این ضربه؛ null = قلم عادی. */
    val material: MaterialSpec? = null
) {
    /** چرخش دستیِ قلم سه‌بعدی (ماتریس ۳×۳)؛ null = بدون چرخش اضافه. */
    var rot3d: FloatArray? = null

    /** سه‌بعدی‌سازیِ اعمال‌شده روی این ضربه (برجستگی، ضخامت، چرخش ورق)؛ null = همان حالت عادی. */
    var relief: ReliefSpec? = null

    val endTime: Long get() = points.lastOrNull()?.t ?: startTime
}
