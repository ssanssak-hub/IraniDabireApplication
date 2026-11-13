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
        Preset("aurora", AppLang.t("شفق قطبی", "Aurora")),
        Preset("night", AppLang.t("شب پرستاره", "Starry night")),
        Preset("marble", AppLang.t("سنگ مرمر", "Marble")),
        Preset("paper", AppLang.t("کاغذ کهنه", "Old paper")),
        Preset("persian_tile", AppLang.t("کاشی ایرانی", "Iranian tile")),
        Preset("silk", AppLang.t("ابریشم", "Silk")),
        Preset("geometric", AppLang.t("هندسی مدرن", "Modern geometric")),
        Preset("ocean", AppLang.t("موج اقیانوس", "Ocean wave")),
        Preset("galaxy", AppLang.t("کهکشان", "Galaxy")),
        Preset("minimal", AppLang.t("مینیمال", "Minimal")),
        Preset("royal_gold", AppLang.t("سلطنتی طلایی", "Royal gold")),
        Preset("emerald_luxe", AppLang.t("زمرد لوکس", "Luxe emerald")),
        Preset("sapphire_night", AppLang.t("یاقوت کبود", "Sapphire")),
        Preset("rose_gold", AppLang.t("رزگلد", "Rose gold")),
        Preset("velvet_plum", AppLang.t("مخمل آلوئی", "Aloe velvet")),
        Preset("ink_marble", AppLang.t("مرمر جوهری", "Pearl marble")),
        Preset("arabesque", AppLang.t("اسلیمی", "Eslimi (arabesque)")),
        Preset("persian_luxe", AppLang.t("ایرانی فاخر", "Grand Iranian")),
        Preset("celestial_blue", AppLang.t("آسمانی", "Sky")),
        Preset("linen_luxe", AppLang.t("کتان فاخر", "Luxe linen")),
        Preset("obsidian", AppLang.t("ابسیدین", "Obsidian")),
        Preset("sunset_silk", AppLang.t("ابریشم غروب", "Sunset silk")),
        Preset("turquoise_arch", AppLang.t("فیروزه‌ای", "Turquoise")),
        Preset("champagne", AppLang.t("شامپاین", "Champagne")),
        Preset("cosmic_rose", AppLang.t("کیهانی رز", "Rose cosmic")),
        Preset("dark_ornament", AppLang.t("تزئینی تیره", "Dark ornamental")),
        Preset("dawn", AppLang.t("سپیده‌دم", "Dawn")),
        Preset("lapis_gold", AppLang.t("لاجورد و زر", "Lapis and gold")),
        Preset("girih", AppLang.t("گره‌چینی", "Girih knot")),
        Preset("forest_mist", AppLang.t("جنگل مه‌آلود", "Misty forest")),
        Preset("dunes", AppLang.t("تپه‌های شن", "Sand dunes")),
        Preset("moon_lake", AppLang.t("دریاچهٔ مهتاب", "Moonlit lake")),
        Preset("blossom", AppLang.t("شکوفه", "Blossom")),
        Preset("graph_paper", AppLang.t("کاغذ شطرنجی", "Graph paper")),
        Preset("ruled_notebook", AppLang.t("دفترچه خط‌دار", "Lined notebook")),
        Preset("polka_pastel", AppLang.t("خال‌خالی پاستلی", "Pastel polka dots")),
        Preset("sunburst", AppLang.t("پرتو خورشید", "Sunbeam")),
        Preset("persian_rug", AppLang.t("قالی ایرانی", "Persian carpet")),
        Preset("amethyst_mist", AppLang.t("مه آمیتیست", "Amethyst mist")),
        Preset("copper_patina", AppLang.t("پاتین مسی", "Copper patina")),
        Preset("jade_garden", AppLang.t("باغ یشمی", "Jade garden")),
        Preset("midnight_ember", AppLang.t("اخگر نیمه‌شب", "Midnight ember")),
        Preset("pearl_wave", AppLang.t("موج مروارید", "Pearl wave")),
        Preset("terracotta", AppLang.t("سفالینه", "Terracotta")),
        Preset("nebula_gold", AppLang.t("سحابی طلایی", "Golden nebula")),
        Preset("rose_constellation", AppLang.t("صورت فلکی رز", "Rose constellation")),
        Preset("turquoise_sunrise", AppLang.t("طلوع فیروزه‌ای", "Turquoise sunrise"))
    ) + FreeDesignBackgroundPresetsMore.presets + FreeDesignBackgroundPresetsExtra.presets +
        FreeDesignBackgroundPresetsArt.presets

    fun title(id: String?): String =
        all.firstOrNull { it.id == id }?.title ?: AppLang.t("پس‌زمینه", "Background")

    fun draw(canvas: Canvas, w: Int, h: Int, id: String, alpha: Int): Boolean {
        if (w <= 0 || h <= 0) return true
        val a = alpha.coerceIn(0, 255)
        when (id) {
            "aurora", "turquoise_sunrise" -> aurora(canvas, w, h, a)
            "night", "rose_constellation" -> night(canvas, w, h, a)
            "marble" -> marble(canvas, w, h, a)
            "paper" -> paper(canvas, w, h, a)
            "persian_tile" -> persianTile(canvas, w, h, a)
            "silk" -> silk(canvas, w, h, a)
            "geometric" -> geometric(canvas, w, h, a)
            "ocean" -> ocean(canvas, w, h, a)
            "galaxy", "nebula_gold" -> galaxy(canvas, w, h, a)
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
            "dawn" -> dawn(canvas, w, h, a)
            "lapis_gold" -> lapisGold(canvas, w, h, a)
            "girih" -> girih(canvas, w, h, a)
            "forest_mist" -> forestMist(canvas, w, h, a)
            "dunes" -> dunes(canvas, w, h, a)
            "moon_lake" -> moonLake(canvas, w, h, a)
            "blossom" -> blossom(canvas, w, h, a)
            "graph_paper" -> graphPaper(canvas, w, h, a)
            "ruled_notebook" -> ruledNotebook(canvas, w, h, a)
            "polka_pastel" -> polkaPastel(canvas, w, h, a)
            "sunburst" -> sunburst(canvas, w, h, a)
            "persian_rug" -> persianRug(canvas, w, h, a)
            "amethyst_mist" -> amethystMist(canvas, w, h, a)
            "copper_patina" -> copperPatina(canvas, w, h, a)
            "jade_garden" -> jadeGarden(canvas, w, h, a)
            "midnight_ember" -> midnightEmber(canvas, w, h, a)
            "pearl_wave" -> pearlWave(canvas, w, h, a)
            "terracotta" -> terracotta(canvas, w, h, a)
            else -> return FreeDesignBackgroundPresetsMore.draw(canvas, w, h, id, a) ||
                FreeDesignBackgroundPresetsExtra.draw(canvas, w, h, id, a) ||
                FreeDesignBackgroundPresetsArt.draw(canvas, w, h, id, a)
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


    // ---------- طرح‌های تازه ----------

    private fun strokeP(color: Int, width: Float, alpha: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        this.color = color
        this.alpha = alpha.coerceIn(0, 255)
    }

    private fun fillP(color: Int, alpha: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
        this.alpha = alpha.coerceIn(0, 255)
    }

    private fun dawn(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF2B2F6B.toInt(), 0xFFB5528F.toInt(), 0xFFFF9A6B.toInt(), 0xFFFFE0A3.toInt()), a, diagonal = false)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.5f, h * 0.78f, w * 0.55f,
                intArrayOf(0xCCFFF3C4.toInt(), 0x33FFC27A, 0x00FFC27A), null, Shader.TileMode.CLAMP)
            alpha = a
        }
        c.drawCircle(w * 0.5f, h * 0.78f, w * 0.55f, glow)
        c.drawCircle(w * 0.5f, h * 0.78f, w * 0.1f, fillP(0xFFFFF8E1.toInt(), (a * 0.9f).toInt()))
        for (i in 0..2) {
            val path = Path()
            val y = h * (0.82f + i * 0.06f)
            path.moveTo(0f, h.toFloat())
            path.lineTo(0f, y)
            path.cubicTo(w * 0.25f, y - h * 0.07f, w * 0.55f, y + h * 0.05f, w.toFloat(), y - h * 0.03f)
            path.lineTo(w.toFloat(), h.toFloat())
            path.close()
            c.drawPath(path, fillP(if (i == 0) 0xFF3A2A5E.toInt() else if (i == 1) 0xFF2A1E48.toInt() else 0xFF1B1333.toInt(), a))
        }
    }

    private fun lapisGold(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF0B1F5C.toInt(), 0xFF173A94.toInt(), 0xFF091A4E.toInt()), a)
        val p = strokeP(0xFFE8C766.toInt(), maxOf(1f, w / 420f), (a * 0.42f).toInt())
        val step = w.coerceAtMost(h) / 6f
        var x = -h.toFloat()
        while (x < w + h) {
            c.drawLine(x, 0f, x + h, h.toFloat(), p)
            c.drawLine(x + h, 0f, x, h.toFloat(), p)
            x += step
        }
        val dot = fillP(0xFFFFE9A8.toInt(), (a * 0.5f).toInt())
        var y = 0f
        while (y < h + step) {
            var xx = 0f
            while (xx < w + step) {
                c.drawCircle(xx, y, maxOf(1.5f, w / 300f), dot)
                xx += step
            }
            y += step
        }
    }

    private fun girih(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFF10282E.toInt(), a)
        val line = strokeP(0xFFD9B45B.toInt(), maxOf(1.2f, w / 380f), (a * 0.7f).toInt())
        val fine = strokeP(0xFF59C3B4.toInt(), maxOf(1f, w / 520f), (a * 0.5f).toInt())
        val size = w.coerceAtMost(h) / 4.5f
        var y = 0f
        var row = 0
        while (y < h + size) {
            var x = if (row % 2 == 0) 0f else size / 2f
            while (x < w + size) {
                // ستارهٔ هشت‌پر از دو مربعِ چرخیده
                for (k in 0..1) {
                    val path = Path()
                    for (i in 0..3) {
                        val ang = PI / 4 * k + i * PI / 2 + PI / 4
                        val px = x + cos(ang) * size * 0.42f
                        val py = y + sin(ang) * size * 0.42f
                        if (i == 0) path.moveTo(px.toFloat(), py.toFloat()) else path.lineTo(px.toFloat(), py.toFloat())
                    }
                    path.close()
                    c.drawPath(path, line)
                }
                c.drawCircle(x, y, size * 0.2f, fine)
                x += size
            }
            y += size / 2f
            row++
        }
    }

    private fun forestMist(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFFCFE8D5.toInt(), 0xFF8FC1A3.toInt(), 0xFF2F6B4F.toInt()), a, diagonal = false)
        val colors = intArrayOf(0xFF7DB596.toInt(), 0xFF4C9172.toInt(), 0xFF2E6F54.toInt(), 0xFF164C3A.toInt())
        for (i in colors.indices) {
            val base = h * (0.42f + i * 0.15f)
            val path = Path()
            path.moveTo(0f, h.toFloat())
            path.lineTo(0f, base)
            var x = 0f
            val seg = w / 5f
            var k = 0
            while (x < w) {
                val peak = base - h * (0.08f + ((k + i) % 3) * 0.04f)
                path.quadTo(x + seg / 2f, peak, x + seg, base)
                x += seg
                k++
            }
            path.lineTo(w.toFloat(), h.toFloat())
            path.close()
            c.drawPath(path, fillP(colors[i], a))
            // مه
            val mist = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, base - h * 0.06f, 0f, base + h * 0.1f,
                    intArrayOf(0x00FFFFFF, 0x66FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
                alpha = a
            }
            c.drawRect(0f, base - h * 0.06f, w.toFloat(), base + h * 0.1f, mist)
        }
    }

    private fun dunes(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFFFFE3B3.toInt(), 0xFFF5B36B.toInt()), a, diagonal = false)
        c.drawCircle(w * 0.78f, h * 0.2f, w * 0.09f, fillP(0xFFFFF6D8.toInt(), (a * 0.9f).toInt()))
        val colors = intArrayOf(0xFFE9A05A.toInt(), 0xFFD58442.toInt(), 0xFFB9662F.toInt(), 0xFF8E4A22.toInt())
        for (i in colors.indices) {
            val y = h * (0.45f + i * 0.14f)
            val path = Path()
            path.moveTo(0f, h.toFloat())
            path.lineTo(0f, y)
            path.cubicTo(w * 0.22f, y - h * 0.12f, w * 0.5f, y + h * 0.06f, w * 0.72f, y - h * 0.05f)
            path.cubicTo(w * 0.85f, y - h * 0.1f, w * 0.95f, y, w.toFloat(), y - h * 0.02f)
            path.lineTo(w.toFloat(), h.toFloat())
            path.close()
            c.drawPath(path, fillP(colors[i], a))
        }
    }

    private fun moonLake(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF050B1F.toInt(), 0xFF14264F.toInt(), 0xFF0A1633.toInt()), a, diagonal = false)
        val horizon = h * 0.58f
        val star = fillP(0xFFFFFFFF.toInt(), (a * 0.7f).toInt())
        for (i in 0..30) {
            val x = ((i * 53 + 11) % 100) / 100f * w
            val y = ((i * 31 + 7) % 100) / 100f * horizon * 0.9f
            c.drawCircle(x, y, (0.8f + i % 3) * w / 700f, star)
        }
        val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.68f, h * 0.2f, w * 0.2f,
                intArrayOf(0xFFFFFBE8.toInt(), 0x66FFF4C0, 0x00FFF4C0), floatArrayOf(0.25f, 0.5f, 1f), Shader.TileMode.CLAMP)
            alpha = a
        }
        c.drawCircle(w * 0.68f, h * 0.2f, w * 0.2f, moon)
        c.drawCircle(w * 0.68f, h * 0.2f, w * 0.06f, fillP(0xFFFFFBE8.toInt(), a))
        c.drawRect(0f, horizon, w.toFloat(), h.toFloat(), fillP(0xFF0A1A3A.toInt(), a))
        for (i in 0..8) {
            val y = horizon + (i + 1) * (h - horizon) / 10f
            val half = w * (0.04f + i * 0.012f)
            c.drawLine(w * 0.68f - half, y, w * 0.68f + half, y, strokeP(0xFFFFF4C0.toInt(), maxOf(1.5f, h / 220f), (a * (0.55f - i * 0.05f)).toInt()))
        }
    }

    private fun blossom(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFFFFF1F5.toInt(), 0xFFFFD6E4.toInt()), a)
        val branch = strokeP(0xFF6D4C41.toInt(), maxOf(2f, w / 140f), a)
        val path = Path()
        path.moveTo(-w * 0.05f, h * 0.12f)
        path.cubicTo(w * 0.3f, h * 0.08f, w * 0.55f, h * 0.2f, w * 1.05f, h * 0.1f)
        c.drawPath(path, branch)
        val petal = fillP(0xFFFF8FB1.toInt(), (a * 0.85f).toInt())
        val core = fillP(0xFFFFE082.toInt(), a)
        for (i in 0..9) {
            val t = i / 9f
            val cx = w * (0.02f + t * 0.96f)
            val cy = h * (0.11f + 0.045f * kotlin.math.sin(t * 6.0).toFloat())
            val r = w * (0.025f + (i % 3) * 0.008f)
            for (k in 0..4) {
                val ang = k * 2 * PI / 5 - PI / 2
                c.drawCircle((cx + cos(ang) * r).toFloat(), (cy + sin(ang) * r).toFloat(), r * 0.75f, petal)
            }
            c.drawCircle(cx, cy, r * 0.32f, core)
        }
        for (i in 0..12) {
            val x = ((i * 47 + 9) % 100) / 100f * w
            val y = h * (0.25f + ((i * 29 + 5) % 100) / 100f * 0.7f)
            c.drawCircle(x, y, w * 0.008f, fillP(0xFFFF8FB1.toInt(), (a * 0.5f).toInt()))
        }
    }

    private fun graphPaper(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFFFAFBFC.toInt(), a)
        val step = w.coerceAtMost(h) / 20f
        val thin = strokeP(0xFF90A4C8.toInt(), 1f, (a * 0.35f).toInt())
        val bold = strokeP(0xFF5C7AB8.toInt(), 1.6f, (a * 0.5f).toInt())
        var i = 0
        var x = 0f
        while (x <= w) {
            c.drawLine(x, 0f, x, h.toFloat(), if (i % 5 == 0) bold else thin)
            x += step
            i++
        }
        i = 0
        var y = 0f
        while (y <= h) {
            c.drawLine(0f, y, w.toFloat(), y, if (i % 5 == 0) bold else thin)
            y += step
            i++
        }
    }

    private fun ruledNotebook(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFFFFFDF2.toInt(), a)
        val step = h / 18f
        val line = strokeP(0xFF8FB4D9.toInt(), maxOf(1f, h / 500f), (a * 0.7f).toInt())
        var y = step * 2f
        while (y < h) {
            c.drawLine(0f, y, w.toFloat(), y, line)
            y += step
        }
        c.drawLine(w * 0.88f, 0f, w * 0.88f, h.toFloat(), strokeP(0xFFE57373.toInt(), maxOf(1.5f, w / 300f), (a * 0.7f).toInt()))
        val hole = fillP(0xFFD9DEE5.toInt(), a)
        for (i in 0..2) c.drawCircle(w * 0.95f, h * (0.2f + i * 0.3f), w * 0.016f, hole)
    }

    private fun polkaPastel(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFFFFF4EC.toInt(), a)
        val colors = intArrayOf(0xFFFFB3C6.toInt(), 0xFFB5EAD7.toInt(), 0xFFC7CEEA.toInt(), 0xFFFFE5A0.toInt())
        val step = w.coerceAtMost(h) / 7f
        var y = 0f
        var row = 0
        while (y < h + step) {
            var x = if (row % 2 == 0) 0f else step / 2f
            var k = row
            while (x < w + step) {
                c.drawCircle(x, y, step * 0.26f, fillP(colors[k % colors.size], a))
                x += step
                k++
            }
            y += step * 0.55f
            row++
        }
    }

    private fun sunburst(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFFFFF0B8.toInt(), 0xFFFFB84D.toInt()), a)
        val cx = w / 2f
        val cy = h * 0.55f
        val r = maxOf(w, h) * 1.1f
        val ray = fillP(0xFFFFFFFF.toInt(), (a * 0.2f).toInt())
        val rays = 18
        for (i in 0 until rays step 2) {
            val a0 = i * 2 * PI / rays
            val a1 = (i + 1) * 2 * PI / rays
            val path = Path()
            path.moveTo(cx, cy)
            path.lineTo((cx + cos(a0) * r).toFloat(), (cy + sin(a0) * r).toFloat())
            path.lineTo((cx + cos(a1) * r).toFloat(), (cy + sin(a1) * r).toFloat())
            path.close()
            c.drawPath(path, ray)
        }
        c.drawCircle(cx, cy, w * 0.12f, fillP(0xFFFFF8DC.toInt(), a))
    }

    private fun persianRug(c: Canvas, w: Int, h: Int, a: Int) {
        fill(c, 0xFF7A1F2B.toInt(), a)
        val gold = strokeP(0xFFE8C766.toInt(), maxOf(2f, w / 160f), a)
        val cream = strokeP(0xFFF2E3C0.toInt(), maxOf(1.2f, w / 300f), (a * 0.8f).toInt())
        val m = w * 0.04f
        c.drawRect(m, m, w - m, h - m, gold)
        c.drawRect(m * 2f, m * 2f, w - m * 2f, h - m * 2f, cream)
        c.drawRect(m * 3.2f, m * 3.2f, w - m * 3.2f, h - m * 3.2f, gold)
        val cx = w / 2f
        val cy = h / 2f
        val r = w.coerceAtMost(h) * 0.3f
        val medallion = Path()
        for (i in 0 until 16) {
            val ang = -PI / 2 + i * PI / 8
            val rr = if (i % 2 == 0) r else r * 0.62f
            val px = (cx + cos(ang) * rr).toFloat()
            val py = (cy + sin(ang) * rr).toFloat()
            if (i == 0) medallion.moveTo(px, py) else medallion.lineTo(px, py)
        }
        medallion.close()
        c.drawPath(medallion, fillP(0xFF1F4E5F.toInt(), a))
        c.drawPath(medallion, gold)
        c.drawCircle(cx, cy, r * 0.32f, fillP(0xFFE8C766.toInt(), (a * 0.9f).toInt()))
        c.drawCircle(cx, cy, r * 0.18f, fillP(0xFF7A1F2B.toInt(), a))
        val corner = fillP(0xFFE8C766.toInt(), (a * 0.7f).toInt())
        for (dx in intArrayOf(0, 1)) for (dy in intArrayOf(0, 1)) {
            c.drawCircle(if (dx == 0) w * 0.2f else w * 0.8f, if (dy == 0) h * 0.17f else h * 0.83f, w * 0.03f, corner)
        }
    }



    private fun amethystMist(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF2A1848.toInt(), 0xFF5B2C8A.toInt(), 0xFFC39BD3.toInt()), a)
        val haze = fillP(0xFFE8DAEF.toInt(), (a * 0.12f).toInt())
        for (i in 0..5) {
            val cy = h * (0.15f + i * 0.14f)
            c.drawOval(RectF(-w * 0.1f, cy - h * 0.08f, w * 1.1f, cy + h * 0.08f), haze)
        }
        val spark = fillP(0xFFF5EEF8.toInt(), (a * 0.55f).toInt())
        val pts = intArrayOf(11, 23, 37, 49, 61, 77, 88, 16, 42, 69)
        for (i in pts.indices) {
            c.drawCircle((pts[i] * 41 % 100) / 100f * w, ((pts[i] * 29 + i * 13) % 100) / 100f * h, w / 280f + i % 2, spark)
        }
    }

    private fun copperPatina(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF3E2723.toInt(), 0xFF8D4E2A.toInt(), 0xFF2E8B7A.toInt()), a, diagonal = false)
        val vein = strokeP(0xFF80CBC4.toInt(), maxOf(2f, w / 180f), (a * 0.35f).toInt())
        for (i in 0..4) {
            val path = Path()
            val y0 = h * (0.12f + i * 0.18f)
            path.moveTo(-w * 0.05f, y0)
            path.cubicTo(w * 0.25f, y0 - h * 0.08f, w * 0.55f, y0 + h * 0.1f, w * 1.05f, y0 - h * 0.03f)
            c.drawPath(path, vein)
        }
        val fleck = fillP(0xFFD4A373.toInt(), (a * 0.4f).toInt())
        for (i in 0..18) {
            c.drawCircle((i * 47 % 100) / 100f * w, (i * 61 % 100) / 100f * h, w / 90f, fleck)
        }
    }

    private fun jadeGarden(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF0B3D2E.toInt(), 0xFF1B6B4A.toInt(), 0xFFA8E6CF.toInt()), a)
        val leaf = fillP(0xFF2ECC71.toInt(), (a * 0.22f).toInt())
        for (i in 0..8) {
            val cx = w * ((i % 3) * 0.32f + 0.18f)
            val cy = h * ((i / 3) * 0.28f + 0.2f)
            val path = Path()
            path.moveTo(cx, cy - h * 0.08f)
            path.cubicTo(cx + w * 0.08f, cy - h * 0.02f, cx + w * 0.06f, cy + h * 0.06f, cx, cy + h * 0.09f)
            path.cubicTo(cx - w * 0.06f, cy + h * 0.06f, cx - w * 0.08f, cy - h * 0.02f, cx, cy - h * 0.08f)
            c.drawPath(path, leaf)
        }
        c.drawCircle(w * 0.82f, h * 0.18f, w * 0.07f, fillP(0xFFFFF59D.toInt(), (a * 0.55f).toInt()))
    }

    private fun midnightEmber(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF0A0A12.toInt(), 0xFF1A1020.toInt(), 0xFF3B0A0A.toInt()), a)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.5f, h * 0.78f, w * 0.55f,
                intArrayOf(0xFFFF6D00.toInt(), 0x66FF3D00.toInt(), 0x00000000), null, Shader.TileMode.CLAMP)
            alpha = a
        }
        c.drawCircle(w * 0.5f, h * 0.78f, w * 0.55f, glow)
        val ember = fillP(0xFFFFAB40.toInt(), (a * 0.7f).toInt())
        for (i in 0..12) {
            c.drawCircle((20 + i * 17) % 100 / 100f * w, (55 + i * 11) % 40 / 100f * h + h * 0.55f, w / 120f + i % 3, ember)
        }
    }

    private fun pearlWave(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFFE8F6F8.toInt(), 0xFFF8E8F0.toInt(), 0xFFEAF2FF.toInt()), a, diagonal = false)
        val wave = strokeP(0xFFB0BEC5.toInt(), maxOf(2f, w / 140f), (a * 0.28f).toInt())
        for (i in 0..6) {
            val path = Path()
            val y0 = h * (0.18f + i * 0.12f)
            path.moveTo(-w * 0.1f, y0)
            path.cubicTo(w * 0.2f, y0 - h * 0.05f, w * 0.4f, y0 + h * 0.05f, w * 0.6f, y0)
            path.cubicTo(w * 0.8f, y0 - h * 0.05f, w * 0.95f, y0 + h * 0.04f, w * 1.1f, y0)
            c.drawPath(path, wave)
        }
        val pearl = fillP(0xFFFFFFFF.toInt(), (a * 0.55f).toInt())
        for (i in 0..7) c.drawCircle((12 + i * 11) % 100 / 100f * w, (18 + i * 9) % 100 / 100f * h, w / 55f, pearl)
    }

    private fun terracotta(c: Canvas, w: Int, h: Int, a: Int) {
        gradient(c, w, h, intArrayOf(0xFF5D2E1A.toInt(), 0xFFA0522D.toInt(), 0xFFD4A373.toInt()), a)
        val band = fillP(0xFF3E1F12.toInt(), (a * 0.18f).toInt())
        for (i in 0..4) {
            val y = h * (0.15f + i * 0.17f)
            c.drawRect(0f, y, w.toFloat(), y + h * 0.04f, band)
        }
        val mark = strokeP(0xFFE6C7A1.toInt(), maxOf(1.5f, w / 220f), (a * 0.45f).toInt())
        for (i in 0..3) {
            val path = Path()
            path.moveTo(w * 0.1f, h * (0.25f + i * 0.18f))
            path.quadTo(w * 0.5f, h * (0.18f + i * 0.18f), w * 0.9f, h * (0.28f + i * 0.18f))
            c.drawPath(path, mark)
        }
    }

}
