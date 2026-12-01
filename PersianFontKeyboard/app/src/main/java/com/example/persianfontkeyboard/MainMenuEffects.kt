package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** یک جلوه‌ٔ قابل انتخاب برای منوی اصلی. */
data class MenuEffect(val id: String, val title: String, val group: String)

/**
 * فهرست جلوه‌های منوی اصلی؛ از همان جلوه‌های موجود در برنامه ساخته می‌شود:
 *
 *  ▪ «جلوه‌های متنی ثابت»  → سایه، درخشش، برجسته و … روی خود حروف.
 *  ▪ «قلم‌های ثابت طراحی آزاد» → قلم انتخابی زیر هر آیتم کشیده می‌شود.
 *  ▪ «قلم‌های سه‌بعدی ثابت» → قلم‌های سه‌بعدیِ بدون حرکت (۵۵ قلم؛ تعداد از [FreeDesignPens3DStatic.specs] خوانده می‌شود)، در گروه جدا زیر قلم‌های ثابت.
 *
 *  ▪ «قلم‌های متحرک طراحی آزاد» → قلم متحرک زیر هر آیتم (فقط منوی متحرک).
 *  ▪ «افکت‌های زیرنویس فیلم» → همان افکت‌های ساخت زیرنویس و نوشتن متن روی فیلم، روی متن آیتم‌ها (فقط منوی متحرک).
 */
object MainMenuEffects {

    val GROUP_TEXT: String get() = AppLang.t("جلوه‌های متنی ثابت", "Fixed text effects")
    val GROUP_STATIC_PEN: String get() = AppLang.t("قلم‌های ثابت طراحی آزاد", "Free Design fixed pens")
    val GROUP_STATIC_3D_PEN: String get() = AppLang.t("قلم‌های سه‌بعدی ثابت طراحی آزاد", "Free Design fixed 3D pens")
    val GROUP_ANIM_PEN: String get() = AppLang.t("قلم‌های متحرک طراحی آزاد", "Free Design animated pens")
    val GROUP_SUBTITLE: String get() = AppLang.t("افکت‌های زیرنویس و متن روی فیلم", "Subtitle and video text effects")

    val NONE = MenuEffect(MainMenuSettings.EFFECT_NONE, AppLang.t("بدون جلوه", "No effect"), "")

    /**
     * جلوه‌های متنی ثابت؛ از فهرست مرکزی ([TextEffectCatalog]) خوانده می‌شوند، پس هر جلوهٔ ثابتی
     * که به [SubtitleEffect] اضافه یا از آن حذف شود خودکار اینجا هم می‌آید. شناسهٔ ذخیره‌شده همان «tx:…» قدیمی است.
     */
    val textEffects: List<MenuEffect>
        get() = TextEffectCatalog.styles().mapNotNull { fx ->
            fx.legacyId?.let { MenuEffect(it, fx.displayName, GROUP_TEXT) }
        }

    /** شناسهٔ ذخیره‌شده‌ای که به افکتِ حذف‌شده اشاره کند به «بدون جلوه» برمی‌گردد. */
    fun sanitize(id: String): String = when {
        id.startsWith(MainMenuSettings.PREFIX_TEXT) ->
            if (TextEffectCatalog.fromLegacyId(id) != null) id else MainMenuSettings.EFFECT_NONE
        id.startsWith(MainMenuSettings.PREFIX_SUBTITLE) ->
            if (subtitleOf(id) != null) id else MainMenuSettings.EFFECT_NONE
        else -> id
    }

    /**
     * شناسهٔ قلمِ ذخیره‌شده‌ای که دیگر در فهرست قلم‌ها نیست (مثلاً از قلم‌های سه‌بعدی ثابت حذف شده)
     * به «بدون جلوه» برمی‌گردد؛ پس با کم‌شدن هر قلم، تنظیمات منوی اصلی هم خودکار درست می‌ماند.
     */
    fun sanitizePen(context: Context, id: String): String {
        if (!id.startsWith(MainMenuSettings.PREFIX_PEN)) return id
        FreeDesignPens.initialize(context)
        val penId = id.removePrefix(MainMenuSettings.PREFIX_PEN)
        val found = FreeDesignPens.byId(penId)
        // byId برای شناسهٔ ناشناخته قلم پیش‌فرض را برمی‌گرداند؛ نام‌های جایگزینِ معتبر (alias) دست‌نخورده می‌مانند
        val missing = found.id != penId && found.id == FreeDesignPens.byId("").id
        return if (missing) MainMenuSettings.EFFECT_NONE else id
    }

    /** قلم‌های ثابتِ طراحی آزاد (بدون پاک‌کن و بدون قلم‌های متحرک). */
    fun staticPens(context: Context): List<DesignPen> {
        FreeDesignPens.initialize(context)
        return FreeDesignPens.all.filter { it.kind != PenKind.ERASER && !it.id.startsWith("anim_") }
    }

    /**
     * قلم‌های ثابت منو: اول قلم‌های ثابت معمولی، بعد قلم‌های سه‌بعدیِ ثابت (شناسهٔ 3d_) در گروه جدا.
     * قلم سه‌بعدیِ تازه‌ای که به [FreeDesignPens3DStatic] اضافه شود خودکار اینجا هم می‌آید.
     */
    fun penEffects(context: Context): List<MenuEffect> {
        val (solid3d, flat) = staticPens(context).partition { FreeDesignPens3DStatic.has(it.id) }
        return flat.map {
            MenuEffect(MainMenuSettings.PREFIX_PEN + it.id, it.title, GROUP_STATIC_PEN)
        } + solid3d.map {
            MenuEffect(MainMenuSettings.PREFIX_PEN + it.id, it.title, GROUP_STATIC_3D_PEN)
        }
    }

    fun animatedPenEffects(context: Context): List<MenuEffect> {
        FreeDesignPens.initialize(context)
        return AnimatedThemeManager.animatedPens().map {
            MenuEffect(MainMenuSettings.PREFIX_PEN + it.id, it.title.removePrefix(AppLang.t("متحرک: ", "Animated: ")), GROUP_ANIM_PEN)
        }
    }

    /** افکت‌های متحرک فهرست مرکزی (خودکار با فهرست هماهنگ است؛ شامل افکت‌های تازه مثل چکیدن خون). */
    fun subtitleEffects(): List<MenuEffect> =
        TextEffectCatalog.motion().map {
            MenuEffect(MainMenuSettings.PREFIX_SUBTITLE + it.name, it.displayName, GROUP_SUBTITLE)
        }

    /** افکت زیرنویسِ یک شناسه؛ null اگر شناسه از این نوع نباشد. */
    fun subtitleOf(id: String): SubtitleEffect? {
        if (!id.startsWith(MainMenuSettings.PREFIX_SUBTITLE)) return null
        val n = id.removePrefix(MainMenuSettings.PREFIX_SUBTITLE)
        return SubtitleEffect.values().firstOrNull { it.name == n && it != SubtitleEffect.NONE && it.kind == FxKind.MOTION }
    }

    /** آیا این جلوه حرکت دارد؟ (افکت زیرنویس یا قلم متحرک) */
    fun isAnimated(id: String): Boolean =
        subtitleOf(id) != null || id.startsWith(MainMenuSettings.PREFIX_PEN + "anim_")

    /** قلم‌های مجاز برای خط زیر آیتم‌ها: ثابت برای منوی ثابت، متحرک برای منوی متحرک. */
    fun penChoices(context: Context, mode: MainMenuMode): List<MenuEffect> =
        when (mode) {
            MainMenuMode.FIXED -> penEffects(context)
            MainMenuMode.ANIMATED -> animatedPenEffects(context)
        }

    /** افکت‌های مجاز برای متن آیتم‌ها؛ افکت‌های زیرنویس فقط برای منوی متحرک. */
    fun textChoices(mode: MainMenuMode): List<MenuEffect> =
        when (mode) {
            MainMenuMode.FIXED -> textEffects
            MainMenuMode.ANIMATED -> subtitleEffects() + textEffects
        }

    fun titleOf(context: Context, id: String): String {
        if (id == MainMenuSettings.EFFECT_NONE) return NONE.title
        textEffects.firstOrNull { it.id == id }?.let { return it.title }
        subtitleOf(id)?.let { return it.displayName }
        if (id.startsWith(MainMenuSettings.PREFIX_PEN)) {
            val pen = penOf(context, id) ?: return "—"
            return pen.title.removePrefix(AppLang.t("متحرک: ", "Animated: "))
        }
        return "—"
    }

    fun penOf(context: Context, id: String): DesignPen? {
        if (!id.startsWith(MainMenuSettings.PREFIX_PEN)) return null
        FreeDesignPens.initialize(context)
        val penId = id.removePrefix(MainMenuSettings.PREFIX_PEN)
        val pen = FreeDesignPens.byId(penId)
        return if (pen.id == penId && pen.kind != PenKind.ERASER) pen else null
    }

    // ------------------------------------------------------------------
    // جلوه‌های متنی ثابت
    // ------------------------------------------------------------------

    /** جلوهٔ متنی [id] را روی [tv] می‌گذارد؛ [accent] رنگ اصلی منوست (برای درخشش). */
    fun applyTextEffect(tv: TextView, id: String, accent: Int, density: Float) {
        when (id) {
            "tx:shadow" -> tv.setShadowLayer(3f * density, 1.5f * density, 1.5f * density, 0xAA000000.toInt())
            "tx:soft_shadow" -> tv.setShadowLayer(8f * density, 0f, 2f * density, 0x66000000)
            "tx:glow" -> tv.setShadowLayer(8f * density, 0f, 0f, withAlpha(accent, 170))
            "tx:neon" -> tv.setShadowLayer(16f * density, 0f, 0f, accent)
            "tx:emboss" -> tv.setShadowLayer(1f * density, 1.2f * density, 1.2f * density, 0x99FFFFFF.toInt())
            "tx:spaced" -> tv.letterSpacing = 0.12f
            "tx:underline" -> tv.paintFlags = tv.paintFlags or Paint.UNDERLINE_TEXT_FLAG
            // جلوهٔ ثابتی که بعداً به فهرست مرکزی اضافه شود: یک درخششِ عمومی تا همیشه اثر دیده شود
            else -> if (TextEffectCatalog.fromLegacyId(id) != null) {
                tv.setShadowLayer(10f * density, 0f, 0f, withAlpha(accent, 200))
            }
        }
    }

    /** سایه و جعبهٔ پشت متن (مثل تنظیمات ظاهر زیرنویس)؛ بعد از جلوهٔ متنی صدا زده می‌شود. */
    fun applySubtitleLook(tv: TextView, cfg: MainMenuConfig, density: Float) {
        if (cfg.shadowSize > 0) {
            val r = cfg.shadowSize * 1.6f * density
            tv.setShadowLayer(r, 0.6f * r, 0.6f * r, 0xCC000000.toInt())
        }
        if (cfg.boxEnabled) {
            tv.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 8f * density
                setColor(Color.argb((cfg.boxOpacity * 255 / 100).coerceIn(0, 255), 0, 0, 0))
            }
        }
    }

    /** آثار جلوه‌های متنیِ قبلی را پاک می‌کند (ردیف‌ها بازیافت می‌شوند). */
    fun clearTextEffects(tv: TextView) {
        tv.background = null
        tv.paintFlags = tv.paintFlags and Paint.UNDERLINE_TEXT_FLAG.inv()
        if (tv.letterSpacing == 0.12f) tv.letterSpacing = 0f
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    // ------------------------------------------------------------------
    // قلم زیر آیتم‌ها (ثابت)
    // ------------------------------------------------------------------

    /** نقاط یک خط موجی ملایم از [left] تا [right] روی ارتفاع [y]؛ [phase] موج را در زمان جابه‌جا می‌کند. */
    fun underlinePoints(
        left: Float, right: Float, y: Float, amplitude: Float, count: Int = 22, phase: Float = 0f
    ): List<StrokePoint> {
        val n = count.coerceAtLeast(4)
        val out = ArrayList<StrokePoint>(n + 1)
        for (i in 0..n) {
            val t = i / n.toFloat()
            out.add(StrokePoint(left + (right - left) * t, y + sin(t * 2f * PI.toFloat() + phase) * amplitude, i * 14L))
        }
        return out
    }

    /**
     * قلم [pen] را به‌صورت خط زیر یک آیتم می‌کشد.
     * برای قلم متحرک، [clockMs] ساعت انیمیشن است (مقدار منفی = ثابت)؛ دانهٔ تصادفی و موج با زمان عوض می‌شود
     * تا حرکت دیده شود (همان روشی که تم متحرک برنامه استفاده می‌کند).
     */
    fun drawPenUnderline(
        canvas: Canvas,
        pen: DesignPen,
        color: Int,
        left: Float,
        right: Float,
        y: Float,
        size: Float,
        seed: Int,
        clockMs: Long = -1L
    ) {
        if (right - left < 8f) return
        val live = clockMs >= 0L && pen.id.startsWith("anim_")
        val usedSeed = if (live) ((clockMs / FreeDesignPens.animSeedStep(pen)).toInt() xor pen.id.hashCode()) + seed * 7919
        else seed
        val phase = if (live) clockMs / 450f else 0f
        if (live) FreeDesignPens.animClockMs = clockMs
        try {
            FreeDesignPens.draw(
                canvas, underlinePoints(left, right, y, size * 0.45f, 22, phase), pen, color, size, 255,
                Random(usedSeed)
            )
        } catch (_: Exception) {
            // یک قلم خراب نباید منو را از کار بیندازد
        } finally {
            if (live) FreeDesignPens.animClockMs = -1L
        }
    }

    /** پیش‌نمایش کوچک یک قلم ثابت روی پس‌زمینهٔ [bg]. */
    fun drawStaticPenPreview(canvas: Canvas, w: Int, h: Int, pen: DesignPen, color: Int, bg: Int, cornerPx: Float) {
        canvas.drawColor(0, PorterDuff.Mode.CLEAR)
        canvas.drawRoundRect(
            RectF(0f, 0f, w.toFloat(), h.toFloat()), cornerPx, cornerPx,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = bg; style = Paint.Style.FILL }
        )
        val size = (h * 0.16f).coerceAtLeast(3f)
        FreeDesignPens.draw(
            canvas,
            underlinePoints(w * 0.12f, w * 0.88f, h / 2f, h * 0.18f, 26),
            pen, color, size, 255, Random(pen.id.hashCode())
        )
    }
}
