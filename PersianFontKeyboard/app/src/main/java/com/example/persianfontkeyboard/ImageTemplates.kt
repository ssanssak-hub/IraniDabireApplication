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
        t(AppLang.t("نوروز | سبز و طلایی", "Nowruz | Green and gold"),"#075E45","#16A36A","#FFF1B8","#F4D06F",AppLang.t("نوروزتان پیروز", "Happy Nowruz"),44,1350,true,true,1),
        t(AppLang.t("شب یلدا | انار", "Yalda Night | Pomegranate"),"#4A102A","#A51D43","#FFF0E6","#FF8FA3",AppLang.t("شب یلدا مبارک", "Happy Yalda Night"),44,1350,true,true,2),
        t(AppLang.t("تولد | جشن رنگی", "Birthday | Colorful party"),"#6A1B9A","#E91E63","#FFFFFF","#FFD54F",AppLang.t("تولدت مبارک", "Happy birthday"),48,1080,false,true,3),
        t(AppLang.t("دعوت‌نامه | کلاسیک", "Invitation | Classic"),"#FBF3DD","#EBD9A8","#4A3520","#B8892B",AppLang.t("با افتخار دعوتید", "You're cordially invited"),36,1350,true,false,0),
        t(AppLang.t("انگیزشی | اقیانوس", "Motivational | Ocean"),"#0F2027","#2C5364","#FFFFFF","#7FDBFF",AppLang.t("هر روز یک قدم\nبه سوی آرزوهایت", "Every day one step\ntoward your dreams"),40,1080,false,false,1),
        t(AppLang.t("تبریک | آتشین", "Congratulations | Fiery"),"#F9A825","#E65100","#FFFFFF","#FFF3E0",AppLang.t("تبریک می‌گویم", "Congratulations"),48,1080,true,true,3),
        t(AppLang.t("عاشقانه | رز", "Romantic | Rose"),"#6D1837","#D84A73","#FFF4F7","#FFC1D5",AppLang.t("تو قشنگ‌ترین اتفاقی", "You're the loveliest thing"),42,1080,false,true,2),
        t(AppLang.t("عاشقانه | شب ستاره‌ای", "Romantic | Starry night"),"#10133D","#413A78","#FFFFFF","#F6D365",AppLang.t("کنار تو، همیشه", "Beside you, always"),44,1080,true,true,3),
        t(AppLang.t("رفاقت | پرانرژی", "Friendship | Energetic"),"#005C97","#363795","#FFFFFF","#F9D423",AppLang.t("رفیق یعنی تو!", "A friend means you!"),48,1080,false,true,1),
        t(AppLang.t("تسلیت | مشکی مینیمال", "Condolences | Minimal black"),"#171717","#383838","#FFFFFF","#BDBDBD",AppLang.t("در غم شما شریکیم", "We share in your grief"),38,1350,true,false,0),
        t(AppLang.t("تشکر | کرم و زیتونی", "Thanks | Cream and olive"),"#F3E9D2","#D6C6A8","#354024","#87986A",AppLang.t("از همراهی‌ات ممنونم", "Thank you for being with me"),40,1080,true,false,2),
        t(AppLang.t("تخفیف | فروش ویژه", "Discount | Special sale"),"#D50000","#FF6D00","#FFFFFF","#FFEA00",AppLang.t("فروش ویژه\nفرصت محدود", "Special sale\nLimited time"),54,1080,false,true,3),
        t(AppLang.t("استوری | نئونی", "Story | Neon"),"#090909","#25204A","#FFFFFF","#00F5D4",AppLang.t("امشب حال خوب!", "Good vibes tonight!"),48,1920,true,true,3),
        t(AppLang.t("استوری | غروب", "Story | Sunset"),"#FF512F","#DD2476","#FFFFFF","#FFE29A",AppLang.t("لحظه را زندگی کن", "Live the moment"),46,1920,false,true,1),
        t(AppLang.t("پست اینستاگرام | پاستلی", "Instagram post | Pastel"),"#FAD0C4","#FFD1FF","#653A5C","#FFFFFF",AppLang.t("یک روز فوق‌العاده", "A wonderful day"),42,1080,true,true,2),
        t(AppLang.t("نقل‌قول | کاغذی", "Quote | Paper"),"#F6F0E6","#E6D5B8","#42352A","#9C7955",AppLang.t("«زیبایی در سادگی‌ست»", "“Beauty lies in simplicity”"),38,1350,true,false,0),
        t(AppLang.t("قهوه | کافه", "Coffee | Café"),"#33221A","#8B5E3C","#FFF4E0","#D9A066",AppLang.t("اول قهوه، بعد دنیا", "Coffee first, then the world"),42,1080,true,true,2),
        t(AppLang.t("موسیقی | بنفش", "Music | Purple"),"#240046","#5A189A","#FFFFFF","#E0AAFF",AppLang.t("بگذار موسیقی حرف بزند", "Let the music speak"),38,1080,false,true,3),
        t(AppLang.t("گیمینگ | سایبر", "Gaming | Cyber"),"#080C1F","#162447","#00F5D4","#FF2E63","GAME ON",54,1080,true,true,3),
        t(AppLang.t("تکنولوژی | آبی", "Technology | Blue"),"#001F3F","#0074D9","#FFFFFF","#7FDBFF",AppLang.t("ایده‌ها آینده را می‌سازند", "Ideas build the future"),36,1080,false,true,1),
        t(AppLang.t("مینیمال | سفید و مشکی", "Minimal | White and black"),"#F7F7F7","#E5E5E5","#191919","#777777",AppLang.t("کمتر، اما بهتر", "Less, but better"),46,1080,true,false,0),
        t(AppLang.t("مینیمال | خاکی", "Minimal | Earthy"),"#D9C7B2","#F2E8DA","#3D332B","#A98467",AppLang.t("زندگی آرام", "A calm life"),46,1080,false,false,2),
        t(AppLang.t("طبیعت | جنگل", "Nature | Forest"),"#12372A","#436850","#F3F7EC","#ADBC9F",AppLang.t("نفس عمیق بکش", "Take a deep breath"),44,1350,true,true,1),
        t(AppLang.t("دریا | فیروزه‌ای", "Sea | Turquoise"),"#007991","#78FFD6","#063B4C","#FFFFFF",AppLang.t("آرام مثل دریا", "Calm as the sea"),46,1080,false,true,2),
        t(AppLang.t("آسمان | رویا", "Sky | Dream"),"#2980B9","#6DD5FA","#FFFFFF","#FFF1A8",AppLang.t("تا خود آسمان", "Up to the sky"),48,1080,false,true,3),
        t(AppLang.t("پاییزی | نارنجی", "Autumn | Orange"),"#7F4F24","#DDA15E","#FFF8E7","#BC6C25",AppLang.t("سلام پاییز", "Hello autumn"),48,1080,true,true,2),
        t(AppLang.t("زمستان | یخی", "Winter | Icy"),"#355C7D","#6C9BCF","#FFFFFF","#DFF6FF",AppLang.t("روزهای برفی", "Snowy days"),44,1080,true,true,3),
        t(AppLang.t("رمضان | شب فیروزه‌ای", "Ramadan | Turquoise night"),"#123C69","#0B8793","#FFF1C1","#F7D774",AppLang.t("ماه مهمانی خدا", "The month of divine hospitality"),42,1350,true,true,3),
        t(AppLang.t("عید فطر | طلایی", "Eid al-Fitr | Golden"),"#614385","#516395","#FFF4D6","#FFD700",AppLang.t("عید فطر مبارک", "Happy Eid al-Fitr"),46,1080,true,true,2),
        t(AppLang.t("روز مادر | گل‌گلی", "Mother's Day | Floral"),"#FBC2EB","#A6C1EE","#603B59","#FFFFFF",AppLang.t("مادر، عشق بی‌پایان", "Mother, endless love"),40,1350,false,true,2),
        t(AppLang.t("روز پدر | رسمی", "Father's Day | Formal"),"#232526","#414345","#FFFFFF","#D4AF37",AppLang.t("به افتخار پدر", "In honor of Father"),44,1080,true,false,0),
        t(AppLang.t("فارغ‌التحصیلی | موفقیت", "Graduation | Success"),"#141E30","#355C7D","#FFFFFF","#F9D423",AppLang.t("یک شروع تازه!", "A fresh start!"),48,1080,true,true,3),
        t(AppLang.t("موفقیت | مدال طلایی", "Success | Gold medal"),"#42275A","#734B6D","#FFF6D5","#FFD166",AppLang.t("تو از پسش برمی‌آیی", "You can do it"),42,1080,true,true,2),
        t(AppLang.t("خبر فوری | قرمز", "Breaking news | Red"),"#8E0000","#D50000","#FFFFFF","#FFCC00",AppLang.t("خبر مهم", "Important news"),54,1080,false,true,3),
        t(AppLang.t("اعلان | آبی مدرن", "Announcement | Modern blue"),"#141E30","#243B55","#FFFFFF","#00D2FF",AppLang.t("یک خبر خوب دارم", "I have good news"),42,1080,true,false,1),
        t(AppLang.t("ممنونم | صورتی", "Thanks | Pink"),"#F857A6","#FF5858","#FFFFFF","#FFE0EC",AppLang.t("مرسی که هستی", "Thanks for being here"),48,1080,false,true,2),
        t(AppLang.t("حال خوب | لیمویی", "Good vibes | Lemon"),"#DCE35B","#45B649","#153B25","#F7FFE0",AppLang.t("امروزت عالی!", "Have a great day!"),48,1080,false,true,1),
        t(AppLang.t("شوخی | میم بنفش", "Humor | Purple meme"),"#41295A","#2F0743","#FFFFFF","#FBD786",AppLang.t("من و تصمیم‌های دقیقه نودی", "Me and my last-minute decisions"),38,1080,true,true,3),
        t(AppLang.t("فروشگاه | شیک", "Shop | Chic"),"#232526","#414345","#FFFFFF","#D4AF37",AppLang.t("جدید رسید!", "New arrival!"),50,1350,true,false,0),
        t(AppLang.t("عروسی | سفید و طلایی", "Wedding | White and gold"),"#FFFDF5","#E8DCC4","#70552B","#C6A15B",AppLang.t("پیوندتان مبارک", "Congratulations on your union"),42,1350,true,true,2),
        t(AppLang.t("کودکانه | آب‌نباتی", "Kids | Candy"),"#89F7FE","#66A6FF","#FFFFFF","#FF8FAB",AppLang.t("دنیای رنگی من", "My colorful world"),48,1080,false,true,3),
        t(AppLang.t("سفر | ماجراجویی", "Travel | Adventure"),"#134E5E","#71B280","#FFFFFF","#F9F871",AppLang.t("ماجراجویی شروع شد", "The adventure has begun"),40,1080,true,true,1),
        t(AppLang.t("شب بخیر | ماه و ستاره", "Good night | Moon and stars"),"#141E30","#243B55","#FFF4C2","#FFE082",AppLang.t("شب بخیر 🌙", "Good night 🌙"),48,1080,false,true,3)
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
