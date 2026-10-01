package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random

/**
 * مجموعه‌ای از قالب‌های قابل ویرایش؛ هر قالب پس‌زمینه‌ی گرافیکی مستقل دارد.
 * برای استیکر شفاف، از حالت «استیکر شفاف» در ویرایشگر استفاده کنید.
 */
data class ImageTemplate(
    val title: String,
    val topColor: Int,
    val bottomColor: Int,
    val textColor: Int,
    val accentColor: Int,
    val defaultText: String,
    val textSizeSp: Int,
    val textRelY: Float,
    val width: Int,
    val height: Int,
    val frame: Boolean,
    val dots: Boolean,
    val pattern: Int = 0
)

object ImageTemplates {
    private fun t(
        title: String, top: String, bottom: String, text: String, accent: String,
        message: String, size: Int = 44, h: Int = 1080, frame: Boolean = false,
        dots: Boolean = false, pattern: Int = 0
    ) = ImageTemplate(title, Color.parseColor(top), Color.parseColor(bottom),
        Color.parseColor(text), Color.parseColor(accent), message, size, 0.5f,
        1080, h, frame, dots, pattern)

    // ۴۲ قالب متنوع: مناسبت‌ها، شبکه‌های اجتماعی، تایپوگرافی، مینیمال و فانتزی
    val all: List<ImageTemplate> = listOf(
        t("نوروز | سبز و طلایی","#075E45","#16A36A","#FFF1B8","#F4D06F","نوروزتان پیروز",44,1350,true,true,1),
        t("شب یلدا | انار","#4A102A","#A51D43","#FFF0E6","#FF8FA3","شب یلدا مبارک",44,1350,true,true,2),
        t("تولد | جشن رنگی","#6A1B9A","#E91E63","#FFFFFF","#FFD54F","تولدت مبارک",48,1080,false,true,3),
        t("دعوت‌نامه | کلاسیک","#FBF3DD","#EBD9A8","#4A3520","#B8892B","با افتخار دعوتید",36,1350,true,false,0),
        t("انگیزشی | اقیانوس","#0F2027","#2C5364","#FFFFFF","#7FDBFF","هر روز یک قدم\nبه سوی آرزوهایت",40,1080,false,false,1),
        t("تبریک | آتشین","#F9A825","#E65100","#FFFFFF","#FFF3E0","تبریک می‌گویم",48,1080,true,true,3),
        t("عاشقانه | رز","#6D1837","#D84A73","#FFF4F7","#FFC1D5","تو قشنگ‌ترین اتفاقی",42,1080,false,true,2),
        t("عاشقانه | شب ستاره‌ای","#10133D","#413A78","#FFFFFF","#F6D365","کنار تو، همیشه",44,1080,true,true,3),
        t("رفاقت | پرانرژی","#005C97","#363795","#FFFFFF","#F9D423","رفیق یعنی تو!",48,1080,false,true,1),
        t("تسلیت | مشکی مینیمال","#171717","#383838","#FFFFFF","#BDBDBD","در غم شما شریکیم",38,1350,true,false,0),
        t("تشکر | کرم و زیتونی","#F3E9D2","#D6C6A8","#354024","#87986A","از همراهی‌ات ممنونم",40,1080,true,false,2),
        t("تخفیف | فروش ویژه","#D50000","#FF6D00","#FFFFFF","#FFEA00","فروش ویژه\nفرصت محدود",54,1080,false,true,3),
        t("استوری | نئونی","#090909","#25204A","#FFFFFF","#00F5D4","امشب حال خوب!",48,1920,true,true,3),
        t("استوری | غروب","#FF512F","#DD2476","#FFFFFF","#FFE29A","لحظه را زندگی کن",46,1920,false,true,1),
        t("پست اینستاگرام | پاستلی","#FAD0C4","#FFD1FF","#653A5C","#FFFFFF","یک روز فوق‌العاده",42,1080,true,true,2),
        t("نقل‌قول | کاغذی","#F6F0E6","#E6D5B8","#42352A","#9C7955","«زیبایی در سادگی‌ست»",38,1350,true,false,0),
        t("قهوه | کافه","#33221A","#8B5E3C","#FFF4E0","#D9A066","اول قهوه، بعد دنیا",42,1080,true,true,2),
        t("موسیقی | بنفش","#240046","#5A189A","#FFFFFF","#E0AAFF","بگذار موسیقی حرف بزند",38,1080,false,true,3),
        t("گیمینگ | سایبر","#080C1F","#162447","#00F5D4","#FF2E63","GAME ON",54,1080,true,true,3),
        t("تکنولوژی | آبی","#001F3F","#0074D9","#FFFFFF","#7FDBFF","ایده‌ها آینده را می‌سازند",36,1080,false,true,1),
        t("مینیمال | سفید و مشکی","#F7F7F7","#E5E5E5","#191919","#777777","کمتر، اما بهتر",46,1080,true,false,0),
        t("مینیمال | خاکی","#D9C7B2","#F2E8DA","#3D332B","#A98467","زندگی آرام",46,1080,false,false,2),
        t("طبیعت | جنگل","#12372A","#436850","#F3F7EC","#ADBC9F","نفس عمیق بکش",44,1350,true,true,1),
        t("دریا | فیروزه‌ای","#007991","#78FFD6","#063B4C","#FFFFFF","آرام مثل دریا",46,1080,false,true,2),
        t("آسمان | رویا","#2980B9","#6DD5FA","#FFFFFF","#FFF1A8","تا خود آسمان",48,1080,false,true,3),
        t("پاییزی | نارنجی","#7F4F24","#DDA15E","#FFF8E7","#BC6C25","سلام پاییز",48,1080,true,true,2),
        t("زمستان | یخی","#355C7D","#6C9BCF","#FFFFFF","#DFF6FF","روزهای برفی",44,1080,true,true,3),
        t("رمضان | شب فیروزه‌ای","#123C69","#0B8793","#FFF1C1","#F7D774","ماه مهمانی خدا",42,1350,true,true,3),
        t("عید فطر | طلایی","#614385","#516395","#FFF4D6","#FFD700","عید فطر مبارک",46,1080,true,true,2),
        t("روز مادر | گل‌گلی","#FBC2EB","#A6C1EE","#603B59","#FFFFFF","مادر، عشق بی‌پایان",40,1350,false,true,2),
        t("روز پدر | رسمی","#232526","#414345","#FFFFFF","#D4AF37","به افتخار پدر",44,1080,true,false,0),
        t("فارغ‌التحصیلی | موفقیت","#141E30","#355C7D","#FFFFFF","#F9D423","یک شروع تازه!",48,1080,true,true,3),
        t("موفقیت | مدال طلایی","#42275A","#734B6D","#FFF6D5","#FFD166","تو از پسش برمی‌آیی",42,1080,true,true,2),
        t("خبر فوری | قرمز","#8E0000","#D50000","#FFFFFF","#FFCC00","خبر مهم",54,1080,false,true,3),
        t("اعلان | آبی مدرن","#141E30","#243B55","#FFFFFF","#00D2FF","یک خبر خوب دارم",42,1080,true,false,1),
        t("ممنونم | صورتی","#F857A6","#FF5858","#FFFFFF","#FFE0EC","مرسی که هستی",48,1080,false,true,2),
        t("حال خوب | لیمویی","#DCE35B","#45B649","#153B25","#F7FFE0","امروزت عالی!",48,1080,false,true,1),
        t("شوخی | میم بنفش","#41295A","#2F0743","#FFFFFF","#FBD786","من و تصمیم‌های دقیقه نودی",38,1080,true,true,3),
        t("فروشگاه | شیک","#232526","#414345","#FFFFFF","#D4AF37","جدید رسید!",50,1350,true,false,0),
        t("عروسی | سفید و طلایی","#FFFDF5","#E8DCC4","#70552B","#C6A15B","پیوندتان مبارک",42,1350,true,true,2),
        t("کودکانه | آب‌نباتی","#89F7FE","#66A6FF","#FFFFFF","#FF8FAB","دنیای رنگی من",48,1080,false,true,3),
        t("سفر | ماجراجویی","#134E5E","#71B280","#FFFFFF","#F9F871","ماجراجویی شروع شد",40,1080,true,true,1),
        t("شب بخیر | ماه و ستاره","#141E30","#243B55","#FFF4C2","#FFE082","شب بخیر 🌙",48,1080,false,true,3)
    )

    fun render(t: ImageTemplate): Bitmap {
        val bmp = Bitmap.createBitmap(t.width, t.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val w = t.width.toFloat()
        val h = t.height.toFloat()
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w * 0.35f, h, t.topColor, t.bottomColor, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w, h, bg)
        val rnd = Random(t.title.hashCode().toLong())
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.accentColor }
        when (t.pattern) {
            1 -> {
                accent.alpha = 42
                accent.strokeWidth = 3f
                for (i in -h.toInt()..w.toInt() step 100) canvas.drawLine(i.toFloat(), 0f, i + h, h, accent)
            }
            2 -> {
                accent.style = Paint.Style.STROKE
                accent.strokeWidth = 7f
                accent.alpha = 70
                for (i in 0..5) {
                    val r = (i + 1) * minOf(w, h) / 8f
                    canvas.drawCircle(w * 0.5f, h * 0.22f, r, accent)
                    canvas.drawCircle(w * 0.82f, h * 0.82f, r * 0.55f, accent)
                }
            }
            3 -> {
                accent.alpha = 80
                for (i in 0 until 34) {
                    val x = rnd.nextFloat() * w
                    val y = rnd.nextFloat() * h
                    val r = 8f + rnd.nextFloat() * 25f
                    val path = Path().apply {
                        moveTo(x, y - r); lineTo(x + r * .25f, y - r * .25f)
                        lineTo(x + r, y); lineTo(x + r * .25f, y + r * .25f)
                        lineTo(x, y + r); lineTo(x - r * .25f, y + r * .25f)
                        lineTo(x - r, y); lineTo(x - r * .25f, y - r * .25f); close()
                    }
                    canvas.drawPath(path, accent)
                }
            }
        }
        if (t.dots) {
            val dot = Paint(Paint.ANTI_ALIAS_FLAG)
            for (i in 0 until 46) {
                val r = 6f + rnd.nextFloat() * 22f
                dot.color = t.accentColor
                dot.alpha = 28 + rnd.nextInt(60)
                canvas.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, r, dot)
            }
        }
        if (t.frame) {
            val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 8f; color = t.accentColor
            }
            val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2.5f; color = t.accentColor; alpha = 170
            }
            val rect = RectF(36f, 36f, w - 36f, h - 36f)
            canvas.drawRoundRect(rect, 28f, 28f, outer)
            canvas.drawRoundRect(RectF(62f, 62f, w - 62f, h - 62f), 20f, 20f, inner)
        }
        return bmp
    }
}
