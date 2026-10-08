package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * پس‌زمینه‌های آمادهٔ طراحی آزاد.
 *
 * همهٔ طرح‌ها به‌صورت برداری رسم می‌شوند تا بدون فایل تصویری، در هر وضوحی
 * شارپ بمانند و حجم پروژه هم زیاد نشود.
 */
object FreeDesignBackgroundPresets {

    data class Preset(val id: String, val title: String)

    val all: List<Preset> = listOf(
        Preset("aurora", "شفق قطبی"),
        Preset("night", "شب پرستاره"),
        Preset("marble", "سنگ مرمر"),
        Preset("paper", "کاغذ کهنه"),
        Preset("persian_tile", "کاشی ایرانی"),
        Preset("silk", "ابریشم"),
        Preset("geometric", "هندسی مدرن"),
        Preset("ocean", "موج اقیانوس"),
        Preset("galaxy", "کهکشان"),
        Preset("minimal", "مینیمال"),
        Preset("royal_gold", "سلطنتی طلایی"),
        Preset("emerald_luxe", "زمرد لوکس"),
        Preset("sapphire_night", "یاقوت کبود"),
        Preset("rose_gold", "رزگلد"),
        Preset("velvet_plum", "مخمل آلوئی"),
        Preset("ink_marble", "مرمر جوهری"),
        Preset("arabesque", "اسلیمی"),
        Preset("persian_luxe", "ایرانی فاخر"),
        Preset("celestial_blue", "آسمانی"),
        Preset("linen_luxe", "کتان فاخر"),
        Preset("obsidian", "ابسیدین"),
        Preset("sunset_silk", "ابریشم غروب"),
        Preset("turquoise_arch", "فیروزه‌ای"),
        Preset("champagne", "شامپاین"),
        Preset("cosmic_rose", "کیهانی رز"),
        Preset("dark_ornament", "تزئینی تیره")
    )

    fun title(id: String?): String =
        all.firstOrNull { it.id == id }?.title ?: "پس‌زمینه"

    fun draw(canvas: Canvas, w: Int, h: Int, id: String, alpha: Int): Boolean {
        if (w <= 0 || h <= 0) return true
        val a = alpha.coerceIn(0, 255)
        when (id) {
            "aurora" -> aurora(canvas, w, h, a)
            "night" -> night(canvas, w, h, a)
            "marble" -> marble(canvas, w, h, a)
            "paper" -> paper(canvas, w, h, a)
            "persian_tile" -> persianTile(canvas, w, h, a)
            "silk" -> silk(canvas, w, h, a)
            "geometric" -> geometric(canvas, w, h, a)
            "ocean" -> ocean(canvas, w, h, a)
            "galaxy" -> galaxy(canvas, w, h, a)
            "minimal" -> minimal(canvas, w, h, a)
            "royal_gold" -> royalGold(canvas, w, h, a)
            "emerald_luxe" -> emeraldLuxe(canvas, w, h, a)
            "sapphire_night" -> sapphireNight(canvas, w, h, a)
            "rose_gold" -> roseGold(canvas, w, h, a)
            "velvet_plum" -> velvetPlum(canvas, w, h, a)
            "ink_marble" -> inkMarble(canvas, w, h, a)
            "arabesque" -> arabesque(canvas, w, h, a)
            "persian_luxe" -> persianLuxe(canvas, w, h, a)
            "celestial_blue" -> celestialBlue(canvas, w, h, a)
            "linen_luxe" -> linenLuxe(canvas, w, h, a)
            "obsidian" -> obsidian(canvas, w, h, a)
            "sunset_silk" -> sunsetSilk(canvas, w, h, a)
            "turquoise_arch" -> turquoiseArch(canvas, w, h, a)
            "champagne" -> champagne(canvas, w, h, a)
            "cosmic_rose" -> cosmicRose(canvas, w, h, a)
            "dark_ornament" -> darkOrnament(canvas, w, h, a)
            else -> return false
        }
        return true
    }

    private fun fill(canvas: Canvas, color: Int, alpha: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
            this.alpha = alpha
        }
        canvas.drawRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), p)
    }

    private fun gradient(canvas: Canvas, w: Int, h: Int, colors: IntArray, alpha: Int, diagonal: Boolean = true) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = if (diagonal) {
            LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), colors, null, Shader.TileMode.CLAMP)
        } else {
            LinearGradient(0f, 0f, 0f, h.toFloat(), colors, null, Shader.TileMode.CLAMP)
        }
        p.alpha = alpha
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    }

    private fun aurora(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF07152F.toInt(), 0xFF102A56.toInt(), 0xFF071B2E.toInt()), a)
        val bands = arrayOf(
            0xFF00E5B0.toInt() to 0.58f,
            0xFF00C8FF.toInt() to 0.74f,
            0xFFB44CFF.toInt() to 0.88f
        )
        for ((color, xFactor) in bands) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = h * 0.13f
                alpha = (a * 0.18f).toInt()
                this.color = color
            }
            val path = Path()
            path.moveTo(-w * 0.1f, h * xFactor)
            path.cubicTo(w * 0.18f, h * (xFactor - 0.18f), w * 0.34f, h * (xFactor + 0.14f), w * 0.52f, h * (xFactor - 0.04f))
            path.cubicTo(w * 0.72f, h * (xFactor - 0.22f), w * 0.88f, h * (xFactor + 0.14f), w * 1.1f, h * (xFactor - 0.05f))
            c.drawPath(path, p)
        }
    }

    private fun night(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF050814.toInt(), 0xFF111A3A.toInt(), 0xFF26104B.toInt()), a)
        val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val points = intArrayOf(7, 19, 31, 44, 58, 73, 86, 94, 14, 37, 67, 81)
        for (i in points.indices) {
            val x = (points[i] * 37 % 100) / 100f * w
            val y = ((points[i] * 53 + i * 17) % 100) / 100f * h
            val r = (1.0f + (i % 3) * 0.7f) * w / 420f
            star.color = if (i % 3 == 0) 0xFFFFF3B0.toInt() else 0xFFE8F4FF.toInt()
            star.alpha = (a * 0.82f).toInt()
            c.drawCircle(x, y, r, star)
        }
        val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.78f, h * 0.23f, w * 0.11f,
                intArrayOf(0xFFFFF4C2.toInt(), 0xFFFFD76A.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            alpha = a
        }
        c.drawCircle(w * 0.78f, h * 0.23f, w * 0.11f, moon)
    }

    private fun marble(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFFECE9E3.toInt(), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w * 0.008f
            alpha = (a * 0.25f).toInt()
        }
        for (i in 0..7) {
            p.color = if (i % 2 == 0) 0xFF6F7680.toInt() else 0xFFB5AFA6.toInt()
            val path = Path()
            val y0 = h * (i / 8f)
            path.moveTo(-w * 0.05f, y0)
            path.cubicTo(w * 0.25f, y0 + h * 0.10f, w * 0.34f, y0 - h * 0.08f, w * 0.55f, y0 + h * 0.03f)
            path.cubicTo(w * 0.76f, y0 + h * 0.13f, w * 0.85f, y0 - h * 0.06f, w * 1.05f, y0 + h * 0.02f)
            c.drawPath(path, p)
        }
    }

    private fun paper(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFFF1E2C1.toInt(), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF8B6F47.toInt()
            alpha = (a * 0.10f).toInt()
            strokeWidth = 1f
        }
        val step = (w.coerceAtLeast(200) / 24f)
        var x = 0f
        while (x < w) {
            c.drawLine(x, 0f, x + h * 0.16f, h.toFloat(), p)
            x += step
        }
        val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w / 2f, h / 2f, maxOf(w, h) * 0.72f,
                intArrayOf(0x00FFFFFF, 0x00000000, 0x66000000), floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
            alpha = a
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vignette)
    }

    private fun persianTile(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFF0E4B5B.toInt(), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.2f, w / 360f)
            color = 0xFFF3C969.toInt()
            alpha = (a * 0.55f).toInt()
        }
        val size = w.coerceAtMost(h) / 5f
        var y = -size
        while (y < h + size) {
            var x = -size
            while (x < w + size) {
                val cx = x + size / 2f
                val cy = y + size / 2f
                c.drawCircle(cx, cy, size * 0.34f, p)
                val path = Path()
                for (k in 0..7) {
                    val ang = -PI / 2 + k * PI / 4
                    val rr = if (k % 2 == 0) size * 0.46f else size * 0.18f
                    val px = cx + cos(ang) * rr
                    val py = cy + sin(ang) * rr
                    if (k == 0) path.moveTo(px.toFloat(), py.toFloat()) else path.lineTo(px.toFloat(), py.toFloat())
                }
                path.close()
                c.drawPath(path, p)
                x += size
            }
            y += size
        }
    }

    private fun silk(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF32104F.toInt(), 0xFF7B2F70.toInt(), 0xFF24113F.toInt()), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = h * 0.09f
            alpha = (a * 0.12f).toInt()
        }
        for (i in 0..5) {
            p.color = if (i % 2 == 0) 0xFFFFD6FF.toInt() else 0xFF7CEBFF.toInt()
            val path = Path()
            path.moveTo(-w * 0.1f, h * (i / 5f))
            path.cubicTo(w * 0.25f, h * (i / 5f - 0.12f), w * 0.68f, h * (i / 5f + 0.18f), w * 1.1f, h * (i / 5f - 0.06f))
            c.drawPath(path, p)
        }
    }

    private fun geometric(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF101827.toInt(), 0xFF263B61.toInt()), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.2f, w / 300f)
            color = 0xFF70E1F5.toInt()
            alpha = (a * 0.22f).toInt()
        }
        val step = w.coerceAtMost(h) / 5f
        for (i in -2..8) {
            c.drawCircle(w * 0.5f, h * 0.5f, step * i, p)
        }
        for (i in -3..12) {
            val x = i * step
            c.drawLine(x, 0f, x + h.toFloat(), h.toFloat(), p)
            c.drawLine(x, h.toFloat(), x + h.toFloat(), 0f, p)
        }
    }

    private fun ocean(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF003B73.toInt(), 0xFF0074A8.toInt(), 0xFF00A6A6.toInt()), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = h * 0.035f
            alpha = (a * 0.20f).toInt()
            color = Color.WHITE
        }
        for (i in 0..5) {
            val path = Path()
            val y = h * (0.12f + i * 0.18f)
            path.moveTo(-w * 0.1f, y)
            path.cubicTo(w * 0.18f, y - h * 0.08f, w * 0.34f, y + h * 0.08f, w * 0.52f, y)
            path.cubicTo(w * 0.72f, y - h * 0.08f, w * 0.86f, y + h * 0.08f, w * 1.1f, y)
            c.drawPath(path, p)
        }
    }

    private fun galaxy(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFF08061A.toInt(), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0..18) {
            val x = ((i * 71 + 13) % 101) / 100f * w
            val y = ((i * 37 + 23) % 101) / 100f * h
            val r = (2f + (i % 4)) * w / 450f
            p.color = when (i % 3) {
                0 -> 0xFFB388FF.toInt()
                1 -> 0xFF80D8FF.toInt()
                else -> 0xFFFF80AB.toInt()
            }
            p.alpha = (a * 0.75f).toInt()
            c.drawCircle(x, y, r, p)
        }
        val nebula = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.52f, h * 0.48f, w * 0.42f,
                intArrayOf(0x665E35B1, 0x2239A9DB, 0x00000000), null, Shader.TileMode.CLAMP)
            alpha = a
        }
        c.drawCircle(w * 0.52f, h * 0.48f, w * 0.42f, nebula)
    }

    private fun minimal(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFFF6F4EF.toInt(), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1f, w / 420f)
            color = 0xFF5B5B66.toInt()
            alpha = (a * 0.18f).toInt()
        }
        val r = w.coerceAtMost(h) * 0.28f
        c.drawCircle(w * 0.78f, h * 0.25f, r, p)
        c.drawCircle(w * 0.78f, h * 0.25f, r * 0.72f, p)
        c.drawLine(w * 0.08f, h * 0.78f, w * 0.92f, h * 0.78f, p)
    }

    private fun softPattern(c: Canvas, w: Int, h: Int, a: Int, base: Int, line: Int) {
        fill(c, base, a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.2f, w / 420f)
            color = line
            alpha = (a * 0.16f).toInt()
        }
        val step = w.coerceAtMost(h) / 7f
        for (i in -2..12) {
            val x = i * step
            c.drawCircle(w * 0.5f, h * 0.5f, (i + 3) * step * 0.72f, p)
            c.drawLine(x, 0f, x + h * 0.52f, h.toFloat(), p)
            c.drawLine(x, h.toFloat(), x + h * 0.52f, 0f, p)
        }
    }

    private fun royalGold(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF1A1208.toInt(), 0xFF5A3B0A.toInt(), 0xFF120B05.toInt()), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = maxOf(1f, w / 500f); color = 0xFFFFD76A.toInt(); alpha = (a * 0.30f).toInt() }
        for (r in 1..7) c.drawCircle(w * .5f, h * .5f, r * w.coerceAtMost(h) / 11f, p)
        c.drawCircle(w*.5f, h*.5f, w.coerceAtMost(h)*.16f, p)
    }

    private fun emeraldLuxe(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF03291F.toInt(), 0xFF0B6B50.toInt(), 0xFF011A15.toInt()), a)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9FF7D0.toInt(); alpha = (a*.16f).toInt(); style = Paint.Style.STROKE; strokeWidth = maxOf(1f,w/420f) }
        val step=w.coerceAtMost(h)/6f
        for(i in -8..12){ val x=i*step; c.drawOval(RectF(x, h*.15f, x+step*2.5f, h*.85f), p) }
    }

    private fun sapphireNight(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF030A24.toInt(),0xFF123B86.toInt(),0xFF050718.toInt()),a)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=0xFFD9E9FF.toInt()}
        for(i in 0..34){ val x=((i*83+17)%101)/100f*w; val y=((i*47+11)%101)/100f*h; p.alpha=(a*(0.2f+(i%4)*.14f)).toInt().coerceIn(0,255); c.drawCircle(x,y,(1.2f+(i%3))*w/520f,p) }
    }

    private fun roseGold(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF24131B.toInt(),0xFFB76E79.toInt(),0xFFFFD5C8.toInt()),a)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=maxOf(1f,w/500f);color=0xFFFFF0E7.toInt();alpha=(a*.24f).toInt()}
        for(i in 0..8){ val r=(i+1)*w.coerceAtMost(h)/13f; c.drawCircle(w*.78f,h*.18f,r,p) }
    }

    private fun velvetPlum(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF160B20.toInt(),0xFF4A185F.toInt(),0xFF0B0612.toInt()),a)
        val glow=Paint(Paint.ANTI_ALIAS_FLAG).apply{shader=RadialGradient(w*.35f,h*.45f,w*.55f,intArrayOf(0x887D3C98.toInt(),0x00200030),null,Shader.TileMode.CLAMP);alpha=a}
        c.drawCircle(w*.35f,h*.45f,w*.55f,glow)
    }

    private fun inkMarble(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF0C1018.toInt(),0xFF252D3B.toInt(),0xFF090B10.toInt()),a)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=maxOf(1f,w/330f);color=0xFFBFD0E4.toInt();alpha=(a*.22f).toInt()}
        for(i in 0..8){ val path=Path(); val y=h*(i/8f); path.moveTo(-w*.1f,y); path.cubicTo(w*.22f,y-h*.18f,w*.42f,y+h*.14f,w*.62f,y-h*.05f); path.cubicTo(w*.8f,y-h*.14f,w*.95f,y+h*.08f,w*1.1f,y-h*.04f); c.drawPath(path,p) }
    }

    private fun arabesque(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF071A1B.toInt(),0xFF0B3B38.toInt(),0xFF041111.toInt()),a)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=maxOf(1f,w/520f);color=0xFF55D7B4.toInt();alpha=(a*.28f).toInt()}
        val step=w.coerceAtMost(h)/5f
        for(x in -2..10) for(y in -1..8){ val cx=x*step; val cy=y*step; c.drawOval(RectF(cx-step*.55f,cy-step*.2f,cx+step*.55f,cy+step*.2f),p); c.drawOval(RectF(cx-step*.2f,cy-step*.55f,cx+step*.2f,cy+step*.55f),p) }
    }

    private fun persianLuxe(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF201006.toInt(),0xFF7A2418.toInt(),0xFF120807.toInt()),a)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=maxOf(1f,w/500f);color=0xFFFFD166.toInt();alpha=(a*.30f).toInt()}
        val step=w.coerceAtMost(h)/5f
        for(i in 0..7){ val x=i*step; c.drawCircle(x,h*.2f,step*.32f,p); c.drawCircle(w-x,h*.8f,step*.32f,p) }
        c.drawRect(w*.08f,h*.08f,w*.92f,h*.92f,p)
    }

    private fun celestialBlue(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF041A2D.toInt(),0xFF11698E.toInt(),0xFF03101F.toInt()),a)
        val glow=Paint(Paint.ANTI_ALIAS_FLAG).apply{shader=RadialGradient(w*.72f,h*.26f,w*.42f,intArrayOf(0xAA7DE3FF.toInt(),0x00101C2A),null,Shader.TileMode.CLAMP);alpha=a}
        c.drawCircle(w*.72f,h*.26f,w*.42f,glow)
    }

    private fun linenLuxe(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c,0xFFE9E0D2.toInt(),a)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=0xFF8B7A66.toInt();alpha=(a*.09f).toInt();strokeWidth=1f}
        val step=maxOf(3,w/110)
        for(x in 0 until w step step) c.drawLine(x.toFloat(),0f,(x+h*.08f).toFloat(),h.toFloat(),p)
        for(y in 0 until h step step) c.drawLine(0f,y.toFloat(),w.toFloat(),(y+w*.04f).toFloat(),p)
    }

    private fun obsidian(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF050505.toInt(),0xFF232323.toInt(),0xFF070707.toInt()),a)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=maxOf(1f,w/430f);color=0xFFE0E0E0.toInt();alpha=(a*.10f).toInt()}
        for(i in 0..12){ val x=i*w/12f; c.drawLine(x,0f,x+h*.25f,h.toFloat(),p) }
    }

    private fun sunsetSilk(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF2B1027.toInt(),0xFFD66B55.toInt(),0xFFFFC27A.toInt()),a)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=h*.025f;color=0xFFFFF1D0.toInt();alpha=(a*.12f).toInt()}
        for(i in 0..5){ val y=h*(.12f+i*.16f); val path=Path(); path.moveTo(-w*.1f,y); path.cubicTo(w*.25f,y-h*.08f,w*.65f,y+h*.08f,w*1.1f,y-h*.03f); c.drawPath(path,p) }
    }

    private fun turquoiseArch(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF052B30.toInt(),0xFF0E7F80.toInt(),0xFF032024.toInt()),a)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=maxOf(1f,w/420f);color=0xFF72F1E1.toInt();alpha=(a*.25f).toInt()}
        for(i in 0..6){ val inset=i*w/18f; c.drawArc(RectF(inset,h*.12f+inset*.15f,w-inset,h*.88f-inset*.15f),180f,180f,false,p) }
    }

    private fun champagne(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF3A2A16.toInt(),0xFFC49A55.toInt(),0xFF4C351B.toInt()),a)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=0xFFFFE8A3.toInt()}
        for(i in 0..26){ val x=((i*41+7)%100)/100f*w; val y=((i*67+13)%100)/100f*h; p.alpha=(a*(.12f+(i%5)*.06f)).toInt(); c.drawCircle(x,y,(1.5f+i%3)*w/520f,p) }
    }

    private fun cosmicRose(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c,w,h,intArrayOf(0xFF09051B.toInt(),0xFF4A174F.toInt(),0xFF12051D.toInt()),a)
        val glow=Paint(Paint.ANTI_ALIAS_FLAG).apply{shader=RadialGradient(w*.48f,h*.52f,w*.46f,intArrayOf(0x99E36BAA.toInt(),0x333C2A80,0x00000000),null,Shader.TileMode.CLAMP);alpha=a}
        c.drawCircle(w*.48f,h*.52f,w*.46f,glow)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=0xFFFFC5E5.toInt()}
        for(i in 0..24){val x=((i*61+19)%100)/100f*w; val y=((i*29+31)%100)/100f*h; p.alpha=(a*.4f).toInt();c.drawCircle(x,y,(1f+i%3)*w/600f,p)}
    }

    private fun darkOrnament(c: Canvas, w: Int, h: Int, a: Int) {
        softPattern(c,w,h,a,0xFF101217.toInt(),0xFFE5C07B.toInt())
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=maxOf(1f,w/460f);color=0xFFE5C07B.toInt();alpha=(a*.26f).toInt()}
        c.drawOval(RectF(w*.16f,h*.18f,w*.84f,h*.82f),p)
        c.drawOval(RectF(w*.28f,h*.28f,w*.72f,h*.72f),p)
    }

}
