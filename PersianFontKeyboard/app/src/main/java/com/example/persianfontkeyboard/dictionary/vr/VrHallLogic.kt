package com.example.persianfontkeyboard.dictionary.vr

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * منطق خالص «تالار کتیبه‌ها» (بدون وابستگی به اندروید و OpenGL؛ قابل آزمون).
 *
 * دستگاه مختصات: x = راست، y = بالا، z = به سمت بیننده (نگاه پیش‌فرض به سمت −z)؛ یکا = متر.
 * زاویهٔ چرخش (yaw) از −z به سمت +x مثبت است (چرخش به راست).
 */
object VrHallLayout {
    const val HALF_X = 8f
    const val HALF_Z = 14f
    const val HEIGHT = 6f
    const val EYE_Y = 1.6f

    const val PANEL_W = 3.2f
    const val PANEL_H = 1.6f
    const val PANEL_CY = 2.2f

    /** تعداد لوح‌های متنی (شمارهٔ ۰ تا ۱۱) + لوح بزرگ + تابلوی خروج. */
    const val TEXT_SLOTS = 12
    const val SLOT_GRAND = 12
    const val SLOT_EXIT = 13
    const val SLOT_COUNT = 14

    /** بلور تم (کره‌ای که با نگاه/لمس تم تالار را عوض می‌کند) روی یک پایه کنار ورودی. */
    const val ORB_X = 2.9f
    const val ORB_Y = 1.62f
    const val ORB_Z = 8.6f
    const val ORB_RADIUS = 0.42f
    /** چهار بلور تعاملی: ۰ تم، ۱ آب‌وهوا، ۲ بازی، ۳ راهنمای صوتی. */
    const val ORB_COUNT = 4

    /** چلچراغ حلقه‌ای وسط تالار. */
    const val CHANDELIER_Y = 4.55f
    const val CHANDELIER_R = 1.25f

    const val WAYPOINT_DISTANCE = 3.4f
    const val WAYPOINT_RADIUS = 0.6f
    const val COLUMN_RADIUS = 0.35f
    const val BODY_RADIUS = 0.35f

    class Slot(
        val index: Int,
        val cx: Float, val cy: Float, val cz: Float,
        /** بردار عمودِ لوح (به سمت داخل تالار)؛ همیشه افقی. */
        val nx: Float, val nz: Float,
        val w: Float, val h: Float
    ) {
        /** راستِ لوح از دید بیننده‌ای که روبه‌روی آن ایستاده است. */
        val rx: Float get() = nz
        val rz: Float get() = -nx
    }

    class Waypoint(val x: Float, val z: Float, val facingYaw: Float, val slot: Int)

    val slots: List<Slot> by lazy {
        val out = ArrayList<Slot>(SLOT_COUNT)
        // دیوار چپ: از نزدیک ورودی به سمت لوح بزرگ
        for (i in 0 until 6) {
            out.add(Slot(i, -HALF_X + 0.05f, PANEL_CY, 10.5f - 4.2f * i, 1f, 0f, PANEL_W, PANEL_H))
        }
        // دیوار راست: از لوح بزرگ به سمت ورودی
        for (j in 0 until 6) {
            out.add(Slot(6 + j, HALF_X - 0.05f, PANEL_CY, -10.5f + 4.2f * j, -1f, 0f, PANEL_W, PANEL_H))
        }
        out.add(Slot(SLOT_GRAND, 0f, 2.7f, -HALF_Z + 0.05f, 0f, 1f, 6.4f, 3.2f))
        out.add(Slot(SLOT_EXIT, 0f, 3.7f, HALF_Z - 0.05f, 0f, -1f, 2.0f, 1.0f))
        out
    }

    val waypoints: List<Waypoint> by lazy {
        val out = ArrayList<Waypoint>()
        for (i in 0 until TEXT_SLOTS) {
            val s = slots[i]
            val wx = s.cx + s.nx * WAYPOINT_DISTANCE
            val wz = s.cz + s.nz * WAYPOINT_DISTANCE
            out.add(Waypoint(wx, wz, yawToward(wx, wz, s.cx, s.cz), i))
        }
        out.add(Waypoint(0f, 11f, 0f, -1))
        out.add(Waypoint(0f, 0f, 0f, -1))
        out.add(Waypoint(0f, -9.4f, 0f, SLOT_GRAND))
        out
    }

    /** بلورها: (x, y, z). دو ردیف روی دو سوی فرش، رو به ورودی دیده می‌شوند. */
    val orbs: List<FloatArray> by lazy {
        listOf(
            floatArrayOf(ORB_X, ORB_Y, ORB_Z),
            floatArrayOf(-ORB_X, ORB_Y, ORB_Z),
            floatArrayOf(ORB_X, ORB_Y, 5.4f),
            floatArrayOf(-ORB_X, ORB_Y, 5.4f)
        )
    }

    /** پایهٔ زیر هر بلور (x, z). */
    val pedestals: List<FloatArray> by lazy { orbs.map { floatArrayOf(it[0], it[2]) } }

    /** ستون‌ها: (x, z). */
    val columns: List<FloatArray> by lazy {
        val zs = floatArrayOf(-12.6f, -8.4f, -4.2f, 0f, 4.2f, 8.4f, 12.6f)
        val out = ArrayList<FloatArray>()
        for (z in zs) {
            out.add(floatArrayOf(-6.8f, z))
            out.add(floatArrayOf(6.8f, z))
        }
        out
    }

    /** مانع‌های گرد برای برخورد: (x, z, شعاع) — ستون‌ها و آتشدان‌ها. */
    val obstacles: List<FloatArray> by lazy { fixedObstacles + standObstacles }

    /** مانع‌های همیشگی: ستون‌ها و آتشدان‌ها. */
    val fixedObstacles: List<FloatArray> by lazy {
        val out = ArrayList<FloatArray>()
        for (c in columns) out.add(floatArrayOf(c[0], c[1], COLUMN_RADIUS))
        out.add(floatArrayOf(-3.8f, -13.2f, 0.45f))
        out.add(floatArrayOf(3.8f, -13.2f, 0.45f))
        out
    }

    /** پایه‌های بلورها؛ فقط وقتی بلورها در تالار هستند (حالت عینک و OpenXR) مانع‌اند. */
    val standObstacles: List<FloatArray> by lazy { pedestals.map { floatArrayOf(it[0], it[1], 0.4f) } }

    /** نور مشعل‌ها (x, y, z) — دقیقاً هشت تا، هماهنگ با شیدر. */
    val lights: List<FloatArray> by lazy {
        val out = ArrayList<FloatArray>()
        for (z in floatArrayOf(-8.4f, 0f, 8.4f)) {
            out.add(floatArrayOf(-7.6f, 3.0f, z))
            out.add(floatArrayOf(7.6f, 3.0f, z))
        }
        out.add(floatArrayOf(-3.8f, 1.5f, -13.2f))
        out.add(floatArrayOf(3.8f, 1.5f, -13.2f))
        out
    }

    const val START_X = 0f
    const val START_Z = 11f

    fun yawToward(fromX: Float, fromZ: Float, toX: Float, toZ: Float): Float =
        atan2(toX - fromX, -(toZ - fromZ))

    /** جابه‌جایی افقی برای یک ورودی راه‌رفتن: strafe به راست، forward به جلو (هر دو در بازهٔ −۱..۱). */
    fun moveDelta(yaw: Float, strafe: Float, forward: Float, distance: Float): FloatArray {
        val fx = sin(yaw); val fz = -cos(yaw)
        val rx = cos(yaw); val rz = sin(yaw)
        return floatArrayOf((fx * forward + rx * strafe) * distance, (fz * forward + rz * strafe) * distance)
    }

    /** نگه‌داشتن بیننده درون تالار و دور از ستون‌ها و آتشدان‌ها. */
    fun resolve(x: Float, z: Float, stands: Boolean = true): FloatArray {
        var px = x.coerceIn(-7.3f, 7.3f)
        var pz = z.coerceIn(-13.2f, 13.2f)
        for (o in (if (stands) obstacles else fixedObstacles)) {
            val minD = o[2] + BODY_RADIUS
            val dx = px - o[0]; val dz = pz - o[1]
            val d2 = dx * dx + dz * dz
            if (d2 < minD * minD) {
                val d = kotlin.math.sqrt(d2)
                if (d < 1e-4f) { px = o[0] + minD; continue }
                px = o[0] + dx / d * minD
                pz = o[1] + dz / d * minD
            }
        }
        return floatArrayOf(px, pz)
    }
}

/** چیزهایی که در تخت جمشید با لمس، کارت راهنمای بی‌صدا دارند. */
object VrInfo {
    /** x, z, شعاع, ارتفاع, نوع (۰ ستون، ۱ لاماسو، ۲ آتشدان). */
    val spots: List<FloatArray> by lazy {
        VrHallLayout.columns.map { floatArrayOf(it[0], it[1], 0.55f, 6f, 0f) } +
            listOf(-4.4f, 4.4f).map { floatArrayOf(it, -12.6f, 0.75f, 2.6f, 1f) } +
            VrCharacters.ALTARS.map { floatArrayOf(it[0], it[1], 0.45f, 1.9f, 2f) }
    }

    /** در ویرانهٔ امروز: جای خالی تندیس‌ها (همان قالبِ [spots]، نوع ۳). */
    val emptySpots: List<FloatArray> by lazy {
        VrCharacters.STATUES.map { floatArrayOf(it[0], it[1], 0.55f, 2.6f, 3f) }
    }

    val cards = listOf(
        "ستون پارسی" to "تنهٔ باریک و شیاردار، پایهٔ زنگوله‌ای و سرستونی با دو جانور پشت‌به‌پشت که تیرهای سقف روی آن می‌نشست.",
        "لاماسو" to "نگهبان درگاه: تن گاو، بال عقاب و سر انسان. در دروازهٔ همهٔ ملت‌ها در تخت جمشید دیده می‌شود.",
        "آتشدان" to "آتشدان پلکانی. نگاره‌های شاهان هخامنشی آنان را در برابر آتش نشان می‌دهد. چیدمان اینجا بازسازی نمادین است.",
        "جای خالی" to "در «آن روز»ِ این تالار، اینجا تندیسی ایستاده بود. امروز جز سنگ و سکوت چیزی نمانده است."
    )

    /** نزدیک‌ترین برخورد پرتو با استوانهٔ ایستادهٔ یک جا: (شماره، فاصله) یا null؛ دورتر از ۹ متر نه. */
    fun hit(
        ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float,
        targets: List<FloatArray> = spots
    ): Pair<Int, Float>? {
        var best: Pair<Int, Float>? = null
        val a = dx * dx + dz * dz
        if (a < 1e-6f) return null
        targets.forEachIndexed { i, s ->
            val px = ox - s[0]; val pz = oz - s[1]
            val b = px * dx + pz * dz
            val disc = b * b - a * (px * px + pz * pz - s[2] * s[2])
            if (disc < 0f) return@forEachIndexed
            val t = (-b - kotlin.math.sqrt(disc)) / a
            val y = oy + dy * t
            if (t > 0f && t < 9f && y in 0f..s[3] && t < (best?.second ?: Float.MAX_VALUE)) best = i to t
        }
        return best
    }
}

/** نتیجهٔ نشانه‌گیری: نوع (لوح یا نقطهٔ کف)، شمارهٔ آن و فاصله روی پرتو. */
class VrPick(val kind: Int, val id: Int, val t: Float) {
    /** شناسهٔ یکتا برای ماشین توقف نگاه (لوح: ۰..۱۳؛ نقطه: ۱۰۰+شماره؛ بلور تم: ۱۵۰؛ نقطهٔ دلخواه کف: ۲۰۰). */
    val code: Int get() = when (kind) {
        KIND_SLOT -> id
        KIND_WAYPOINT -> 100 + id
        KIND_CARD -> CODE_CARD + id
        KIND_ALBUM -> CODE_ALBUM
        KIND_INFO -> 400 + id
        else -> CODE_ORB + id
    }

    companion object {
        const val KIND_SLOT = 1
        const val KIND_INFO = 9
        const val KIND_WAYPOINT = 2
        const val KIND_ORB = 3
        /** دکمهٔ روی کارت ترجمه (۰ = بلندگو، ۱ = دست‌خط). */
        const val KIND_CARD = 4
        const val KIND_ALBUM = 5
        const val CODE_ALBUM = 180
        const val CODE_ORB = 150
        const val CODE_CARD = 170
        const val CODE_FLOOR = 200
    }
}

/**
 * هندسهٔ کارت ترجمه زیر لوح و دو دکمهٔ روی آن (بلندگو = تلفظ، قلم = دست‌خط واژه).
 * هم رندرر (کشیدن و نشانه‌گیری) و هم نقاش بافت ([VrPainter]) از همین مقدارها استفاده می‌کنند تا آیکون‌ها
 * دقیقاً همان‌جایی باشند که نگاه/لمس آن‌ها را پیدا می‌کند. مختصات دکمه‌ها در بافت ۱۰۲۴×۵۱۲ است.
 */
object VrCard {
    /** اندازهٔ کارت در دنیا (متر)، شیب و ارتفاع مرکز و فاصله‌اش از دیوار. */
    const val WORLD_W = 2.4f
    const val WORLD_H = 1.2f
    const val TILT = 0.35f
    const val CENTER_Y = 0.78f
    const val WALL_OFFSET = 0.5f

    const val TEX_W = 1024f
    const val TEX_H = 512f

    const val BTN_SPEAKER = 0
    const val BTN_HANDWRITING = 1
    const val BTN_TRACE = 2
    const val BTN_COUNT = 3

    /** شعاع دکمه در بافت، و ضریب گشادگی ناحیهٔ لمس/نگاه (برای نشانه‌گیری راحت‌تر). */
    const val BTN_RADIUS = 62f
    const val HIT_SLOP = 1.35f
    const val BTN_CY = 96f
    private const val BTN_INSET = 100f

    fun buttonCx(index: Int): Float = when (index) {
        BTN_SPEAKER -> BTN_INSET
        BTN_HANDWRITING -> TEX_W - BTN_INSET
        else -> TEX_W - BTN_INSET - 2.3f * BTN_RADIUS   // مشق
    }

    /** مرکز دنیایی کارت. */
    fun center(s: VrHallLayout.Slot): FloatArray =
        floatArrayOf(s.cx + s.nx * WALL_OFFSET, CENTER_Y, s.cz + s.nz * WALL_OFFSET)

    /**
     * نقطهٔ برخورد پرتو با صفحهٔ کارت را به مختصات بافت (x, y، پیکسل) برمی‌گرداند؛ null اگر پرتو از پشت
     * بیاید یا کارت پشت بیننده باشد. خروجی: [texX, texY, t].
     */
    fun hitTexture(s: VrHallLayout.Slot, ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float): FloatArray? {
        val sinT = sin(TILT); val cosT = cos(TILT)
        val nx = s.nx * cosT; val ny = sinT; val nz = s.nz * cosT
        val denom = dx * nx + dy * ny + dz * nz
        if (denom >= -1e-4f) return null
        val c = center(s)
        val t = ((c[0] - ox) * nx + (c[1] - oy) * ny + (c[2] - oz) * nz) / denom
        if (t <= 0f) return null
        val px = ox + dx * t - c[0]
        val py = oy + dy * t - c[1]
        val pz = oz + dz * t - c[2]
        // راست و بالای کارت (همان ستون‌های ماتریس مدل در رندرر)
        val a = (px * s.rx + pz * s.rz) / WORLD_W
        val b = (px * (-s.nx * sinT) + py * cosT + pz * (-s.nz * sinT)) / WORLD_H
        return floatArrayOf((a + 0.5f) * TEX_W, (0.5f - b) * TEX_H, t)
    }

    /** دکمه‌ای که پرتو به آن می‌خورد (VrPick با KIND_CARD) یا null. */
    fun hitButton(s: VrHallLayout.Slot, ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float): VrPick? {
        val h = hitTexture(s, ox, oy, oz, dx, dy, dz) ?: return null
        val r = BTN_RADIUS * HIT_SLOP
        for (i in 0 until BTN_COUNT) {
            val ddx = h[0] - buttonCx(i)
            val ddy = h[1] - BTN_CY
            if (ddx * ddx + ddy * ddy <= r * r) return VrPick(VrPick.KIND_CARD, i, h[2])
        }
        return null
    }
}

object VrPicker {

    /** فاصلهٔ برخورد پرتو با لوح، یا −۱ اگر نخورد (یا از پشت دیده شود). */
    fun hitSlot(s: VrHallLayout.Slot, ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float): Float {
        val denom = dx * s.nx + dz * s.nz
        if (denom >= -1e-4f) return -1f
        val t = ((s.cx - ox) * s.nx + (s.cz - oz) * s.nz) / denom
        if (t <= 0f) return -1f
        val px = ox + dx * t - s.cx
        val py = oy + dy * t - s.cy
        val pz = oz + dz * t - s.cz
        val u = px * s.rx + pz * s.rz
        return if (abs(u) <= s.w / 2f && abs(py) <= s.h / 2f) t else -1f
    }

    /** فاصلهٔ برخورد پرتو با دایرهٔ روی کف، یا −۱. */
    fun hitWaypoint(w: VrHallLayout.Waypoint, ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float): Float {
        if (dy >= -1e-4f) return -1f
        val t = (0.02f - oy) / dy
        if (t <= 0f) return -1f
        val px = ox + dx * t - w.x
        val pz = oz + dz * t - w.z
        val r = VrHallLayout.WAYPOINT_RADIUS
        return if (px * px + pz * pz <= r * r) t else -1f
    }

    /** فاصلهٔ برخورد پرتو با بلور تم (کرهٔ شمارهٔ ۰)، یا −۱. */
    fun hitOrb(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float): Float =
        hitOrb(0, ox, oy, oz, dx, dy, dz)

    /** فاصلهٔ برخورد پرتو با بلور شمارهٔ [index] (کره)، یا −۱. */
    fun hitOrb(index: Int, ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float): Float {
        val o = VrHallLayout.orbs[index]
        val cx = o[0] - ox
        val cy = o[1] - oy
        val cz = o[2] - oz
        val tca = cx * dx + cy * dy + cz * dz
        if (tca <= 0f) return -1f
        val d2 = cx * cx + cy * cy + cz * cz - tca * tca
        val r = VrHallLayout.ORB_RADIUS
        if (d2 > r * r) return -1f
        val t = tca - sqrt(r * r - d2)
        return if (t > 0f) t else -1f
    }

    /** مثل [pick] ولی بلور تم را هم در نظر می‌گیرد. */
    fun pickWithOrb(
        ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float,
        withOrbs: Boolean = true, slotPresent: (Int) -> Boolean
    ): VrPick? {
        var best = pick(ox, oy, oz, dx, dy, dz, slotPresent)
        if (!withOrbs) return best
        for (i in 0 until VrHallLayout.ORB_COUNT) {
            val t = hitOrb(i, ox, oy, oz, dx, dy, dz)
            if (t > 0f && t < 12f && (best == null || t < best.t)) best = VrPick(VrPick.KIND_ORB, i, t)
        }
        return best
    }

    /**
     * نقطهٔ برخورد پرتو با کف (x, z) برای «رفتن با نگاه» در حالت عینک؛
     * null اگر به افق نزدیک است، زیادی نزدیک/دور است یا بیرون تالار می‌افتد.
     */
    fun floorPoint(
        ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float,
        minDist: Float = 1.4f, maxDist: Float = 11f
    ): FloatArray? {
        if (dy >= -0.10f) return null
        val t = -oy / dy
        if (t <= 0f) return null
        val x = ox + dx * t
        val z = oz + dz * t
        val hx = x - ox
        val hz = z - oz
        val hd = sqrt(hx * hx + hz * hz)
        if (hd < minDist || hd > maxDist) return null
        if (abs(x) > 7.3f || abs(z) > 13.2f) return null
        return floatArrayOf(x, z)
    }

    /**
     * نزدیک‌ترین هدف روی پرتو. [slotPresent] می‌گوید کدام لوح‌ها واقعاً در تالار هستند؛
     * نقطه‌ای که بیننده همین حالا روی آن ایستاده نادیده گرفته می‌شود.
     */
    fun pick(
        ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float,
        slotPresent: (Int) -> Boolean
    ): VrPick? {
        var best: VrPick? = null
        for (s in VrHallLayout.slots) {
            if (!slotPresent(s.index)) continue
            val t = hitSlot(s, ox, oy, oz, dx, dy, dz)
            if (t > 0f && t < 16f && (best == null || t < best.t)) best = VrPick(VrPick.KIND_SLOT, s.index, t)
        }
        val wps = VrHallLayout.waypoints
        for (i in wps.indices) {
            val w = wps[i]
            val ddx = w.x - ox; val ddz = w.z - oz
            if (ddx * ddx + ddz * ddz < 1.0f) continue
            val t = hitWaypoint(w, ox, oy, oz, dx, dy, dz)
            if (t > 0f && t < 14f && (best == null || t < best.t)) best = VrPick(VrPick.KIND_WAYPOINT, i, t)
        }
        return best
    }
}

/** ماشین «نگاه کن و صبر کن»: وقتی نگاه [durationMs] روی یک هدف بماند، یک بار فعال می‌شود. */
class VrDwell(private val durationMs: Long) {
    private var target = -1
    private var elapsed = 0L
    private var fired = false

    val progress: Float
        get() = if (target < 0 || fired || durationMs <= 0L) 0f else min(1f, elapsed / durationMs.toFloat())

    val currentTarget: Int get() = target

    /** true = همین الان فعال شد. [newTarget] = −۱ یعنی چیزی زیر نگاه نیست. */
    fun update(newTarget: Int, dtMs: Long): Boolean {
        if (newTarget != target) {
            target = newTarget; elapsed = 0L; fired = false
            return false
        }
        if (target < 0 || fired) return false
        elapsed += dtMs
        if (elapsed >= durationMs) {
            fired = true
            return true
        }
        return false
    }

    fun reset() { target = -1; elapsed = 0L; fired = false }
}

/** ضریب‌های اعوجاج بشکه‌ای عدسی عینک (همان منطق شیدر). */
object VrLens {
    fun k1(strength: Float): Float = 0.34f * strength
    fun k2(strength: Float): Float = 0.15f * strength

    /** ضریب نمونه‌برداری در فاصلهٔ شعاعی r² از مرکز. */
    fun scale(r2: Float, strength: Float): Float = 1f + k1(strength) * r2 + k2(strength) * r2 * r2

    /** میدان دید عمودی هر چشم؛ با اعوجاج بیشتر، میدان دید بازتر. */
    fun fovFor(strength: Float, vr: Boolean): Float =
        if (!vr) 70f else 75f + 25f * min(strength, 1f)
}

/** محتوای یک لوح. [scriptName] خالی = متن غیر باستانی (با فونت برنامه). */
class VrPanelSpec(
    val text: String,
    val scriptName: String,
    val fa: String = "",
    val en: String = "",
    val phonetic: String = "",
    /** از «کتیبه‌های من» (مثلاً فرستاده‌شده از بخش AR) */
    val mine: Boolean = false
)
