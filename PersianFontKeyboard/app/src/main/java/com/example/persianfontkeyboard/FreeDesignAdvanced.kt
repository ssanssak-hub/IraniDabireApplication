package com.example.persianfontkeyboard

import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF

/** اجزای مستقل طراحی آزاد؛ با نسخه‌های قدیمی پروژه سازگارند. */
data class FreeDesignTextObject(
    val id: Long,
    var text: String,
    var x: Float,
    var y: Float,
    var scale: Float = 1f,
    var rotation: Float = 0f,
    var color: Int = Color.BLACK,
    var alpha: Int = 255,
    var layerId: Int = 1,
    var visible: Boolean = true,
    var locked: Boolean = false,
    /** ضخامت دورخط اختصاصی این شیء (dp روی بوم)؛ منفی یعنی از تنظیمات سراسری متن استفاده شود. */
    var outlineWidth: Float = -1f,
    var outlineColor: Int = Color.BLACK,
    /** اگر true باشد سایهٔ سراسری TextSettings روی این شیء اعمال می‌شود. */
    var useShadow: Boolean = true,
    /** زاویهٔ منحنی متن؛ ۰ = صاف، مثبت = قوس بالا، منفی = قوس پایین (درجه). */
    var curveAngle: Float = 0f,
    /** نام افکت از فهرست مرکزی ([TextEffectCatalog]); نامِ حذف‌شده خودکار «بدون افکت» می‌شود. */
    var fxName: String = "NONE",
    /** شناسهٔ گروه اتصال (۰ = متصل نیست)؛ اجزای هم‌گروه با هم جابه‌جا می‌شوند. */
    var link: Int = 0,
    /** اگر true باشد رنگ این متن همیشه از رنگ قلم گرفته می‌شود (برای متنی که رنگش جدا قابل تغییر نیست). */
    var followPenColor: Boolean = false,
    /**
     * رنگ‌بندیِ چندرنگ (رنگین‌کمان، پالت، تصادفی) که از «رنگ حروف» می‌آید؛ null یعنی تک‌رنگ با [color].
     * [color] همیشه اولین رنگ این طیف است تا افکت‌ها رنگ درست بگیرند.
     */
    var style: PenColorStyle? = null,
    /**
     * قلمی که روی خودِ حروف این متن اعمال شده (متن با قلم رندر می‌شود)؛ null = متن عادی.
     * قلم از کاتالوگ زندهٔ قلم‌ها خوانده می‌شود، پس افزودن/حذف قلم خودکار روی متن اثر می‌گذارد.
     */
    var brush: BrushTextSpec? = null,
    /** مسیر آمادهٔ «متن روی مسیر» (شناسهٔ [TextPathPresets])؛ خالی = بدون مسیر. جایگزین انحنا می‌شود. */
    var pathKind: String = "",
    /** دامنهٔ مسیر نسبت به بلندی متن (۰٫۲ تا ۳). */
    var pathAmp: Float = 1f,
    /** Narration of this text (user's voice or speech engine), played in sync with the text animation. */
    var narration: TextNarration? = null
)

enum class FreeDesignShapeType {
    LINE, RECTANGLE, OVAL, ARROW,
    DOUBLE_ARROW, TRIANGLE, RIGHT_TRIANGLE, DIAMOND, PARALLELOGRAM, TRAPEZOID, ROUNDED_RECT,
    PENTAGON, HEXAGON, HEPTAGON, OCTAGON, STAR5, STAR6, STAR8, CROSS, CHEVRON,
    SEMICIRCLE, QUARTER_ARC, RING, CRESCENT, HEART,
    SINE_WAVE, PARABOLA, SPIRAL, INFINITY, AXES
}

data class FreeDesignShape(
    val id: Long,
    val type: FreeDesignShapeType,
    var x1: Float, var y1: Float,
    var x2: Float, var y2: Float,
    var color: Int,
    var strokeWidth: Float,
    var alpha: Int = 255,
    var layerId: Int = 0,
    var filled: Boolean = false,
    var visible: Boolean = true,
    var locked: Boolean = false,
    var link: Int = 0,
    /** اگر true باشد شکل به‌صورت سه‌بعدی (جسم اکسترودشده یا لولهٔ براق) رسم می‌شود ([FreeDesignShapes3D]). */
    var relief3d: Boolean = false,
    /** رنگ‌بندی کامل قلم هنگام کشیدن (رنگین‌کمان/پالت)؛ null یا ساده یعنی فقط [color]. */
    var style: PenColorStyle? = null,
    /** چرخش سه‌بعدی (ماتریس ۳×۳ ردیفی) برای شکل‌های سه‌بعدی؛ null = بدون چرخش ([FreeDesign3DRotate]). */
    var rot3d: FloatArray? = null,
    /** متریال انتخاب‌شده هنگام کشیدن شکل سه‌بعدی؛ null = بدون متریال. */
    var material: MaterialSpec? = null
)

data class FreeDesignLayer(
    val id: Int,
    var name: String,
    var visible: Boolean = true,
    var locked: Boolean = false
)

data class FreeDesignGuide(
    var x: Float? = null,
    var y: Float? = null
)

internal fun snapValue(value: Float, step: Float, enabled: Boolean): Float =
    if (!enabled || step <= 0f) value else kotlin.math.round(value / step) * step
