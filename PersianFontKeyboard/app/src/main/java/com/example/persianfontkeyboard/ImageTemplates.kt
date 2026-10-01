package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import java.util.Random

/**
 * قالب‌های آماده برای «نوشتن روی عکس»: یک پس‌زمینه‌ی ساخته‌شده با کد
 * (گرادیان + قاب + نقش‌های ساده) همراه با متن، رنگ و جای پیشنهادی.
 * بعد از انتخاب قالب، کاربر می‌تواند متن را عوض کند، با انگشت جابه‌جا کند و اندازه و رنگ را تغییر دهد.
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
    val dots: Boolean
)

object ImageTemplates {

    val all: List<ImageTemplate> = listOf(
        ImageTemplate(
            "نوروز", Color.parseColor("#0B6E4F"), Color.parseColor("#08A045"),
            Color.parseColor("#FFE9A8"), Color.parseColor("#E7C873"),
            "نوروزتان پیروز", 44, 0.5f, 1080, 1350, frame = true, dots = true
        ),
        ImageTemplate(
            "شب یلدا", Color.parseColor("#4A0E2E"), Color.parseColor("#9B1B3D"),
            Color.parseColor("#FFE5E5"), Color.parseColor("#FF8FA3"),
            "شب یلدا مبارک", 44, 0.5f, 1080, 1350, frame = true, dots = true
        ),
        ImageTemplate(
            "تولد", Color.parseColor("#6A1B9A"), Color.parseColor("#E91E63"),
            Color.WHITE, Color.parseColor("#FFD54F"),
            "تولدت مبارک", 46, 0.5f, 1080, 1080, frame = false, dots = true
        ),
        ImageTemplate(
            "دعوت‌نامه", Color.parseColor("#FBF3DD"), Color.parseColor("#EBD9A8"),
            Color.parseColor("#4A3520"), Color.parseColor("#B8892B"),
            "شما را با افتخار\nبه مهمانی دعوت می‌کنم", 34, 0.5f, 1080, 1350, frame = true, dots = false
        ),
        ImageTemplate(
            "جمله‌ی انگیزشی", Color.parseColor("#0F2027"), Color.parseColor("#2C5364"),
            Color.WHITE, Color.parseColor("#7FDBFF"),
            "هر روز یک قدم\nبه سوی آرزوهایت", 38, 0.5f, 1080, 1080, frame = false, dots = false
        ),
        ImageTemplate(
            "تبریک", Color.parseColor("#F9A825"), Color.parseColor("#E65100"),
            Color.WHITE, Color.parseColor("#FFF3E0"),
            "تبریک می‌گویم", 46, 0.5f, 1080, 1080, frame = true, dots = true
        )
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

        if (t.dots) {
            // نقطه‌های نیمه‌شفاف؛ با seed ثابت تا هر بار یک شکل ساخته شود
            val rnd = Random(t.title.hashCode().toLong())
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
                style = Paint.Style.STROKE
                strokeWidth = 8f
                color = t.accentColor
            }
            val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = t.accentColor
                alpha = 170
            }
            canvas.drawRect(36f, 36f, w - 36f, h - 36f, outer)
            canvas.drawRect(62f, 62f, w - 62f, h - 62f, inner)

            val corner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.accentColor }
            for ((cx, cy) in listOf(62f to 62f, (w - 62f) to 62f, 62f to (h - 62f), (w - 62f) to (h - 62f))) {
                canvas.drawCircle(cx, cy, 11f, corner)
            }
        }
        return bmp
    }
}
