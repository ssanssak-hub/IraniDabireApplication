package com.example.persianfontkeyboard.print

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import com.example.persianfontkeyboard.AppLang

// =====================================================================================
//  پیش‌نمایش با زوم و جابه‌جایی (دو انگشت = زوم، یک انگشت = جابه‌جایی، دو بار لمس = اندازهٔ اولیه / زوم)
// =====================================================================================

class ZoomImageView(ctx: Context) : ImageView(ctx) {
    private val m = Matrix()
    private val vals = FloatArray(9)
    private var minScale = 1f
    private var lastW = 0
    private var lastH = 0

    private val scaleDetector = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val cur = scaleNow()
            val target = (cur * d.scaleFactor).coerceIn(minScale, minScale * 10f)
            val k = target / cur
            m.postScale(k, k, d.focusX, d.focusY)
            clamp()
            imageMatrix = m
            return true
        }
    })

    private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            m.postTranslate(-dx, -dy)
            clamp()
            imageMatrix = m
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (scaleNow() > minScale * 1.2f) {
                fit()
            } else {
                val k = 3f
                m.postScale(k, k, e.x, e.y)
                clamp()
                imageMatrix = m
            }
            return true
        }
    })

    init {
        scaleType = ScaleType.MATRIX
        setBackgroundColor(Color.rgb(90, 90, 96))
    }

    private fun scaleNow(): Float {
        m.getValues(vals)
        return vals[Matrix.MSCALE_X]
    }

    private fun clamp() {
        val d = drawable ?: return
        val r = RectF(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
        m.mapRect(r)
        var dx = 0f
        var dy = 0f
        if (r.width() <= width) dx = (width - r.width()) / 2f - r.left
        else if (r.left > 0f) dx = -r.left
        else if (r.right < width) dx = width - r.right
        if (r.height() <= height) dy = (height - r.height()) / 2f - r.top
        else if (r.top > 0f) dy = -r.top
        else if (r.bottom < height) dy = height - r.bottom
        m.postTranslate(dx, dy)
    }

    fun fit() {
        val d = drawable ?: return
        val dw = d.intrinsicWidth.toFloat()
        val dh = d.intrinsicHeight.toFloat()
        if (dw <= 0f || dh <= 0f || width == 0 || height == 0) return
        val s = min(width / dw, height / dh)
        m.reset()
        m.postScale(s, s)
        m.postTranslate((width - dw * s) / 2f, (height - dh * s) / 2f)
        minScale = s
        imageMatrix = m
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        fit()
    }

    override fun setImageBitmap(bm: Bitmap?) {
        super.setImageBitmap(bm)
        if (bm == null) return
        if (bm.width != lastW || bm.height != lastH) {
            lastW = bm.width
            lastH = bm.height
            fit()
        } else {
            imageMatrix = m
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(e)
        if (!scaleDetector.isInProgress) gestures.onTouchEvent(e)
        val zoomed = scaleNow() > minScale * 1.02f
        val up = e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL
        parent?.requestDisallowInterceptTouchEvent(!up && (zoomed || e.pointerCount > 1))
        return true
    }
}

// =====================================================================================
//  راهنمای گزینه‌ها («؟»)
// =====================================================================================

object PrintHelp {
    private val entries: List<Pair<String, String>> = listOf(
        // ----- برش و حکاکی لیزری (برای اولویت، اول فهرست) -----
        AppLang.t("توان برش", "Cut power") to AppLang.t("درصدی از بیشینهٔ توان لیزر هنگام برش. برای برش کامل معمولاً ۱۰۰٪ و سرعت کم؛ اگر ماده می‌سوزد و سیاه می‌شود سرعت را بیشتر و پاس‌ها را بیشتر کنید.", "Percentage of the laser's maximum power while cutting. Usually 100% with low speed for a full cut; if the material chars, raise the speed and use more passes."),
        AppLang.t("سرعت برش", "Cut speed") to AppLang.t("سرعت حرکت هد هنگام برش بر حسب میلی‌متر بر دقیقه. سرعت کمتر = برش عمیق‌تر ولی سوختگی بیشتر.", "Head speed while cutting in millimeters per minute. Lower speed = deeper cut but more burning."),
        AppLang.t("تعداد پاس", "cut passes") to AppLang.t("چند بار مسیر برش تکرار شود. برای لیزر دیود، چند پاس با سرعت متوسط معمولاً تمیزتر از یک پاس کند است.", "How many times the cutting path is repeated. For a diode laser, several passes at medium speed are usually cleaner than one slow pass."),
        AppLang.t("کرف", "Kerf") to AppLang.t("پهنای ماده‌ای که پرتو می‌سوزاند (معمولاً ۰٫۱ تا ۰٫۳ mm). با جبران کرف، قطعه دقیقاً به اندازهٔ طرح درمی‌آید: «خودکار» بیرون قطعه را بیرون‌تر و سوراخ‌ها را کوچک‌تر می‌برد. برای مقدارهای کوچک مناسب است.", "The width of material the beam burns away (usually 0.1 to 0.3 mm). With kerf compensation the part comes out exactly the drawn size: “Automatic” cuts outside the part outward and holes smaller. Suited to small values."),
        AppLang.t("پل‌های نگهدارنده", "holding tabs") to AppLang.t("چند نقطه از مسیر بسته بریده نمی‌شود تا قطعه بعد از برش از جایش نیفتد و تکان نخورد؛ بعداً با چاقو جدا می‌شود.", "A few points of a closed path are left uncut so the part doesn't drop or shift after cutting; it is separated later with a knife."),
        AppLang.t("برش اضافه", "Overcut") to AppLang.t("پرتو کمی بعد از نقطهٔ شروع مسیر بسته ادامه می‌دهد تا محل اتصال کامل بریده شود.", "The beam continues a little past the start point of a closed path so the joint is cut fully."),
        AppLang.t("ترتیب برش", "Cut order") to AppLang.t("«اول داخلی‌ها» سوراخ‌ها را پیش از دور قطعه می‌برد تا قطعه تا آخر محکم بماند و تکان نخورد.", "“Inner first” cuts holes before the part's outline so the part stays firmly in place until the end."),
        AppLang.t("توان حکاکی", "Engraving power") to AppLang.t("درصد توان هنگام حکاکی یا پر کردن. معمولاً خیلی کمتر از برش است؛ با «تست متریال» بهترین مقدار را پیدا کنید.", "Power percentage while engraving or filling. Usually far lower than for cutting; find the best value with the “Material test”."),
        AppLang.t("سرعت حکاکی", "Engraving speed") to AppLang.t("سرعت هد هنگام حکاکی. سرعت بیشتر = حکاکی روشن‌تر و کار سریع‌تر.", "Head speed while engraving. Higher speed = lighter engraving and faster work."),
        AppLang.t("فاصلهٔ خطوط", "Line interval") to AppLang.t("فاصلهٔ خط‌های موازی حکاکی. ۰٫۱ mm حدود ۲۵۴ خط در اینچ است. کمتر = دقیق‌تر ولی کندتر؛ بیشتر از قطر پرتو نگذارید وگرنه خط‌خطی دیده می‌شود.", "Spacing of the parallel engraving lines. 0.1 mm is about 254 lines per inch. Lower = more precise but slower; don't go above the beam diameter or stripes show."),
        AppLang.t("زاویهٔ خط‌خطی", "Hatch angle") to AppLang.t("جهت خط‌های پرکننده. با «متقاطع» دو جهت کار می‌شود و سطح یکدست‌تر می‌شود.", "Direction of the fill lines. With “cross” both directions are used and the surface is more even."),
        AppLang.t("خط‌خطی متقاطع", "Cross hatching") to AppLang.t("سطح یک بار افقی و یک بار عمودی حکاکی می‌شود؛ یکدست‌تر ولی دو برابر زمان.", "The area is engraved once horizontally and once vertically; more even but twice the time."),
        AppLang.t("دوطرفه", "Bidirectional") to AppLang.t("هد در رفت و برگشت هر دو حکاکی می‌کند و کار تقریباً دو برابر سریع می‌شود. اگر لبه‌ها لرزان شد خاموشش کنید.", "The head engraves both going and returning, which makes the work almost twice as fast. Turn it off if the edges look jagged."),
        "Overscan" to AppLang.t("هد پیش از شروع و بعد از پایان هر خط کمی بیرون‌تر می‌رود (با لیزر خاموش) تا شتاب‌گیری و ترمز دستگاه روی ماده نیفتد و لبه‌ها نسوزند.", "The head goes slightly beyond the start and end of every line (laser off) so acceleration and braking don't happen on the material and the edges don't burn."),
        AppLang.t("حداقل توان تصویر", "Image minimum power") to AppLang.t("توان روشن‌ترین نقطه‌ای که هنوز حکاکی می‌شود؛ نقاط تیره‌تر تا توان حکاکی بالا می‌روند.", "The power of the lightest point that is still engraved; darker points rise up to the engraving power."),
        AppLang.t("توان پویا", "Dynamic power") to AppLang.t("با M4 توان لیزر با سرعت واقعی هد کم و زیاد می‌شود؛ در گوشه‌ها که هد کند می‌شود نمی‌سوزد. برای GRBL توصیه می‌شود.", "With M4 the laser power follows the head's real speed; in corners where the head slows it doesn't burn. Recommended for GRBL."),
        AppLang.t("بیشینهٔ مقدار S", "Max S value") to AppLang.t("عددی که دستگاه برای ۱۰۰٪ توان می‌شناسد (در GRBL پارامتر ‎$30). اشتباه بودنش یعنی توان خیلی کم یا خیلی زیاد.", "The number the machine knows as 100% power (the GRBL parameter ‎$30). A wrong value means far too little or too much power."),
        AppLang.t("مبدأ کار", "Job origin") to AppLang.t("«مطلق»: صفر دستگاه (بعد از Home) صفر کار است. «موقعیت فعلی»: هر جا هد را گذاشتید گوشهٔ پایین-چپ کار می‌شود.", "“Absolute”: the machine zero (after homing) is the job zero. “Current position”: wherever you leave the head becomes the job's bottom-left corner."),
        AppLang.t("ارتفاع فوکوس Z", "Z focus height") to AppLang.t("برای دستگاه‌های دارای محور Z: ارتفاع کانونی پرتو. با «پایین‌رفتن در هر پاس» در برش ضخیم کانون با عمق برش همراه می‌شود.", "For machines with a Z axis: the beam's focal height. With “drop per pass” the focus follows the cutting depth in thick cuts."),
        AppLang.t("هوای فشرده", "Air assist") to AppLang.t("دستور M8 پمپ هوا را روشن می‌کند؛ شعله و دود را از برش دور می‌کند و لبه‌ها تمیزتر می‌شود.", "The M8 command turns on the air pump; it blows flame and smoke away from the cut and keeps edges cleaner."),
        AppLang.t("توان قاب", "Frame power") to AppLang.t("برای دیدن قاب کار با نقطهٔ لیزر، توان خیلی کم (۱ تا ۳٪). ۰ یعنی لیزر خاموش و فقط حرکت هد دیده می‌شود.", "To see the job frame with the laser dot, use a very low power (1 to 3%). 0 means laser off and only the head's movement is seen."),
        AppLang.t("گویش G-code", "G-code dialect") to AppLang.t("نرم‌افزار داخلی دستگاه: GRBL برای اغلب لیزرهای دیود، Marlin برای پرینترهای دارای قابلیت لیزر، Smoothie برای CO2 و K40، LinuxCNC/Mach3 برای روترها.", "The machine's firmware: GRBL for most diode lasers, Marlin for printers with the laser feature, Smoothie for CO2 and K40, LinuxCNC/Mach3 for routers."),
        AppLang.t("تست متریال", "Material test") to AppLang.t("جدولی از خانه‌ها با توان و سرعت‌های متفاوت روی ماده می‌سوزد تا بهترین ترکیب را با چشم انتخاب کنید.", "A grid of cells with different power and speed is burned on the material so you can pick the best combination by eye."),
        AppLang.t("آستانهٔ ردیابی", "Trace threshold") to AppLang.t("نقطه‌های تیره‌تر از این مقدار «داخل شکل» حساب می‌شوند و دور آن‌ها مسیر ساخته می‌شود.", "Points darker than this value count as “inside the shape” and a path is built around them."),
        AppLang.t("{n}", "{n}") to AppLang.t("نشانهٔ شماره‌گذاری: در متن یا کد بنویسید تا هر نسخه شمارهٔ بعدی را بگیرد.", "Numbering token: write it in a text or code so each copy gets the next number."),
        "Dither" to AppLang.t("Dither یعنی ساختن سایه‌روشن با نقطه‌های ریز سیاه و سفید. چاپگر یا حالت «سیاه‌وسفید» فقط سیاه و سفید می‌گذارد؛ اگر عکس را با Dither چاپ کنید، تیرگی‌های مختلف به‌صورت تراکم نقطه‌ها دیده می‌شود و عکس طبیعی‌تر از حالت «آستانه‌ای» می‌شود. برای متن و نقشه، «آستانه‌ای» تمیزتر است.", "Dither means creating shades with tiny black and white dots. A printer or “black and white” mode can only lay down black and white; if you print a photo with Dither, different darknesses appear as dot density and the photo looks more natural than in “threshold” mode. For text and maps, “threshold” is cleaner."),
        AppLang.t("آستانهٔ سیاه", "Black threshold") to AppLang.t("هر نقطه‌ای که روشن‌تر از این مقدار باشد سفید و تیره‌تر باشد سیاه چاپ می‌شود. عدد بالاتر = سیاهی بیشتر؛ عدد پایین‌تر = سفیدی بیشتر. فقط در «سیاه‌وسفید» و «Dither» اثر دارد.", "Any point lighter than this value prints white and darker prints black. Higher number = more black; lower = more white. It only affects “black and white” and “Dither”."),
        AppLang.t("شدت کم‌جوهر", "Low-ink strength") to AppLang.t("در حالت «رنگی کم‌جوهر» تصویر روشن‌تر می‌شود تا جوهر یا تونر کمتری مصرف شود. برای پیش‌نویس مناسب است.", "In “low-ink color” mode the image is lightened so less ink or toner is used. Good for drafts."),
        AppLang.t("آینه‌کردن فضای صحافی", "Mirror the binding space") to AppLang.t("در چاپ دورو، فضای صحافی یک برگه سمت چپ و برگهٔ پشت آن سمت راست قرار می‌گیرد تا صحافی همیشه سمت داخل بماند.", "In duplex printing the binding space of one sheet is on the left and the back of that sheet on the right, so the binding always stays on the inside."),
        AppLang.t("فضای صحافی", "Binding space") to AppLang.t("فضای خالی اضافه در سمت داخلی برگه (جایی که سوراخ یا منگنه می‌شود) تا نوشته‌ها زیر صحافی نروند.", "Extra blank space on the inner side of the sheet (where it's punched or stapled) so the writing doesn't go under the binding."),
        AppLang.t("حاشیه", "Margin") to AppLang.t("فاصلهٔ محتوا تا لبهٔ کاغذ. بیشتر چاپگرها در ۳ تا ۵ میلی‌متر لبه چاپ نمی‌کنند؛ حاشیهٔ بسیار کم ممکن است برش بخورد.", "Distance from the content to the paper edge. Most printers don't print on the 3 to 5 mm edge; a very small margin may get cut off."),
        AppLang.t("کتابچه", "Booklet") to AppLang.t("صفحه‌ها طوری چیده می‌شوند که پس از چاپ دورو، تا کردن برگه‌ها وسط و منگنه، یک کتابچه با ترتیب درست بدهد. «راست‌به‌چپ» برای کتاب‌های فارسی است. چاپ دورو با لبهٔ کوتاه لازم است.", "Pages are arranged so that after duplex printing, folding the sheets in the middle and stapling gives a booklet in the right order. “Right to left” is for Persian books. Short-edge duplex is needed."),
        AppLang.t("پوستر", "Poster") to AppLang.t("یک تصویر بزرگ روی چند برگه تقسیم و چاپ می‌شود تا بعد کنار هم بچسبانید. تعداد ستون و ردیف را بیشتر از ۱ بگذارید.", "One large image is divided over several sheets and printed so you can glue them together later. Set columns and rows above 1."),
        AppLang.t("هم‌پوشانی", "Overlap") to AppLang.t("مقدار هم‌پوشانی برگه‌های پوستر برای چسباندن راحت‌تر و بدون فاصلهٔ سفید.", "The amount of overlap of poster sheets for easier gluing without white gaps."),
        AppLang.t("علامت برش", "Crop marks") to AppLang.t("خط‌های کوچک در گوشه‌ها که نشان می‌دهند کاغذ را کجا ببرید.", "Small lines at the corners showing where to cut the paper."),
        AppLang.t("واترمارک", "Watermark") to AppLang.t("نوشتهٔ کم‌رنگ و مورب روی صفحه، مثل «پیش‌نویس» یا نام شما.", "Faint diagonal writing over the page, like “Draft” or your name."),
        AppLang.t("چاپ برداری", "Vector printing") to AppLang.t("PDF اصلی بدون تبدیل به تصویر فرستاده می‌شود: متن تیز می‌ماند و محدودیت وضوح ندارد. فقط وقتی کار می‌کند که اندازهٔ صفحه‌های PDF با کاغذ یکی باشد و تنظیمات دیگری مثل مقیاس، واترمارک و اصلاح رنگ خاموش باشد.", "The original PDF is sent without converting to an image: text stays sharp and there is no resolution limit. It only works when the PDF pages' size equals the paper and other settings like scale, watermark and color correction are off."),
        AppLang.t("گاما", "Gamma") to AppLang.t("روشنی نیمه‌تن‌ها را عوض می‌کند بدون اینکه سفید و سیاه خالص تغییر کنند. مثبت = روشن‌تر، منفی = تیره‌تر.", "Changes the brightness of midtones without changing pure white and black. Positive = lighter, negative = darker."),
        AppLang.t("اشباع", "Saturation") to AppLang.t("شدت رنگ‌ها. منفی = بی‌رنگ‌تر، مثبت = پررنگ‌تر.", "Color intensity. Negative = less colorful, positive = more vivid."),
        AppLang.t("کنتراست", "Contrast") to AppLang.t("اختلاف روشن و تیره. بالاتر = تصویر تندتر.", "Difference between light and dark. Higher = harsher image."),
        AppLang.t("وارونه", "Inverted") to AppLang.t("رنگ‌ها منفی می‌شوند (سفید ↔ سیاه).", "Colors become negative (white ↔ black)."),
        AppLang.t("آینه‌ای", "Mirrored") to AppLang.t("تصویر برعکس چپ‌وراست چاپ می‌شود؛ برای کاغذ انتقال (اتو) لازم است تا بعد از انتقال درست خوانده شود.", "The image is printed flipped left-right; needed for transfer (iron-on) paper so it reads correctly after transfer."),
        AppLang.t("جا شدن در صفحه", "Fit to page") to AppLang.t("کل تصویر دیده می‌شود و ممکن است کنار صفحه فضای خالی بماند.", "The whole image is visible and there may be blank space at the sides."),
        AppLang.t("پر کردن صفحه", "Fill the page") to AppLang.t("تمام صفحه پر می‌شود؛ اگر نسبت‌ها نخواند، قسمتی از لبه‌ها بریده می‌شود.", "The whole page is filled; if the proportions don't match, part of the edges is cropped."),
        AppLang.t("مقیاس", "Scale") to AppLang.t("اندازهٔ محتوا نسبت به کاغذ: «جا شدن» بدون برش، «پر کردن» با برش، «اندازهٔ واقعی» ۱۰۰٪، «کشیدن» با تغییر نسبت.", "Content size relative to the paper: “Fit” without cropping, “Fill” with cropping, “Actual size” 100%, “Stretch” changes the proportions."),
        AppLang.t("ترازبندی", "Alignment") to AppLang.t("محل قرارگرفتن محتوا وقتی از کاغذ کوچک‌تر است.", "Where the content sits when it's smaller than the paper."),
        AppLang.t("کیفیت", "Quality") to AppLang.t("وضوح چاپ بر حسب dpi. بالاتر = دقیق‌تر ولی کندتر و حجیم‌تر. ۳۰۰ برای اغلب کارها کافی است؛ پیش‌نویس ۱۵۰ سریع است.", "Print resolution in dpi. Higher = more precise but slower and larger. 300 is enough for most jobs; draft 150 is fast."),
        AppLang.t("حالت رنگ", "Color mode") to AppLang.t("رنگی، خاکستری، یا سیاه‌وسفید. سیاه‌وسفید جوهر رنگی مصرف نمی‌کند.", "Color, grayscale or black and white. Black and white uses no color ink."),
        AppLang.t("چاپ دورو", "Duplex printing") to AppLang.t("دو طرف برگه چاپ می‌شود. «لبهٔ بلند» مثل کتاب است؛ «لبهٔ کوتاه» مثل تقویم رومیزی. اگر چاپگر دورو ندارد از «چاپ دورو دستی» استفاده کنید.", "Both sides of the sheet are printed. “Long edge” is like a book; “short edge” is like a desk calendar. If the printer has no duplex, use “Manual duplex printing”."),
        AppLang.t("محدودهٔ صفحه", "Page range") to AppLang.t("مثلاً 1-3, 5, 7- یعنی صفحه‌های ۱ تا ۳، ۵ و ۷ تا آخر. «۲ تا ۴» و «آخر» هم پذیرفته می‌شود. خالی = همه.", "For example 1-3, 5, 7- means pages 1 to 3, 5, and 7 to the end. “end” also works. Empty = all."),
        AppLang.t("فرد / زوج", "Odd / even") to AppLang.t("فقط صفحه‌های فرد یا فقط زوج چاپ می‌شوند (برای چاپ دورو دستی).", "Only odd or only even pages are printed (for manual duplex printing)."),
        AppLang.t("معکوس", "Reverse") to AppLang.t("ترتیب چاپ از آخرین صفحه به اولین.", "Print order from the last page to the first."),
        AppLang.t("نشانه‌های", "Tokens") to AppLang.t("نشانه‌ها هنگام چاپ جایگزین می‌شوند: {page} شمارهٔ برگه، {pages} تعداد کل، {shamsi} تاریخ شمسی، {time} ساعت، {title} عنوان.", "Tokens are replaced when printing: {page} sheet number, {pages} total, {shamsi} Solar Hijri date, {time} time, {title} title."),
        AppLang.t("سرصفحه", "Header") to AppLang.t("متنی که بالای هر برگه چاپ می‌شود. می‌تواند شامل {shamsi}، {page} و مانند آن باشد.", "Text printed at the top of each sheet. It can include {shamsi}, {page} and the like."),
        AppLang.t("پاصفحه", "Footer") to AppLang.t("متنی که پایین هر برگه چاپ می‌شود.", "Text printed at the bottom of each sheet."),
        AppLang.t("ارقام", "Digits") to AppLang.t("همهٔ ارقام لاتین در سرصفحه و پاصفحه به ارقام فارسی تبدیل می‌شوند.", "All Latin digits in the header and footer are converted to Persian digits."),
        AppLang.t("تنظیم رنگ", "Color adjustment") to AppLang.t("اگر رنگ خروجی با صفحهٔ نمایش فرق دارد، با صفحهٔ تست مقایسه کنید و سه کانال یا گاما را کم و زیاد کنید.", "If the output color differs from the screen, compare with the test page and raise or lower the three channels or gamma."),
        AppLang.t("قرمز", "Red") to AppLang.t("افزودن یا کم‌کردن قرمز کل تصویر؛ مثلاً اگر چاپ سرخ می‌زند عدد را منفی کنید.", "Add or reduce red across the whole image; for example if the print looks reddish, make the number negative."),
        AppLang.t("سبز", "Green") to AppLang.t("افزودن یا کم‌کردن سبز کل تصویر.", "Add or reduce green across the whole image."),
        AppLang.t("آبی", "Blue") to AppLang.t("افزودن یا کم‌کردن آبی؛ اگر چاپ زرد می‌زند عدد را مثبت کنید.", "Add or reduce blue; if the print looks yellowish, make the number positive."),
        AppLang.t("هزینهٔ تقریبی", "Approximate cost") to AppLang.t("اگر هزینهٔ یک برگه با پوشش کامل را بدانید اینجا بنویسید؛ برنامه هزینهٔ تقریبی هر برگه را از روی میزان پوشش جوهر نشان می‌دهد.", "If you know the cost of one sheet with full coverage, enter it here; the app shows the approximate cost of each sheet from the ink coverage."),
        AppLang.t("نوع بارکد", "Barcode type") to AppLang.t("Code 128 همه‌کاره است. EAN-13 برای کالاهای فروشگاهی و UPC برای آمریکا. QR و Data Matrix کدهای دوبعدی‌اند.", "Code 128 is general purpose. EAN-13 is for store products and UPC for America. QR and Data Matrix are 2D codes."),
        AppLang.t("سریال", "Serial") to AppLang.t("به‌جای نوشتن دستی، برچسب‌های پشت‌سرهم با شماره ساخته می‌شود (مثلاً A-0001 تا A-0100).", "Instead of typing by hand, consecutive numbered labels are made (for example A-0001 to A-0100)."),
        AppLang.t("حاشیهٔ خالی دو طرف", "Quiet zone on both sides") to AppLang.t("فضای سفید لازم کنار بارکد برای خوانده‌شدن بهتر توسط اسکنر؛ معمولاً ۶ تا ۱۰ ماژول.", "The white space needed beside the barcode for better scanning; usually 6 to 10 modules."),
        AppLang.t("ارتفاع میله", "Bar height") to AppLang.t("درصدی از ارتفاع برچسب که میله‌ها می‌گیرند؛ بقیه برای متن زیر بارکد است.", "The percentage of the label height taken by the bars; the rest is for the text under the barcode."),
        AppLang.t("ارتفاع لایه", "Layer height") to AppLang.t("ضخامت هر لایهٔ چاپ. کمتر = سطح صاف‌تر و دقیق‌تر ولی زمان بیشتر. معمولاً بین ۲۵٪ تا ۷۵٪ قطر نازل؛ برای نازل ۰٫۴ حدود ۰٫۱۲ تا ۰٫۳ میلی‌متر.", "Thickness of each printed layer. Lower = smoother and more precise but takes longer. Usually 25% to 75% of the nozzle diameter; for a 0.4 nozzle about 0.12 to 0.3 mm."),
        AppLang.t("لایهٔ اول", "First layer") to AppLang.t("لایهٔ اول کمی ضخیم‌تر چاپ می‌شود تا بهتر به صفحه بچسبد.", "The first layer is printed a bit thicker so it sticks to the bed better."),
        AppLang.t("قطر نازل", "Nozzle diameter") to AppLang.t("قطر سوراخ نازل چاپگر (معمولاً ۰٫۴ میلی‌متر).", "Diameter of the printer's nozzle hole (usually 0.4 mm)."),
        AppLang.t("دیواره", "Walls") to AppLang.t("تعداد خطوط دور مدل. بیشتر = محکم‌تر. معمولاً ۲ تا ۴.", "Number of outlines around the model. More = stronger. Usually 2 to 4."),
        AppLang.t("لایه‌های بالا", "Top layers") to AppLang.t("تعداد لایه‌های کاملاً پر در سقف مدل برای پوشاندن پرکننده.", "Number of fully solid layers on the model's top to cover the infill."),
        AppLang.t("لایه‌های پایین", "Bottom layers") to AppLang.t("تعداد لایه‌های کاملاً پر در کف مدل.", "Number of fully solid layers on the model's bottom."),
        AppLang.t("درصد پرکننده", "Infill percent") to AppLang.t("چگالی داخل مدل. ۱۵ تا ۲۰ برای ظاهری؛ ۴۰ به بالا برای قطعات مکانیکی؛ ۱۰۰ توپر.", "Density inside the model. 15 to 20 for looks; 40 and above for mechanical parts; 100 solid."),
        AppLang.t("الگوی پرکننده", "Infill pattern") to AppLang.t("شکل ساختار داخلی. در اسلایسر داخلی «شبکه‌ای»، «خطی»، «مثلثی» و «مکعبی» پشتیبانی می‌شود و بقیه با خطی جایگزین می‌شوند.", "Shape of the internal structure. The built-in slicer supports “Grid”, “Lines”, “Triangles” and “Cubic”, and the rest are replaced with lines."),
        AppLang.t("سرعت چاپ", "Print speed") to AppLang.t("سرعت حرکت هد هنگام اکسترود. سرعت کمتر = کیفیت بهتر. دیوارهٔ بیرونی کندتر از پرکننده چاپ می‌شود.", "Head movement speed while extruding. Lower speed = better quality. The outer wall prints slower than the infill."),
        AppLang.t("سرعت لایهٔ اول", "First layer speed") to AppLang.t("لایهٔ اول آهسته چاپ می‌شود تا خوب بچسبد.", "The first layer is printed slowly so it sticks well."),
        AppLang.t("سرعت حرکت", "Travel speed") to AppLang.t("سرعت جابه‌جایی هد بدون اکسترود.", "Head movement speed without extruding."),
        AppLang.t("دمای نازل", "Nozzle temperature") to AppLang.t("دمای ذوب فیلامنت. برای PLA حدود ۲۰۰ تا ۲۱۰ و برای PETG حدود ۲۳۵ تا ۲۴۵ درجه.", "Filament melting temperature. About 200 to 210 for PLA and about 235 to 245 degrees for PETG."),
        AppLang.t("دمای صفحه", "Bed temperature") to AppLang.t("دمای صفحهٔ گرم برای چسبندگی. PLA حدود ۶۰ و PETG حدود ۸۰ درجه.", "Heated bed temperature for adhesion. About 60 for PLA and about 80 degrees for PETG."),
        AppLang.t("سرعت فن", "Fan speed") to AppLang.t("خنک‌کننده‌ی قطعه. PLA معمولاً ۱۰۰٪؛ ABS و ASA کم یا خاموش تا ترک نخورد.", "Part cooling. PLA is usually 100%; ABS and ASA low or off to prevent cracking."),
        AppLang.t("پس‌کشی", "Retraction") to AppLang.t("فیلامنت کمی به عقب کشیده می‌شود تا هنگام حرکت بدون چاپ از نازل نچکد و نخ نکشد.", "The filament is pulled back a little so it doesn't ooze from the nozzle or string while traveling without printing."),
        "Z-hop" to AppLang.t("نازل هنگام جابه‌جایی کمی بالا می‌رود تا به قطعه نخورد؛ چاپ را کمی کندتر می‌کند.", "The nozzle lifts a little while traveling so it doesn't hit the part; this makes printing a bit slower."),
        AppLang.t("اتوکشی", "Ironing") to AppLang.t("نازل داغ روی سطح بالایی دوباره حرکت می‌کند تا صاف‌تر شود؛ زمان چاپ زیاد می‌شود.", "The hot nozzle passes over the top surface again to smooth it; print time increases."),
        AppLang.t("ساپورت", "Support") to AppLang.t("پایه‌های موقت زیر قسمت‌های معلق. اسلایسر داخلی فقط ساپورت سادهٔ ستونی می‌سازد؛ برای مدل‌های پیچیده اسلایسر کامل بهتر است.", "Temporary supports under overhanging parts. The built-in slicer only builds simple column support; a full slicer is better for complex models."),
        AppLang.t("چسبندگی", "Adhesion") to AppLang.t("دورخط فقط خط دور مدل است؛ لبه (Brim) چند خط چسبیده به مدل برای چسبندگی بیشتر؛ رفت (Raft) زیرلایه است.", "Skirt is only a line around the model; Brim is several lines attached to the model for more adhesion; Raft is a base layer."),
        AppLang.t("عرض لبه", "Brim width") to AppLang.t("پهنای Brim؛ برای قطعات باریک و بلند ۵ تا ۱۰ میلی‌متر مفید است.", "Width of the brim; 5 to 10 mm helps for thin, tall parts."),
        AppLang.t("جریان", "Flow") to AppLang.t("ضریب مقدار فیلامنت خروجی. اگر چاپ کم‌پر یا زیادپر است ۹۵ تا ۱۰۵ را امتحان کنید.", "Multiplier of the extruded filament amount. If the print is under- or over-extruded, try 95 to 105."),
        AppLang.t("قطر فیلامنت", "Filament diameter") to AppLang.t("معمولاً ۱٫۷۵ میلی‌متر؛ بعضی چاپگرها ۲٫۸۵.", "Usually 1.75 mm; some printers use 2.85."),
        AppLang.t("تعمیر مش", "Mesh repair") to AppLang.t("سوراخ‌ها بسته، جهت وجه‌ها یکسان و مثلث‌های خراب حذف می‌شود تا برش درست انجام شود.", "Holes are closed, face directions made consistent and broken triangles removed so slicing works correctly."),
        AppLang.t("کلید API", "API key") to AppLang.t("در OctoPrint: Settings ← API ← Application Keys. این کلید فقط روی همین گوشی ذخیره می‌شود.", "In OctoPrint: Settings → API → Application Keys. This key is saved only on this phone."),
        AppLang.t("G-code شروع", "Start G-code") to AppLang.t("دستورهایی که قبل از چاپ اجرا می‌شوند. می‌توانید {bed} {nozzle} {nozzle_first} {bedX} {bedY} را استفاده کنید.", "Commands run before printing. You can use {bed} {nozzle} {nozzle_first} {bedX} {bedY}."),
        AppLang.t("G-code پایان", "End G-code") to AppLang.t("دستورهایی که بعد از چاپ اجرا می‌شوند (خاموش‌کردن گرمکن‌ها و …).", "Commands run after printing (turning off heaters and so on)."),
        AppLang.t("قالب آماده", "Ready-made template") to AppLang.t("قالب‌های رایج (رسید، فاکتور، برچسب پستی، کارت ویزیت، دعوت‌نامه، بلیط) با فیلدهای قابل‌پر‌کردن. هر قالب روی A4 چاپ می‌شود و برای شماره‌گذاری خودکار آماده است.", "Common templates (receipt, invoice, shipping label, business card, invitation, ticket) with fillable fields. Each template prints on A4 and is ready for automatic numbering."),
        AppLang.t("شماره‌گذاری", "Numbering") to AppLang.t("هر برگه (و هر خانه روی برگه) شمارهٔ بعدی را می‌گیرد؛ مثلاً ۵۰ بلیط با شماره‌های ۱۰۰۱ تا ۱۰۵۰.", "Each sheet (and each cell on the sheet) gets the next number; for example 50 tickets numbered 1001 to 1050."),
        AppLang.t("شمارهٔ شروع", "Start number") to AppLang.t("اولین شماره‌ای که چاپ می‌شود.", "The first number that is printed."),
        AppLang.t("تکرار هر صفحه", "Repeat each page") to AppLang.t("هر صفحه یا عکس چند بار پشت‌سرهم قرار بگیرد؛ با چیدمان ثابت برای چاپ ۸ یا ۱۲ عکس پاسپورتی از یک عکس.", "How many times each page or photo is placed in a row; with a fixed layout, to print 8 or 12 passport photos from one photo."),
        AppLang.t("عرض خانهٔ ثابت", "Fixed cell width") to AppLang.t("اندازهٔ دقیق هر خانه بر حسب میلی‌متر؛ برنامه می‌شمارد چند خانه روی برگه جا می‌شود و وسط‌چین می‌کند.", "The exact size of each cell in millimeters; the app counts how many cells fit on the sheet and centers them."),
        AppLang.t("چیدمان با اندازهٔ ثابت", "Fixed-size layout") to AppLang.t("هر صفحه یا عکس در خانه‌ای با اندازهٔ ثابت (مثل ۳×۴ سانتی‌متر) چاپ می‌شود و خانه‌ها کنار هم چیده می‌شوند.", "Each page or photo is printed in a cell of fixed size (like 3×4 cm) and the cells are laid side by side."),
        AppLang.t("منحنی", "Curve") to AppLang.t("منحنی رنگ: برای هر سطح روشنایی مشخص می‌کنید خروجی چقدر باشد. بالابردن نقطهٔ سایه‌ها تاریکی‌ها را روشن می‌کند؛ حالت S کنتراست را بیشتر می‌کند.", "Color curve: for each brightness level you decide what the output is. Raising the shadows point lightens the dark areas; the S mode increases contrast."),
        AppLang.t("پروفایل رنگ", "Color profile") to AppLang.t("ترکیب منحنی، گاما و کانال‌های رنگ را با یک نام ذخیره می‌کنید (مثلاً برای کاغذ گلاسه) و بعداً با یک لمس برمی‌گردانید.", "You save the combination of curve, gamma and color channels under a name (for example for glossy paper) and restore it later with one tap."),
        AppLang.t("نشانی صفحه", "Page address") to AppLang.t("آدرس صفحهٔ وب. با موتور چاپ مرورگر چاپ می‌شود، پس متن و چیدمان صفحه حفظ می‌شود.", "The web page address. It's printed with the browser's print engine, so the text and layout of the page are kept."),
        AppLang.t("چرخاندن خودکار", "Auto-rotate") to AppLang.t("مدل را روی وجهی می‌گذارد که کمترین بیرون‌زدگی (نیاز به ساپورت) را دارد؛ جهت‌های اصلی و بزرگ‌ترین وجه‌های تخت بررسی می‌شوند.", "Places the model on the face with the least overhang (need for support); the main directions and the largest flat faces are checked."),
        AppLang.t("وضعیت و کنترل", "Status and control") to AppLang.t("پیشرفت زندهٔ چاپ در OctoPrint، دمای نازل و صفحه، نمودار مصرف فیلامنت و دکمه‌های توقف و لغو.", "Live print progress in OctoPrint, nozzle and bed temperature, filament usage chart, and pause and cancel buttons."),
        AppLang.t("پریست", "Preset") to AppLang.t("مجموعه‌ای از تنظیمات آماده یا ذخیره‌شدهٔ شما؛ با یک لمس همه اعمال می‌شود.", "A set of ready-made or your saved settings; everything is applied with one tap."),
        AppLang.t("چاپگر:", "Printer:") to AppLang.t("هر چاپگر تنظیمات خودش را نگه می‌دارد (مثلاً چاپگر خانه رنگی و چاپگر برچسب‌زن سیاه‌وسفید).", "Each printer keeps its own settings (for example a home printer in color and a label printer in black and white).")
    )

    fun find(label: String): String? {
        for ((k, v) in entries) if (label.contains(k)) return v
        return null
    }
}

// =====================================================================================
//  پیشنهاد هوشمند تنظیمات
// =====================================================================================

class Suggestion(val title: String, val lines: List<String>, val apply: (PrintSettings) -> Unit)

object AutoSuggest {

    private class Stats(val white: Float, val sat: Float, val dark: Float)

    private fun stats(b: Bitmap): Stats {
        val step = max(1, max(b.width, b.height) / 120)
        var n = 0
        var white = 0
        var dark = 0
        var sat = 0.0
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val c = b.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val bl = Color.blue(c)
                val l = (r * 299 + g * 587 + bl * 114) / 1000
                if (l > 235) white++
                if (l < 60) dark++
                sat += (max(r, max(g, bl)) - min(r, min(g, bl))) / 255.0
                n++
                x += step
            }
            y += step
        }
        if (n == 0) return Stats(1f, 0f, 0f)
        return Stats(white.toFloat() / n, (sat / n).toFloat(), dark.toFloat() / n)
    }

    private fun nearestPaper(wPts: Float, hPts: Float): PaperSize? {
        val wMm = wPts * 25.4f / 72f
        val hMm = hPts * 25.4f / 72f
        val a = min(wMm, hMm)
        val b = max(wMm, hMm)
        val list = listOf(PaperSize.A3, PaperSize.A4, PaperSize.A5, PaperSize.A6, PaperSize.LETTER, PaperSize.LEGAL, PaperSize.B5)
        for (p in list) {
            if (abs(a - p.wMm) / p.wMm < 0.03f && abs(b - p.hMm) / p.hMm < 0.03f) return p
        }
        return null
    }

    private fun persianRatio(t: String): Float {
        var fa = 0
        var letters = 0
        for (ch in t) {
            if (ch.isLetter()) {
                letters++
                if (ch in '\u0600'..'\u06FF') fa++
            }
        }
        return if (letters == 0) 0f else fa.toFloat() / letters
    }

    /** منبع را بررسی می‌کند و در صورت وجود پیشنهاد بهتر، آن را برمی‌گرداند؛ وگرنه null. */
    fun forSource(src: PageSource, kind: Source2D, cur: PrintSettings, text: String): Suggestion? {
        val changes = ArrayList<Pair<String, (PrintSettings) -> Unit>>()
        var title = AppLang.t("پیشنهاد هوشمند", "Smart suggestion")
        try {
            when (kind) {
                Source2D.TEXT -> {
                    val fa = persianRatio(text)
                    if (fa > 0.4f && cur.textDir != TextDir.RTL) changes.add(AppLang.t("متن فارسی است ← جهت راست‌به‌چپ", "The text is Persian ← right-to-left direction") to { s -> s.textDir = TextDir.RTL })
                    if (fa < 0.1f && text.length > 20 && cur.textDir == TextDir.RTL) changes.add(AppLang.t("متن لاتین است ← جهت چپ‌به‌راست", "The text is Latin ← left-to-right direction") to { s -> s.textDir = TextDir.LTR })
                    if (text.length > 6000 && cur.layout == SheetLayout.ONE && cur.colorMode == ColorMode.COLOR) {
                        changes.add(AppLang.t("متن بلند است ← چاپ خاکستری و کم‌مصرف", "The text is long ← grayscale, low-usage printing") to { s -> s.colorMode = ColorMode.GRAY })
                    }
                    title = AppLang.t("پیشنهاد برای متن", "Suggestion for the text")
                }
                Source2D.PDF, Source2D.IMAGE -> {
                    if (src.pageCount <= 0) return null
                    val nat = src.naturalSize(0)
                    val aspect = nat[0] / nat[1]
                    val w = 140
                    val h = max(20, (140f / aspect).toInt())
                    val bmp = src.render(0, w, h) ?: return null
                    val st = stats(bmp)
                    bmp.recycle()
                    val paperAspect = cur.paperWmm() / cur.paperHmm()
                    val isPhoto = kind == Source2D.IMAGE && st.white < 0.55f
                    val isScanDoc = st.white >= 0.78f && st.sat < 0.12f
                    if (isPhoto) {
                        title = AppLang.t("این یک عکس است", "This is a photo")
                        if (cur.quality.dpi < 450) changes.add(AppLang.t("کیفیت بالا (۴۵۰ dpi)", "High quality (450 dpi)") to { s -> s.quality = Quality.HIGH })
                        val close = abs(aspect - paperAspect) < 0.15f || abs(1f / aspect - paperAspect) < 0.15f
                        if (close && (cur.scaleMode != ScaleMode.FILL || cur.marginTopMm > 0f)) {
                            changes.add(AppLang.t("نسبت عکس به کاغذ نزدیک است ← پر کردن صفحه و بدون حاشیه", "The photo's ratio is close to the paper ← fill the page without margins") to { s ->
                                s.scaleMode = ScaleMode.FILL
                                s.marginTopMm = 0f; s.marginBottomMm = 0f; s.marginLeftMm = 0f; s.marginRightMm = 0f
                            })
                        }
                        if (cur.colorMode != ColorMode.COLOR) changes.add(AppLang.t("حالت رنگی", "Color mode") to { s -> s.colorMode = ColorMode.COLOR })
                    } else if (isScanDoc) {
                        title = if (kind == Source2D.IMAGE) AppLang.t("این شبیه سند اسکن‌شده است", "This looks like a scanned document") else AppLang.t("این یک سند متنی است", "This is a text document")
                        if (cur.colorMode == ColorMode.COLOR) {
                            val bw = st.sat < 0.04f && st.white > 0.9f
                            changes.add((if (bw) AppLang.t("حالت سیاه‌وسفید برای متن تیزتر", "Black-and-white mode for sharper text") else AppLang.t("حالت خاکستری برای صرفه‌جویی در جوهر رنگی", "Grayscale mode to save color ink")) to { s ->
                                s.colorMode = if (bw && kind == Source2D.IMAGE) ColorMode.BW else ColorMode.GRAY
                            })
                        }
                    }
                    val n = src.pageCount
                    if (kind == Source2D.PDF) {
                        if (n >= 6 && cur.duplex == DuplexChoice.NONE) changes.add(AppLang.t("فایل $n صفحه است ← چاپ دورو (لبهٔ بلند) کاغذ کمتری مصرف می‌کند", "The file has $n pages ← duplex printing (long edge) uses less paper") to { s -> s.duplex = DuplexChoice.LONG })
                        if (aspect > 1.3f && n >= 4 && cur.layout == SheetLayout.ONE) changes.add(AppLang.t("صفحه‌ها افقی (مثل اسلاید) است ← ۴ صفحه در هر برگه", "The pages are landscape (like slides) ← 4 pages per sheet") to { s -> s.layout = SheetLayout.UP4; s.cellBorder = true })
                        val p = nearestPaper(nat[0], nat[1])
                        if (p != null && p != cur.paper && cur.paper != PaperSize.CUSTOM) {
                            changes.add(AppLang.t("اندازهٔ صفحه‌های PDF ${p.title} است ← کاغذ را هم‌اندازه کن", "The PDF pages' size is ${p.title} ← match the paper size") to { s -> s.paper = p })
                        }
                        if (cur.vectorPassThrough.not() && p != null) changes.add(AppLang.t("چاپ برداری برای متن تیزتر", "Vector printing for sharper text") to { s -> s.vectorPassThrough = true })
                    }
                }
                else -> return null
            }
        } catch (_: Throwable) {
            return null
        }
        // فقط تغییرهایی که واقعاً چیزی را عوض می‌کنند
        val real = ArrayList<Pair<String, (PrintSettings) -> Unit>>()
        val before = PrintStore.gson.toJson(cur)
        for (c in changes) {
            val t = cur.copy()
            c.second(t)
            if (PrintStore.gson.toJson(t) != before) real.add(c)
        }
        if (real.isEmpty()) return null
        return Suggestion(title, real.map { it.first }) { s -> for (c in real) c.second(s) }
    }
}
