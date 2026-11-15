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
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * ۵۰ قلم سه‌بعدیِ «ثابت» (شناسه‌ها با 3d_ شروع می‌شوند و نوع آن‌ها PenKind.P3D_GEN است).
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
        sp("lowpoly", AppLang.t("لوپلی (Low Poly)", "Low Poly"), 0xFF42A5F5, V_LOWPOLY)
    )

    private val byId: Map<String, Spec> = specs.associateBy { it.id }

    fun has(id: String): Boolean = byId.containsKey(id)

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
        val spec = byId[pen.id] ?: return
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
            else -> soft(out, pts, color, s, alpha)
        }
        render(canvas, rawPts, out, shadow)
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

    /** قلم‌موی روغنی: لکه‌های برجستهٔ له‌شده با تغییر رنگ و جای اندک. */
    private fun oil(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_OIL)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.35f, 170))
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val j = (hr(i, 1) - 0.5f) * 2f * s * 0.22f
            val col = hueShift(shade(color, 0.82f + 0.36f * hr(i, 2)), (hr(i, 3) - 0.5f) * 16f)
            out.add(
                Stamp(
                    f.x + nx * j, f.y + ny * j, 0f, m,
                    hr(i, 4) * 0.6f, 0.45f, -f.ang + (hr(i, 5) - 0.5f) * 0.5f,
                    s * 0.75f, col, a, 0.7f, s * 0.7f
                )
            )
        }
        return (a * 0.04f).toInt()
    }

    /** آبرنگ: قرص‌های شفاف روی هم که لکهٔ نرم می‌سازند. */
    private fun watercolor(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_WATERCOLOR)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.3f, 150))
        val pi = PI.toFloat()
        val al = (a * 0.2f).toInt().coerceAtLeast(6).coerceAtMost(a)
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val j = (hr(i, 1) - 0.5f) * 2f * s * 0.3f
            val col = hueShift(shade(color, 0.92f + 0.16f * hr(i, 2)), (hr(i, 3) - 0.5f) * 20f)
            out.add(
                Stamp(
                    f.x + nx * j, f.y + ny * j, 0f, m,
                    hr(i, 4) * pi, 1.3f, hr(i, 5) * pi,
                    s * 0.85f, col, al, 0.05f, 0f
                )
            )
        }
        return 0
    }

    /** قلم پیکسلی: مکعب‌های ایزومتریک روی شبکهٔ منظم. */
    private fun pixel(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_PIXEL)
        val cell = max(s, 6f)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, cell * 0.5f, 400))
        val seen = HashSet<Long>()
        for (f in fr) {
            val gx = floor(f.x / cell + 0.5f).toInt()
            val gy = floor(f.y / cell + 0.5f).toInt()
            val key = gx.toLong() * 100003L + gy.toLong()
            if (!seen.add(key)) continue
            val px = gx * cell
            val py = gy * cell
            val v = (((gx * 7 + gy * 13) % 3) + 3) % 3
            val c = shade(color, 0.9f + 0.08f * v)
            out.add(Stamp(px, py, py * 0.001f, m, 0.785f, 0.62f, 0f, cell * 0.7f, c, a, 0.4f, cell * 0.45f))
        }
        return (a * 0.16f).toInt()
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

    /** اسپری: ابری از قطره‌های ریز براق دور مسیر. */
    private fun spray(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_SPRAY)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.5f, 70))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..2) {
                val idx = i * 3 + k
                val ang = hr(idx, 1) * twoPi
                val rr = s * 1.4f * sqrt(hr(idx, 2))
                out.add(
                    Stamp(
                        f.x + cos(ang) * rr, f.y + sin(ang) * rr, 0f, m,
                        0f, 0f, 0f,
                        s * (0.1f + 0.2f * hr(idx, 3)),
                        shade(color, 0.8f + 0.4f * hr(idx, 4)),
                        (a * (0.5f + 0.45f * hr(idx, 5))).toInt(), 0.85f, 0f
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

    /** گچ: کلوخه‌های پهن و مات با دانهٔ روشن و تیره. */
    private fun chalk(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CHALK)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.35f, 110))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..1) {
                val idx = i * 2 + k
                out.add(
                    Stamp(
                        f.x + (hr(idx, 2) - 0.5f) * s * 0.9f, f.y + (hr(idx, 3) - 0.5f) * s * 0.9f, 0f, m,
                        hr(idx, 4) * twoPi, 0.9f + hr(idx, 5) * 0.5f, hr(idx, 6) * twoPi,
                        s * (0.55f + 0.45f * hr(idx, 1)),
                        shade(color, 0.8f + 0.25f * hr(idx, 7), 0.9f), (a * 0.88f).toInt(), 0.04f, 0f
                    )
                )
            }
        }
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

    /** ذغال طراحی: تکه‌های زاویه‌دار و مات در جهت ضربه، با لکهٔ دودیِ نرم زیرشان. */
    private fun charcoal(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CHARCOAL)
        val smudge = mesh(V_WATERCOLOR)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.32f, 110))
        val pi = PI.toFloat()
        val smudgeA = (a * 0.14f).toInt().coerceAtLeast(5).coerceAtMost(a)
        for ((i, f) in fr.withIndex()) {
            if (i % 2 == 0) {
                out.add(
                    Stamp(
                        f.x + (hr(i, 8) - 0.5f) * s * 0.5f, f.y + (hr(i, 9) - 0.5f) * s * 0.5f, -1f, smudge,
                        hr(i, 10) * pi, 1.3f, hr(i, 11) * pi,
                        s * 1.05f, shade(color, 0.7f, 0.8f), smudgeA, 0.02f, 0f
                    )
                )
            }
            for (k in 0..1) {
                val idx = i * 2 + k
                out.add(
                    Stamp(
                        f.x + (hr(idx, 2) - 0.5f) * s * 0.85f, f.y + (hr(idx, 3) - 0.5f) * s * 0.85f, 0f, m,
                        hr(idx, 4) * 2f * pi, hr(idx, 5) * 0.9f, -f.ang - pi / 2f + (hr(idx, 6) - 0.5f) * 1.1f,
                        s * (0.55f + 0.5f * hr(idx, 1)),
                        shade(color, 0.6f + 0.4f * hr(idx, 7), 0.9f), (a * 0.9f).toInt(), 0.03f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** پاستل روغنی: میله‌های چاق و گرد موم که کنار هم و کمی کج در جهت ضربه می‌خوابند. */
    private fun pastel(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_PASTEL)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.48f, 100))
        val pi = PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            for (k in 0..1) {
                val idx = i * 2 + k
                val off = (if (k == 0) -0.3f else 0.3f) * s + (hr(idx, 1) - 0.5f) * s * 0.25f
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, 0f, m,
                        0f, 0.25f, -f.ang - pi / 2f + (hr(idx, 3) - 0.5f) * 0.7f,
                        s * 1.25f, shade(color, 0.82f + 0.3f * hr(idx, 2), 0.95f), a, 0.35f, 0f
                    )
                )
            }
        }
        return 0
    }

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

    /** قلم‌موی تخت: پنج رشتهٔ مو که هر کدام خط رنگیِ مخصوص خودش را در طول ضربه می‌کشد. */
    private fun flatBrush(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_FLATBRUSH)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.34f, 90))
        val n = 5
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            for (k in 0 until n) {
                val idx = i * n + k
                val off = (k - (n - 1) / 2f) * s * 0.23f
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, 0f, m,
                        0f, 0.35f, -f.ang,
                        s * (1.05f + 0.5f * hr(idx, 1)),
                        shade(color, 0.8f + 0.32f * hr(k, 2) + 0.06f * hr(idx, 3), 0.95f), a, 0.3f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** قلم‌موی خشک: رشته‌های نازک و بریده‌بریده با فاصله‌های خالی، مثل رنگِ کم‌مانده روی بوم زبر. */
    private fun dryBrush(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_DRYBRUSH)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.4f, 80))
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            for (k in 0..5) {
                val idx = i * 6 + k
                if (hr(idx, 7) < 0.32f) continue
                val off = (hr(k, 1) - 0.5f) * 2f * s * 0.8f + (hr(idx, 2) - 0.5f) * s * 0.06f
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, 0f, m,
                        0f, 0.4f, -f.ang + (hr(idx, 4) - 0.5f) * 0.06f,
                        s * (0.9f + 1.6f * hr(idx, 3)),
                        shade(color, 0.7f + 0.4f * hr(idx, 5)), (a * (0.7f + 0.3f * hr(idx, 6))).toInt(), 0.1f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** کاردک نقاشی: تیغه‌های پهن و کج که مثل ضربهٔ کاردک روی هم می‌نشینند و یال براق دارند. */
    private fun knife(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_KNIFE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.4f, 90))
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val j = (hr(i, 1) - 0.5f) * s * 0.25f
            val tone = 0.82f + 0.3f * (0.5f + 0.5f * sin(i * 0.7f))
            val roll = -f.ang + 0.32f + (hr(i, 2) - 0.5f) * 0.18f
            out.add(
                Stamp(
                    f.x + nx * j, f.y + ny * j, 0f, m,
                    0f, 1.25f, roll, s * 1.15f, shade(color, tone, 0.95f), a, 0.65f, s * 0.6f
                )
            )
            if (i % 2 == 0) {
                val j2 = j + (hr(i, 3) - 0.5f) * s * 0.3f
                out.add(
                    Stamp(
                        f.x + nx * j2, f.y + ny * j2, 0.5f, m,
                        0f, 1.25f, roll, s * 0.7f, shade(color, 1.2f, 0.75f), a, 0.95f, 0f
                    )
                )
            }
        }
        return (a * 0.1f).toInt()
    }

    /** پاشش رنگ: قطره‌های براق و خیس؛ قطرهٔ اصلی روی مسیر و ریزقطره‌های کشیده که به اطراف پاشیده‌اند. */
    private fun splatter(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_SPLATTER)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.7f, 55))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            out.add(
                Stamp(
                    f.x, f.y, 0f, m, 0f, 0.25f, -f.ang,
                    s * 0.42f * (0.8f + 0.4f * hr(i, 1)), shade(color, 0.9f + 0.15f * hr(i, 2)), a, 0.95f, s * 0.4f
                )
            )
            for (k in 0..4) {
                val idx = i * 5 + k
                val ang = hr(idx, 1) * twoPi
                val u = hr(idx, 2)
                val d = s * (0.55f + 2.6f * u * u)
                val r = (s * (0.05f + 0.2f * (1f - u * u) * (0.5f + hr(idx, 3)))).coerceAtLeast(1.5f)
                out.add(
                    Stamp(
                        f.x + cos(ang) * d, f.y + sin(ang) * d, 0f, m, 0f, 0.25f, -ang,
                        r, shade(color, 0.85f + 0.25f * hr(idx, 4)), (a * (0.75f + 0.25f * hr(idx, 5))).toInt(), 0.95f, 0f
                    )
                )
            }
        }
        return (a * 0.05f).toInt()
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

    /** هاشور طراحی: خط‌های کج و کوتاه عمود بر مسیر، و گاهی هاشور متقاطع. */
    private fun hatch(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_HATCH)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.5f, 130))
        val pi = PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val len = s * (1.5f + 0.5f * hr(i, 1))
            val dir = f.ang + pi / 2f - 0.7f + (hr(i, 2) - 0.5f) * 0.12f
            out.add(
                Stamp(
                    f.x, f.y, 0f, m, 0f, 0.2f, -dir - pi / 2f,
                    len, shade(color, 0.8f + 0.25f * hr(i, 3)), a, 0.4f, 0f
                )
            )
            if (i % 3 == 1) {
                val dir2 = f.ang + pi / 2f + 0.7f
                out.add(
                    Stamp(
                        f.x, f.y, 0.5f, m, 0f, 0.2f, -dir2 - pi / 2f,
                        len * 0.8f, shade(color, 0.68f), a, 0.4f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** چسب نقاشی: تکه‌نوارهای پهن و نیمه‌شفاف که کمی کج و روی هم چسبیده‌اند. */
    private fun tape(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_TAPE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 2.3f, 45))
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val j = (hr(i, 1) - 0.5f) * s * 0.3f
            out.add(
                Stamp(
                    f.x + nx * j, f.y + ny * j, i * 0.01f, m,
                    0f, 0.22f, -f.ang + (hr(i, 3) - 0.5f) * 0.16f,
                    s * 3f, shade(color, 0.95f + 0.1f * hr(i, 2), 0.78f), (a * 0.82f).toInt(), 0.25f, s * 0.9f
                )
            )
        }
        return (a * 0.07f).toInt()
    }

    /** قلم برداری: خط باریک و براق با نقطه‌های لنگر (مکعب‌های کوچک) و دستهٔ بزیه در دو سمتشان. */
    private fun vector(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val dot = mesh(V_STIPPLE)
        val box = mesh(V_VECTOR)
        val bar = mesh(V_HANDLE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.17f, 200))
        for (f in fr) {
            out.add(Stamp(f.x, f.y, 0f, dot, 0f, 0.3f, 0f, s * 0.17f, color, a, 0.7f, 0f))
        }
        // نقطه‌های لنگر: هر چند عرض قلم یکی، و یکی هم در انتهای ضربه
        val af = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 3.4f, 40))
        val anchors = ArrayList<FloatArray>()
        for (f in af) anchors.add(floatArrayOf(f.x, f.y, f.ang))
        if (pts.size > 1) {
            val p = pts[pts.size - 1]
            val q = pts[pts.size - 2]
            val last = anchors.lastOrNull()
            if (last == null || hypot(p.x - last[0], p.y - last[1]) > s * 1.2f) {
                anchors.add(floatArrayOf(p.x, p.y, atan2(p.y - q.y, p.x - q.x)))
            }
        }
        val pi = PI.toFloat()
        val light = shade(color, 1.25f, 0.45f)
        val handleC = shade(color, 0.8f)
        for (an in anchors) {
            val ax = an[0]
            val ay = an[1]
            val ang = an[2]
            val dx = cos(ang) * s * 1.3f
            val dy = sin(ang) * s * 1.3f
            out.add(Stamp(ax, ay, 1f, bar, 0f, 0f, -ang - pi / 2f, s * 2.6f, handleC, a, 0.4f, 0f))
            out.add(Stamp(ax + dx, ay + dy, 2f, dot, 0f, 0.3f, 0f, s * 0.2f, light, a, 0.9f, 0f))
            out.add(Stamp(ax - dx, ay - dy, 2f, dot, 0f, 0.3f, 0f, s * 0.2f, light, a, 0.9f, 0f))
            out.add(Stamp(ax, ay, 3f, box, 0f, 0.45f, -ang, s * 0.62f, light, a, 0.6f, s * 0.3f))
        }
        return (a * 0.06f).toInt()
    }

    /** خط‌چین فنی: الگوی خط‌ـ‌نقطهٔ نقشه‌کشی؛ خط بلند، فاصله، نقطهٔ گرد، فاصله. */
    private fun dashLine(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_DASH)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.2f, 260))
        val period = s * 4.4f
        val dotColor = shade(color, 1.1f, 0.7f)
        for (f in fr) {
            val u = (f.dist % period) / period
            if (u < 0.55f) {
                out.add(Stamp(f.x, f.y, 0f, m, 0f, 0.3f, 0f, s * 0.26f, color, a, 0.7f, 0f))
            } else if (u >= 0.72f && u <= 0.8f) {
                out.add(Stamp(f.x, f.y, 0f, m, 0f, 0.3f, 0f, s * 0.4f, dotColor, a, 0.9f, 0f))
            }
        }
        return 0
    }


    // ---------------------------------------------------------------- ده قلم تازهٔ دیگر برای طراحی و نقاشی

    /** کنته سپیا: سه میلهٔ چهارگوش و تیز که مرتب کنار هم در جهت ضربه می‌خوابند و رویشان نور می‌خورد. */
    private fun conte(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CONTE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.5f, 120))
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            for (k in 0..2) {
                val idx = i * 3 + k
                val off = (k - 1) * s * 0.42f + (hr(idx, 1) - 0.5f) * s * 0.1f
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, 0f, m,
                        0f, 0.55f, -f.ang + (hr(idx, 2) - 0.5f) * 0.12f,
                        s * 1.25f, shade(color, 0.78f + 0.32f * hr(idx, 3), 0.95f), a, 0.25f, 0f
                    )
                )
            }
        }
        return (a * 0.06f).toInt()
    }

    /** گواش مات: لکه‌های گنبدی و غلیظ که پشت‌سرهم و کمی نامنظم روی هم می‌نشینند. */
    private fun gouache(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_GOUACHE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.32f, 170))
        val pi = PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val j = (hr(i, 1) - 0.5f) * 2f * s * 0.28f
            out.add(
                Stamp(
                    f.x + nx * j, f.y + ny * j, 0f, m,
                    hr(i, 3) * 2f * pi, 1.2f, hr(i, 4) * pi,
                    s * 0.8f, shade(color, 0.9f + 0.2f * hr(i, 2), 0.97f), a, 0.08f, s * 0.6f
                )
            )
        }
        return (a * 0.04f).toInt()
    }

    /** قلم‌موی بادبزنی: نُه رشتهٔ مو که مثل بادبزن باز شده‌اند، با طول و رنگ کمی متفاوت. */
    private fun fanBrush(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_FAN)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.55f, 110))
        val pi = PI.toFloat()
        val n = 9
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            for (k in 0 until n) {
                val u = (k - (n - 1) / 2f) / ((n - 1) / 2f)
                val idx = i * n + k
                val off = u * s * 1.05f
                val dir = f.ang + u * 0.16f
                val len = s * (1f + 0.7f * hr(idx, 1))
                val tone = 0.78f + 0.3f * (0.5f + 0.5f * cos(u * 2.4f)) + 0.1f * hr(idx, 2)
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, 0f, m,
                        0f, 0.3f, -dir - pi / 2f,
                        len, shade(color, tone, 0.95f), (a * (0.78f + 0.22f * hr(idx, 3))).toInt(), 0.35f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** غلتک نقاشی: استوانه‌های عمود بر مسیر که پشت‌سرهم غلتیده‌اند و نوار پهن و حلقه‌حلقه می‌سازند. */
    private fun roller(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_ROLLER)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.3f, 190))
        val pi = PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val tone = 0.9f + 0.14f * sin(f.dist / (s * 0.9f))
            out.add(
                Stamp(
                    f.x, f.y, 0f, m, 0f, 0.28f, -f.ang - pi,
                    s * 1.9f, shade(color, tone, 0.97f), a, 0.3f, if (i % 3 == 0) s * 0.7f else 0f
                )
            )
        }
        return (a * 0.05f).toInt()
    }

    /** مداد رنگی چوبی: دستهٔ مداد شش‌ضلعی با نوک تراشیده که جلوی مسیر را نشان می‌دهند. */
    private fun colorPencil(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CPENCIL)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.85f, 120))
        val pi = PI.toFloat()
        // از آخر به اول: مدادِ جلویی روی عقبی می‌افتد تا نوک هر مداد دیده شود
        for (i in fr.indices.reversed()) {
            val f = fr[i]
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val off = (hr(i, 1) - 0.5f) * s * 0.5f
            val c = hueShift(shade(color, 0.9f + 0.2f * hr(i, 2)), (hr(i, 3) - 0.5f) * 36f)
            out.add(
                Stamp(
                    f.x + nx * off, f.y + ny * off, 0f, m,
                    hr(i, 4) * pi, 0.3f, -f.ang - pi / 2f + (hr(i, 5) - 0.5f) * 0.35f,
                    s * 1.45f, c, a, 0.5f, s * 0.4f
                )
            )
        }
        return (a * 0.1f).toInt()
    }

    /** رنگ چکه‌ای: کلوخه‌های براق و خیس که از بعضی‌شان قطره‌هایی با طول‌های مختلف به پایین می‌چکد. */
    private fun drip(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val blob = mesh(V_DRIP)
        val tail = mesh(V_DRIPTAIL)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.5f, 150))
        for ((i, f) in fr.withIndex()) {
            val r = s * 0.5f * (0.8f + 0.4f * hr(i, 1))
            val col = shade(color, 0.9f + 0.15f * hr(i, 2))
            if (hr(i, 3) < 0.34f) {
                val h = s * (1.4f + 2.8f * hr(i, 4))
                val sc = h / 1.52f
                val dx = (hr(i, 5) - 0.5f) * r * 0.6f
                out.add(Stamp(f.x + dx, f.y + 0.52f * sc, 0f, tail, 0f, 0.1f, 0f, sc, col, a, 0.9f, 0f))
            }
            out.add(Stamp(f.x, f.y, 0f, blob, 0f, 0.3f, 0f, r, col, a, 0.95f, r))
        }
        return (a * 0.06f).toInt()
    }

    /** رنگ روغن ضخیم (امپاستو): دو رشتهٔ دندانه‌دار و براقِ رنگ غلیظ که از تیوب بیرون ریخته‌اند. */
    private fun impasto(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_IMPASTO)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.75f, 120))
        val pi = PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            for (k in 0..1) {
                val idx = i * 2 + k
                val off = (if (k == 0) -0.3f else 0.3f) * s + (hr(idx, 1) - 0.5f) * s * 0.2f
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, 0f, m,
                        0f, 0.35f, -f.ang - pi / 2f + (hr(idx, 2) - 0.5f) * 0.3f,
                        s * 1.55f, hueShift(shade(color, 0.8f + 0.4f * hr(idx, 3)), (hr(idx, 4) - 0.5f) * 14f),
                        a, 0.85f, s * 0.4f
                    )
                )
            }
        }
        return (a * 0.06f).toInt()
    }

    /** ورق طلا: تکه‌های شش‌ضلعیِ نازک و بسیار براق که با زاویه‌های مختلف دور مسیر ریخته‌اند. */
    private fun goldLeaf(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_GOLDLEAF)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.35f, 120))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..2) {
                val idx = i * 3 + k
                val ang = hr(idx, 1) * twoPi
                val rr = s * 0.85f * sqrt(hr(idx, 2))
                out.add(
                    Stamp(
                        f.x + cos(ang) * rr, f.y + sin(ang) * rr, 0f, m,
                        hr(idx, 5) * twoPi, 0.9f + 0.9f * hr(idx, 6), hr(idx, 7) * twoPi,
                        s * (0.5f + 0.7f * hr(idx, 3)), shade(color, 0.8f + 0.5f * hr(idx, 4), 0.85f), a, 1f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** اسفنج رنگ: هر لمسِ اسفنج خوشه‌ای از برجستگی‌های ریز و متخلخل است. */
    private fun sponge(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_SPONGE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.75f, 100))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..6) {
                val idx = i * 7 + k
                val ang = hr(idx, 1) * twoPi
                val rr = if (k == 0) 0f else s * 0.62f * sqrt(hr(idx, 2))
                val sz = s * (if (k == 0) 0.5f else 0.2f + 0.2f * hr(idx, 3))
                out.add(
                    Stamp(
                        f.x + cos(ang) * rr, f.y + sin(ang) * rr, 0f, m, 0f, 0.3f, 0f,
                        sz, shade(color, 0.78f + 0.4f * hr(idx, 4), 0.95f), (a * (0.82f + 0.18f * hr(idx, 5))).toInt(),
                        0.1f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** قلم نی: ساقه‌های نیِ گره‌دار که سر به سر در جهت ضربه می‌خوابند. */
    private fun reed(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_REED)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 1.5f, 100))
        val pi = PI.toFloat()
        // از آخر به اول تا هر ساقه روی ساقهٔ پشتی بیفتد
        for (i in fr.indices.reversed()) {
            val f = fr[i]
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            val off = (hr(i, 1) - 0.5f) * s * 0.3f
            out.add(
                Stamp(
                    f.x + nx * off, f.y + ny * off, 0f, m,
                    hr(i, 2) * pi, 0.25f, -f.ang - pi / 2f + (hr(i, 3) - 0.5f) * 0.2f,
                    s * 2.1f, shade(color, 0.85f + 0.25f * hr(i, 4), 0.95f), a, 0.45f, s * 0.35f
                )
            )
        }
        return (a * 0.08f).toInt()
    }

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

    /** گرافیت نرم 6B: لکه‌های نازک و کم‌رنگ که روی هم سایه‌روشن می‌سازند. */
    private fun graphite(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_GRAPHITE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.3f, 160))
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            for (k in 0..2) {
                val idx = i * 3 + k
                val off = (hr(idx, 1) - 0.5f) * s * 1.1f
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, 0f, m,
                        0f, 1.25f, -f.ang + (hr(idx, 2) - 0.5f) * 0.4f,
                        s * (0.6f + 0.5f * hr(idx, 3)), shade(color, 0.75f + 0.35f * hr(idx, 4), 0.9f),
                        (a * (0.25f + 0.25f * hr(idx, 5))).toInt(), 0.2f, 0f
                    )
                )
            }
        }
        return 0
    }

    /** موزاییک نقاشی: کاشی‌های کوچک روی شبکه، با لرزش و تغییر رنگ کم؛ فاصلهٔ بین کاشی‌ها دیده می‌شود. */
    private fun mosaic(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_MOSAIC)
        val cell = max(s * 0.9f, 7f)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, cell * 0.5f, 400))
        val seen = HashSet<Long>()
        for (f in fr) {
            val gx = floor(f.x / cell + 0.5f).toInt()
            val gy = floor(f.y / cell + 0.5f).toInt()
            val key = gx.toLong() * 100003L + gy.toLong()
            if (!seen.add(key)) continue
            val kk = gx * 31 + gy
            val px = gx * cell + (hr(kk, 1) - 0.5f) * cell * 0.12f
            val py = gy * cell + (hr(kk, 2) - 0.5f) * cell * 0.12f
            val c = hueShift(shade(color, 0.8f + 0.35f * hr(kk, 3)), (hr(kk, 4) - 0.5f) * 30f)
            out.add(Stamp(px, py, py * 0.001f, m, 0f, 0.35f, (hr(kk, 5) - 0.5f) * 0.3f, cell * 0.9f, c, a, 0.55f, cell * 0.35f))
        }
        return (a * 0.1f).toInt()
    }

    /** کلاژ کاغذی: تکه‌کاغذ‌های پنج‌ضلعی با رنگ‌های نزدیک که روی هم ریخته‌اند. */
    private fun collage(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_COLLAGE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.45f, 120))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..1) {
                val idx = i * 2 + k
                val ang = hr(idx, 1) * twoPi
                val rr = s * 0.5f * sqrt(hr(idx, 2))
                out.add(
                    Stamp(
                        f.x + cos(ang) * rr, f.y + sin(ang) * rr, idx * 0.001f, m,
                        hr(idx, 3) * twoPi, 1.35f + (hr(idx, 4) - 0.5f) * 0.2f, hr(idx, 5) * twoPi,
                        s * (0.55f + 0.5f * hr(idx, 6)),
                        hueShift(shade(color, 0.85f + 0.3f * hr(idx, 7)), (hr(idx, 8) - 0.5f) * 70f),
                        a, 0.1f, s * 0.3f
                    )
                )
            }
        }
        return (a * 0.05f).toInt()
    }

    /** شیشهٔ رنگی (ویترای): عدسی‌های شش‌ضلعیِ براق با حاشیهٔ تیرهٔ سرب. */
    private fun stainedGlass(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_STAINED)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.55f, 130))
        val pi = PI.toFloat()
        val lead = 0xFF263238.toInt()
        for ((i, f) in fr.withIndex()) {
            val spin = hr(i, 1) * pi / 3f
            val roll = hr(i, 2) * pi
            out.add(Stamp(f.x, f.y, -0.01f, m, spin, 1.1f, roll, s * 0.8f, lead, a, 0.4f, s * 0.35f))
            out.add(
                Stamp(
                    f.x, f.y, 0.01f, m, spin, 1.1f, roll, s * 0.66f,
                    hueShift(shade(color, 0.9f + 0.2f * hr(i, 3)), ((i % 5) - 2) * 18f),
                    (a * 0.85f).toInt(), 0.95f, 0f
                )
            )
        }
        return (a * 0.05f).toInt()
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

    /** خاک رس زی‌براش (Clay Buildup): نوارهای پهن و مات خاک رس که دو ردیف روی هم انباشته می‌شوند. */
    private fun clayBuild(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_CLAY)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.4f, 150))
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            for (k in 0..1) {
                val idx = i * 2 + k
                val off = (k - 0.5f) * s * 0.5f + (hr(idx, 1) - 0.5f) * s * 0.15f
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, 0f, m,
                        0f, 0.4f, -f.ang + (hr(idx, 2) - 0.5f) * 0.25f,
                        s * 0.62f, shade(color, 0.82f + 0.3f * hr(idx, 3), 0.9f), a, 0.15f, s * 0.5f
                    )
                )
            }
        }
        return (a * 0.06f).toInt()
    }

    /** مار تیلت‌براش: سه ردیف فلس شش‌ضلعیِ براق که نیم‌گام جابه‌جا شده‌اند و رنگشان کمی می‌چرخد. */
    private fun snakeScales(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_SNAKE)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.5f, 120))
        val pi = PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            val nx = -sin(f.ang)
            val ny = cos(f.ang)
            for (k in -1..1) {
                val off = k * s * 0.55f + (if (i % 2 == 0) 0f else s * 0.27f)
                val idx = i * 3 + (k + 1)
                out.add(
                    Stamp(
                        f.x + nx * off, f.y + ny * off, i * 0.01f, m,
                        0f, 0.95f, -f.ang - pi / 2f,
                        s * 0.62f, hueShift(shade(color, 0.8f + 0.3f * hr(idx, 1)), k * 14f), a, 0.8f, s * 0.3f
                    )
                )
            }
        }
        return (a * 0.05f).toInt()
    }

    /** سیم و مهرهٔ تیلت‌براش: سیم نازکِ پیوسته و مهره‌های درشت و براق در فاصله‌های منظم. */
    private fun wireBead(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val bead = mesh(V_BEADS)
        val r = max(s * 0.09f, 1.2f)
        val sp = T.spine(pts, max(1.5f, s * 0.3f), 200, s) ?: return 0
        val wc = shade(color, 0.92f)
        val wire = T.tube(sp, 8, tubeHalf(), colorAt = { wc }) { _, _, _, _, o ->
            o[2] = r
            o[3] = r
        }
        addTube(out, sp, wire, color, a, 0.9f, 0f)
        val fb = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 2.4f, 40))
        for ((i, f) in fb.withIndex()) {
            out.add(
                Stamp(
                    f.x, f.y, 1f, bead, 0f, 0.3f, 0f,
                    s * 0.5f, hueShift(color, 40f + i * 20f), a, 0.95f, s * 0.4f
                )
            )
        }
        return (a * 0.05f).toInt()
    }

    /** لوپلی: بلورهای پنج‌وجهیِ تیز با زاویه‌های مختلف و سایه‌روشن تخت. */
    private fun lowPoly(out: ArrayList<Stamp>, pts: List<StrokePoint>, color: Int, s: Float, a: Int): Int {
        val m = mesh(V_LOWPOLY)
        val fr = FreeDesignPens3D.frames(pts, FreeDesignPens3D.capSp(pts, s * 0.5f, 120))
        val twoPi = 2f * PI.toFloat()
        for ((i, f) in fr.withIndex()) {
            for (k in 0..1) {
                val idx = i * 2 + k
                val ang = hr(idx, 1) * twoPi
                val rr = s * 0.55f * sqrt(hr(idx, 2))
                out.add(
                    Stamp(
                        f.x + cos(ang) * rr, f.y + sin(ang) * rr, 0f, m,
                        hr(idx, 3) * twoPi, 0.5f + hr(idx, 4), hr(idx, 5) * twoPi,
                        s * (0.55f + 0.45f * hr(idx, 6)), shade(color, 0.75f + 0.5f * hr(idx, 7), 0.95f),
                        a, 0.25f, s * 0.4f
                    )
                )
            }
        }
        return (a * 0.05f).toInt()
    }

    // ---------------------------------------------------------------- پیش‌نمایش نوار قلم

    /**
     * پیش‌نمایش ثابت: همان رسم واقعی روی یک مسیر موج‌دار کوتاه.
     * [colorOverride]: اگر کاربر از آیکون «رنگ قلم» رنگی انتخاب کرده باشد، پیش‌نمایش با همان رنگ کشیده می‌شود؛
     * null یعنی رنگ پیش‌فرض خود قلم.
     */
    fun renderPreview(canvas: Canvas, pen: DesignPen, w: Float, h: Float, colorOverride: Int? = null) {
        val spec = byId[pen.id] ?: return
        val pts = ArrayList<StrokePoint>()
        val n = 18
        for (i in 0..n) {
            val u = i / n.toFloat()
            pts.add(StrokePoint(w * (0.16f + 0.68f * u), h * 0.56f + sin(u * PI.toFloat() * 1.6f) * h * 0.1f, 0L))
        }
        canvas.save()
        canvas.clipRect(RectF(2f, 2f, w - 2f, h - 2f))
        val size = when (spec.variant) {
            V_PIXEL, V_STIPPLE, V_MOSAIC -> h * 0.17f
            V_SPLATTER, V_DRIP, V_ROLLER, V_CPENCIL, V_REED -> h * 0.15f
            else -> h * 0.19f
        }
        draw(canvas, pts, pen, colorOverride ?: spec.color, size, 255)
        canvas.restore()
    }
}
