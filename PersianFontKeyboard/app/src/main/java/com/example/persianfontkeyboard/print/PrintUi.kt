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
        "Dither" to "Dither یعنی ساختن سایه‌روشن با نقطه‌های ریز سیاه و سفید. چاپگر یا حالت «سیاه‌وسفید» فقط سیاه و سفید می‌گذارد؛ اگر عکس را با Dither چاپ کنید، تیرگی‌های مختلف به‌صورت تراکم نقطه‌ها دیده می‌شود و عکس طبیعی‌تر از حالت «آستانه‌ای» می‌شود. برای متن و نقشه، «آستانه‌ای» تمیزتر است.",
        "آستانهٔ سیاه" to "هر نقطه‌ای که روشن‌تر از این مقدار باشد سفید و تیره‌تر باشد سیاه چاپ می‌شود. عدد بالاتر = سیاهی بیشتر؛ عدد پایین‌تر = سفیدی بیشتر. فقط در «سیاه‌وسفید» و «Dither» اثر دارد.",
        "شدت کم‌جوهر" to "در حالت «رنگی کم‌جوهر» تصویر روشن‌تر می‌شود تا جوهر یا تونر کمتری مصرف شود. برای پیش‌نویس مناسب است.",
        "آینه‌کردن فضای صحافی" to "در چاپ دورو، فضای صحافی یک برگه سمت چپ و برگهٔ پشت آن سمت راست قرار می‌گیرد تا صحافی همیشه سمت داخل بماند.",
        "فضای صحافی" to "فضای خالی اضافه در سمت داخلی برگه (جایی که سوراخ یا منگنه می‌شود) تا نوشته‌ها زیر صحافی نروند.",
        "حاشیه" to "فاصلهٔ محتوا تا لبهٔ کاغذ. بیشتر چاپگرها در ۳ تا ۵ میلی‌متر لبه چاپ نمی‌کنند؛ حاشیهٔ بسیار کم ممکن است برش بخورد.",
        "کتابچه" to "صفحه‌ها طوری چیده می‌شوند که پس از چاپ دورو، تا کردن برگه‌ها وسط و منگنه، یک کتابچه با ترتیب درست بدهد. «راست‌به‌چپ» برای کتاب‌های فارسی است. چاپ دورو با لبهٔ کوتاه لازم است.",
        "پوستر" to "یک تصویر بزرگ روی چند برگه تقسیم و چاپ می‌شود تا بعد کنار هم بچسبانید. تعداد ستون و ردیف را بیشتر از ۱ بگذارید.",
        "هم‌پوشانی" to "مقدار هم‌پوشانی برگه‌های پوستر برای چسباندن راحت‌تر و بدون فاصلهٔ سفید.",
        "علامت برش" to "خط‌های کوچک در گوشه‌ها که نشان می‌دهند کاغذ را کجا ببرید.",
        "واترمارک" to "نوشتهٔ کم‌رنگ و مورب روی صفحه، مثل «پیش‌نویس» یا نام شما.",
        "چاپ برداری" to "PDF اصلی بدون تبدیل به تصویر فرستاده می‌شود: متن تیز می‌ماند و محدودیت وضوح ندارد. فقط وقتی کار می‌کند که اندازهٔ صفحه‌های PDF با کاغذ یکی باشد و تنظیمات دیگری مثل مقیاس، واترمارک و اصلاح رنگ خاموش باشد.",
        "گاما" to "روشنی نیمه‌تن‌ها را عوض می‌کند بدون اینکه سفید و سیاه خالص تغییر کنند. مثبت = روشن‌تر، منفی = تیره‌تر.",
        "اشباع" to "شدت رنگ‌ها. منفی = بی‌رنگ‌تر، مثبت = پررنگ‌تر.",
        "کنتراست" to "اختلاف روشن و تیره. بالاتر = تصویر تندتر.",
        "وارونه" to "رنگ‌ها منفی می‌شوند (سفید ↔ سیاه).",
        "آینه‌ای" to "تصویر برعکس چپ‌وراست چاپ می‌شود؛ برای کاغذ انتقال (اتو) لازم است تا بعد از انتقال درست خوانده شود.",
        "جا شدن در صفحه" to "کل تصویر دیده می‌شود و ممکن است کنار صفحه فضای خالی بماند.",
        "پر کردن صفحه" to "تمام صفحه پر می‌شود؛ اگر نسبت‌ها نخواند، قسمتی از لبه‌ها بریده می‌شود.",
        "مقیاس" to "اندازهٔ محتوا نسبت به کاغذ: «جا شدن» بدون برش، «پر کردن» با برش، «اندازهٔ واقعی» ۱۰۰٪، «کشیدن» با تغییر نسبت.",
        "ترازبندی" to "محل قرارگرفتن محتوا وقتی از کاغذ کوچک‌تر است.",
        "کیفیت" to "وضوح چاپ بر حسب dpi. بالاتر = دقیق‌تر ولی کندتر و حجیم‌تر. ۳۰۰ برای اغلب کارها کافی است؛ پیش‌نویس ۱۵۰ سریع است.",
        "حالت رنگ" to "رنگی، خاکستری، یا سیاه‌وسفید. سیاه‌وسفید جوهر رنگی مصرف نمی‌کند.",
        "چاپ دورو" to "دو طرف برگه چاپ می‌شود. «لبهٔ بلند» مثل کتاب است؛ «لبهٔ کوتاه» مثل تقویم رومیزی. اگر چاپگر دورو ندارد از «چاپ دورو دستی» استفاده کنید.",
        "محدودهٔ صفحه" to "مثلاً 1-3, 5, 7-9 یعنی صفحه‌های ۱ تا ۳ و ۵ و ۷ تا ۹. خالی = همه.",
        "فرد / زوج" to "فقط صفحه‌های فرد یا فقط زوج چاپ می‌شوند (برای چاپ دورو دستی).",
        "معکوس" to "ترتیب چاپ از آخرین صفحه به اولین.",
        "نشانه‌های" to "نشانه‌ها هنگام چاپ جایگزین می‌شوند: {page} شمارهٔ برگه، {pages} تعداد کل، {shamsi} تاریخ شمسی، {time} ساعت، {title} عنوان.",
        "سرصفحه" to "متنی که بالای هر برگه چاپ می‌شود. می‌تواند شامل {shamsi}، {page} و مانند آن باشد.",
        "پاصفحه" to "متنی که پایین هر برگه چاپ می‌شود.",
        "ارقام" to "همهٔ ارقام لاتین در سرصفحه و پاصفحه به ارقام فارسی تبدیل می‌شوند.",
        "تنظیم رنگ" to "اگر رنگ خروجی با صفحهٔ نمایش فرق دارد، با صفحهٔ تست مقایسه کنید و سه کانال یا گاما را کم و زیاد کنید.",
        "قرمز" to "افزودن یا کم‌کردن قرمز کل تصویر؛ مثلاً اگر چاپ سرخ می‌زند عدد را منفی کنید.",
        "سبز" to "افزودن یا کم‌کردن سبز کل تصویر.",
        "آبی" to "افزودن یا کم‌کردن آبی؛ اگر چاپ زرد می‌زند عدد را مثبت کنید.",
        "هزینهٔ تقریبی" to "اگر هزینهٔ یک برگه با پوشش کامل را بدانید اینجا بنویسید؛ برنامه هزینهٔ تقریبی هر برگه را از روی میزان پوشش جوهر نشان می‌دهد.",
        "نوع بارکد" to "Code 128 همه‌کاره است. EAN-13 برای کالاهای فروشگاهی و UPC برای آمریکا. QR و Data Matrix کدهای دوبعدی‌اند.",
        "سریال" to "به‌جای نوشتن دستی، برچسب‌های پشت‌سرهم با شماره ساخته می‌شود (مثلاً A-0001 تا A-0100).",
        "حاشیهٔ خالی دو طرف" to "فضای سفید لازم کنار بارکد برای خوانده‌شدن بهتر توسط اسکنر؛ معمولاً ۶ تا ۱۰ ماژول.",
        "ارتفاع میله" to "درصدی از ارتفاع برچسب که میله‌ها می‌گیرند؛ بقیه برای متن زیر بارکد است.",
        "ارتفاع لایه" to "ضخامت هر لایهٔ چاپ. کمتر = سطح صاف‌تر و دقیق‌تر ولی زمان بیشتر. معمولاً بین ۲۵٪ تا ۷۵٪ قطر نازل؛ برای نازل ۰٫۴ حدود ۰٫۱۲ تا ۰٫۳ میلی‌متر.",
        "لایهٔ اول" to "لایهٔ اول کمی ضخیم‌تر چاپ می‌شود تا بهتر به صفحه بچسبد.",
        "قطر نازل" to "قطر سوراخ نازل چاپگر (معمولاً ۰٫۴ میلی‌متر).",
        "دیواره" to "تعداد خطوط دور مدل. بیشتر = محکم‌تر. معمولاً ۲ تا ۴.",
        "لایه‌های بالا" to "تعداد لایه‌های کاملاً پر در سقف مدل برای پوشاندن پرکننده.",
        "لایه‌های پایین" to "تعداد لایه‌های کاملاً پر در کف مدل.",
        "درصد پرکننده" to "چگالی داخل مدل. ۱۵ تا ۲۰ برای ظاهری؛ ۴۰ به بالا برای قطعات مکانیکی؛ ۱۰۰ توپر.",
        "الگوی پرکننده" to "شکل ساختار داخلی. در اسلایسر داخلی «شبکه‌ای»، «خطی»، «مثلثی» و «مکعبی» پشتیبانی می‌شود و بقیه با خطی جایگزین می‌شوند.",
        "سرعت چاپ" to "سرعت حرکت هد هنگام اکسترود. سرعت کمتر = کیفیت بهتر. دیوارهٔ بیرونی کندتر از پرکننده چاپ می‌شود.",
        "سرعت لایهٔ اول" to "لایهٔ اول آهسته چاپ می‌شود تا خوب بچسبد.",
        "سرعت حرکت" to "سرعت جابه‌جایی هد بدون اکسترود.",
        "دمای نازل" to "دمای ذوب فیلامنت. برای PLA حدود ۲۰۰ تا ۲۱۰ و برای PETG حدود ۲۳۵ تا ۲۴۵ درجه.",
        "دمای صفحه" to "دمای صفحهٔ گرم برای چسبندگی. PLA حدود ۶۰ و PETG حدود ۸۰ درجه.",
        "سرعت فن" to "خنک‌کننده‌ی قطعه. PLA معمولاً ۱۰۰٪؛ ABS و ASA کم یا خاموش تا ترک نخورد.",
        "پس‌کشی" to "فیلامنت کمی به عقب کشیده می‌شود تا هنگام حرکت بدون چاپ از نازل نچکد و نخ نکشد.",
        "Z-hop" to "نازل هنگام جابه‌جایی کمی بالا می‌رود تا به قطعه نخورد؛ چاپ را کمی کندتر می‌کند.",
        "اتوکشی" to "نازل داغ روی سطح بالایی دوباره حرکت می‌کند تا صاف‌تر شود؛ زمان چاپ زیاد می‌شود.",
        "ساپورت" to "پایه‌های موقت زیر قسمت‌های معلق. اسلایسر داخلی ساپورت نمی‌سازد؛ برای چنین مدل‌هایی اسلایسر کامل لازم است.",
        "چسبندگی" to "دورخط فقط خط دور مدل است؛ لبه (Brim) چند خط چسبیده به مدل برای چسبندگی بیشتر؛ رفت (Raft) زیرلایه است.",
        "عرض لبه" to "پهنای Brim؛ برای قطعات باریک و بلند ۵ تا ۱۰ میلی‌متر مفید است.",
        "جریان" to "ضریب مقدار فیلامنت خروجی. اگر چاپ کم‌پر یا زیادپر است ۹۵ تا ۱۰۵ را امتحان کنید.",
        "قطر فیلامنت" to "معمولاً ۱٫۷۵ میلی‌متر؛ بعضی چاپگرها ۲٫۸۵.",
        "تعمیر مش" to "سوراخ‌ها بسته، جهت وجه‌ها یکسان و مثلث‌های خراب حذف می‌شود تا برش درست انجام شود.",
        "کلید API" to "در OctoPrint: Settings ← API ← Application Keys. این کلید فقط روی همین گوشی ذخیره می‌شود.",
        "G-code شروع" to "دستورهایی که قبل از چاپ اجرا می‌شوند. می‌توانید {bed} {nozzle} {nozzle_first} {bedX} {bedY} را استفاده کنید.",
        "G-code پایان" to "دستورهایی که بعد از چاپ اجرا می‌شوند (خاموش‌کردن گرمکن‌ها و …).",
        "قالب آماده" to "قالب‌های رایج (رسید، فاکتور، برچسب پستی، کارت ویزیت، دعوت‌نامه، بلیط) با فیلدهای قابل‌پر‌کردن. هر قالب روی A4 چاپ می‌شود و برای شماره‌گذاری خودکار آماده است.",
        "شماره‌گذاری" to "هر برگه (و هر خانه روی برگه) شمارهٔ بعدی را می‌گیرد؛ مثلاً ۵۰ بلیط با شماره‌های ۱۰۰۱ تا ۱۰۵۰.",
        "شمارهٔ شروع" to "اولین شماره‌ای که چاپ می‌شود.",
        "تکرار هر صفحه" to "هر صفحه یا عکس چند بار پشت‌سرهم قرار بگیرد؛ با چیدمان ثابت برای چاپ ۸ یا ۱۲ عکس پاسپورتی از یک عکس.",
        "عرض خانهٔ ثابت" to "اندازهٔ دقیق هر خانه بر حسب میلی‌متر؛ برنامه می‌شمارد چند خانه روی برگه جا می‌شود و وسط‌چین می‌کند.",
        "چیدمان با اندازهٔ ثابت" to "هر صفحه یا عکس در خانه‌ای با اندازهٔ ثابت (مثل ۳×۴ سانتی‌متر) چاپ می‌شود و خانه‌ها کنار هم چیده می‌شوند.",
        "منحنی" to "منحنی رنگ: برای هر سطح روشنایی مشخص می‌کنید خروجی چقدر باشد. بالابردن نقطهٔ سایه‌ها تاریکی‌ها را روشن می‌کند؛ حالت S کنتراست را بیشتر می‌کند.",
        "پروفایل رنگ" to "ترکیب منحنی، گاما و کانال‌های رنگ را با یک نام ذخیره می‌کنید (مثلاً برای کاغذ گلاسه) و بعداً با یک لمس برمی‌گردانید.",
        "نشانی صفحه" to "آدرس صفحهٔ وب. با موتور چاپ مرورگر چاپ می‌شود، پس متن و چیدمان صفحه حفظ می‌شود.",
        "چرخاندن خودکار" to "مدل را روی وجهی می‌گذارد که کمترین بیرون‌زدگی (نیاز به ساپورت) را دارد؛ جهت‌های اصلی و بزرگ‌ترین وجه‌های تخت بررسی می‌شوند.",
        "وضعیت و کنترل" to "پیشرفت زندهٔ چاپ در OctoPrint، دمای نازل و صفحه، نمودار مصرف فیلامنت و دکمه‌های توقف و لغو.",
        "پریست" to "مجموعه‌ای از تنظیمات آماده یا ذخیره‌شدهٔ شما؛ با یک لمس همه اعمال می‌شود.",
        "چاپگر:" to "هر چاپگر تنظیمات خودش را نگه می‌دارد (مثلاً چاپگر خانه رنگی و چاپگر برچسب‌زن سیاه‌وسفید)."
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
        var title = "پیشنهاد هوشمند"
        try {
            when (kind) {
                Source2D.TEXT -> {
                    val fa = persianRatio(text)
                    if (fa > 0.4f && cur.textDir != TextDir.RTL) changes.add("متن فارسی است ← جهت راست‌به‌چپ" to { s -> s.textDir = TextDir.RTL })
                    if (fa < 0.1f && text.length > 20 && cur.textDir == TextDir.RTL) changes.add("متن لاتین است ← جهت چپ‌به‌راست" to { s -> s.textDir = TextDir.LTR })
                    if (text.length > 6000 && cur.layout == SheetLayout.ONE && cur.colorMode == ColorMode.COLOR) {
                        changes.add("متن بلند است ← چاپ خاکستری و کم‌مصرف" to { s -> s.colorMode = ColorMode.GRAY })
                    }
                    title = "پیشنهاد برای متن"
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
                        title = "این یک عکس است"
                        if (cur.quality.dpi < 450) changes.add("کیفیت بالا (۴۵۰ dpi)" to { s -> s.quality = Quality.HIGH })
                        val close = abs(aspect - paperAspect) < 0.15f || abs(1f / aspect - paperAspect) < 0.15f
                        if (close && (cur.scaleMode != ScaleMode.FILL || cur.marginTopMm > 0f)) {
                            changes.add("نسبت عکس به کاغذ نزدیک است ← پر کردن صفحه و بدون حاشیه" to { s ->
                                s.scaleMode = ScaleMode.FILL
                                s.marginTopMm = 0f; s.marginBottomMm = 0f; s.marginLeftMm = 0f; s.marginRightMm = 0f
                            })
                        }
                        if (cur.colorMode != ColorMode.COLOR) changes.add("حالت رنگی" to { s -> s.colorMode = ColorMode.COLOR })
                    } else if (isScanDoc) {
                        title = if (kind == Source2D.IMAGE) "این شبیه سند اسکن‌شده است" else "این یک سند متنی است"
                        if (cur.colorMode == ColorMode.COLOR) {
                            val bw = st.sat < 0.04f && st.white > 0.9f
                            changes.add((if (bw) "حالت سیاه‌وسفید برای متن تیزتر" else "حالت خاکستری برای صرفه‌جویی در جوهر رنگی") to { s ->
                                s.colorMode = if (bw && kind == Source2D.IMAGE) ColorMode.BW else ColorMode.GRAY
                            })
                        }
                    }
                    val n = src.pageCount
                    if (kind == Source2D.PDF) {
                        if (n >= 6 && cur.duplex == DuplexChoice.NONE) changes.add("فایل $n صفحه است ← چاپ دورو (لبهٔ بلند) کاغذ کمتری مصرف می‌کند" to { s -> s.duplex = DuplexChoice.LONG })
                        if (aspect > 1.3f && n >= 4 && cur.layout == SheetLayout.ONE) changes.add("صفحه‌ها افقی (مثل اسلاید) است ← ۴ صفحه در هر برگه" to { s -> s.layout = SheetLayout.UP4; s.cellBorder = true })
                        val p = nearestPaper(nat[0], nat[1])
                        if (p != null && p != cur.paper && cur.paper != PaperSize.CUSTOM) {
                            changes.add("اندازهٔ صفحه‌های PDF ${p.title} است ← کاغذ را هم‌اندازه کن" to { s -> s.paper = p })
                        }
                        if (cur.vectorPassThrough.not() && p != null) changes.add("چاپ برداری برای متن تیزتر" to { s -> s.vectorPassThrough = true })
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
