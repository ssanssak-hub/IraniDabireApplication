package com.example.persianfontkeyboard.print

import com.example.persianfontkeyboard.AppLang
import java.util.Locale

/**
 * مدل‌ها و تنظیمات «برش لیزری / Laser cutter» در سامانه چاپگری.
 *
 * خروجی این بخش فایل G-code است که با دستگاه‌های لیزر دیود، CO2، روترهای CNC و دستگاه‌های مشابه کار می‌کند.
 * همهٔ کلاس‌ها ساده (بدون سازندهٔ اجباری) هستند تا Gson بتواند آن‌ها را بخواند و بنویسد.
 */

/** گویش (دیالکت) G-code دستگاه. */
enum class GcodeDialect(
    val title: String,
    val defMaxS: Int,
    val onCmd: String,
    val dynCmd: String,
    val offCmd: String,
    /** آیا حرکت G0 باید سرعت (F) هم داشته باشد؟ */
    val feedOnRapid: Boolean,
    /** آیا بین مسیرها باید لیزر/اسپیندل صریحاً خاموش شود (M5)؟ */
    val offBetween: Boolean,
    val ext: String
) {
    GRBL(
        AppLang.t("GRBL / FluidNC / Grbl-ESP32 (لیزر دیود، CNC 3018)", "GRBL / FluidNC / Grbl-ESP32 (diode laser, CNC 3018)"),
        1000, "M3", "M4", "M5", false, false, "gcode"
    ),
    MARLIN(
        AppLang.t("Marlin 2 (قابلیت لیزر / LASER_FEATURE)", "Marlin 2 (LASER_FEATURE)"),
        255, "M3 I", "M4 I", "M5 I", true, false, "gcode"
    ),
    SMOOTHIE(
        AppLang.t("Smoothieware / Cohesion3D (CO2، K40)", "Smoothieware / Cohesion3D (CO2, K40)"),
        1, "M3", "M3", "M5", true, false, "gcode"
    ),
    LINUXCNC(
        AppLang.t("LinuxCNC / Mach3 / UCCNC (اسپیندل به‌جای لیزر)", "LinuxCNC / Mach3 / UCCNC (spindle as laser)"),
        1000, "M3", "M3", "M5", false, true, "nc"
    )
}

enum class OriginMode(val title: String) {
    ABSOLUTE(AppLang.t("مختصات مطلق دستگاه (صفر دستگاه = صفر کار)", "Absolute machine coordinates (machine zero = job zero)")),
    CURRENT(AppLang.t("موقعیت فعلی هد = صفر کار (G92)", "Current head position = job zero (G92)"))
}

/** منبع هندسه برای برش/حکاکی. */
enum class LaserSource(val title: String, val vector: Boolean) {
    IMAGE(AppLang.t("عکس (حکاکی یا ردیابی خطوط)", "Photo (engrave or trace outlines)"), false),
    SVG(AppLang.t("فایل برداری SVG", "SVG vector file"), true),
    DXF(AppLang.t("فایل CAD با فرمت DXF", "DXF CAD file"), true),
    TEXT(AppLang.t("متن با فونت دلخواه (فارسی و انگلیسی)", "Text with any font (Persian and English)"), true),
    SHAPE(AppLang.t("شکل‌های آماده (مستطیل، دایره، ستاره، …)", "Ready-made shapes (rectangle, circle, star, …)"), true),
    CODE(AppLang.t("بارکد و QR (تک‌بعدی و دوبعدی)", "Barcode and QR (1D and 2D)"), true),
    PDF(AppLang.t("صفحهٔ PDF (به‌صورت تصویر)", "PDF page (as an image)"), false),
    MODEL(AppLang.t("مدل سه‌بعدی STL/OBJ (برش لایه‌ای از ورق)", "3D model STL/OBJ (layered cut from sheet)"), true),
    TEST(AppLang.t("تست متریال (جدول توان × سرعت)", "Material test (power × speed grid)"), true),
    GCODE(AppLang.t("باز کردن فایل G-code آماده (پیش‌نمایش و ارسال)", "Open a ready G-code file (preview and send)"), false)
}

/** کاری که با هندسه انجام می‌شود. */
enum class LaserMode(val title: String, val needsVector: Boolean) {
    CUT(AppLang.t("برش خطوط (چند پاس، پل نگهدارنده، جبران کرف)", "Cut outlines (multi-pass, tabs, kerf)"), true),
    LINE(AppLang.t("حکاکی خطی / نشان‌گذاری (Score)", "Line engraving / marking (Score)"), true),
    FILL(AppLang.t("پر کردن سطوح (خط‌خطی / Hatch)", "Fill areas (hatching)"), true),
    FILL_CUT(AppLang.t("پر کردن سطوح + برش دور آن‌ها", "Fill areas + cut around them"), true),
    RASTER(AppLang.t("حکاکی تصویر (Raster)", "Image engraving (Raster)"), false),
    RASTER_CUT(AppLang.t("حکاکی تصویر + برش مستطیل دور آن", "Image engraving + cut a rectangle around it"), false)
}

enum class ImageUse(val title: String) {
    RASTER(AppLang.t("حکاکی تصویر (نقطه‌به‌نقطه)", "Engrave the image (pixel by pixel)")),
    TRACE(AppLang.t("ردیابی خطوط تصویر و ساخت مسیر برداری", "Trace the image and build vector paths"))
}

enum class RasterMode(val title: String) {
    GRAY(AppLang.t("خاکستری (توان متغیر در هر نقطه)", "Grayscale (variable power per pixel)")),
    THRESHOLD(AppLang.t("سیاه و سفید (آستانه‌ای)", "Black and white (threshold)")),
    FLOYD(AppLang.t("نقطه‌چین Floyd–Steinberg", "Floyd–Steinberg dither")),
    ATKINSON(AppLang.t("نقطه‌چین Atkinson (لبه‌های تیز)", "Atkinson dither (crisp edges)")),
    BAYER(AppLang.t("نقطه‌چین منظم Bayer", "Ordered Bayer dither"))
}

enum class KerfMode(val title: String) {
    NONE(AppLang.t("بدون جبران", "No compensation")),
    AUTO(AppLang.t("خودکار (قطعه بیرون، سوراخ‌ها داخل)", "Automatic (part outside, holes inside)")),
    OUTSIDE(AppLang.t("همه به سمت بیرون", "All outward")),
    INSIDE(AppLang.t("همه به سمت داخل", "All inward"))
}

enum class OrderMode(val title: String) {
    INNER_FIRST(AppLang.t("اول داخلی‌ها (سوراخ‌ها)، بعد بیرونی‌ها — نزدیک‌ترین بعدی", "Inner shapes (holes) first, then outer — nearest next")),
    NEAREST(AppLang.t("کوتاه‌ترین مسیر (نزدیک‌ترین بعدی)", "Shortest path (nearest next)")),
    ORIGINAL(AppLang.t("به همان ترتیب فایل", "In file order"))
}

enum class LaserAlign(val title: String) {
    LEFT(AppLang.t("چپ", "Left")),
    CENTER(AppLang.t("وسط", "Center")),
    RIGHT(AppLang.t("راست", "Right"))
}

enum class ShapeKind(val title: String) {
    RECT(AppLang.t("مستطیل", "Rectangle")),
    ROUNDRECT(AppLang.t("مستطیل گوشه‌گرد / اسلات", "Rounded rectangle / slot")),
    ELLIPSE(AppLang.t("دایره / بیضی", "Circle / ellipse")),
    POLYGON(AppLang.t("چندضلعی منتظم", "Regular polygon")),
    STAR(AppLang.t("ستاره", "Star")),
    RING(AppLang.t("حلقه (واشر)", "Ring (washer)"))
}

enum class TestKind(val title: String) {
    GRID_ENGRAVE(AppLang.t("حکاکی: مربع‌های پر با توان و سرعت‌های مختلف", "Engraving: filled squares with different power and speed")),
    GRID_CUT(AppLang.t("برش: مربع‌های توخالی با توان و سرعت‌های مختلف", "Cutting: outline squares with different power and speed"))
}

/** تنظیمات کامل برش و حکاکی لیزری. همه‌چیز پیش‌فرض حرفه‌ای دارد و قابل‌تغییر است. */
class LaserSettings {
    // ----- دستگاه -----
    var machineName: String = AppLang.t("دستگاه لیزر من", "My laser machine")
    var dialect: GcodeDialect = GcodeDialect.GRBL
    var bedX: Int = 400
    var bedY: Int = 400
    /** بیشینهٔ مقدار S (GRBL معمولاً ۱۰۰۰، Marlin ۲۵۵، Smoothie برابر ۱) */
    var maxS: Int = 1000
    /** حالت توان پویا (M4): توان با سرعت واقعی هد متناسب می‌شود و گوشه‌ها نمی‌سوزند */
    var dynamicPower: Boolean = true
    var invertX: Boolean = false
    var invertY: Boolean = false
    var originMode: OriginMode = OriginMode.ABSOLUTE
    var centerOnBed: Boolean = false
    var offsetX: Float = 0f
    var offsetY: Float = 0f
    var homeFirst: Boolean = false
    var airAssist: Boolean = false
    var travelSpeed: Int = 6000
    var returnToOrigin: Boolean = true
    var zAxis: Boolean = false
    var zFocus: Float = 0f
    var zPerPass: Float = 0f
    var addComments: Boolean = true
    var startGcode: String = ""
    var endGcode: String = ""
    /** توان خیلی کم برای نشان‌دادن قاب کار با نقطهٔ لیزر؛ ۰ = لیزر خاموش، فقط حرکت */
    var framePowerPct: Float = 0f

    // ----- ارسال -----
    var octoUrl: String = ""
    var octoKey: String = ""
    var octoStart: Boolean = false
    var tcpHost: String = ""
    var tcpPort: Int = 23

    // ----- منبع و کار -----
    var source: LaserSource = LaserSource.IMAGE
    var mode: LaserMode = LaserMode.RASTER
    var imageUse: ImageUse = ImageUse.RASTER

    // ----- جانمایی کلی -----
    var scalePct: Int = 100
    var rotateDeg: Int = 0
    var mirrorX: Boolean = false
    var mirrorY: Boolean = false
    var arrCols: Int = 1
    var arrRows: Int = 1
    var arrGapX: Float = 5f
    var arrGapY: Float = 5f
    var serialStart: Long = 1
    var serialStep: Int = 1
    var serialDigits: Int = 0

    // ----- برش -----
    var cutPowerPct: Int = 100
    var cutSpeed: Int = 400
    var passes: Int = 1
    var kerfMm: Float = 0.2f
    var kerfMode: KerfMode = KerfMode.NONE
    var tabCount: Int = 0
    var tabWidthMm: Float = 1f
    var overcutMm: Float = 0f
    var order: OrderMode = OrderMode.INNER_FIRST
    var joinTolMm: Float = 0.05f

    // ----- حکاکی و پر کردن -----
    var engPowerPct: Int = 35
    var engSpeed: Int = 3000
    var lineIntervalMm: Float = 0.1f
    var fillAngle: Int = 0
    var crossHatch: Boolean = false
    var bidirectional: Boolean = true
    var overscanMm: Float = 2f
    var fillPasses: Int = 1

    // ----- تصویر -----
    var imageWmm: Float = 80f
    var rasterMode: RasterMode = RasterMode.FLOYD
    var rasterMinPct: Int = 8
    var brightness: Int = 0
    var contrast: Int = 0
    var gamma: Int = 0
    var threshold: Int = 128
    var invertImage: Boolean = false
    var imageMirror: Boolean = false
    var imageRotate: Int = 0
    var traceThreshold: Int = 128
    var traceSmooth: Float = 0.8f
    var traceSpeckle: Int = 12

    // ----- متن -----
    var text: String = ""
    var textHeightMm: Float = 20f
    var textAlign: LaserAlign = LaserAlign.CENTER
    var textLineSpacing: Float = 1.2f

    // ----- شکل -----
    var shape: ShapeKind = ShapeKind.RECT
    var shapeW: Float = 60f
    var shapeH: Float = 40f
    var shapeRadius: Float = 6f
    var shapeSides: Int = 6
    var shapeRatio: Float = 0.5f

    // ----- کد -----
    var codeKind: String = "QR_CODE"
    var codeText: String = ""
    var codeSizeMm: Float = 30f
    var codeBarHeightMm: Float = 12f
    var codeEc: String = "M"

    // ----- مدل سه‌بعدی -----
    var modelThickMm: Float = 3f
    var modelGapMm: Float = 3f
    var modelLabels: Boolean = true

    // ----- تست متریال -----
    var testKind: TestKind = TestKind.GRID_ENGRAVE
    var testCols: Int = 5
    var testRows: Int = 5
    var testPowerMin: Int = 10
    var testPowerMax: Int = 100
    var testSpeedMin: Int = 500
    var testSpeedMax: Int = 3000
    var testCellMm: Float = 8f
    var testGapMm: Float = 3f

    // ----- G-code آماده -----
    var gcodeFeedPct: Int = 100
    var gcodePowerPct: Int = 100

    fun copy(): LaserSettings = PrintStore.gson.fromJson(PrintStore.gson.toJson(this), LaserSettings::class.java)

    /** مقدار S برای درصد توان. برای ماشین‌هایی با بیشینهٔ ۱ (Smoothie) عدد اعشاری است. */
    fun sCode(pct: Float): String {
        val p = pct.coerceIn(0f, 100f) / 100f
        return if (maxS <= 1) String.format(Locale.US, "%.3f", p) else Math.round(p * maxS).toString()
    }

    /** مقدار S به‌صورت عدد (برای مقایسه و گروه‌بندی). */
    fun sValue(pct: Float): Int {
        val p = pct.coerceIn(0f, 100f) / 100f
        return if (maxS <= 1) Math.round(p * 1000f) else Math.round(p * maxS)
    }

    fun applyDialectDefaults() {
        maxS = dialect.defMaxS
        if (dialect == GcodeDialect.MARLIN || dialect == GcodeDialect.SMOOTHIE) dynamicPower = true
    }
}

/** یک «کار» در فهرست برش: هندسه + توان و سرعت مخصوص خودش. */
class LaserOp(
    val kind: Int,
    val paths: List<LPath>,
    val raster: LaserRaster?,
    val powerPct: Float,
    val speed: Float,
    val passes: Int,
    val label: String
) {
    companion object {
        const val CUT = 1
        const val LINE = 2
        const val FILL = 3
        const val RASTER = 4
    }
}

/** تصویر آمادهٔ حکاکی: هر نقطه شدت ۰ تا ۲۵۵ (۲۵۵ = بیشترین توان). مختصات در فضای طراحی (y به پایین). */
class LaserRaster(
    val x: Float,
    val y: Float,
    val wMm: Float,
    val hMm: Float,
    val cols: Int,
    val rows: Int,
    val level: ByteArray
)

/** یک مسیر (چندخطی) با مختصات میلی‌متر. اگر closed باشد، آخرین نقطه به اولین وصل می‌شود (نقطهٔ اول در پایان تکرار نمی‌شود). */
class LPath(val xy: FloatArray, val closed: Boolean) {
    val count: Int get() = xy.size / 2
    fun x(i: Int): Float = xy[2 * i]
    fun y(i: Int): Float = xy[2 * i + 1]
}
