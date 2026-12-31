package com.example.persianfontkeyboard.print

import android.content.Context
import android.print.PrintAttributes
import com.google.gson.Gson
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt
import com.example.persianfontkeyboard.AppLang

/**
 * مدل‌ها و تنظیمات «سامانه چاپگری».
 *
 * همهٔ تنظیمات مقدار پیش‌فرض حرفه‌ای دارند و کاربر می‌تواند هر کدام را عوض کند؛
 * با «بازنشانی» همیشه به همین پیش‌فرض‌ها برمی‌گردد.
 * کلاس‌ها عمداً ساده (بدون سازندهٔ اجباری) هستند تا Gson بتواند آن‌ها را بخواند و بنویسد.
 */

/** خانواده‌های چاپ: تک‌بعدی، دوبعدی، سه‌بعدی و برش لیزری. */
enum class PrintKind(val title: String, val short: String) {
    D1(AppLang.t("چاپ تک‌بعدی (بارکد و برچسب)", "1D printing (barcode and label)"), AppLang.t("تک‌بعدی", "1D")),
    D2(AppLang.t("چاپ دوبعدی (سند، عکس، PDF)", "2D printing (document, photo, PDF)"), AppLang.t("دوبعدی", "2D")),
    D3(AppLang.t("چاپ سه‌بعدی (STL)", "3D printing (STL)"), AppLang.t("سه‌بعدی", "3D")),
    LASER(AppLang.t("برش و حکاکی لیزری (CNC / G-code)", "Laser cutting and engraving (CNC / G-code)"), AppLang.t("لیزر", "Laser"))
}

enum class PaperSize(val title: String, val wMm: Float, val hMm: Float) {
    A3(AppLang.t("A3 (۲۹۷×۴۲۰)", "A3 (297×420)"), 297f, 420f),
    A4(AppLang.t("A4 (۲۱۰×۲۹۷)", "A4 (210×297)"), 210f, 297f),
    A5(AppLang.t("A5 (۱۴۸×۲۱۰)", "A5 (148×210)"), 148f, 210f),
    A6(AppLang.t("A6 (۱۰۵×۱۴۸)", "A6 (105×148)"), 105f, 148f),
    B5(AppLang.t("B5 (۱۷۶×۲۵۰)", "B5 (176×250)"), 176f, 250f),
    LETTER(AppLang.t("Letter (۲۱۶×۲۷۹)", "Letter (216×279)"), 215.9f, 279.4f),
    LEGAL(AppLang.t("Legal (۲۱۶×۳۵۶)", "Legal (216×356)"), 215.9f, 355.6f),
    TABLOID(AppLang.t("Tabloid (۲۷۹×۴۳۲)", "Tabloid (279×432)"), 279.4f, 431.8f),
    PHOTO_4X6(AppLang.t("عکس ۴×۶ اینچ", "4×6 inch photo"), 101.6f, 152.4f),
    PHOTO_5X7(AppLang.t("عکس ۵×۷ اینچ", "5×7 inch photo"), 127f, 177.8f),
    ROLL_58(AppLang.t("رول حرارتی ۵۸ میلی‌متر", "58 mm thermal roll"), 58f, 200f),
    ROLL_80(AppLang.t("رول حرارتی ۸۰ میلی‌متر", "80 mm thermal roll"), 80f, 200f),
    LABEL_100X150(AppLang.t("برچسب ارسال ۱۰۰×۱۵۰", "Shipping label 100×150"), 100f, 150f),
    CUSTOM(AppLang.t("اندازهٔ دلخواه", "Custom size"), 210f, 297f);

    companion object {
        fun mmToMils(mm: Float): Int = (mm / 25.4f * 1000f).roundToInt()
    }
}

enum class OrientationMode(val title: String) {
    AUTO(AppLang.t("خودکار (بر اساس محتوا)", "Auto (based on content)")),
    PORTRAIT(AppLang.t("عمودی", "Portrait")),
    LANDSCAPE(AppLang.t("افقی", "Landscape"))
}

enum class ColorMode(val title: String) {
    COLOR(AppLang.t("رنگی", "Color")),
    GRAY(AppLang.t("خاکستری", "Grayscale")),
    BW(AppLang.t("سیاه و سفید (آستانه‌ای)", "Black and white (threshold)")),
    DITHER(AppLang.t("سیاه و سفید (نقطه‌چین / Dither)", "Black and white (dotted / Dither)")),
    INK_SAVER(AppLang.t("رنگی کم‌جوهر", "Low-ink color"))
}

enum class Quality(val title: String, val dpi: Int) {
    DRAFT(AppLang.t("پیش‌نویس (۱۵۰ dpi)", "Draft (150 dpi)"), 150),
    NORMAL(AppLang.t("معمولی (۳۰۰ dpi)", "Normal (300 dpi)"), 300),
    HIGH(AppLang.t("بالا (۴۵۰ dpi)", "High (450 dpi)"), 450),
    ULTRA(AppLang.t("خیلی بالا (۶۰۰ dpi)", "Very high (600 dpi)"), 600)
}

enum class DuplexChoice(val title: String) {
    NONE(AppLang.t("یک‌رو", "Single-sided")),
    LONG(AppLang.t("دورو (لبهٔ بلند)", "Duplex (long edge)")),
    SHORT(AppLang.t("دورو (لبهٔ کوتاه)", "Duplex (short edge)"))
}

enum class ScaleMode(val title: String) {
    FIT(AppLang.t("جا شدن در صفحه (بدون برش)", "Fit to page (no cropping)")),
    FILL(AppLang.t("پر کردن صفحه (با برش)", "Fill the page (with cropping)")),
    ACTUAL(AppLang.t("اندازهٔ واقعی (۱۰۰٪)", "Actual size (100%)")),
    STRETCH(AppLang.t("کشیدن تا لبه‌ها", "Stretch to the edges")),
    CUSTOM(AppLang.t("درصد دلخواه", "Custom percent"))
}

enum class AlignMode(val title: String) {
    CENTER(AppLang.t("وسط", "Center")),
    TOP(AppLang.t("بالا (وسط)", "Top (center)")),
    TOP_LEFT(AppLang.t("بالا و چپ", "Top left")),
    TOP_RIGHT(AppLang.t("بالا و راست", "Top right"))
}

enum class PageSel(val title: String) {
    ALL(AppLang.t("همهٔ صفحه‌ها", "All pages")),
    ODD(AppLang.t("فقط فرد", "Odd only")),
    EVEN(AppLang.t("فقط زوج", "Even only"))
}

enum class SheetLayout(val title: String, val perSheet: Int) {
    ONE(AppLang.t("۱ صفحه در هر برگه", "1 page per sheet"), 1),
    UP2(AppLang.t("۲ صفحه در هر برگه", "2 pages per sheet"), 2),
    UP4(AppLang.t("۴ صفحه در هر برگه", "4 pages per sheet"), 4),
    UP6(AppLang.t("۶ صفحه در هر برگه", "6 pages per sheet"), 6),
    UP9(AppLang.t("۹ صفحه در هر برگه", "9 pages per sheet"), 9),
    UP16(AppLang.t("۱۶ صفحه در هر برگه", "16 pages per sheet"), 16),
    BOOKLET(AppLang.t("کتابچه (دورو، تاشو)", "Booklet (duplex, folded)"), 2),
    FIXED(AppLang.t("چیدمان با اندازهٔ ثابت (مثلاً عکس پاسپورتی)", "Fixed-size layout (for example passport photos)"), 1)
}

enum class TextDir(val title: String) {
    RTL(AppLang.t("راست‌به‌چپ", "Right to left")),
    LTR(AppLang.t("چپ‌به‌راست", "Left to right")),
    AUTO(AppLang.t("خودکار", "Auto"))
}

enum class TextAlignMode(val title: String) {
    START(AppLang.t("ابتدای خط", "Start of line")),
    CENTER(AppLang.t("وسط", "Center")),
    END(AppLang.t("انتهای خط", "End of line"))
}

/** منبع چاپ دوبعدی. */
enum class Source2D(val title: String) {
    PDF(AppLang.t("فایل PDF", "PDF file")),
    IMAGE(AppLang.t("عکس (یک یا چند)", "Photo (one or several)")),
    TEXT(AppLang.t("متن", "Text")),
    CODE(AppLang.t("کد QR / دیتاماتریکس / PDF417 / Aztec", "QR / Data Matrix / PDF417 / Aztec code")),
    TEST(AppLang.t("صفحهٔ تست چاپگر", "Printer test page")),
    FORM(AppLang.t("قالب‌های آماده (رسید، فاکتور، برچسب، کارت، بلیط)", "Ready-made templates (receipt, invoice, label, card, ticket)")),
    WEB(AppLang.t("صفحهٔ وب (نشانی اینترنتی)", "Web page (internet address)"))
}

/** تنظیمات چاپ دوبعدی (سند، عکس، PDF، متن). */
class PrintSettings {
    // ----- کاغذ و جهت -----
    var paper: PaperSize = PaperSize.A4
    var customWmm: Float = 210f
    var customHmm: Float = 297f
    var orientation: OrientationMode = OrientationMode.AUTO

    // ----- رنگ و کیفیت -----
    var colorMode: ColorMode = ColorMode.COLOR
    var quality: Quality = Quality.NORMAL
    var duplex: DuplexChoice = DuplexChoice.NONE

    // ----- حاشیه -----
    var marginTopMm: Float = 10f
    var marginBottomMm: Float = 10f
    var marginLeftMm: Float = 10f
    var marginRightMm: Float = 10f
    /** فضای اضافهٔ سمت صحافی (گوشهٔ داخلی) */
    var gutterMm: Float = 0f
    var mirrorGutter: Boolean = true

    // ----- مقیاس و جانمایی -----
    var scaleMode: ScaleMode = ScaleMode.FIT
    var customScalePct: Int = 100
    var align: AlignMode = AlignMode.CENTER
    var layout: SheetLayout = SheetLayout.ONE
    var cellGapMm: Float = 4f
    var cellBorder: Boolean = false
    /** کتابچهٔ راست‌به‌چپ (برای کتاب‌های فارسی که صحافی از سمت راست است) */
    var bookletRtl: Boolean = false

    // ----- انتخاب صفحه -----
    var rangeText: String = ""
    var pageSel: PageSel = PageSel.ALL
    var reverse: Boolean = false

    // ----- اصلاح تصویر -----
    var brightness: Int = 0       // -100..100
    var contrast: Int = 0         // -100..100
    var saturation: Int = 0       // -100..100
    var threshold: Int = 128      // ۰..۲۵۵ (فقط سیاه‌وسفید)
    var inkSaverPct: Int = 35     // ۰..۷۰ (فقط کم‌جوهر)
    var invert: Boolean = false
    var mirror: Boolean = false   // آینه‌ای (برای کاغذ انتقال/اتو)
    var rotateDeg: Int = 0        // ۰/۹۰/۱۸۰/۲۷۰

    // ----- پوستر (چاپ تصویر بزرگ روی چند برگه) -----
    var posterCols: Int = 1
    var posterRows: Int = 1
    var posterOverlapMm: Float = 10f
    var posterGuides: Boolean = true

    // ----- سرصفحه، پاصفحه، واترمارک، علامت‌ها -----
    var headerText: String = ""
    var footerText: String = ""
    var pageNumbers: Boolean = false
    var watermarkText: String = ""
    var watermarkOpacity: Int = 15
    var watermarkAngle: Int = 45
    var watermarkSizePt: Int = 64
    var cropMarks: Boolean = false
    var pageBorder: Boolean = false

    // ----- متن -----
    var textSizePt: Float = 12f
    var textLineSpacing: Float = 1.25f
    var textDir: TextDir = TextDir.RTL
    var textAlign: TextAlignMode = TextAlignMode.START

    // ----- چاپ برداری PDF، ارقام فارسی، تنظیم رنگ، هزینه -----
    /** اگر شرایط مناسب باشد PDF اصلی (برداری) بدون تبدیل به تصویر فرستاده می‌شود: متن تیز و بدون سقف وضوح. */
    var vectorPassThrough: Boolean = true
    var persianDigits: Boolean = false
    var calR: Int = 0       // -30..30 (٪)
    var calG: Int = 0
    var calB: Int = 0
    var calGamma: Int = 0   // -50..50 (مثبت = روشن‌تر)
    /** هزینهٔ تقریبی یک برگه با پوشش کامل (واحد پولی دلخواه)؛ ۰ = نمایش داده نشود */
    var inkCostFullPage: Float = 0f

    // ----- منحنی رنگ، تکرار، چیدمان ثابت -----
    /** خروجی برای ورودی ۰، ۲۵، ۵۰، ۷۵ و ۱۰۰٪ (۰..۲۵۵). مقدار پیش‌فرض = خطی */
    var curvePts: IntArray = intArrayOf(0, 64, 128, 192, 255)
    /** هر صفحه/عکس چند بار تکرار شود (مثلاً ۱۲ عکس پاسپورتی از یک عکس) */
    var repeatEach: Int = 1
    var fixedWmm: Float = 30f
    var fixedHmm: Float = 40f

    // ----- قالب‌های آماده و صفحهٔ وب -----
    var formTemplate: String = "RECEIPT"
    var formValues: HashMap<String, String> = HashMap()
    var formCopies: Int = 1
    var formStart: Long = 1
    var formStep: Int = 1
    var formDigits: Int = 4
    var webUrl: String = ""

    // ----- کد دوبعدی (QR و …) -----
    var code2dText: String = ""
    var code2dKind: String = "QR_CODE"
    var code2dSizeMm: Float = 50f

    /** آیا این تنظیمات اجازهٔ ارسال مستقیم PDF اصلی را می‌دهد؟ */
    fun passThroughEligible(): Boolean =
        vectorPassThrough && layout == SheetLayout.ONE && posterCols * posterRows == 1 &&
            repeatEach == 1 && !PrintImageFx.hasPixelWork(this) && headerText.isBlank() && footerText.isBlank() &&
            !pageNumbers && watermarkText.isBlank() && !cropMarks && !pageBorder &&
            rangeText.isBlank() && pageSel == PageSel.ALL && !reverse &&
            scaleMode == ScaleMode.FIT && gutterMm <= 0.01f

    fun copy(): PrintSettings = PrintStore.gson.fromJson(PrintStore.gson.toJson(this), PrintSettings::class.java)

    /** اندازهٔ کاغذ (عمودی) بر حسب میلی‌متر. */
    fun paperWmm(): Float = if (paper == PaperSize.CUSTOM) customWmm.coerceIn(20f, 1200f) else paper.wMm
    fun paperHmm(): Float = if (paper == PaperSize.CUSTOM) customHmm.coerceIn(20f, 1200f) else paper.hMm

    fun mediaSize(landscape: Boolean): PrintAttributes.MediaSize {
        val w = PaperSize.mmToMils(paperWmm())
        val h = PaperSize.mmToMils(paperHmm())
        val base = PrintAttributes.MediaSize("dabireh_${paper.name}_${w}x$h", paper.title, w, h)
        return if (landscape) base.asLandscape() else base.asPortrait()
    }
}

/** نوع بارکد/کد برای چاپ تک‌بعدی و کدهای دوبعدی. */
enum class CodeKind(val title: String, val is2D: Boolean, val hint: String) {
    CODE_128(AppLang.t("Code 128 (همه‌کاره)", "Code 128 (general purpose)"), false, AppLang.t("هر متن لاتین/عدد", "Any Latin text/number")),
    CODE_39("Code 39", false, AppLang.t("حروف بزرگ لاتین، عدد و - . \$ / + %", "Uppercase Latin letters, digits and - . \$ / + %")),
    CODE_93("Code 93", false, AppLang.t("حروف بزرگ لاتین و عدد", "Uppercase Latin letters and digits")),
    EAN_13(AppLang.t("EAN-13 (کالا)", "EAN-13 (products)"), false, AppLang.t("۱۲ یا ۱۳ رقم", "12 or 13 digits")),
    EAN_8("EAN-8", false, AppLang.t("۷ یا ۸ رقم", "7 or 8 digits")),
    UPC_A("UPC-A", false, AppLang.t("۱۱ یا ۱۲ رقم", "11 or 12 digits")),
    UPC_E("UPC-E", false, AppLang.t("۷ یا ۸ رقم", "7 or 8 digits")),
    ITF("ITF (Interleaved 2 of 5)", false, AppLang.t("تعداد زوج رقم", "An even number of digits")),
    CODABAR("Codabar", false, AppLang.t("عدد و - \$ : / . +", "Digits and - \$ : / . +")),
    QR_CODE("QR Code", true, AppLang.t("هر متن (فارسی هم پشتیبانی می‌شود)", "Any text (Persian is supported too)")),
    DATA_MATRIX("Data Matrix", true, AppLang.t("هر متن لاتین", "Any Latin text")),
    PDF_417("PDF417", true, AppLang.t("هر متن", "Any text")),
    AZTEC("Aztec", true, AppLang.t("هر متن", "Any text"))
}

enum class LabelMode(val title: String) {
    PER_PAGE(AppLang.t("هر برچسب یک صفحه (چاپگر برچسب‌زن / رول)", "One label per page (label printer / roll)")),
    SHEET(AppLang.t("چند برچسب در هر برگه (A4 برچسبی)", "Several labels per sheet (A4 label sheet)"))
}

/** تنظیمات چاپ تک‌بعدی: بارکد و برچسب. */
class LabelSettings {
    var kind: CodeKind = CodeKind.CODE_128
    /** هر خط = یک برچسب. اگر «تولید ردیفی» روشن باشد این متن نادیده گرفته می‌شود. */
    var data: String = "123456789012"
    var caption: String = ""
    var showText: Boolean = true
    var textSizePt: Float = 9f
    var barHeightPct: Int = 60
    var quietModules: Int = 6
    var ecLevel: String = "M"

    var labelWmm: Float = 62f
    var labelHmm: Float = 29f
    var mode: LabelMode = LabelMode.PER_PAGE
    var cols: Int = 3
    var rows: Int = 8
    var gapXmm: Float = 2f
    var gapYmm: Float = 0f
    var sheetMarginTopMm: Float = 10f
    var sheetMarginLeftMm: Float = 8f
    var copies: Int = 1
    /** تعداد خانه‌های استفاده‌شدهٔ ابتدای برگهٔ اول که خالی رد می‌شوند. */
    var skipCells: Int = 0
    var border: Boolean = false
    var rotate90: Boolean = false

    // تولید ردیفی (سریال)
    var serial: Boolean = false
    var prefix: String = ""
    var suffix: String = ""
    var serialStart: Long = 1000
    var serialCount: Int = 10
    var serialStep: Int = 1
    var serialDigits: Int = 0

    var paper: PaperSize = PaperSize.A4
    var colorMode: ColorMode = ColorMode.BW

    fun copy(): LabelSettings = PrintStore.gson.fromJson(PrintStore.gson.toJson(this), LabelSettings::class.java)

    /** فهرست متن برچسب‌ها با اعمال سریال و تعداد نسخه. */
    fun items(): List<String> {
        val base = ArrayList<String>()
        if (serial) {
            val n = serialCount.coerceIn(1, 5000)
            val step = if (serialStep == 0) 1 else serialStep
            for (i in 0 until n) {
                val v = serialStart + i.toLong() * step
                var num = if (v < 0) (-v).toString() else v.toString()
                if (serialDigits > 0) num = num.padStart(serialDigits, '0')
                if (v < 0) num = "-$num"
                base.add(prefix + num + suffix)
            }
        } else {
            data.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { base.add(it) }
        }
        val c = copies.coerceIn(1, 100)
        if (c == 1) return base
        val out = ArrayList<String>(base.size * c)
        for (b in base) for (k in 0 until c) out.add(b)
        return out
    }
}

enum class Material3D(val title: String, val density: Float, val nozzle: Int, val bed: Int) {
    PLA("PLA", 1.24f, 205, 60),
    PETG("PETG", 1.27f, 240, 80),
    ABS("ABS", 1.04f, 250, 100),
    ASA("ASA", 1.07f, 255, 100),
    TPU(AppLang.t("TPU (انعطاف‌پذیر)", "TPU (flexible)"), 1.21f, 225, 50),
    NYLON(AppLang.t("نایلون", "Nylon"), 1.14f, 255, 80),
    PC(AppLang.t("پلی‌کربنات", "Polycarbonate"), 1.20f, 270, 110)
}

enum class InfillPattern(val title: String, val slicerName: String) {
    GRID(AppLang.t("شبکه‌ای", "Grid"), "rectilinear"),
    GYROID(AppLang.t("جایروید", "Gyroid"), "gyroid"),
    TRIANGLES(AppLang.t("مثلثی", "Triangles"), "triangles"),
    CUBIC(AppLang.t("مکعبی", "Cubic"), "cubic"),
    HONEYCOMB(AppLang.t("لانه‌زنبوری", "Honeycomb"), "honeycomb"),
    LINES(AppLang.t("خطی", "Lines"), "line"),
    LIGHTNING(AppLang.t("لایتنینگ (کم‌مصرف)", "Lightning (low-usage)"), "lightning")
}

enum class SupportMode(val title: String) {
    NONE(AppLang.t("بدون ساپورت", "No support")),
    BUILD_PLATE(AppLang.t("فقط از روی صفحه", "From the bed only")),
    EVERYWHERE(AppLang.t("همه‌جا", "Everywhere"))
}

enum class AdhesionMode(val title: String) {
    NONE(AppLang.t("هیچ", "None")),
    SKIRT(AppLang.t("دورخط (Skirt)", "Skirt")),
    BRIM(AppLang.t("لبه (Brim)", "Brim")),
    RAFT(AppLang.t("زیرلایه (Raft)", "Raft"))
}

enum class Quality3D(val title: String, val layer: Float, val speed: Int) {
    DRAFT(AppLang.t("پیش‌نویس (۰٫۲۸ میلی‌متر)", "Draft (0.28 mm)"), 0.28f, 80),
    STANDARD(AppLang.t("استاندارد (۰٫۲ میلی‌متر)", "Standard (0.2 mm)"), 0.20f, 60),
    FINE(AppLang.t("ریز (۰٫۱۲ میلی‌متر)", "Fine (0.12 mm)"), 0.12f, 45),
    ULTRA(AppLang.t("فوق‌ریز (۰٫۰۸ میلی‌متر)", "Ultra-fine (0.08 mm)"), 0.08f, 35)
}

/** تنظیمات چاپ سه‌بعدی (برای پروفایل اسلایسر و تخمین زمان/مصرف). */
class Print3DSettings {
    var material: Material3D = Material3D.PLA
    var layerHeight: Float = 0.20f
    var firstLayerHeight: Float = 0.28f
    var nozzle: Float = 0.4f
    var filamentDiameter: Float = 1.75f
    var walls: Int = 3
    var topLayers: Int = 5
    var bottomLayers: Int = 4
    var infillPct: Int = 20
    var infillPattern: InfillPattern = InfillPattern.GYROID
    var printSpeed: Int = 60
    var firstLayerSpeed: Int = 25
    var travelSpeed: Int = 150
    var nozzleTemp: Int = 205
    var bedTemp: Int = 60
    var fanPct: Int = 100
    var retractionMm: Float = 0.8f
    var retractionSpeed: Int = 40
    var support: SupportMode = SupportMode.NONE
    var supportAngle: Int = 45
    var adhesion: AdhesionMode = AdhesionMode.SKIRT
    var brimMm: Float = 5f
    var ironing: Boolean = false
    var zHop: Boolean = false
    var scalePct: Int = 100
    var rotateZ: Int = 0
    var pricePerKg: Float = 25f
    var bedX: Int = 220
    var bedY: Int = 220
    var bedZ: Int = 250
    var printerName: String = AppLang.t("چاپگر سه‌بعدی من", "My 3D printer")
    var octoUrl: String = ""
    var octoKey: String = ""
    var octoStartPrint: Boolean = false
    /** جریان فیلامنت (٪) برای اسلایسر داخلی */
    var flowPct: Int = 100
    var startGcode: String = "M140 S{bed}\nM104 S{nozzle_first}\nG28\nM190 S{bed}\nM109 S{nozzle_first}\nM83\nG92 E0\nG1 Z2.0 F3000\nG1 X10 Y10 F5000\nG1 Z0.3 F1000\nG1 X70 Y10 E9 F1200\nG92 E0"
    var endGcode: String = "M107\nM104 S0\nM140 S0\nG91\nG1 E-2 F2700\nG1 Z10 F3000\nG90\nG1 X0 Y{bedY} F4000\nM84"

    fun copy(): Print3DSettings = PrintStore.gson.fromJson(PrintStore.gson.toJson(this), Print3DSettings::class.java)

    fun applyMaterialDefaults() {
        nozzleTemp = material.nozzle
        bedTemp = material.bed
        fanPct = when (material) {
            Material3D.ABS, Material3D.ASA, Material3D.PC, Material3D.NYLON -> 20
            Material3D.PETG -> 50
            Material3D.TPU -> 60
            else -> 100
        }
    }

    fun applyQuality(q: Quality3D) {
        layerHeight = q.layer
        printSpeed = q.speed
        firstLayerHeight = if (q.layer < 0.2f) 0.2f else 0.28f
    }
}

class HistoryEntry(
    val title: String,
    val time: Long,
    val kind: String,
    val detail: String
)

object PrintStore {
    val gson: Gson = Gson()
    private const val PREFS = "print_system_prefs"
    private const val K_KIND = "last_kind"
    private const val K_2D = "settings_2d"
    private const val K_LABEL = "settings_label"
    private const val K_3D = "settings_3d"
    private const val K_LASER = "settings_laser"
    private const val K_HISTORY = "history"
    private const val K_PRESETS = "presets_"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastKind(ctx: Context): PrintKind = try {
        PrintKind.valueOf(prefs(ctx).getString(K_KIND, PrintKind.D2.name) ?: PrintKind.D2.name)
    } catch (_: Exception) {
        PrintKind.D2
    }

    fun saveKind(ctx: Context, k: PrintKind) {
        prefs(ctx).edit().putString(K_KIND, k.name).apply()
    }

    fun load2D(ctx: Context): PrintSettings = try {
        val s = prefs(ctx).getString(K_2D, null)
        if (s == null) PrintSettings() else (gson.fromJson(s, PrintSettings::class.java) ?: PrintSettings())
    } catch (_: Exception) {
        PrintSettings()
    }

    fun save2D(ctx: Context, s: PrintSettings) {
        prefs(ctx).edit().putString(K_2D, gson.toJson(s)).apply()
    }

    fun loadLabel(ctx: Context): LabelSettings = try {
        val s = prefs(ctx).getString(K_LABEL, null)
        if (s == null) LabelSettings() else (gson.fromJson(s, LabelSettings::class.java) ?: LabelSettings())
    } catch (_: Exception) {
        LabelSettings()
    }

    fun saveLabel(ctx: Context, s: LabelSettings) {
        prefs(ctx).edit().putString(K_LABEL, gson.toJson(s)).apply()
    }

    fun load3D(ctx: Context): Print3DSettings = try {
        val s = prefs(ctx).getString(K_3D, null)
        if (s == null) Print3DSettings() else (gson.fromJson(s, Print3DSettings::class.java) ?: Print3DSettings())
    } catch (_: Exception) {
        Print3DSettings()
    }

    fun save3D(ctx: Context, s: Print3DSettings) {
        prefs(ctx).edit().putString(K_3D, gson.toJson(s)).apply()
    }

    fun loadLaser(ctx: Context): LaserSettings = try {
        val s = prefs(ctx).getString(K_LASER, null)
        if (s == null) LaserSettings() else (gson.fromJson(s, LaserSettings::class.java) ?: LaserSettings())
    } catch (_: Exception) {
        LaserSettings()
    }

    fun saveLaser(ctx: Context, s: LaserSettings) {
        prefs(ctx).edit().putString(K_LASER, gson.toJson(s)).apply()
    }

    // ---------------- پریست‌های کاربر ----------------

    fun presetNames(ctx: Context, kind: PrintKind): List<String> {
        val o = presetsObj(ctx, kind)
        val out = ArrayList<String>()
        val it = o.keys()
        while (it.hasNext()) out.add(it.next())
        out.sort()
        return out
    }

    fun savePreset(ctx: Context, kind: PrintKind, name: String, json: String) {
        val o = presetsObj(ctx, kind)
        o.put(name, json)
        prefs(ctx).edit().putString(K_PRESETS + kind.name, o.toString()).apply()
    }

    fun presetJson(ctx: Context, kind: PrintKind, name: String): String? {
        val o = presetsObj(ctx, kind)
        return if (o.has(name)) o.optString(name) else null
    }

    fun deletePreset(ctx: Context, kind: PrintKind, name: String) {
        val o = presetsObj(ctx, kind)
        o.remove(name)
        prefs(ctx).edit().putString(K_PRESETS + kind.name, o.toString()).apply()
    }

    private fun presetsObj(ctx: Context, kind: PrintKind): JSONObject = try {
        JSONObject(prefs(ctx).getString(K_PRESETS + kind.name, "{}") ?: "{}")
    } catch (_: Exception) {
        JSONObject()
    }

    // ---------------- تاریخچهٔ چاپ ----------------

    fun addHistory(ctx: Context, title: String, kind: PrintKind, detail: String) {
        val arr = try {
            JSONArray(prefs(ctx).getString(K_HISTORY, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val o = JSONObject()
        o.put("t", title)
        o.put("ms", System.currentTimeMillis())
        o.put("k", kind.short)
        o.put("d", detail)
        val list = ArrayList<JSONObject>()
        list.add(o)
        for (i in 0 until arr.length()) {
            if (list.size >= 40) break
            val x = arr.optJSONObject(i)
            if (x != null) list.add(x)
        }
        val out = JSONArray()
        for (x in list) out.put(x)
        prefs(ctx).edit().putString(K_HISTORY, out.toString()).apply()
    }

    fun history(ctx: Context): List<HistoryEntry> {
        val out = ArrayList<HistoryEntry>()
        try {
            val arr = JSONArray(prefs(ctx).getString(K_HISTORY, "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(HistoryEntry(o.optString("t"), o.optLong("ms"), o.optString("k"), o.optString("d")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun clearHistory(ctx: Context) {
        prefs(ctx).edit().remove(K_HISTORY).apply()
    }
}
