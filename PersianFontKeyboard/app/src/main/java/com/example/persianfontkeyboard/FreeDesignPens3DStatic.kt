package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * ۵۵ قلم سه‌بعدیِ «ثابت» (شناسه‌ها با 3d_ شروع می‌شوند و نوع آن‌ها PenKind.P3D_GEN است).
 *
 * مجموعهٔ قلم‌های Paint 3D قدیمی:
 *  ماژیک، قلم خوشنویسی، قلم‌موی روغنی، آبرنگ، قلم پیکسلی، مداد، مدادشمعی، اسپری
 *  و دو قلم «دودل سه‌بعدی» (لبه‌تیز و لبهٔ نرم)؛ به‌اضافهٔ هشت قلم:
 *  گچ، مهرهٔ مرواریدی، مکعب، ستاره، روبان تخت، طناب دوتاب، نگین و هایلایتر.
 *
 * دوازده قلم تازهٔ «طراحی و نقاشی»:
 *  ذغال طراحی، پاستل روغنی، قلم مرکبی، قلم‌موی تخت، قلم‌موی خشک، کاردک نقاشی،
 *  پاشش رنگ، نقطه‌پردازی، هاشور طراحی، چسب نقاشی، قلم برداری و خط‌چین فنی.
 *
 * ده قلم تازهٔ دیگر برای طراحی و نقاشی:
 *  کنته سپیا، گواش مات، قلم‌موی بادبزنی، غلتک نقاشی، مداد رنگی چوبی، رنگ چکه‌ای،
 *  رنگ روغن ضخیم (امپاستو)، ورق طلا، اسفنج رنگ و قلم نی.
 *
 * ده قلم تازهٔ دیگر:
 *  پنج قلم طراحی و نقاشی: قلم‌موی چینی (سومی‌ای)، گرافیت نرم، موزاییک نقاشی، کلاژ کاغذی و شیشهٔ رنگی؛
 *  پنج قلم سه‌بعدیِ معروف: 3Doodler (قلم چاپ سه‌بعدی)، خاک رس زی‌براش (Clay)، مار و سیم‌ومهرهٔ تیلت‌براش و لوپلی (Low Poly).
 *
 * پنج قلم تازهٔ سه‌بعدیِ معروف:
 *  نئون تیلت‌براش (Neon Tube)، کروم آینه‌ای (Chrome)، بادکنکی (Inflate)، چاپ لایه‌ای (FDM)
 *  و ماینکرافت / وکسل (Voxel). هر پنج «یک تکهٔ پیوسته‌اند»: چهار تای اول لولهٔ جاروب‌شدهٔ بی‌درز و وکسل
 *  یک مشِ واحد از مکعب‌های لبه‌به‌لبه روی شبکه ([FreeDesignVoxelGrid]).
 *
 * رسم «یک‌دست و نرم» ([FreeDesignTube3D]):
 *  - مسیر خام لمس پیش از رسم صاف می‌شود (حذف ریزلرزش + منحنی کاتمول‌رام)، پس زاویه و فاصلهٔ قطعه‌ها روان است.
 *  - قلم‌های پیوسته (ماژیک، دودل نرم/تیز، خوشنویسی، مداد، روبان، طناب، مرکبی، سومی‌ای، 3Doodler، سیم)
 *    به‌جای ده‌ها مهرهٔ جدا، یک لولهٔ جاروب‌شدهٔ بدون درز می‌سازند؛ هایلایتر هم با یک خط شفافِ یک‌دست کشیده می‌شود.
 *  - رسم داخل try/catch است تا هیچ ضربه‌ای برنامه را از کار نیندازد.
 *
 * هر قلم از مش‌های واقعی [Mini3D] ساخته می‌شود (نورپردازی، براقیت و عمق)، ولی هیچ حرکتی ندارد:
 * همهٔ شکل‌ها قطعی‌اند (بدون Random و بدون ساعت انیمیشن)، پس هر بار که ضربه دوباره کشیده شود
 * دقیقاً همان شکل می‌آید.
 *
 * سازگاری با تنظیمات طراحی آزاد:
 *  - رنگ: همهٔ رنگ‌ها از پارامتر color می‌آیند؛ پس رنگ ساده، گرادیان و پالت (که ضربه را تکه‌تکه می‌کنند) کار می‌کنند.
 *    اگر کاربر از آیکون «رنگ قلم» رنگی انتخاب کند، همان رنگ جای رنگ پیش‌فرضِ قلم (Spec.color) می‌نشیند؛
 *    اگر انتخاب نکند، هر قلم با رنگ پیش‌فرض خودش کشیده می‌شود.
 *  - اندازه و شفافیت: از size و a گرفته می‌شوند.
 *  - متریال و سه‌بعدی‌سازی (برجستگی): روی خروجی همین رسم اعمال می‌شوند ([FreeDesignMaterials] و [FreeDesignRelief]).
 *  - چرخش لمسی ([FreeDesign3DRotate]): کل ضربه مثل یک جسم صلب دور مرکز خودش می‌چرخد؛ هم جای قطعه‌ها
 *    و هم خودِ مش‌ها با ماتریس [Mini3D.userRot] می‌چرخند.
 *
 * از طریق [FreeDesignPens3DMore] به بوم و پیش‌نمایش نوار قلم وصل می‌شود.
 */
object FreeDesignPens3DStatic {

    const val PREFIX = "3d_"

    private const val V_MARKER = 0
    private const val V_CALLIGRAPHY = 1
    private const val V_OIL = 2
    private const val V_WATERCOLOR = 3
    private const val V_PIXEL = 4
    private const val V_PENCIL = 5
    private const val V_CRAYON = 6
    private const val V_SPRAY = 7
    private const val V_SHARP = 8
    private const val V_SOFT = 9
    private const val V_CHALK = 10
    private const val V_BEADS = 11
    private const val V_CUBES = 12
    private const val V_STAR = 13
    private const val V_RIBBON = 14
    private const val V_ROPE = 15
    private const val V_GEM = 16
    private const val V_HIGHLIGHT = 17

    // ---- دوازده قلم تازهٔ طراحی و نقاشی
    private const val V_CHARCOAL = 18
    private const val V_PASTEL = 19
    private const val V_INK = 20
    private const val V_FLATBRUSH = 21
    private const val V_DRYBRUSH = 22
    private const val V_KNIFE = 23
    private const val V_SPLATTER = 24
    private const val V_STIPPLE = 25
    private const val V_HATCH = 26
    private const val V_TAPE = 27
    private const val V_VECTOR = 28
    private const val V_DASH = 29

    // ---- ده قلم تازهٔ دیگر برای طراحی و نقاشی
    private const val V_CONTE = 30
    private const val V_GOUACHE = 31
    private const val V_FAN = 32
    private const val V_ROLLER = 33
    private const val V_CPENCIL = 34
    private const val V_DRIP = 35
    private const val V_IMPASTO = 36
    private const val V_GOLDLEAF = 37
    private const val V_SPONGE = 38
    private const val V_REED = 39

    // ---- ده قلم تازه: ۵ قلم طراحی و نقاشی + ۵ قلم سه‌بعدیِ معروف
    private const val V_SUMI = 40
    private const val V_GRAPHITE = 41
    private const val V_MOSAIC = 42
    private const val V_COLLAGE = 43
    private const val V_STAINED = 44
    private const val V_DOODLER = 45
    private const val V_CLAY = 46
    private const val V_SNAKE = 47
    private const val V_WIREBEAD = 48
    private const val V_LOWPOLY = 49

    // ---- پنج قلم تازهٔ سه‌بعدیِ معروف
    private const val V_NEON = 50
    private const val V_CHROME = 51
    private const val V_INFLATE = 52
    private const val V_FDM = 53
    private const val V_VOXEL = 54

    // ---- چهار قلم طبیعت (از موتور مشترک FreeDesignNatureArt با نورپردازی و سایهٔ سه‌بعدی، بدون حرکت)
    private const val V_TREE_RAIN = 55
    private const val V_TREE_LEAF = 56
    private const val V_TREE_BRANCH = 57
    private const val V_TREE_LEAFY = 58
    private const val V_TREE_SNOW = 59
    private const val V_TREE_BLOSSOM = 60
    private const val V_TREE_AUTUMN = 61
    private const val V_TREE_STORM = 62

    /** مش کمکی (فقط داخلی): دستهٔ باریک قلم برداری؛ در فهرست قلم‌ها نیست. */
    private const val V_HANDLE = 100

    /** مش کمکی (فقط داخلی): دُم کشیدهٔ قطرهٔ رنگ چکه‌ای؛ در فهرست قلم‌ها نیست. */
    private const val V_DRIPTAIL = 101

    class Spec(val id: String, val title: String, val color: Int, val variant: Int)

    private fun sp(id: String, title: String, c: Long, v: Int) = Spec(PREFIX + id, title, c.toInt(), v)

    val specs: List<Spec> = listOf(
        sp("marker", AppLang.t("ماژیک", "Marker"), 0xFFE53935, V_MARKER),
        sp("calligraphy", AppLang.t("قلم خوشنویسی", "Calligraphy pen"), 0xFF283593, V_CALLIGRAPHY),
        sp("oil", AppLang.t("قلم‌موی روغنی", "Oil brush"), 0xFFFF8F00, V_OIL),
        sp("watercolor", AppLang.t("آبرنگ", "Watercolor"), 0xFF29B6F6, V_WATERCOLOR),
        sp("pixel", AppLang.t("قلم پیکسلی", "Pixel pen"), 0xFF43A047, V_PIXEL),
        sp("pencil", AppLang.t("مداد", "Pencil"), 0xFF616161, V_PENCIL),
        sp("crayon", AppLang.t("مدادشمعی", "Crayon"), 0xFFAB47BC, V_CRAYON),
        sp("spray", AppLang.t("اسپری", "Spray"), 0xFFEC407A, V_SPRAY),
        sp("doodle_sharp", AppLang.t("دودل لبه‌تیز", "Doodle (sharp edge)"), 0xFF00ACC1, V_SHARP),
        sp("doodle_soft", AppLang.t("دودل لبهٔ نرم", "Doodle (soft edge)"), 0xFFFF7043, V_SOFT),
        sp("chalk", AppLang.t("گچ", "Chalk"), 0xFFECEFF1, V_CHALK),
        sp("pearls", AppLang.t("مهرهٔ مرواریدی", "Pearl bead"), 0xFFF8BBD0, V_BEADS),
        sp("cubes", AppLang.t("مکعب", "Cube"), 0xFF5C6BC0, V_CUBES),
        sp("stars", AppLang.t("ستاره", "Star"), 0xFFFFCA28, V_STAR),
        sp("ribbon", AppLang.t("روبان تخت", "Flat ribbon"), 0xFFD81B60, V_RIBBON),
        sp("rope", AppLang.t("طناب دوتاب", "Twisted rope"), 0xFFA1887F, V_ROPE),
        sp("gems", AppLang.t("نگین", "Gem"), 0xFF26C6DA, V_GEM),
        sp("highlighter", AppLang.t("هایلایتر", "Highlighter"), 0xFFFFEB3B, V_HIGHLIGHT),
        // ---- دوازده قلم تازهٔ طراحی و نقاشی
        sp("charcoal", AppLang.t("ذغال طراحی", "Sketch charcoal"), 0xFF37474F, V_CHARCOAL),
        sp("pastel", AppLang.t("پاستل روغنی", "Oil pastel"), 0xFF9CCC65, V_PASTEL),
        sp("ink", AppLang.t("قلم مرکبی", "Ink pen"), 0xFF1A1A2E, V_INK),
        sp("flatbrush", AppLang.t("قلم‌موی تخت", "Flat brush"), 0xFF1E88E5, V_FLATBRUSH),
        sp("drybrush", AppLang.t("قلم‌موی خشک", "Dry brush"), 0xFF6D4C41, V_DRYBRUSH),
        sp("knife", AppLang.t("کاردک نقاشی", "Palette knife"), 0xFFC62828, V_KNIFE),
        sp("splatter", AppLang.t("پاشش رنگ", "Paint splatter"), 0xFF00897B, V_SPLATTER),
        sp("stipple", AppLang.t("نقطه‌پردازی", "Stippling"), 0xFF7E57C2, V_STIPPLE),
        sp("hatch", AppLang.t("هاشور طراحی", "Sketch hatching"), 0xFF263238, V_HATCH),
        sp("tape", AppLang.t("چسب نقاشی", "Painter's tape"), 0xFF80CBC4, V_TAPE),
        sp("vector", AppLang.t("قلم برداری", "Engraving pen"), 0xFF2979FF, V_VECTOR),
        sp("dashline", AppLang.t("خط‌چین فنی", "Technical dashed line"), 0xFFEF6C00, V_DASH),
        // ---- ده قلم تازهٔ دیگر برای طراحی و نقاشی
        sp("conte", AppLang.t("کنته سپیا", "Sepia conté"), 0xFF8D5524, V_CONTE),
        sp("gouache", AppLang.t("گواش مات", "Matte gouache"), 0xFFF4511E, V_GOUACHE),
        sp("fanbrush", AppLang.t("قلم‌موی بادبزنی", "Fan brush"), 0xFF2E7D32, V_FAN),
        sp("roller", AppLang.t("غلتک نقاشی", "Paint roller"), 0xFF6A1B9A, V_ROLLER),
        sp("colorpencil", AppLang.t("مداد رنگی چوبی", "Wooden colored pencil"), 0xFFFF9800, V_CPENCIL),
        sp("drip", AppLang.t("رنگ چکه‌ای", "Dripping paint"), 0xFF1565C0, V_DRIP),
        sp("impasto", AppLang.t("رنگ روغن ضخیم", "Thick oil paint (impasto)"), 0xFFAD1457, V_IMPASTO),
        sp("goldleaf", AppLang.t("ورق طلا", "Gold leaf"), 0xFFFFC107, V_GOLDLEAF),
        sp("sponge", AppLang.t("اسفنج رنگ", "Paint sponge"), 0xFF7986CB, V_SPONGE),
        sp("reed", AppLang.t("قلم نی", "Reed pen"), 0xFF8D6E63, V_REED),
        // ---- پنج قلم تازهٔ طراحی و نقاشی
        sp("sumi", AppLang.t("قلم‌موی چینی (سومی‌ای)", "Chinese brush (sumi-e)"), 0xFF212121, V_SUMI),
        sp("graphite", AppLang.t("گرافیت نرم 6B", "Soft graphite 6B"), 0xFF455A64, V_GRAPHITE),
        sp("mosaic", AppLang.t("موزاییک نقاشی", "Painting mosaic"), 0xFF00838F, V_MOSAIC),
        sp("collage", AppLang.t("کلاژ کاغذی", "Paper collage"), 0xFFEF5350, V_COLLAGE),
        sp("stainedglass", AppLang.t("شیشهٔ رنگی (ویترای)", "Stained glass (vitrail)"), 0xFF7B1FA2, V_STAINED),
        // ---- پنج قلم سه‌بعدیِ معروف
        sp("doodler3d", AppLang.t("قلم 3Doodler (چاپ سه‌بعدی)", "3Doodler pen (3D printing)"), 0xFF00C853, V_DOODLER),
        sp("claybuild", AppLang.t("خاک رس زی‌براش (ZBrush Clay)", "ZBrush Clay"), 0xFFB5651D, V_CLAY),
        sp("snake", AppLang.t("مار تیلت‌براش (Tilt Brush Snake)", "Tilt Brush Snake"), 0xFF26A69A, V_SNAKE),
        sp("wirebead", AppLang.t("سیم و مهره تیلت‌براش (Wire)", "Tilt Brush Wire and bead"), 0xFFFFA000, V_WIREBEAD),
        sp("lowpoly", AppLang.t("لوپلی (Low Poly)", "Low Poly"), 0xFF42A5F5, V_LOWPOLY),
        // ---- پنج قلم تازهٔ سه‌بعدیِ معروف
        sp("neontube", AppLang.t("نئون تیلت‌براش (Neon Tube)", "Tilt Brush Neon Tube"), 0xFF00E5FF, V_NEON),
        sp("chrome", AppLang.t("کروم آینه‌ای (Chrome)", "Mirror Chrome"), 0xFFB0BEC5, V_CHROME),
        sp("inflate", AppLang.t("بادکنکی (Inflate)", "Inflate (balloon)"), 0xFFFF4081, V_INFLATE),
        sp("fdm", AppLang.t("چاپ لایه‌ای (FDM)", "Layered print (FDM)"), 0xFFFF6D00, V_FDM),
        sp("voxel", AppLang.t("ماینکرافت / وکسل (Voxel)", "Minecraft / Voxel"), 0xFF66BB6A, V_VOXEL),
        // ---- چهار قلم طبیعت
        sp("rain", AppLang.t("باران", "Rain"), 0xFF4FC3F7, V_TREE_RAIN),
        sp("tree_leaf", AppLang.t("برگ درخت", "Tree leaf"), 0xFF43A047, V_TREE_LEAF),
        sp("tree_branch", AppLang.t("شاخهٔ درخت (بدون برگ)", "Tree branch (bare)"), 0xFF795548, V_TREE_BRANCH),
        sp("tree_branch_leafy", AppLang.t("شاخهٔ درخت (با برگ)", "Tree branch (with leaves)"), 0xFF6D4C41, V_TREE_LEAFY),
        sp("snow_cloud", AppLang.t("برف‌بار", "Snowfall"), 0xFFB3E5FC, V_TREE_SNOW),
        sp("tree_blossom", AppLang.t("شاخهٔ شکوفه", "Blossom branch"), 0xFFF48FB1, V_TREE_BLOSSOM),
        sp("tree_autumn", AppLang.t("شاخهٔ پاییزی", "Autumn branch"), 0xFF6D4C41, V_TREE_AUTUMN),
        sp("storm_rain", AppLang.t("باران و صاعقه", "Rain and lightning"), 0xFF64B5F6, V_TREE_STORM)
    )

    private val byId: Map<String, Spec> = specs.associateBy { it.id }

    /** قلم‌های سه‌بعدیِ ثابتِ ترند (tr3_*) هم از راه [FreeDesignPensTrendDock] در تب «سه‌بعدی ثابت» می‌آیند. */
    fun has(id: String): Boolean = byId.containsKey(id) || FreeDesignPensTrendDock.isStatic3D(id)

    /** مدخل‌های کاتالوگ برای FreeDesignPens. */
    val pens: List<DesignPen> = specs.map {
        DesignPen(it.id, AppLang.t("سه‌بعدی: ${it.title}", "3D: ${it.title}"), PenKind.P3D_GEN, it.color)
    }

    // ---------------------------------------------------------------- مش‌ها

    private val NO = IntArray(0)
    private val meshCache = HashMap<Int, Mini3D.Mesh>()

    private fun mesh(v: Int): Mini3D.Mesh = synchronized(meshCache) {
        meshCache.getOrPut(v) { buildMesh(v) }
    }

    private fun buildMesh(v: Int): Mini3D.Mesh = when (v) {
        // کپسول براق (محور Y)
        V_MARKER -> Mini3D.lathe(
            floatArrayOf(0f, -0.62f, 0.22f, -0.5f, 0.3f, -0.3f, 0.3f, 0.3f, 0.22f, 0.5f, 0f, 0.62f), NO, 8
        )
        // نوک تخت خوشنویسی
        V_CALLIGRAPHY -> Mini3D.box(1f, 0.2f, 0.34f)
        // لکهٔ رنگ روغنی: کرهٔ له‌شده
        V_OIL -> Mini3D.sphere(1f, 0f, 8).moved(sy = 0.5f)
        // قرص نازک آبرنگ
        V_WATERCOLOR -> Mini3D.lathe(floatArrayOf(0f, 0.14f, 1f, 0.1f, 1f, -0.1f, 0f, -0.14f), NO, 14)
        // مکعب پیکسل (وکسل)
        V_PIXEL -> Mini3D.box(1f, 1f, 1f)
        // میلهٔ شش‌ضلعی مداد با دو سر نوک‌دار
        V_PENCIL -> Mini3D.lathe(floatArrayOf(0f, -0.7f, 0.2f, -0.5f, 0.2f, 0.5f, 0f, 0.7f), NO, 6)
        // کلوخهٔ موم
        V_CRAYON -> Mini3D.lathe(floatArrayOf(0f, -0.55f, 0.3f, -0.5f, 0.34f, 0f, 0.3f, 0.5f, 0f, 0.55f), NO, 7)
        // قطرهٔ اسپری (کرهٔ کم‌وجه)
        V_SPRAY -> Mini3D.lathe(
            floatArrayOf(0f, -1f, 0.707f, -0.707f, 1f, 0f, 0.707f, 0.707f, 0f, 1f), NO, 8
        )
        // منشور لوزی‌مقطع: یال تیز در وسط
        V_SHARP -> Mini3D.lathe(floatArrayOf(0f, -0.62f, 0.4f, -0.62f, 0.4f, 0.62f, 0f, 0.62f), NO, 4)
        // گچ: کلوخهٔ پهن و مات
        V_CHALK -> Mini3D.lathe(floatArrayOf(0f, -0.35f, 0.45f, -0.3f, 0.5f, 0f, 0.45f, 0.3f, 0f, 0.35f), NO, 7)
        V_BEADS -> Mini3D.sphere(1f, 0f, 10)
        V_CUBES -> Mini3D.box(1f, 1f, 1f)
        // ستارهٔ پنج‌پر
        V_STAR -> Mini3D.lathe(floatArrayOf(0f, -0.8f, 0.55f, 0f, 0f, 0.8f), NO, 5)
        // نوار تخت و نازک
        V_RIBBON -> Mini3D.box(1.6f, 0.08f, 0.7f)
        // دانهٔ طناب (همان قطرهٔ کم‌وجه)
        V_ROPE -> mesh(V_SPRAY)
        // نگین تراش‌خورده
        V_GEM -> Mini3D.lathe(floatArrayOf(0f, -0.8f, 0.6f, 0f, 0.4f, 0.3f, 0f, 0.3f), NO, 8)
        // نوک تخت و نازک هایلایتر
        V_HIGHLIGHT -> Mini3D.box(1f, 0.1f, 0.3f)
        // ---- دوازده قلم تازهٔ طراحی و نقاشی
        // تکهٔ ذغال: شاخهٔ پنج‌وجهی و ناصاف
        V_CHARCOAL -> Mini3D.lathe(
            floatArrayOf(0f, -0.55f, 0.26f, -0.42f, 0.38f, -0.1f, 0.3f, 0.28f, 0.2f, 0.46f, 0f, 0.55f), NO, 5
        )
        // میلهٔ پاستل: استوانهٔ کوتاه با سرهای گرد
        V_PASTEL -> Mini3D.lathe(
            floatArrayOf(0f, -0.6f, 0.3f, -0.55f, 0.36f, -0.4f, 0.36f, 0.4f, 0.3f, 0.55f, 0f, 0.6f), NO, 8
        )
        // قطرهٔ مرکب
        V_INK -> Mini3D.sphere(1f, 0f, 8)
        // رشتهٔ مو در قلم‌موی تخت
        V_FLATBRUSH -> Mini3D.box(1f, 0.2f, 0.12f)
        // رشتهٔ نازک قلم‌موی خشک
        V_DRYBRUSH -> Mini3D.box(1f, 0.1f, 0.08f)
        // تیغهٔ کاردک: تختهٔ پهن و کم‌ضخامت
        V_KNIFE -> Mini3D.box(1.5f, 0.16f, 0.7f)
        // قطرهٔ کشیدهٔ پاشش رنگ (در جهت پاشش کشیده می‌شود)
        V_SPLATTER -> Mini3D.sphere(1f, 0f, 8).moved(sx = 1.6f)
        // نقطهٔ ریز (گوی کم‌وجه برای سبک بودن)
        V_STIPPLE -> Mini3D.lathe(floatArrayOf(0f, -1f, 0.7f, -0.7f, 1f, 0f, 0.7f, 0.7f, 0f, 1f), NO, 6)
        // خط هاشور: میلهٔ نازک
        V_HATCH -> Mini3D.lathe(floatArrayOf(0f, -0.5f, 0.07f, -0.5f, 0.07f, 0.5f, 0f, 0.5f), NO, 6)
        // نوار چسب: تختهٔ پهن و بسیار نازک
        V_TAPE -> Mini3D.box(1f, 0.46f, 0.04f)
        // نقطهٔ لنگر
        V_VECTOR -> Mini3D.box(1f, 1f, 1f)
        // دانهٔ خط‌چین
        V_DASH -> Mini3D.sphere(1f, 0f, 8)
        // ---- ده قلم تازهٔ دیگر
        // میلهٔ کنته: منشور چهارگوش
        V_CONTE -> Mini3D.box(1f, 0.42f, 0.42f)
        // لکهٔ گواش: گنبد کم‌ارتفاع و مات
        V_GOUACHE -> Mini3D.lathe(
            floatArrayOf(0f, -0.1f, 1f, -0.1f, 1f, 0f, 0.86f, 0.14f, 0.5f, 0.26f, 0f, 0.3f), NO, 10
        )
        // رشتهٔ مو در قلم‌موی بادبزنی: میلهٔ نازک با سر نوک‌دار
        V_FAN -> Mini3D.lathe(floatArrayOf(0f, -0.55f, 0.07f, -0.45f, 0.09f, 0.2f, 0.04f, 0.5f, 0f, 0.56f), NO, 5)
        // استوانهٔ غلتک با لبه‌های گرد (محور Y)
        V_ROLLER -> Mini3D.lathe(
            floatArrayOf(0f, -0.5f, 0.3f, -0.5f, 0.36f, -0.45f, 0.36f, 0.45f, 0.3f, 0.5f, 0f, 0.5f), NO, 10
        )
        // مداد رنگی شش‌ضلعی: ته، بدنه، چوب تراشیده (رنگ ثابت) و نوک مغزی (رنگ قلم)؛ نوک در جهت +Y
        V_CPENCIL -> Mini3D.lathe(
            floatArrayOf(0f, -0.62f, 0.28f, -0.6f, 0.28f, 0.4f, 0.09f, 0.68f, 0f, 0.82f),
            intArrayOf(0, 0, 0xFFE2B77C.toInt(), 0), 6
        )
        // کلوخهٔ رنگ چکه‌ای
        V_DRIP -> Mini3D.sphere(1f, 0f, 8)
        // دُم قطره: حبابِ پایین و ساقهٔ باریک بالا (بالای دُم روی کلوخه می‌نشیند)
        V_DRIPTAIL -> Mini3D.lathe(
            floatArrayOf(0f, -1f, 0.17f, -0.92f, 0.2f, -0.76f, 0.12f, -0.55f, 0.06f, -0.3f, 0.06f, 0.5f, 0f, 0.52f), NO, 7
        )
        // رشتهٔ رنگ غلیظ از تیوب: استوانهٔ دندانه‌دار
        V_IMPASTO -> Mini3D.lathe(
            floatArrayOf(
                0f, -0.6f, 0.3f, -0.55f, 0.4f, -0.42f, 0.32f, -0.28f, 0.42f, -0.14f, 0.32f, 0f,
                0.42f, 0.14f, 0.32f, 0.28f, 0.4f, 0.42f, 0.3f, 0.55f, 0f, 0.6f
            ), NO, 7
        )
        // تکهٔ ورق طلا: صفحهٔ شش‌ضلعی بسیار نازک
        V_GOLDLEAF -> Mini3D.lathe(floatArrayOf(0f, 0.04f, 0.5f, 0.04f, 0.5f, -0.04f, 0f, -0.04f), NO, 6)
        // برجستگی اسفنج
        V_SPONGE -> Mini3D.sphere(1f, 0f, 7)
        // ساقهٔ نی با دو گره (گره‌ها قهوه‌ایِ تیره)
        V_REED -> Mini3D.lathe(
            floatArrayOf(
                0f, -0.6f, 0.17f, -0.58f, 0.17f, -0.24f, 0.22f, -0.2f, 0.22f, -0.14f, 0.17f, -0.1f,
                0.17f, 0.28f, 0.22f, 0.32f, 0.22f, 0.38f, 0.17f, 0.42f, 0.17f, 0.54f, 0f, 0.6f
            ),
            intArrayOf(0, 0, 0xFF4E342E.toInt(), 0xFF4E342E.toInt(), 0xFF4E342E.toInt(), 0,
                0xFF4E342E.toInt(), 0xFF4E342E.toInt(), 0xFF4E342E.toInt(), 0, 0), 8
        )
        // ---- ده قلم تازه
        // سر قلم‌موی چینی: قطرهٔ کشیده با شکم پهن
        V_SUMI -> Mini3D.lathe(
            floatArrayOf(0f, -0.62f, 0.1f, -0.5f, 0.3f, -0.15f, 0.3f, 0.1f, 0.14f, 0.4f, 0f, 0.62f), NO, 8
        )
        // لکهٔ گرافیت: تختهٔ بسیار نازک
        V_GRAPHITE -> Mini3D.box(1f, 0.05f, 0.55f)
        // کاشی موزاییک: مکعب‌مستطیل کم‌ضخامت
        V_MOSAIC -> Mini3D.box(1f, 1f, 0.3f)
        // تکهٔ کاغذ: قرص پنج‌ضلعی نازک
        V_COLLAGE -> Mini3D.lathe(floatArrayOf(0f, 0.03f, 0.55f, 0.03f, 0.55f, -0.03f, 0f, -0.03f), NO, 5)
        // تکهٔ شیشه: عدسی شش‌ضلعی
        V_STAINED -> Mini3D.lathe(floatArrayOf(0f, 0.12f, 0.55f, 0.06f, 0.55f, -0.06f, 0f, -0.12f), NO, 6)
        // قطعهٔ رشتهٔ پلاستیکی 3Doodler: استوانهٔ سر گرد
        V_DOODLER -> Mini3D.lathe(
            floatArrayOf(0f, -0.55f, 0.2f, -0.5f, 0.26f, -0.3f, 0.26f, 0.3f, 0.2f, 0.5f, 0f, 0.55f), NO, 8
        )
        // رشتهٔ خاک رس: کرهٔ کشیده و له‌شده
        V_CLAY -> Mini3D.sphere(1f, 0f, 8).moved(sx = 1.5f, sy = 0.55f, sz = 0.9f)
        // فلس مار: سپر شش‌ضلعی کم‌ارتفاع
        V_SNAKE -> Mini3D.lathe(floatArrayOf(0f, 0.22f, 0.5f, 0.05f, 0.5f, -0.05f, 0f, -0.05f), NO, 6)
        // قطعهٔ سیم: میلهٔ باریک
        V_WIREBEAD -> Mini3D.lathe(floatArrayOf(0f, -0.5f, 0.07f, -0.5f, 0.07f, 0.5f, 0f, 0.5f), NO, 6)
        // بلور لوپلی: منشور پنج‌وجهی تیز
        V_LOWPOLY -> Mini3D.lathe(floatArrayOf(0f, -0.75f, 0.5f, -0.15f, 0.4f, 0.3f, 0f, 0.75f), NO, 5)
        // دستهٔ باریک نقطهٔ لنگر
        V_HANDLE -> Mini3D.lathe(floatArrayOf(0f, -0.5f, 0.025f, -0.5f, 0.025f, 0.5f, 0f, 0.5f), NO, 5)
        // گوی باد‌کرده
        else -> Mini3D.sphere(1f, 0f, 9)
    }

    // ---------------------------------------------------------------- ابزارها

    /** عدد شبه‌تصادفی پایدار بین ۰ و ۱ برای شمارهٔ i و کلید k. */
    private fun hr(i: Int, k: Int): Float {
        var h = i * 374761393 + k * 668265263 + 0x1B873593
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    private fun shade(c: Int, v: Float, s: Float = 1f): Int = FreeDesignPens3D.shade(c, v, s)

    private fun hueShift(c: Int, deg: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    /** یک قطعهٔ سه‌بعدی روی بوم؛ x/y/z پس از چرخش کاربر عوض می‌شوند. */
    private class Stamp(
        var x: Float,
        var y: Float,
        val ez: Float,
        val mesh: Mini3D.Mesh,
        val spin: Float,
        val tilt: Float,
        val roll: Float,
        val scale: Float,
        val color: Int,
        val alpha: Int,
        val gloss: Float,
        val shadowR: Float
    ) {
        var z: Float = ez

        /** مسیر سایهٔ پیوسته (x0,y0,x1,y1,…) برای قلم‌های لوله‌ای؛ null = سایهٔ بیضی‌شکل عادی. */
        var shadowPts: FloatArray? = null
        var shadowW: Float = 0f
    }

    /**
     * رسم قطعه‌ها: سایه‌ها، سپس مش‌ها از عقب به جلو.
     * اگر کاربر ضربه را چرخانده باشد ([Mini3D.userRot])، جای قطعه‌ها هم دور مرکز ضربه می‌چرخد
     * (مرکز را [Mini3D.rotCenter] می‌دهد تا تکه‌های رنگی یک ضربه دور یک مرکز بچرخند).
     */
    private fun render(canvas: Canvas, pts: List<StrokePoint>, list: List<Stamp>, shadowA: Int) {
        if (list.isEmpty()) return
        val ur = Mini3D.userRot.get()
        if (ur != null && ur.size >= 9) {
            val rc = Mini3D.rotCenter.get()
            val cx: Float
            val cy: Float
            if (rc != null && rc.size >= 2) {
                cx = rc[0]
                cy = rc[1]
            } else {
                var x0 = Float.MAX_VALUE
                var y0 = Float.MAX_VALUE
                var x1 = -Float.MAX_VALUE
                var y1 = -Float.MAX_VALUE
                for (p in pts) {
                    if (p.x < x0) x0 = p.x
                    if (p.x > x1) x1 = p.x
                    if (p.y < y0) y0 = p.y
                    if (p.y > y1) y1 = p.y
                }
                cx = (x0 + x1) / 2f
                cy = (y0 + y1) / 2f
            }
            for (s in list) {
                val vx = s.x - cx
                val vy = -(s.y - cy)
                val fx = ur[0] * vx + ur[1] * vy
                val fy = ur[3] * vx + ur[4] * vy
                val fz = ur[6] * vx + ur[7] * vy
                s.x = cx + fx
                s.y = cy - fy
                s.z = s.ez + fz
            }
        }
        val rotated = ur != null
        val order = list.sortedBy { it.z }
        if (!rotated) {
            for (s in order) {
                val pp = s.shadowPts ?: continue
                drawTubeShadow(canvas, pp, s.shadowW, s.alpha)
            }
        }
        if (shadowA > 0) {
            val sp = FreeDesignPens3D.fill(Color.BLACK, shadowA)
            for (s in order) {
                if (s.shadowR <= 0f) continue
                val k = if (rotated) (1f + s.z * 0.0009f).coerceIn(0.6f, 1.5f) else 1f
                val r = s.shadowR * k
                canvas.drawOval(RectF(s.x - r, s.y + r * 0.45f, s.x + r, s.y + r * 0.95f), sp)
            }
        }
        for (s in order) {
            val k = if (rotated) (1f + s.z * 0.0009f).coerceIn(0.6f, 1.5f) else 1f
            Mini3D.draw(canvas, s.mesh, s.x, s.y, s.scale * k, s.spin, s.tilt, s.roll, s.color, s.alpha, s.gloss)
        }
    }

    // ---------------------------------------------------------------- لوله‌های پیوسته

    private val T = FreeDesignTube3D

    /** بدون چرخش لمسی فقط نیمهٔ رو به بیننده ساخته می‌شود (سبک‌تر)؛ با چرخش لولهٔ کامل لازم است. */
    private fun tubeHalf(): Boolean = Mini3D.userRot.get() == null

    /** لولهٔ ساخته‌شده را (مثل یک قطعهٔ بزرگ) به فهرست قطعه‌ها می‌افزاید؛ سایه هم پیوسته است. */
    private fun addTube(
        out: ArrayList<Stamp>, sp: FreeDesignTube3D.Spine, mesh: Mini3D.Mesh,
        color: Int, a: Int, gloss: Float, shadowW: Float
    ) {
        val st = Stamp(sp.cx, sp.cy, 0f, mesh, 0f, 0f, 0f, sp.sc, color, a, gloss, 0f)
        if (shadowW > 0f) {
            st.shadowPts = sp.polyline()
            st.shadowW = shadowW
        }
        out.add(st)
    }

    /** سایهٔ پیوستهٔ لوله: یک خط نرمِ گرد‌سر که کمی پایین‌راست مسیر می‌افتد (یک‌دست، بدون لکه). */
    private fun drawTubeShadow(canvas: Canvas, pp: FloatArray, w: Float, alpha: Int) {
        if (pp.size < 4) return
        val path = Path()
        path.moveTo(pp[0], pp[1])
        var i = 2
        while (i + 1 < pp.size) {
            path.lineTo(pp[i], pp[i + 1])
            i += 2
        }
        canvas.save()
        canvas.translate(w * 0.12f, w * 0.38f)
        canvas.drawPath(path, FreeDesignPens3D.stroke(Color.BLACK, (alpha * 0.16f).toInt(), w * 0.9f, Paint.Cap.ROUND))
        canvas.restore()
    }

    /**
     * هایلایتر: یک نوار پهن و شفافِ پیوسته. چون کل مسیر با «یک» خط کشیده می‌شود، شفافیتش همه‌جا یکسان است
     * (قطعه‌های روی‌هم قبلاً راه‌راه و ناهمگن می‌شدند).
     */
    private fun drawHighlighter(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int) {
        val pp = FreeDesignTube3D.projected(pts)
        val path = Path()
        path.moveTo(pp[0], pp[1])
        var i = 2
        while (i + 1 < pp.size) {
            path.lineTo(pp[i], pp[i + 1])
            i += 2
        }
        val al = (a * 0.3f).toInt().coerceAtLeast(8).coerceAtMost(a)
        canvas.drawPath(path, FreeDesignPens3D.stroke(color, al, s * 1.4f, Paint.Cap.ROUND))
    }

    // ---------------------------------------------------------------- رسم اصلی

    private fun natureHue(c: Int, deg: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    /**
     * باران، برگ و شاخه: مسیر لمس صاف و (در صورت چرخش لمسی کاربر) به صفحه افکنده می‌شود،
     * سپس موتور مشترک با حالت سه‌بعدی (سایه، حجم، نور) و یک لحظهٔ ثابت می‌کشد.
     */
    private fun drawNature(canvas: Canvas, rawPts: List<StrokePoint>, spec: Spec, color: Int, size: Float, a: Int) {
        val sm = FreeDesignTube3D.smooth(rawPts)
        val pp = FreeDesignTube3D.projected(sm)
        val pts = ArrayList<StrokePoint>(sm.size)
        for (i in sm.indices) pts.add(StrokePoint(pp[i * 2], pp[i * 2 + 1], sm[i].t, sm[i].pressure))
        val s = max(size, 2f)
        val alpha = a.coerceIn(0, 255)
        val t = FreeDesignNatureArt.STATIC_TIME
        val isDefault = color == spec.color
        when (spec.variant) {
            V_TREE_RAIN -> FreeDesignNatureArt.rain(canvas, pts, color, 0xFFB0BEC5.toInt(), s, alpha, t, true)
            V_TREE_LEAF -> FreeDesignNatureArt.leaves(canvas, pts, color, natureHue(color, 30f), s, alpha, t, true)
            V_TREE_BRANCH -> FreeDesignNatureArt.branch(canvas, pts, color, color, s, alpha, t, true, false)
            V_TREE_SNOW -> FreeDesignNatureArt.rain(canvas, pts, color, 0xFFCFD8DC.toInt(), s, alpha, t, true, FreeDesignNatureArt.MODE_SNOW)
            V_TREE_STORM -> FreeDesignNatureArt.rain(canvas, pts, color, 0xFF90A4AE.toInt(), s, alpha, t, true, FreeDesignNatureArt.MODE_STORM)
            V_TREE_BLOSSOM -> FreeDesignNatureArt.branch(canvas, pts, 0xFF5D4037.toInt(), 0xFF66BB6A.toInt(), s, alpha, t, true, true, 1, color, false)
            V_TREE_AUTUMN -> FreeDesignNatureArt.branch(canvas, pts, color, 0xFFE65100.toInt(), s, alpha, t, true, true, 3, 0, true)
            else -> FreeDesignNatureArt.branch(
                canvas, pts, color, if (isDefault) 0xFF4CAF50.toInt() else natureHue(color, 80f), s, alpha, t, true, true
            )
        }
    }

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, a: Int) {
        if (pts.isEmpty()) return
        // رسم هرگز نباید بوم یا برنامه را از کار بیندازد (مثلاً کمبود حافظه در ضربهٔ بسیار بلند)
        try {
            drawInner(canvas, pts, pen, color, size, a)
        } catch (e: Exception) {
            // این ضربه نادیده گرفته می‌شود
        } catch (e: OutOfMemoryError) {
            // این ضربه نادیده گرفته می‌شود
        }
    }

    private fun drawInner(canvas: Canvas, rawPts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, a: Int) {
        val spec = byId[pen.id]
        if (spec == null) {
            // قلم سه‌بعدیِ ثابتِ ترند (tr3_*): رسمش در FreeDesignPensTrend است
            FreeDesignPensTrendDock.draw(canvas, rawPts, pen, color, size, a)
            return
        }
        if (spec.variant >= V_TREE_RAIN) {
            drawNature(canvas, rawPts, spec, color, size, a)
            return
        }
        // مسیر خام لمس لرزش و نقطهٔ نامنظم دارد؛ همهٔ قلم‌ها روی مسیر صاف‌شده رسم می‌شوند
        val pts = FreeDesignTube3D.smooth(rawPts)
        val s = max(size, 2f)
        val alpha = a.coerceIn(0, 255)
        val out = ArrayList<Stamp>()
        val shadow = when (spec.variant) {
            V_MARKER -> marker(out, pts, color, s, alpha)
            V_CALLIGRAPHY -> calligraphy(out, pts, color, s, alpha)
            V_OIL -> oil(out, pts, color, s, alpha)
            V_WATERCOLOR -> watercolor(out, pts, color, s, alpha)
            V_PIXEL -> pixel(out, pts, color, s, alpha)
            V_PENCIL -> pencil(out, pts, color, s, alpha)
            V_CRAYON -> crayon(out, pts, color, s, alpha)
            V_SPRAY -> spray(out, pts, color, s, alpha)
            V_SHARP -> sharp(out, pts, color, s, alpha)
            V_CHALK -> chalk(out, pts, color, s, alpha)
            V_BEADS -> pearls(out, pts, color, s, alpha)
            V_CUBES -> cubes(out, pts, color, s, alpha)
            V_STAR -> stars(out, pts, color, s, alpha)
            V_RIBBON -> ribbon(out, pts, color, s, alpha)
            V_ROPE -> rope(out, pts, color, s, alpha)
            V_GEM -> gems(out, pts, color, s, alpha)
            V_HIGHLIGHT -> {
                drawHighlighter(canvas, pts, color, s, alpha)
                return
            }
            V_CHARCOAL -> charcoal(out, pts, color, s, alpha)
            V_PASTEL -> pastel(out, pts, color, s, alpha)
            V_INK -> ink(out, pts, color, s, alpha)
            V_FLATBRUSH -> flatBrush(out, pts, color, s, alpha)
            V_DRYBRUSH -> dryBrush(out, pts, color, s, alpha)
            V_KNIFE -> knife(out, pts, color, s, alpha)
            V_SPLATTER -> splatter(out, pts, color, s, alpha)
            V_STIPPLE -> stipple(out, pts, color, s, alpha)
            V_HATCH -> hatch(out, pts, color, s, alpha)
            V_TAPE -> tape(out, pts, color, s, alpha)
            V_VECTOR -> vector(out, pts, color, s, alpha)
            V_DASH -> dashLine(out, pts, color, s, alpha)
            V_CONTE -> conte(out, pts, color, s, alpha)
            V_GOUACHE -> gouache(out, pts, color, s, alpha)
            V_FAN -> fanBrush(out, pts, color, s, alpha)
            V_ROLLER -> roller(out, pts, color, s, alpha)
            V_CPENCIL -> colorPencil(out, pts, color, s, alpha)
            V_DRIP -> drip(out, pts, color, s, alpha)
            V_IMPASTO -> impasto(out, pts, color, s, alpha)
            V_GOLDLEAF -> goldLeaf(out, pts, color, s, alpha)
            V_SPONGE -> sponge(out, pts, color, s, alpha)
            V_REED -> reed(out, pts, color, s, alpha)
            V_SUMI -> sumi(out, pts, color, s, alpha)
            V_GRAPHITE -> graphite(out, pts, color, s, alpha)
            V_MOSAIC -> mosaic(out, pts, color, s, alpha)
            V_COLLAGE -> collage(out, pts, color, s, alpha)
            V_STAINED -> stainedGlass(out, pts, color, s, alpha)
            V_DOODLER -> doodler3d(out, pts, color, s, alpha)
            V_CLAY -> clayBuild(out, pts, color, s, alpha)
            V_SNAKE -> snakeScales(out, pts, color, s, alpha)
            V_WIREBEAD -> wireBead(out, pts, color, s, alpha)
            V_LOWPOLY -> lowPoly(out, pts, color, s, alpha)
            V_NEON -> {
                drawNeonGlow(canvas, pts, color, s, alpha)
                neon(out, pts, color, s, alpha)
            }
            V_CHROME -> chrome(out, pts, color, s, alpha)
            V_INFLATE -> inflate(out, pts, color, s, alpha)
            V_FDM -> fdm(out, pts, color, s, alpha)
            V_VOXEL -> voxel(out, pts, color, s, alpha)
            else -> soft(out, pts, color, s, alpha)
        }
        render(canvas, rawPts, out, shadow)
        // مغز روشن نئون روی لولهٔ شیشه‌ای کشیده می‌شود (بی‌سایه، مثل نور خودتاب)
        if (spec.variant == V_NEON) drawNeonCore(canvas, pts, color, s, alpha)
    }

    /** ماژیک: یک لولهٔ پیوستهٔ براق و یک‌دست که نرم روی مسیر صاف‌شده می‌نشیند (بدون گره و پله). */
    private fun marker(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val r = s * 0.5f
        val sp = T.spine(pts, max(1.5f, r * 0.45f), 150, r * 2f) ?: return 0
        val mesh = T.tube(sp, 16, tubeHalf()) { _, _, _, _, o ->
            o[2] = r
            o[3] = r
        }
        addTube(out, sp, mesh, color, a, 0.75f, r * 2f)
        return 0
    }

    /** خوشنویسی: نوک تخت با زاویهٔ ثابت؛ خط پیوسته که طبق جهت حرکت نازک و کلفت می‌شود. */
    private fun calligraphy(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val nib = (PI / 4.0).toFloat()
        val sp = T.spine(pts, max(1.5f, s * 0.15f), 200, s) ?: return 0
        val mesh = T.tube(sp, 16, tubeHalf()) { _, _, _, ang, o ->
            o[2] = max(0.16f * s, 0.75f * s * abs(sin(ang - nib)))
            o[3] = 0.17f * s
        }
        addTube(out, sp, mesh, color, a, 0.6f, s * 0.8f)
        return 0
    }

    /** مداد: دو رشتهٔ شش‌ضلعی کنار هم با موج بسیار ملایم (پیوسته، بدون لرزش تصادفی). */
    private fun pencil(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val sp = T.spine(pts, max(1.5f, s * 0.4f), 140, s) ?: return 0
        val half = tubeHalf()
        var mesh: Mini3D.Mesh? = null
        for (k in 0..1) {
            val sign = if (k == 0) -1f else 1f
            val c = if (k == 0) shade(color, 1f) else shade(color, 0.82f)
            val strand = T.tube(sp, 8, half, colorAt = { c }) { _, _, dist, _, o ->
                o[0] = sign * s * 0.26f + sin(dist / (s * 2.3f) + k * 2f) * s * 0.03f
                o[2] = s * 0.22f
                o[3] = s * 0.22f
            }
            mesh = if (mesh == null) strand else mesh + strand
        }
        addTube(out, sp, mesh ?: return 0, color, a, 0.35f, 0f)
        return 0
    }

    /** مدادشمعی: کلوخه‌های موم نامنظم با رنگ مات و دانه‌دار. */
    private fun crayon(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CRAYON)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.38f, 110))
        val twoPi = 2f * PI.toFloat()
        val al = (a * 0.92f).toInt()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..1) {
                val idx = i * 2 + k
                val ox = (hr(idx, 2) - 0.5f) * s * 0.9f
                val oy = (hr(idx, 3) - 0.5f) * s * 0.9f
                out.add(
                    Stamp(
                        f.x + ox, f.y + oy, 0f, m,
                        hr(idx, 4) * twoPi, hr(idx, 5) * 1.2f, hr(idx, 6) * twoPi,
                        s * (0.5f + 0.4f * hr(idx, 1)),
                        shade(color, 0.78f + 0.35f * hr(idx, 7)), al, 0.12f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** دودل لبه‌تیز: منشور لوزی‌مقطع پیوسته با یال تیز در وسط و دو وجهِ تیره و روشن. */
    private fun sharp(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val r = s * 0.6f
        val sp = T.spine(pts, max(1.5f, r * 0.45f), 140, r * 2f) ?: return 0
        val mesh = T.tube(sp, 4, tubeHalf()) { _, _, _, _, o ->
            o[2] = r
            o[3] = r
        }
        addTube(out, sp, mesh, color, a, 0.5f, r * 2f)
        return 0
    }

    /** دودل لبهٔ نرم: لولهٔ باد‌کرده، گرد و بسیار براق، بدون هیچ درزی. */
    private fun soft(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val r = s * 0.62f
        val sp = T.spine(pts, max(1.5f, r * 0.45f), 150, r * 2f) ?: return 0
        val mesh = T.tube(sp, 16, tubeHalf()) { _, _, _, _, o ->
            o[2] = r
            o[3] = r
        }
        addTube(out, sp, mesh, color, a, 0.95f, r * 2f)
        return 0
    }

    /** مهره: گوی‌های براق جدا از هم، مثل رشتهٔ مروارید. */
    private fun pearls(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_BEADS)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 1.25f, 120))
        for ((i, f) in fr.withIndex()) {
            val c = if (i % 2 == 0) color else shade(color, 0.93f)
            out.add(Stamp(f.x, f.y, 0f, m, 0f, 0.3f, 0f, s * 0.62f, c, a, 0.95f, s * 0.55f))
        }
        return (a * 0.16f).toInt()
    }

    /** مکعب‌های جدا که هر کدام زاویهٔ خودش را دارد. */
    private fun cubes(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CUBES)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 1.5f, 90))
        val c2 = hueShift(color, 30f)
        for ((i, f) in fr.withIndex()) {
            val c = if (i % 2 == 0) color else c2
            out.add(Stamp(f.x, f.y, 0f, m, i * 0.7f + 0.4f, 0.55f + (i % 3) * 0.2f, i * 0.35f, s * 0.75f, c, a, 0.5f, s * 0.5f))
        }
        return (a * 0.16f).toInt()
    }

    /** ستاره‌های پنج‌پر سه‌بعدی. */
    private fun stars(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_STAR)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 1.6f, 90))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val c = shade(color, 0.9f + 0.2f * hr(i, 1))
            out.add(Stamp(f.x, f.y, 0f, m, hr(i, 2) * twoPi, 0.5f, hr(i, 3) * twoPi, s * 0.9f, c, a, 0.8f, s * 0.5f))
        }
        return (a * 0.14f).toInt()
    }

    /** روبان تخت: نوار نازکی پیوسته که در طول مسیر نرم می‌پیچد و پشت و روی آن کمی فرق دارد. */
    private fun ribbon(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val sp = T.spine(pts, max(2f, s * 0.4f), 200, s) ?: return 0
        val mesh = T.tube(sp, 16, tubeHalf(), colorAt = { i ->
            val tw = sp.d[i] / (s * 3f)
            shade(color, 0.62f + 0.38f * (0.5f + 0.5f * cos(tw)))
        }) { _, _, dist, _, o ->
            o[2] = 0.45f * s
            o[3] = 0.05f * s
            o[4] = 0.9f * sin(dist / (s * 3f))
        }
        addTube(out, sp, mesh, color, a, 0.6f, 0f)
        return 0
    }

    /** طناب دوتاب: دو رشتهٔ پیوسته که نرم دور هم می‌پیچند؛ رشتهٔ جلو روشن‌تر و رشتهٔ عقب تیره‌تر است. */
    private fun rope(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val sp = T.spine(pts, max(1.5f, s * 0.22f), 130, s * 1.2f) ?: return 0
        val half = tubeHalf()
        var mesh: Mini3D.Mesh? = null
        for (k in 0..1) {
            val shift = k * PI.toFloat()
            val strand = T.tube(sp, 12, half, colorAt = { i ->
                shade(color, 0.8f + 0.25f * cos(sp.d[i] / (s * 1.2f) + shift))
            }) { _, _, dist, _, o ->
                val ph = dist / (s * 1.2f) + shift
                o[0] = sin(ph) * s * 0.42f
                o[1] = cos(ph) * s * 0.3f
                o[2] = s * 0.34f
                o[3] = s * 0.34f
            }
            mesh = if (mesh == null) strand else mesh + strand
        }
        addTube(out, sp, mesh ?: return 0, color, a, 0.6f, s * 0.9f)
        return 0
    }

    /** نگین‌های تراش‌خوردهٔ براق با رنگ‌های نزدیک به هم. */
    private fun gems(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_GEM)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 1.4f, 90))
        for ((i, f) in fr.withIndex()) {
            val c = hueShift(color, ((i % 3) - 1) * 18f)
            out.add(Stamp(f.x, f.y, 0f, m, i * 0.9f, 0.45f, (hr(i, 1) - 0.5f) * 0.8f, s * 0.85f, c, a, 1f, s * 0.5f))
        }
        return (a * 0.14f).toInt()
    }

    // ---------------------------------------------------------------- دوازده قلم تازهٔ طراحی و نقاشی

    /** قلم مرکبی: لولهٔ براق و خیس که ابتدا و انتهایش باریک و وسطش پهن است؛ پهنا نرم تغییر می‌کند. */
    private fun ink(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val sp = T.spine(pts, max(1.5f, s * 0.2f), 200, s) ?: return 0
        val total = sp.total
        val mesh = T.tube(sp, 16, tubeHalf()) { _, _, dist, _, o ->
            var w = 1f
            if (total >= 1f) {
                val edge = min(dist, total - dist).coerceAtLeast(0f)
                val t = (edge / (s * 4f)).coerceIn(0f, 1f)
                w = 0.3f + 0.7f * (t * (2f - t))
            }
            w *= 0.97f + 0.03f * sin(dist / (s * 3f))
            o[2] = s * 0.5f * w
            o[3] = s * 0.5f * w
        }
        addTube(out, sp, mesh, color, a, 0.95f, s * 0.8f)
        return 0
    }

    /** نقطه‌پردازی: ابری از نقطه‌های ریز و درشت که دور مسیر پراکنده‌اند. */
    private fun stipple(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_STIPPLE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.42f, 100))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..3) {
                val idx = i * 4 + k
                val ang = hr(idx, 1) * twoPi
                val rr = s * 0.95f * sqrt(hr(idx, 2))
                out.add(
                    Stamp(
                        f.x + cos(ang) * rr, f.y + sin(ang) * rr, 0f, m, 0f, 0.2f, 0f,
                        s * (0.07f + 0.14f * hr(idx, 3)), shade(color, 0.75f + 0.4f * hr(idx, 4)), a, 0.7f, 0f
                    )
                )
            }
        }
        return 0
    }


    // ---------------------------------------------------------------- ده قلم تازهٔ دیگر برای طراحی و نقاشی

    // ---------------------------------------------------------------- ده قلم تازه

    /** قلم‌موی چینی (سومی‌ای): ضربهٔ پیوسته‌ای که وسطش پهن و دو سرش باریک است، با یک رشتهٔ مو روی آن. */
    private fun sumi(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val sp = T.spine(pts, max(1.5f, s * 0.2f), 190, s * 1.5f) ?: return 0
        val half = tubeHalf()
        val pi = PI.toFloat()
        val c1 = shade(color, 0.92f)
        val c2 = shade(color, 0.7f)
        val main = T.tube(sp, 16, half, colorAt = { c1 }) { _, u, _, _, o ->
            val taper = sin(u * pi).coerceAtLeast(0.18f)
            o[2] = s * 0.375f * taper
            o[3] = s * 0.375f * taper
        }
        val hair = T.tube(sp, 12, half, colorAt = { c2 }) { _, u, dist, _, o ->
            val taper = sin(u * pi).coerceAtLeast(0.18f)
            o[0] = sin(dist / (s * 2.2f)) * s * 0.2f * taper
            o[1] = s * 0.06f * taper
            o[2] = s * 0.2f * taper
            o[3] = s * 0.2f * taper
        }
        addTube(out, sp, main + hair, color, a, 0.5f, s * 0.7f)
        return 0
    }

    /** قلم 3Doodler: یک رشتهٔ پلاستیکیِ موج‌دار و پیوسته که از نازل بیرون می‌آید. */
    private fun doodler3d(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val r = s * 0.3f
        val sp = T.spine(pts, max(1.5f, r * 0.5f), 170, s) ?: return 0
        val mesh = T.tube(sp, 16, tubeHalf()) { _, _, dist, _, o ->
            val w = dist / (s * 1.6f)
            o[0] = sin(w) * s * 0.28f
            o[1] = cos(w) * s * 0.12f
            o[2] = r
            o[3] = r
        }
        addTube(out, sp, mesh, color, a, 0.8f, r * 2f)
        return 0
    }

    // ================================================================
    //  رسم «پیوسته، صاف و یک‌دست» برای قلم‌های طراحی و نقاشی
    // ================================================================
    //
    // پیش‌تر این قلم‌ها با ده‌ها «مهرهٔ» جدا و پراکندهٔ تصادفی کشیده می‌شدند؛ نتیجه شکسته و ناهموار بود
    // و هر حرکت انگشت هزاران وجه می‌ساخت (کندی و هنگ). حالا همهٔ آن‌ها از یک یا چند «رشتهٔ» پیوسته
    // ([Strand]) روی همان مسیر صاف‌شده ساخته می‌شوند: بدون Random، بدون گسست و با تعداد وجه کم.

    /**
     * یک رشتهٔ پیوسته در طول مسیر.
     * @param sides تعداد ضلع‌های مقطع (زوج)
     * @param tint رنگ مطلق هر حلقه؛ null = رنگ پایهٔ قلم
     * @param ring پارامترها: (u بین ۰ و ۱، فاصلهٔ پیموده‌شده، زاویهٔ مماس، خروجی)؛
     *             o[0]=جابه‌جایی کناری، o[1]=عمق، o[2]=نیم‌عرض، o[3]=نیم‌ضخامت، o[4]=پیچش
     */
    private class Strand(
        val sides: Int,
        val tint: ((FreeDesignTube3D.Spine, Int) -> Int)?,
        val ring: (Float, Float, Float, FloatArray) -> Unit
    )

    private fun smoothStep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** برآمدگی زنگوله‌ای نرم (۱ در x=۰ و به‌سرعت صفر دورتر از w). */
    private fun bell(x: Float, w: Float): Float = exp(-(x / w) * (x / w))

    /** مقدار تصادفیِ پایدار هر قطعه که در مرز قطعه‌ها نرم به قطعهٔ بعد می‌رسد (بدون پرش). */
    private fun segVal(d: Float, len: Float, key: Int): Float {
        val f = d / len
        val k = floor(f).toInt()
        val t = smoothStep(((f - k) - 0.75f) / 0.25f)
        return hr(k, key) * (1f - t) + hr(k + 1, key) * t
    }

    /**
     * همهٔ رشته‌ها را روی یک ستون فقرات می‌سازد و به‌صورت «یک» قطعهٔ پیوسته به فهرست می‌افزاید.
     * تعداد حلقه‌ها سقف دارد؛ پس حتی ضربه‌های بسیار بلند هم سبک می‌مانند.
     */
    private fun build(
        out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int,
        step: Float, maxRings: Int, margin: Float, gloss: Float, shadowW: Float, strands: List<Strand>
    ): Int {
        val sp = T.spine(pts, max(1.5f, step), maxRings, margin) ?: return 0
        val half = tubeHalf()
        var mesh: Mini3D.Mesh? = null
        for (st in strands) {
            val colorFn: ((Int) -> Int)? = st.tint?.let { f -> { idx: Int -> f(sp, idx) } }
            val m = T.tube(sp, st.sides, half, colorAt = colorFn) { _, u, d, ang, o -> st.ring(u, d, ang, o) }
            mesh = if (mesh == null) m else mesh + m
        }
        addTube(out, sp, mesh ?: return 0, color, a, gloss, shadowW)
        return 0
    }

    /** قلم‌موی روغنی: نوار برجستهٔ براق با سه رگهٔ مو که کنار هم و نرم در طول مسیر می‌روند. */
    private fun oil(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i -> shade(color, 0.9f + 0.1f * sin(sp.d[i] / (s * 2.6f))) }) { _, d, _, o ->
            val w = 1f + 0.05f * sin(d / (s * 3.1f))
            o[2] = s * 0.62f * w
            o[3] = s * 0.3f * w
        })
        for (k in 0..2) {
            val c = if (k == 1) shade(color, 1.2f, 0.9f) else shade(color, 1.08f, 0.95f)
            list.add(Strand(6, { _, _ -> c }) { _, d, _, o ->
                o[0] = (k - 1) * s * 0.3f + sin(d / (s * 2.2f) + k) * s * 0.02f
                o[1] = s * 0.26f
                o[2] = s * 0.11f
                o[3] = s * 0.11f
            })
        }
        return build(out, pts, color, s, a, s * 0.35f, 170, s, 0.7f, s * 0.9f, list)
    }

    /** آبرنگ: لکهٔ پهن و تخت و روشن با حاشیه‌های کمی تیره‌تر (مثل رنگدانهٔ جمع‌شده در لبه‌ها). */
    private fun watercolor(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(16, { sp, i -> shade(color, 1f + 0.06f * sin(sp.d[i] / (s * 2.8f)), 0.8f) }) { _, d, _, o ->
            o[2] = s * 0.92f * (1f + 0.03f * sin(d / (s * 2.4f)))
            o[3] = s * 0.07f
        })
        list.add(Strand(12, { _, _ -> shade(color, 0.96f, 1.05f) }) { _, d, _, o ->
            o[1] = s * 0.05f
            o[2] = s * 0.5f * (0.92f + 0.08f * sin(d / (s * 3f)))
            o[3] = s * 0.05f
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(8, { _, _ -> shade(color, 0.82f, 1.05f) }) { _, _, _, o ->
                o[0] = sign * s * 0.84f
                o[1] = s * 0.03f
                o[2] = s * 0.09f
                o[3] = s * 0.06f
            })
        }
        return build(out, pts, color, s, a, s * 0.4f, 150, s * 1.2f, 0.05f, 0f, list)
    }

    /** قلم پیکسلی: میلهٔ وجه‌دار و پیوسته که تکه‌تکه (به اندازهٔ یک خانه) روشن و تیره می‌شود. */
    private fun pixel(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val cell = max(s, 6f)
        val list = ArrayList<Strand>()
        list.add(Strand(4, { sp, i ->
            val idx = floor(sp.d[i] / cell).toInt()
            shade(color, if (idx % 2 == 0) 0.98f else 0.84f + 0.03f * (((idx * 7) % 3 + 3) % 3))
        }) { _, _, _, o ->
            o[2] = cell * 0.55f
            o[3] = cell * 0.55f
        })
        return build(out, pts, color, s, a, cell * 0.25f, 220, cell, 0.4f, cell * 0.8f, list)
    }

    /** اسپری: نوار نرم و گرد با هالهٔ پهن و روشن‌تر دورش؛ مثل لکهٔ یک‌دست اسپری. */
    private fun spray(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(16, { _, _ -> shade(color, 1.1f, 0.6f) }) { _, d, _, o ->
            o[1] = -s * 0.02f
            o[2] = s * 1.25f * (1f + 0.03f * sin(d / (s * 3.2f)))
            o[3] = s * 0.05f
        })
        list.add(Strand(16, { sp, i -> shade(color, 0.96f + 0.08f * sin(sp.d[i] / (s * 2.7f))) }) { _, _, _, o ->
            o[2] = s * 0.6f
            o[3] = s * 0.38f
        })
        return build(out, pts, color, s, a, s * 0.4f, 150, s * 1.4f, 0.45f, s * 0.9f, list)
    }

    /** گچ: نوار مات و کمی پهن با دو لبهٔ روشن‌تر و هالهٔ گردِ گچ در زیرش. */
    private fun chalk(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(8, { _, _ -> shade(color, 0.78f, 0.6f) }) { _, d, _, o ->
            o[1] = -s * 0.04f
            o[2] = s * 0.98f * (1f + 0.04f * sin(d / (s * 2.1f)))
            o[3] = s * 0.03f
        })
        list.add(Strand(12, { sp, i -> shade(color, 0.92f + 0.08f * sin(sp.d[i] / (s * 1.7f)), 0.9f) }) { _, d, _, o ->
            o[2] = s * 0.6f * (1f + 0.06f * sin(d / (s * 1.3f)))
            o[3] = s * 0.2f
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(6, { _, _ -> shade(color, 1.1f, 0.85f) }) { _, _, _, o ->
                o[0] = sign * s * 0.38f
                o[1] = s * 0.16f
                o[2] = s * 0.1f
                o[3] = s * 0.07f
            })
        }
        return build(out, pts, color, s, a, s * 0.4f, 150, s * 1.2f, 0.04f, 0f, list)
    }

    /** ذغال طراحی: نوار تیره و زبر‌نما (پهنای نرم‌موج) با رگهٔ خردهٔ ذغال و لکهٔ دودیِ نرم زیرش. */
    private fun charcoal(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(8, { _, _ -> shade(color, 0.55f, 0.8f) }) { _, d, _, o ->
            o[1] = -s * 0.04f
            o[2] = s * 1.05f * (1f + 0.05f * sin(d / (s * 1.8f)))
            o[3] = s * 0.03f
        })
        list.add(Strand(6, { sp, i -> shade(color, 0.75f + 0.25f * (0.5f + 0.5f * sin(sp.d[i] / (s * 1.9f))), 0.9f) }) { _, d, _, o ->
            val w = 1f + 0.1f * sin(d / (s * 1.1f) + 0.7f)
            o[2] = s * 0.62f * w
            o[3] = s * 0.22f * w
        })
        list.add(Strand(6, { _, _ -> shade(color, 0.6f, 0.9f) }) { _, d, _, o ->
            o[0] = sin(d / (s * 2.3f)) * s * 0.28f
            o[1] = s * 0.14f
            o[2] = s * 0.17f
            o[3] = s * 0.12f
        })
        return build(out, pts, color, s, a, s * 0.35f, 160, s * 1.3f, 0.03f, 0f, list)
    }

    /** پاستل روغنی: دو میلهٔ گرد و چاق که کنار هم و پیوسته کشیده می‌شوند. */
    private fun pastel(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(8, { _, _ -> shade(color, 0.86f, 0.95f) }) { _, _, _, o ->
            o[1] = -s * 0.03f
            o[2] = s * 0.8f
            o[3] = s * 0.1f
        })
        for (k in 0..1) {
            val c = if (k == 0) shade(color, 0.92f, 0.95f) else shade(color, 1.08f, 0.92f)
            list.add(Strand(12, { _, _ -> c }) { _, d, _, o ->
                o[0] = (if (k == 0) -0.34f else 0.34f) * s
                o[2] = s * 0.4f * (1f + 0.04f * sin(d / (s * 2.2f) + k * 2f))
                o[3] = s * 0.3f
            })
        }
        return build(out, pts, color, s, a, s * 0.4f, 150, s * 1.0f, 0.35f, s * 0.8f, list)
    }

    /** قلم‌موی تخت: نوار پهن که از پنج رشتهٔ مو با رنگ‌های کمی متفاوت ساخته شده؛ همه یک‌دست و موازی. */
    private fun flatBrush(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(8, { _, _ -> shade(color, 0.8f, 0.95f) }) { _, _, _, o ->
            o[2] = s * 0.68f
            o[3] = s * 0.07f
        })
        for (k in 0..4) {
            val c = shade(color, 0.8f + 0.3f * hr(k, 2), 0.95f)
            list.add(Strand(6, { _, _ -> c }) { _, _, _, o ->
                o[0] = (k - 2) * s * 0.25f
                o[1] = s * 0.07f
                o[2] = s * 0.125f
                o[3] = s * 0.125f
            })
        }
        return build(out, pts, color, s, a, s * 0.35f, 150, s * 1.0f, 0.3f, s * 0.7f, list)
    }

    /** قلم‌موی خشک: شش رشتهٔ نازک که ضخامتشان نرم کم و زیاد می‌شود (مثل رنگِ کم‌مانده)، ولی هیچ‌جا پاره نمی‌شود. */
    private fun dryBrush(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        for (k in 0..5) {
            val c = shade(color, 0.7f + 0.4f * hr(k, 5))
            val off = (hr(k, 1) - 0.5f) * 1.6f * s
            val per = s * (2f + 2f * hr(k, 3))
            list.add(Strand(6, { _, _ -> c }) { _, d, _, o ->
                o[0] = off
                o[2] = s * (0.05f + 0.07f * (0.5f + 0.5f * sin(d / per + k * 1.7f)))
                o[3] = o[2]
            })
        }
        return build(out, pts, color, s, a, s * 0.3f, 170, s * 1.1f, 0.1f, 0f, list)
    }

    /** کاردک نقاشی: تیغهٔ پهن و تخت کمی کج با یال براق. */
    private fun knife(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(8, { sp, i -> shade(color, 0.86f + 0.2f * (0.5f + 0.5f * sin(sp.d[i] / (s * 3.4f))), 0.95f) }) { _, d, _, o ->
            o[2] = s * 0.85f
            o[3] = s * 0.09f
            o[4] = 0.22f + 0.08f * sin(d / (s * 4f))
        })
        list.add(Strand(8, { _, _ -> shade(color, 1.22f, 0.75f) }) { _, d, _, o ->
            o[0] = -s * 0.2f
            o[1] = s * 0.1f
            o[2] = s * 0.17f
            o[3] = s * 0.05f
            o[4] = 0.22f + 0.08f * sin(d / (s * 4f))
        })
        return build(out, pts, color, s, a, s * 0.4f, 150, s * 1.1f, 0.65f, s * 0.8f, list)
    }

    /** پاشش رنگ: لولهٔ براق و خیس با برآمدگی‌های قطره‌مانند و دو رگهٔ موج‌دار کنارش؛ بدون ذرهٔ جدا. */
    private fun splatter(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        val per = s * 3.6f
        list.add(Strand(16, { sp, i -> shade(color, 0.92f + 0.12f * sin(sp.d[i] / (s * 2.2f))) }) { _, d, _, o ->
            val m = (d % per) / per
            val r = s * 0.34f * (1f + 0.22f * sin(d / (s * 1.4f)) + 0.35f * bell(m - 0.5f, 0.15f))
            o[2] = r
            o[3] = r
        })
        for (k in 0..1) {
            val c = shade(color, 0.85f + 0.2f * k)
            list.add(Strand(8, { _, _ -> c }) { _, d, _, o ->
                val sign = if (k == 0) -1f else 1f
                o[0] = sign * (0.62f * s + 0.25f * s * sin(d / (s * 1.1f) + k * 2f))
                o[2] = s * 0.1f
                o[3] = s * 0.1f
            })
        }
        return build(out, pts, color, s, a, s * 0.3f, 180, s * 1.3f, 0.95f, s * 0.8f, list)
    }

    /** هاشور طراحی: دو خط نازک که نرم و متقاطع دور مسیر موج می‌زنند (هاشور پیوسته). */
    private fun hatch(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        for (k in 0..1) {
            val c = shade(color, if (k == 0) 0.95f else 0.72f)
            list.add(Strand(6, { _, _ -> c }) { _, d, _, o ->
                o[0] = s * 0.85f * sin(d / (s * 0.75f) + k * 1.57f)
                o[1] = if (k == 0) 0f else -s * 0.04f
                o[2] = s * 0.075f
                o[3] = s * 0.075f
            })
        }
        return build(out, pts, color, s, a, s * 0.28f, 220, s * 1.2f, 0.4f, 0f, list)
    }

    /** چسب نقاشی: نوار پهن و تخت (یک‌تکه) با دو لبهٔ تیره‌تر و رگهٔ کم‌رنگ. */
    private fun tape(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(8, { sp, i -> shade(color, 0.95f + 0.07f * sin(sp.d[i] / (s * 2.3f)), 0.8f) }) { _, _, _, o ->
            o[2] = s * 1.25f
            o[3] = s * 0.04f
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(6, { _, _ -> shade(color, 0.78f, 0.85f) }) { _, _, _, o ->
                o[0] = sign * s * 1.22f
                o[1] = s * 0.02f
                o[2] = s * 0.05f
                o[3] = s * 0.05f
            })
        }
        return build(out, pts, color, s, a, s * 0.5f, 140, s * 1.5f, 0.25f, s * 1.2f, list)
    }

    /**
     * قلم برداری: خط نازک و براقِ یک‌دست که در فاصله‌های منظم گره‌های گرد (نقطهٔ لنگر) دارد.
     * گره‌ها خودِ همان خط‌اند، پس هیچ تکهٔ جدایی در کار نیست.
     */
    private fun vector(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val per = s * 3.6f
        val node = shade(color, 1.25f, 0.45f)
        val line = shade(color, 0.95f)
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i ->
            val m = (((sp.d[i] + per * 0.5f) % per) / per) - 0.5f
            if (bell(m, 0.09f) > 0.35f) node else line
        }) { _, d, _, o ->
            val m = (((d + per * 0.5f) % per) / per) - 0.5f
            val r = s * 0.17f + s * 0.3f * bell(m, 0.09f)
            o[2] = r
            o[3] = r
        })
        return build(out, pts, color, s, a, s * 0.14f, 230, s * 1.0f, 0.8f, s * 0.4f, list)
    }

    /** برش دقیق یک بازهٔ مسیر (بین دو فاصلهٔ d0 و d1) برای خط‌چین. */
    private fun pointAt(pts: List<StrokePoint>, cum: FloatArray, d: Float): StrokePoint {
        val n = pts.size
        if (d <= 0f) return pts[0]
        if (d >= cum[n - 1]) return pts[n - 1]
        var i = 1
        while (i < n - 1 && cum[i] < d) i++
        val seg = cum[i] - cum[i - 1]
        val f = if (seg < 1e-4f) 0f else (d - cum[i - 1]) / seg
        return StrokePoint(
            pts[i - 1].x + (pts[i].x - pts[i - 1].x) * f,
            pts[i - 1].y + (pts[i].y - pts[i - 1].y) * f,
            0L, pts[i - 1].pressure
        )
    }

    private fun slice(pts: List<StrokePoint>, cum: FloatArray, d0: Float, d1: Float): List<StrokePoint> {
        val res = ArrayList<StrokePoint>()
        res.add(pointAt(pts, cum, d0))
        for (i in pts.indices) {
            if (cum[i] > d0 + 0.01f && cum[i] < d1 - 0.01f) res.add(pts[i])
        }
        res.add(pointAt(pts, cum, d1))
        return res
    }

    private fun addDash(
        out: ArrayList<Stamp>, pts: List<StrokePoint>, cum: FloatArray,
        d0: Float, d1: Float, color: Int, r: Float, a: Int, gloss: Float
    ) {
        if (d1 - d0 < 0.05f) return
        val sp = T.spine(slice(pts, cum, d0, d1), max(1.5f, r * 0.6f), 24, r * 3f) ?: return
        val mesh = T.tube(sp, 12, tubeHalf()) { _, _, _, _, o ->
            o[2] = r
            o[3] = r
        }
        addTube(out, sp, mesh, color, a, gloss, r * 2f)
    }

    /**
     * خط‌چین فنی (خط‌ـ‌نقطه): هر خط‌چین یک کپسول صاف و گرد روی مسیر صاف‌شده است؛
     * تعداد قطعه‌ها سقف دارد تا ضربهٔ بلند برنامه را کند نکند.
     */
    private fun dashLine(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val n = pts.size
        val r = s * 0.26f
        val cum = FloatArray(n)
        for (i in 1 until n) {
            val dd = hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
            cum[i] = cum[i - 1] + (if (dd.isFinite()) dd else 0f)
        }
        val total = if (n > 0) cum[n - 1] else 0f
        if (n < 2 || total < 2f) {
            if (n > 0) {
                val sp = T.spine(pts, 1.5f, 4, r * 3f)
                if (sp != null) {
                    val mesh = T.tube(sp, 12, tubeHalf()) { _, _, _, _, o ->
                        o[2] = s * 0.4f
                        o[3] = s * 0.4f
                    }
                    addTube(out, sp, mesh, shade(color, 1.1f, 0.7f), a, 0.9f, s * 0.8f)
                }
            }
            return 0
        }
        val period = max(s * 4.4f, total / 70f)
        val dotColor = shade(color, 1.1f, 0.7f)
        var base = 0f
        var k = 0
        while (base < total && k < 90) {
            addDash(out, pts, cum, base, min(total, base + period * 0.55f), color, r, a, 0.7f)
            val dc = base + period * 0.76f
            if (dc < total) addDash(out, pts, cum, dc - s * 0.04f, min(total, dc + s * 0.04f), dotColor, s * 0.4f, a, 0.9f)
            base += period
            k++
        }
        return 0
    }

    /** کنته سپیا: سه میلهٔ هم‌اندازه که کنار هم و موازی می‌روند، با سایه‌روشن ثابت. */
    private fun conte(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        for (k in 0..2) {
            val c = shade(color, 0.78f + 0.16f * k, 0.95f)
            list.add(Strand(8, { _, _ -> c }) { _, d, _, o ->
                o[0] = (k - 1) * s * 0.44f + sin(d / (s * 3f) + k) * s * 0.02f
                o[2] = s * 0.2f
                o[3] = s * 0.2f
            })
        }
        return build(out, pts, color, s, a, s * 0.4f, 150, s * 1.0f, 0.25f, s * 0.8f, list)
    }

    /** گواش مات: نوار غلیظ و تخت و مات که رنگش کاملاً یک‌دست است. */
    private fun gouache(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val c = shade(color, 0.97f, 0.97f)
        val list = ArrayList<Strand>()
        list.add(Strand(16, { _, _ -> c }) { _, d, _, o ->
            o[2] = s * 0.64f * (1f + 0.04f * sin(d / (s * 2.5f)))
            o[3] = s * 0.2f
        })
        return build(out, pts, color, s, a, s * 0.4f, 150, s * 1.0f, 0.08f, s * 0.9f, list)
    }

    /** قلم‌موی بادبزنی: هفت رشتهٔ مو که مثل بادبزن موازی و کمی باز می‌شوند. */
    private fun fanBrush(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        for (k in 0..6) {
            val u = (k - 3) / 3f
            val c = shade(color, 0.78f + 0.3f * (0.5f + 0.5f * cos(u * 2.4f)) + 0.06f * hr(k, 2), 0.95f)
            val rad = s * 0.085f * (0.85f + 0.3f * hr(k, 1))
            list.add(Strand(6, { _, _ -> c }) { _, d, _, o ->
                o[0] = u * s * 0.95f * (1f + 0.06f * sin(d / (s * 5f)))
                o[1] = s * 0.04f
                o[2] = rad
                o[3] = rad
            })
        }
        return build(out, pts, color, s, a, s * 0.3f, 160, s * 1.2f, 0.35f, s * 0.6f, list)
    }

    /** غلتک نقاشی: استوانهٔ پهنِ پیوسته با رد حلقه‌حلقهٔ بسیار ملایم و دو لبهٔ گرد. */
    private fun roller(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(16, { sp, i -> shade(color, 0.9f + 0.12f * sin(sp.d[i] / (s * 0.9f)), 0.97f) }) { _, _, _, o ->
            o[2] = s * 0.95f
            o[3] = s * 0.32f
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(8, { _, _ -> shade(color, 0.8f, 0.97f) }) { _, _, _, o ->
                o[0] = sign * s * 0.95f
                o[2] = s * 0.12f
                o[3] = s * 0.2f
            })
        }
        return build(out, pts, color, s, a, s * 0.35f, 170, s * 1.2f, 0.3f, s * 0.9f, list)
    }

    /** مداد رنگی چوبی: دو رشتهٔ شش‌ضلعی کنار هم که رنگشان خیلی نرم و آرام می‌چرخد. */
    private fun colorPencil(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        for (k in 0..1) {
            list.add(Strand(6, { sp, i ->
                val d = sp.d[i]
                hueShift(shade(color, 0.92f + 0.1f * sin(d / (s * 2f) + k)), 14f * sin(d / (s * 6f) + k * 1.5f))
            }) { _, _, _, o ->
                o[0] = (if (k == 0) -0.22f else 0.22f) * s
                o[2] = s * 0.22f
                o[3] = s * 0.22f
            })
        }
        return build(out, pts, color, s, a, s * 0.4f, 150, s * 1.0f, 0.5f, s * 0.7f, list)
    }

    /**
     * رنگ چکه‌ای: لولهٔ براق و خیس؛ از جاهای مشخصی روی خط، قطره‌ای به پایین می‌چکد
     * (قطره‌ها پشتِ لوله قرار می‌گیرند و به آن چسبیده‌اند).
     */
    private fun drip(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val tail = mesh(V_DRIPTAIL)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 3.2f, 36))
        for ((i, f) in fr.withIndex()) {
            if (hr(i, 3) < 0.22f) continue
            val h = s * (1.4f + 2.6f * hr(i, 4))
            val sc = h / 1.52f
            val col = shade(color, 0.95f + 0.12f * hr(i, 2))
            out.add(Stamp(f.x, f.y + 0.52f * sc, -1f, tail, 0f, 0.1f, 0f, sc, col, a, 0.9f, 0f))
        }
        val list = ArrayList<Strand>()
        list.add(Strand(16, { sp, i -> shade(color, 0.94f + 0.08f * sin(sp.d[i] / (s * 2f))) }) { _, d, _, o ->
            val r = s * 0.42f * (1f + 0.08f * sin(d / (s * 2f)))
            o[2] = r
            o[3] = r
        })
        return build(out, pts, color, s, a, s * 0.35f, 150, s * 1.2f, 0.95f, s * 0.8f, list)
    }

    /** رنگ روغن ضخیم (امپاستو): ستون غلیظ با دو رشتهٔ برجسته که نرم دورش می‌پیچند. */
    private fun impasto(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(16, { sp, i -> shade(color, 0.9f + 0.08f * sin(sp.d[i] / (s * 2.4f))) }) { _, d, _, o ->
            val w = 1f + 0.05f * sin(d / (s * 2.7f))
            o[2] = s * 0.55f * w
            o[3] = s * 0.4f * w
        })
        for (k in 0..1) {
            val c = shade(color, if (k == 0) 1.12f else 0.85f)
            list.add(Strand(8, { _, _ -> c }) { _, d, _, o ->
                val ph = d / (s * 1.8f) + k * PI.toFloat()
                o[0] = sin(ph) * s * 0.3f
                o[1] = cos(ph) * s * 0.22f + s * 0.1f
                o[2] = s * 0.26f
                o[3] = s * 0.26f
            })
        }
        return build(out, pts, color, s, a, s * 0.3f, 180, s * 1.2f, 0.85f, s * 1.0f, list)
    }

    /** ورق طلا: نوار فلزیِ نازک که درخشش آن نرم روی سطح می‌لغزد (چین‌خوردگی ملایم ورق). */
    private fun goldLeaf(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(8, { sp, i ->
            val d = sp.d[i]
            shade(color, 0.75f + 0.5f * (0.5f + 0.5f * sin(d / (s * 0.9f) + 0.6f * sin(d / (s * 2.3f)))), 0.9f)
        }) { _, d, _, o ->
            o[2] = s * 0.8f * (1f + 0.05f * sin(d / (s * 1.7f)))
            o[3] = s * 0.06f
            o[4] = 0.14f * sin(d / (s * 2.1f))
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(6, { _, _ -> shade(color, 1.25f, 0.7f) }) { _, _, _, o ->
                o[0] = sign * s * 0.78f
                o[1] = s * 0.03f
                o[2] = s * 0.05f
                o[3] = s * 0.05f
            })
        }
        return build(out, pts, color, s, a, s * 0.3f, 200, s * 1.1f, 1f, s * 0.6f, list)
    }

    /** اسفنج رنگ: نوار پهنِ مات با خلل‌وفرجِ نرم (تغییر بسیار ملایم پهنا و روشنی). */
    private fun sponge(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i ->
            val d = sp.d[i]
            shade(color, 0.82f + 0.2f * (0.5f + 0.5f * sin(d / (s * 0.7f)) * sin(d / (s * 1.3f))), 0.95f)
        }) { _, d, _, o ->
            val w = 1f + 0.08f * sin(d / (s * 0.9f) + 1f) + 0.05f * sin(d / (s * 0.47f))
            o[2] = s * 0.7f * w
            o[3] = s * 0.3f
        })
        for (k in 0..1) {
            val c = shade(color, if (k == 0) 0.9f else 1.1f, 0.95f)
            list.add(Strand(8, { _, _ -> c }) { _, d, _, o ->
                val sign = if (k == 0) -1f else 1f
                o[0] = sign * s * 0.45f * (1f + 0.2f * sin(d / (s * 0.8f)))
                o[1] = s * 0.16f
                o[2] = s * 0.2f
                o[3] = s * 0.17f
            })
        }
        return build(out, pts, color, s, a, s * 0.28f, 200, s * 1.2f, 0.1f, s * 0.8f, list)
    }

    /** قلم نی: ساقهٔ پیوستهٔ نی با گره‌های برجسته و تیره در فاصله‌های منظم. */
    private fun reed(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val per = s * 3.8f
        val knot = 0xFF4E342E.toInt()
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i ->
            val m = (sp.d[i] % per) / per
            if (bell(m - 0.5f, 0.07f) > 0.35f) knot else shade(color, 0.9f + 0.12f * sin(sp.d[i] / (s * 2f)), 0.95f)
        }) { _, d, _, o ->
            val m = (d % per) / per
            val r = s * 0.27f * (1f + 0.22f * bell(m - 0.5f, 0.07f))
            o[2] = r
            o[3] = r
        })
        list.add(Strand(6, { _, _ -> shade(color, 1.3f, 0.7f) }) { _, _, _, o ->
            o[0] = -s * 0.08f
            o[1] = s * 0.2f
            o[2] = s * 0.06f
            o[3] = s * 0.06f
        })
        return build(out, pts, color, s, a, s * 0.2f, 220, s * 1.0f, 0.45f, s * 0.7f, list)
    }

    /** گرافیت نرم 6B: نوار نازک و کمی براق با مرکز تیره‌تر و لبه‌های روشن‌تر (سایه‌روشن نرم). */
    private fun graphite(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(8, { sp, i -> shade(color, 0.85f + 0.15f * sin(sp.d[i] / (s * 2.6f)), 0.9f) }) { _, _, _, o ->
            o[2] = s * 0.7f
            o[3] = s * 0.05f
        })
        list.add(Strand(8, { _, _ -> shade(color, 0.7f, 0.95f) }) { _, _, _, o ->
            o[1] = s * 0.03f
            o[2] = s * 0.3f
            o[3] = s * 0.04f
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(6, { _, _ -> shade(color, 1.15f, 0.8f) }) { _, _, _, o ->
                o[0] = sign * s * 0.62f
                o[2] = s * 0.1f
                o[3] = s * 0.04f
            })
        }
        return build(out, pts, color, s, a, s * 0.35f, 150, s * 1.0f, 0.35f, s * 0.5f, list)
    }

    /** موزاییک نقاشی: نوار پیوسته که هر چند واحد یک کاشیِ هم‌رنگ دارد و بین کاشی‌ها درز تیره است. */
    private fun mosaic(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val len = max(s * 0.9f, 6f)
        val grout = shade(color, 0.35f, 0.6f)
        val list = ArrayList<Strand>()
        list.add(Strand(8, { sp, i ->
            val f = sp.d[i] / len
            val idx = floor(f).toInt()
            val fr = f - idx
            if (fr < 0.1f) grout
            else hueShift(shade(color, 0.8f + 0.35f * hr(idx, 3)), (hr(idx, 4) - 0.5f) * 30f)
        }) { _, _, _, o ->
            o[2] = s * 0.78f
            o[3] = s * 0.12f
        })
        return build(out, pts, color, s, a, len * 0.17f, 230, s * 1.1f, 0.55f, s * 0.7f, list)
    }

    /** کلاژ کاغذی: تکه‌کاغذهای رنگارنگ که پشت‌سرهم و نرم به هم می‌رسند (پهنا و کجی از یک قطعه به بعد بی‌پرش عوض می‌شود). */
    private fun collage(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val len = s * 1.6f
        val list = ArrayList<Strand>()
        list.add(Strand(8, { sp, i ->
            val k = floor(sp.d[i] / len).toInt()
            hueShift(shade(color, 0.85f + 0.3f * hr(k, 7)), (hr(k, 8) - 0.5f) * 70f)
        }) { _, d, _, o ->
            o[2] = s * (0.5f + 0.4f * segVal(d, len, 1))
            o[3] = s * 0.05f
            o[4] = (segVal(d, len, 3) - 0.5f) * 0.6f
        })
        return build(out, pts, color, s, a, s * 0.25f, 220, s * 1.2f, 0.1f, s * 0.7f, list)
    }

    /** شیشهٔ رنگی (ویترای): قطعه‌های شیشهٔ براق که بین هر دو قطعه خط سرب تیره دارند و لبه‌ها هم سربی‌اند. */
    private fun stainedGlass(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val len = s * 1.2f
        val lead = 0xFF263238.toInt()
        val list = ArrayList<Strand>()
        list.add(Strand(6, { sp, i ->
            val f = sp.d[i] / len
            val k = floor(f).toInt()
            val fr = f - k
            if (fr < 0.09f || fr > 0.91f) lead
            else hueShift(shade(color, 0.9f + 0.2f * hr(k, 3)), (((k % 5) + 5) % 5 - 2) * 18f)
        }) { _, d, _, o ->
            val fr = (d / len) % 1f
            o[2] = s * 0.62f * (0.92f + 0.1f * sin(PI.toFloat() * fr))
            o[3] = s * 0.14f
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(6, { _, _ -> lead }) { _, _, _, o ->
                o[0] = sign * s * 0.64f
                o[2] = s * 0.08f
                o[3] = s * 0.1f
            })
        }
        return build(out, pts, color, s, a, s * 0.2f, 230, s * 1.1f, 0.95f, s * 0.7f, list)
    }

    /** خاک رس زی‌براش: نوار مات و گرد با یک پشتهٔ برجستهٔ موج‌دار (انباشت خاک) روی آن. */
    private fun clayBuild(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(12, { _, _ -> shade(color, 0.88f, 0.9f) }) { _, _, _, o ->
            o[2] = s * 0.68f
            o[3] = s * 0.2f
        })
        list.add(Strand(12, { sp, i -> shade(color, 1.02f + 0.05f * sin(sp.d[i] / (s * 2.6f)), 0.9f) }) { _, d, _, o ->
            o[0] = sin(d / (s * 3f)) * s * 0.08f
            o[1] = s * 0.12f
            o[2] = s * 0.3f
            o[3] = s * 0.2f
        })
        return build(out, pts, color, s, a, s * 0.4f, 150, s * 1.0f, 0.12f, s * 0.9f, list)
    }

    /** مار تیلت‌براش: بدنهٔ براقِ پیوسته که مثل مار نرم می‌پیچد و فلس‌هایش با رنگ و برجستگیِ ملایم دیده می‌شوند. */
    private fun snakeScales(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i ->
            val d = sp.d[i]
            val sc = 0.5f + 0.5f * sin(d / (s * 0.55f))
            shade(hueShift(color, 14f * sin(d / (s * 4f))), 0.78f + 0.3f * sc)
        }) { _, d, _, o ->
            o[0] = sin(d / (s * 3.2f)) * s * 0.28f
            val r = s * 0.46f * (1f + 0.07f * sin(d / (s * 0.55f)))
            o[2] = r
            o[3] = s * 0.34f
        })
        return build(out, pts, color, s, a, s * 0.22f, 220, s * 1.2f, 0.8f, s * 0.8f, list)
    }

    /**
     * سیم و مهرهٔ تیلت‌براش: سیم نازک و پیوسته که در فاصله‌های منظم خودش به مهره‌ای گرد و براق باد می‌کند
     * (مهره‌ها بخشی از همان لوله‌اند، پس هیچ تکهٔ جدایی نیست).
     */
    private fun wireBead(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val per = s * 2.4f
        val bigR = s * 0.5f
        val wire = max(s * 0.09f, 1.2f)
        val wc = shade(color, 0.92f)
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i ->
            val u = sp.d[i] + per * 0.5f
            val x = ((u % per) / per - 0.5f) * per
            val rr = if (abs(x) < bigR) sqrt(bigR * bigR - x * x) else 0f
            if (rr > wire * 1.4f) hueShift(color, 40f + floor(u / per) * 20f) else wc
        }) { _, d, _, o ->
            val x = (((d + per * 0.5f) % per) / per - 0.5f) * per
            val bead = if (abs(x) < bigR) sqrt(bigR * bigR - x * x) else 0f
            val r = max(wire, bead)
            o[2] = r
            o[3] = r
        })
        return build(out, pts, color, s, a, s * 0.12f, 230, s * 1.0f, 0.92f, s * 0.6f, list)
    }

    /** لوپلی: منشور شش‌وجهی که پهنایش قطعه‌قطعه و خطی کم و زیاد می‌شود و هر قطعه سایه‌روشن تخت دارد. */
    private fun lowPoly(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val len = s * 1.5f
        val list = ArrayList<Strand>()
        list.add(Strand(6, { sp, i ->
            val k = floor(sp.d[i] / len).toInt()
            shade(color, 0.75f + 0.5f * hr(k, 7), 0.95f)
        }) { _, d, _, o ->
            val fr = (d / len) % 1f
            val tri = abs(2f * fr - 1f)
            val r = s * (0.4f + 0.25f * tri)
            o[2] = r
            o[3] = r * 0.8f
        })
        return build(out, pts, color, s, a, s * 0.25f, 220, s * 1.1f, 0.2f, s * 0.8f, list)
    }


    // ================================================================
    //  پنج قلم سه‌بعدیِ معروف: نئون، کروم، بادکنکی، چاپ لایه‌ای، وکسل
    // ================================================================
    //
    // قاعدهٔ مشترک: هر قلم «یک تکهٔ پیوسته» است؛ هیچ مهرهٔ جدا و پراکنده‌ای ندارد.
    // نوارهای نور و بازتاب (روی کروم و بادکنک) و مهره‌های FDM همه رشته‌های هم‌مسیرند که از ابتدا تا
    // انتهای ضربه کنار هم می‌روند، پس پیوستگی و نرمی مسیر صاف‌شده را همان‌طور نگه می‌دارند.

    /** ترکیب رنگ با سفید: t=۰ همان رنگ، t=۱ سفید (برای مغز نور و درخشش‌ها). */
    private fun mixWhite(c: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (Color.red(c) + (255 - Color.red(c)) * k).toInt().coerceIn(0, 255)
        val g = (Color.green(c) + (255 - Color.green(c)) * k).toInt().coerceIn(0, 255)
        val b = (Color.blue(c) + (255 - Color.blue(c)) * k).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    /** ارتفاع سطح لولهٔ گرد به شعاع r در فاصلهٔ کناری x از محور (برای نشاندن نوار روی سطح). */
    private fun surfZ(r: Float, x: Float): Float = sqrt(max(r * r - x * x, 0f))

    private fun polyPath(pp: FloatArray): Path {
        val path = Path()
        path.moveTo(pp[0], pp[1])
        var i = 2
        while (i + 1 < pp.size) {
            path.lineTo(pp[i], pp[i + 1])
            i += 2
        }
        return path
    }

    /**
     * نئون تیلت‌براش: هالهٔ رنگیِ نرم پشت لوله. چند خط پهنِ کم‌شفاف روی «یک» مسیر کشیده می‌شود،
     * پس درخششِ یک‌دست و بدون لکه است.
     */
    private fun drawNeonGlow(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int) {
        val path = polyPath(FreeDesignTube3D.projected(pts))
        val widths = floatArrayOf(s * 2.9f, s * 2.25f, s * 1.7f, s * 1.25f)
        val alphas = floatArrayOf(0.05f, 0.08f, 0.12f, 0.18f)
        for (k in widths.indices) {
            val al = (a * alphas[k]).toInt().coerceAtLeast(2).coerceAtMost(a)
            canvas.drawPath(path, FreeDesignPens3D.stroke(color, al, widths[k], Paint.Cap.ROUND))
        }
    }

    /** نئون تیلت‌براش: لولهٔ شیشه‌ای مات (رنگ ملایم، لبهٔ روشن‌تر). مغز روشن را [drawNeonCore] می‌کشد. */
    private fun neon(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val rim = shade(color, 1.15f, 0.45f)
        val list = ArrayList<Strand>()
        list.add(Strand(16, { sp, i -> shade(color, 0.8f + 0.04f * sin(sp.d[i] / (s * 3.3f)), 0.78f) }) { _, _, _, o ->
            o[2] = s * 0.5f
            o[3] = s * 0.32f
        })
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(4, { _, _ -> rim }) { _, _, _, o ->
                val x = sign * s * 0.4f
                o[0] = x
                o[1] = surfZ(s * 0.5f, x) * 0.64f * 1.03f
                o[2] = s * 0.05f
                o[3] = s * 0.05f
            })
        }
        return build(out, pts, color, s, a, s * 0.3f, 150, s * 1.4f, 0.25f, 0f, list)
    }

    /** مغز روشن نئون: دو خط نازکِ تخت و پیوسته (رنگی-سفید و سفیدِ داغ) که از ابتدا تا انتها می‌روند. */
    private fun drawNeonCore(canvas: Canvas, pts: List<StrokePoint>, color: Int, s: Float, a: Int) {
        val path = polyPath(FreeDesignTube3D.projected(pts))
        canvas.drawPath(path, FreeDesignPens3D.stroke(mixWhite(color, 0.55f), a, s * 0.3f, Paint.Cap.ROUND))
        canvas.drawPath(path, FreeDesignPens3D.stroke(mixWhite(color, 0.93f), a, s * 0.14f, Paint.Cap.ROUND))
    }

    /**
     * کروم: لولهٔ فلزیِ آینه‌ای. بازتاب‌ها چند نوار تیز و پرتضاد (آسمان سفید، افق تیره، بازتاب زمین و لبهٔ تیره)
     * هستند که روی سطح لوله از ابتدا تا انتها می‌روند؛ پهنا و جای آن‌ها بسیار نرم کم‌وزیاد می‌شود تا «برق» بزند.
     * رنگ قلم، فلز را رنگ می‌کند (پیش‌فرض: کرومِ نقره‌ای-آبی).
     */
    private fun chrome(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val r = s * 0.46f
        val sky = shade(color, 1.9f, 0.12f)
        val horizon = shade(color, 0.2f, 1f)
        val ground = shade(color, 1.25f, 0.5f)
        val edge = shade(color, 0.3f, 1f)
        val list = ArrayList<Strand>()
        list.add(Strand(12, { sp, i -> shade(color, 0.7f + 0.1f * sin(sp.d[i] / (s * 3.4f)), 0.8f) }) { _, _, _, o ->
            o[2] = r
            o[3] = r
        })
        // آسمان: نوار سفید تیز
        list.add(Strand(4, { _, _ -> sky }) { _, d, _, o ->
            val x = -r * 0.36f
            val w = 1f + 0.35f * sin(d / (s * 4.2f))
            o[0] = x
            o[1] = surfZ(r, x) * 1.03f
            o[2] = s * 0.07f * w
            o[3] = s * 0.07f * w
        })
        // افق: نوار تیرهٔ تیز
        list.add(Strand(4, { _, _ -> horizon }) { _, d, _, o ->
            val x = r * 0.06f + sin(d / (s * 5f)) * r * 0.08f
            o[0] = x
            o[1] = surfZ(r, x) * 1.03f
            o[2] = s * 0.055f
            o[3] = s * 0.055f
        })
        // بازتاب زمین: نوار روشنِ ملایم
        list.add(Strand(4, { _, _ -> ground }) { _, _, _, o ->
            val x = r * 0.5f
            o[0] = x
            o[1] = surfZ(r, x) * 1.03f
            o[2] = s * 0.065f
            o[3] = s * 0.065f
        })
        // لبه‌های تیره (لبهٔ فلز)
        for (sign in intArrayOf(-1, 1)) {
            list.add(Strand(4, { _, _ -> edge }) { _, _, _, o ->
                val x = sign * r * 0.86f
                o[0] = x
                o[1] = surfZ(r, x) * 1.03f
                o[2] = s * 0.045f
                o[3] = s * 0.045f
            })
        }
        return build(out, pts, color, s, a, s * 0.3f, 150, s * 1.1f, 1f, s * 0.9f, list)
    }

    /**
     * بادکنکی (Inflate): لولهٔ باد‌کردهٔ ضخیم و بسیار براق، با نفخِ نرم و موجی در طول مسیر؛
     * برق نرم و برق ریز در بالا-چپ و بازتاب روشن در سمت مقابل.
     */
    private fun inflate(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        fun rad(d: Float): Float = s * 0.72f * (1f + 0.07f * sin(d / (s * 2.6f)))
        val glow = mixWhite(color, 0.5f)
        val spark = mixWhite(color, 0.88f)
        val bounce = shade(color, 1.15f, 0.8f)
        val list = ArrayList<Strand>()
        list.add(Strand(16, { sp, i -> shade(color, 0.97f + 0.05f * sin(sp.d[i] / (s * 3.1f))) }) { _, d, _, o ->
            val r = rad(d)
            o[2] = r
            o[3] = r
        })
        list.add(Strand(4, { _, _ -> glow }) { _, d, _, o ->
            val r = rad(d)
            val x = -r * 0.36f
            o[0] = x
            o[1] = surfZ(r, x) * 1.03f
            o[2] = s * 0.11f
            o[3] = s * 0.11f
        })
        list.add(Strand(4, { _, _ -> spark }) { _, d, _, o ->
            val r = rad(d)
            val x = -r * 0.42f
            o[0] = x
            o[1] = surfZ(r, x) * 1.05f
            o[2] = s * 0.05f
            o[3] = s * 0.05f
        })
        list.add(Strand(4, { _, _ -> bounce }) { _, d, _, o ->
            val r = rad(d)
            val x = r * 0.56f
            o[0] = x
            o[1] = surfZ(r, x) * 1.03f
            o[2] = s * 0.07f
            o[3] = s * 0.07f
        })
        return build(out, pts, color, s, a, s * 0.3f, 150, s * 1.3f, 1f, s * 1.1f, list)
    }

    /**
     * چاپ لایه‌ای (FDM): خطی که از چند رشتهٔ نازکِ هم‌مسیر ساخته شده، مثل لایه‌های پلاستیک ذوب‌شدهٔ پرینتر ۳بعدی.
     * رشته‌ها کنار هم و کمی روی‌هم‌افتاده‌اند (بدون شکاف)، وسط بلندتر است (پروفیل گنبدی)
     * و رنگشان یکی‌درمیان کمی روشن/تیره می‌شود؛ پس شیار نرمِ لایه‌ها روی دیواره دیده می‌شود.
     * زیر همه یک لایهٔ تخت و تیره (لایهٔ اول روی بستر) است.
     */
    private fun fdm(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val n = 6
        val pitch = s * 0.17f
        val rb = s * 0.1f
        val half = pitch * n * 0.5f
        val list = ArrayList<Strand>()
        list.add(Strand(4, { _, _ -> shade(color, 0.55f, 0.95f) }) { _, _, _, o ->
            o[1] = -s * 0.02f
            o[2] = half + rb * 0.9f
            o[3] = s * 0.05f
        })
        for (k in 0 until n) {
            val x = (k - (n - 1) / 2f) * pitch
            val t = x / half
            val z = s * 0.13f * sqrt(max(1f - t * t, 0f))
            val c = shade(color, if (k % 2 == 0) 1f else 0.84f)
            list.add(Strand(6, { _, _ -> c }) { _, _, _, o ->
                o[0] = x
                o[1] = z
                o[2] = rb
                o[3] = rb * 0.85f
            })
        }
        return build(out, pts, color, s, a, s * 0.3f, 150, s * 1.0f, 0.3f, s * 0.7f, list)
    }

    /**
     * ماینکرافت / وکسل: مکعب‌های هم‌اندازه روی یک شبکهٔ سراسری. خانه‌ها لبه‌به‌لبه به هم می‌چسبند
     * ([FreeDesignVoxelGrid])، پس ضربه یک پلکانِ پیوسته از بلوک است نه مکعب‌های جدا.
     *
     * همهٔ بلوک‌ها «یک» مش‌اند: فقط وجه‌های دیده‌شده ساخته می‌شود (روبرو، بالا، راست)؛ وجهی که به بلوک همسایه
     * چسبیده حذف می‌شود. نمای مورب ثابت است تا خانه‌ها دقیقاً زیر انگشت بنشینند. روشنیِ بالا، میانهٔ روبرو و
     * تیرگی راست از نورپردازی خودِ مش می‌آید و هر بلوک هم کمی رنگ متفاوت دارد (مثل بافت ماینکرافت).
     */
    private fun voxel(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = pts.size
        val xs = FloatArray(m)
        val ys = FloatArray(m)
        var len = 0f
        for (i in 0 until m) {
            xs[i] = pts[i].x
            ys[i] = pts[i].y
            if (i > 0) {
                val dd = hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
                if (dd.isFinite()) len += dd
            }
        }
        val c = FreeDesignVoxelGrid.cellSize(s, len)
        val cells = FreeDesignVoxelGrid.cells(xs, ys, m, c)
        val cnt = cells.size / 2
        if (cnt == 0) return 0

        // با چرخش لمسیِ کاربر وجه‌های پشت و چپ و پایین هم دیده می‌شوند
        val full = !tubeHalf()
        val h = c * 0.5f
        val ox = c * 0.38f     // جابه‌جایی عمق به سمت بالا-راست (نمای مورب)
        val oy = -c * 0.38f

        val occupied = HashSet<Long>(cnt * 2)
        fun key(gx: Int, gy: Int): Long = (gx.toLong() shl 32) or (gy.toLong() and 0xFFFFFFFFL)
        var minGx = Int.MAX_VALUE
        var maxGx = Int.MIN_VALUE
        var minGy = Int.MAX_VALUE
        var maxGy = Int.MIN_VALUE
        for (i in 0 until cnt) {
            val gx = cells[i * 2]
            val gy = cells[i * 2 + 1]
            occupied.add(key(gx, gy))
            if (gx < minGx) minGx = gx
            if (gx > maxGx) maxGx = gx
            if (gy < minGy) minGy = gy
            if (gy > maxGy) maxGy = gy
        }
        val minX = minGx * c
        val maxX = (maxGx + 1) * c + ox
        val minY = minGy * c + oy
        val maxY = (maxGy + 1) * c
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        val sc = max(max(maxX - minX, maxY - minY) / 2f + c * 0.3f, 4f)
        val inv = 1f / sc

        val verts = FloatArray(cnt * 8 * 3)
        val faces = ArrayList<IntArray>(cnt * 3)
        val colors = ArrayList<Int>(cnt * 3)
        val shadow = FloatArray(cnt * 2)

        for (i in 0 until cnt) {
            val gx = cells[i * 2]
            val gy = cells[i * 2 + 1]
            val x0 = gx * c
            val x1 = x0 + c
            val y0 = gy * c
            val y1 = y0 + c
            shadow[i * 2] = x0 + h
            shadow[i * 2 + 1] = y0 + h
            val b = i * 8
            // جلو (z=+h): ۰=بالاچپ ۱=بالاراست ۲=پایین‌راست ۳=پایین‌چپ؛ پشت (z=-h) با جابه‌جایی مورب: ۴ تا ۷
            val px = floatArrayOf(x0, x1, x1, x0, x0 + ox, x1 + ox, x1 + ox, x0 + ox)
            val py = floatArrayOf(y0, y0, y1, y1, y0 + oy, y0 + oy, y1 + oy, y1 + oy)
            for (k in 0 until 8) {
                val o = (b + k) * 3
                verts[o] = (px[k] - cx) * inv
                verts[o + 1] = -(py[k] - cy) * inv
                verts[o + 2] = (if (k < 4) h else -h) * inv
            }
            // رنگ هر بلوک کمی فرق دارد؛ هرگز تصادفی نیست (از مختصات خانه می‌آید)
            val v = 0.9f + 0.2f * hr(gx * 73856093 xor gy * 19349663, 5)
            val front = shade(color, v)
            val top = shade(color, v * 1.06f)
            val side = shade(color, v * 1.3f, 0.95f)

            faces.add(intArrayOf(b, b + 1, b + 2, b + 3)); colors.add(front)
            if (!occupied.contains(key(gx, gy - 1))) {
                faces.add(intArrayOf(b, b + 1, b + 5, b + 4)); colors.add(top)
            }
            if (!occupied.contains(key(gx + 1, gy))) {
                faces.add(intArrayOf(b + 1, b + 2, b + 6, b + 5)); colors.add(side)
            }
            if (full) {
                faces.add(intArrayOf(b + 4, b + 5, b + 6, b + 7)); colors.add(front)
                if (!occupied.contains(key(gx, gy + 1))) {
                    faces.add(intArrayOf(b + 3, b + 2, b + 6, b + 7)); colors.add(top)
                }
                if (!occupied.contains(key(gx - 1, gy))) {
                    faces.add(intArrayOf(b, b + 3, b + 7, b + 4)); colors.add(side)
                }
            }
        }
        val mesh = Mini3D.Mesh(verts, faces, colors.toIntArray())
        val st = Stamp(cx, cy, 0f, mesh, 0f, 0f, 0f, sc, color, a, 0.15f, 0f)
        st.shadowPts = shadow
        st.shadowW = c * 0.9f
        out.add(st)
        return 0
    }

    // ---------------------------------------------------------------- پیش‌نمایش نوار قلم

    /**
     * پیش‌نمایش ثابت: همان رسم واقعی روی یک مسیر موج‌دار کوتاه.
     * [colorOverride]: اگر کاربر از آیکون «رنگ قلم» رنگی انتخاب کرده باشد، پیش‌نمایش با همان رنگ کشیده می‌شود؛
     * null یعنی رنگ پیش‌فرض خود قلم.
     */
    fun renderPreview(canvas: Canvas, pen: DesignPen, w: Float, h: Float, colorOverride: Int? = null) {
        val spec = byId[pen.id]
        if (spec == null) {
            // قلم سه‌بعدیِ ثابتِ ترند (tr3_*)
            FreeDesignPensTrendDock.renderPreview(canvas, pen, w, h, colorOverride)
            return
        }
        val pts = ArrayList<StrokePoint>()
        val n = 18
        for (i in 0..n) {
            val u = i / n.toFloat()
            pts.add(StrokePoint(w * (0.16f + 0.68f * u), h * 0.56f + sin(u * PI.toFloat() * 1.6f) * h * 0.1f, 0L))
        }
        canvas.save()
        canvas.clipRect(RectF(2f, 2f, w - 2f, h - 2f))
        val size = when (spec.variant) {
            V_PIXEL, V_STIPPLE, V_MOSAIC, V_VOXEL -> h * 0.17f
            V_SPLATTER, V_DRIP, V_ROLLER, V_CPENCIL, V_REED -> h * 0.15f
            else -> h * 0.19f
        }
        draw(canvas, pts, pen, colorOverride ?: spec.color, size, 255)
        canvas.restore()
    }
}
