package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color

/**
 * چهار قلم «طبیعت» در حالت دوبعدی؛ هرکدام با نسخهٔ ثابت و نسخهٔ متحرک:
 *  - باران (ابرِ نامنظم و پف‌دار + قطره‌های کشیده؛ دیگر ابرها دایره‌های هم‌اندازه نیستند)
 *  - برگ درخت
 *  - شاخهٔ درخت (بدون برگ)
 *  - شاخهٔ درخت (با برگ)
 *
 * شناسهٔ نسخهٔ متحرک با anim_ شروع می‌شود (مثل بقیهٔ قلم‌های متحرک) و فقط در ساعت انیمیشن
 * ([FreeDesignPens.animSeconds]) با نسخهٔ ثابت فرق دارد؛ رسم واقعی در [FreeDesignNatureArt] است.
 * نسخهٔ سه‌بعدی همین قلم‌ها در [FreeDesignPens3DStatic] و [FreeDesignPens3DNature] هستند.
 *
 * ۸۰ قلم «ترند» ([FreeDesignPensTrend] و [FreeDesignPensTrend2]) هم از همین‌جا (از راه [FreeDesignPensTrendDock])
 * به کاتالوگ افزوده و رسم می‌شوند.
 *
 * قلم‌های «سطوح تاریخی» ([FreeDesignPensAncient]: میخی، حکاکی، برجسته، گِل، موم، پاپیروس، چرم، قلم‌نی زاویه‌دار و
 * قلم‌موی فشاری) و افزوده‌هایشان ([FreeDesignPensAncientPlus]: قلم نی هوشمند و نسخه‌های سه‌بعدی ثابت و متحرک) هم به همین
 * روش به کاتالوگ می‌آیند و رسم می‌شوند. قلم‌های «اوستایی هوشمند» ([FreeDesignPensAvestan]، هر حرف یک قلم، شکلشان از فونت برنامه) همچنین.
 */
object FreeDesignPensNature2D {

    private fun hueShift(c: Int, deg: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = ((hsv[0] + deg) % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    private const val RAIN_COLOR = 0xFF4FC3F7
    private const val LEAF_COLOR = 0xFF43A047
    private const val BRANCH_COLOR = 0xFF795548
    private const val LEAFY_COLOR = 0xFF6D4C41

    /** قلم‌های افزوده به کاتالوگ: چهار قلم ثابت + سه قلم متحرک (anim_rain از قبل در کاتالوگ بود و حالا از همین موتور می‌کشد). */
    val pens: List<DesignPen> = listOf(
        DesignPen("rain_cloud", AppLang.t("باران", "Rain"), PenKind.RAIN_CLOUD, RAIN_COLOR.toInt()),
        DesignPen("tree_leaf", AppLang.t("برگ درخت", "Tree leaf"), PenKind.TREE_LEAF, LEAF_COLOR.toInt()),
        DesignPen("tree_branch", AppLang.t("شاخهٔ درخت (بدون برگ)", "Tree branch (bare)"), PenKind.TREE_BRANCH, BRANCH_COLOR.toInt()),
        DesignPen("tree_branch_leafy", AppLang.t("شاخهٔ درخت (با برگ)", "Tree branch (with leaves)"), PenKind.TREE_BRANCH_LEAFY, LEAFY_COLOR.toInt()),
        DesignPen("anim_tree_leaf", AppLang.t("متحرک: برگ درخت", "Animated: Tree leaf"), PenKind.TREE_LEAF, LEAF_COLOR.toInt()),
        DesignPen("anim_tree_branch", AppLang.t("متحرک: شاخهٔ درخت (بدون برگ)", "Animated: Tree branch (bare)"), PenKind.TREE_BRANCH, BRANCH_COLOR.toInt()),
        DesignPen("anim_tree_branch_leafy", AppLang.t("متحرک: شاخهٔ درخت (با برگ)", "Animated: Tree branch (with leaves)"), PenKind.TREE_BRANCH_LEAFY, LEAFY_COLOR.toInt()),
        // ---- قلم‌های تازه: برف، طوفان، شکوفه، پاییز و باد
        DesignPen("snow_cloud", AppLang.t("برف‌بار", "Snowfall"), PenKind.SNOW_CLOUD, 0xFFB3E5FC.toInt()),
        DesignPen("storm_rain", AppLang.t("باران و صاعقه", "Rain and lightning"), PenKind.STORM_RAIN, 0xFF64B5F6.toInt()),
        DesignPen("tree_blossom", AppLang.t("شاخهٔ شکوفه", "Blossom branch"), PenKind.TREE_BLOSSOM, 0xFFF48FB1.toInt()),
        DesignPen("tree_autumn", AppLang.t("شاخهٔ پاییزی", "Autumn branch"), PenKind.TREE_AUTUMN, 0xFF6D4C41.toInt()),
        DesignPen("anim_snow_cloud", AppLang.t("متحرک: برف‌بار", "Animated: Snowfall"), PenKind.SNOW_CLOUD, 0xFFB3E5FC.toInt()),
        DesignPen("anim_storm_rain", AppLang.t("متحرک: باران و صاعقه", "Animated: Rain and lightning"), PenKind.STORM_RAIN, 0xFF64B5F6.toInt()),
        DesignPen("anim_tree_blossom", AppLang.t("متحرک: شاخهٔ شکوفه", "Animated: Blossom branch"), PenKind.TREE_BLOSSOM, 0xFFF48FB1.toInt()),
        DesignPen("anim_tree_autumn", AppLang.t("متحرک: شاخهٔ پاییزی", "Animated: Autumn branch"), PenKind.TREE_AUTUMN, 0xFF6D4C41.toInt()),
        DesignPen("anim_wind_leaves", AppLang.t("متحرک: باد و برگ‌ها", "Animated: Wind and leaves"), PenKind.WIND_LEAVES, 0xFF66BB6A.toInt())
    ) + FreeDesignPensTrendDock.catalog + FreeDesignPensAncient.pens + FreeDesignPensAncientPlus.pens + FreeDesignPensAvestan.pens

    /** گام برش رنگ برای رنگین‌کمان/چندرنگی؛ مقدار مثبت یعنی قلم از این نوع است (زنجیرهٔ stampStepِ قلم‌ها). */
    fun stampStep(kind: PenKind, size: Float): Float = when (kind) {
        PenKind.RAIN_CLOUD, PenKind.SNOW_CLOUD, PenKind.STORM_RAIN -> size * 3.2f
        PenKind.WIND_LEAVES -> size * 2.4f
        PenKind.TREE_BLOSSOM, PenKind.TREE_AUTUMN -> size * 5f
        PenKind.TREE_LEAF -> size * 2.0f
        PenKind.TREE_BRANCH, PenKind.TREE_BRANCH_LEAFY -> size * 5f
        else -> FreeDesignPensPro.stampStep(kind, size)
    }

    fun draw(canvas: Canvas, pts: List<StrokePoint>, pen: DesignPen, color: Int, size: Float, alpha: Int) {
        if (pts.isEmpty()) return
        // قلم‌های ترند (نوع حامل WIND_LEAVES) بر اساس شناسه جدا می‌شوند
        if (FreeDesignPensTrendDock.owns(pen.id)) {
            FreeDesignPensTrendDock.draw(canvas, pts, pen, color, size, alpha)
            return
        }
        // افزوده‌های سطوح تاریخی: قلم نی هوشمند و نسخه‌های سه‌بعدی (ثابت و متحرک)
        if (FreeDesignPensAncientPlus.owns(pen.id)) {
            FreeDesignPensAncientPlus.draw(canvas, pts, pen, color, size, alpha)
            return
        }
        // قلم‌های اوستایی هوشمند (شکل حرف از فونت برنامه)
        if (FreeDesignPensAvestan.owns(pen.id)) {
            FreeDesignPensAvestan.draw(canvas, pts, pen, color, size, alpha)
            return
        }
        // قلم‌های سطوح تاریخی (نوع حامل WIND_LEAVES) هم بر اساس شناسه
        if (FreeDesignPensAncient.owns(pen.id)) {
            FreeDesignPensAncient.draw(canvas, pts, pen, color, size, alpha)
            return
        }
        // قلم ثابت: ساعت غیرفعال است و یک لحظهٔ ثابت نمایش داده می‌شود
        val t = if (FreeDesignPens.isLive()) FreeDesignPens.animSeconds() else FreeDesignNatureArt.STATIC_TIME
        when (pen.kind) {
            PenKind.RAIN_CLOUD ->
                FreeDesignNatureArt.rain(canvas, pts, color, 0xFFB0BEC5.toInt(), size, alpha, t, false)
            PenKind.TREE_LEAF ->
                FreeDesignNatureArt.leaves(canvas, pts, color, hueShift(color, 30f), size, alpha, t, false)
            PenKind.TREE_BRANCH ->
                FreeDesignNatureArt.branch(canvas, pts, color, color, size, alpha, t, false, false)
            PenKind.TREE_BRANCH_LEAFY -> {
                // با رنگ پیش‌فرض، برگ‌ها سبزند؛ اگر کاربر رنگ دیگری بدهد، برگ‌ها از روی همان رنگ ساخته می‌شوند
                val leafCol = if (color == pen.preview) 0xFF4CAF50.toInt() else hueShift(color, 80f)
                FreeDesignNatureArt.branch(canvas, pts, color, leafCol, size, alpha, t, false, true)
            }
            PenKind.SNOW_CLOUD ->
                FreeDesignNatureArt.rain(canvas, pts, color, 0xFFCFD8DC.toInt(), size, alpha, t, false, FreeDesignNatureArt.MODE_SNOW)
            PenKind.STORM_RAIN ->
                FreeDesignNatureArt.rain(canvas, pts, color, 0xFF90A4AE.toInt(), size, alpha, t, false, FreeDesignNatureArt.MODE_STORM)
            PenKind.TREE_BLOSSOM ->
                FreeDesignNatureArt.branch(canvas, pts, 0xFF5D4037.toInt(), 0xFF66BB6A.toInt(), size, alpha, t, false, true, 1, color, false)
            PenKind.TREE_AUTUMN ->
                FreeDesignNatureArt.branch(canvas, pts, color, 0xFFE65100.toInt(), size, alpha, t, false, true, 3, 0, true)
            PenKind.WIND_LEAVES ->
                FreeDesignNatureArt.windLeaves(canvas, pts, color, hueShift(color, 30f), size, alpha, t, false)
            else -> Unit
        }
    }
}
