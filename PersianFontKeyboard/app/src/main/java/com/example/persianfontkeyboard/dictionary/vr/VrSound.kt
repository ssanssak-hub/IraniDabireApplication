package com.example.persianfontkeyboard.dictionary.vr

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * صدای تالار: قدم‌ها، باد و باران، رعد. همهٔ صداها در همین‌جا «ساخته» می‌شوند (بدون فایل صوتی)
 * و این فایل به اندروید وابسته نیست تا بشود آن را آزمون کرد؛ پخش با [VrAudio] است.
 */

/** قدم‌شمار: با هر [stride] متر راه رفتن یک قدم می‌دهد؛ قدم‌ها دقیقاً با حرکت دیده‌شده هم‌گام‌اند. */
class VrStepTracker {
    private var acc = 0f

    /** [dist] = جابه‌جایی افقی این فریم (متر). خروجی = تعداد قدم‌های تازه (معمولاً ۰ یا ۱). */
    fun advance(dist: Float, stride: Float): Int {
        if (dist <= 0f || stride < 0.05f) return 0
        acc += dist
        var n = 0
        while (acc >= stride && n < 2) { acc -= stride; n++ }
        if (acc > stride) acc = stride
        return n
    }

    fun reset() { acc = 0f }
}

object VrStepMath {
    /** طول گام در راه رفتن عادی و در سُرخوردن نرم تا نقطهٔ کف. */
    const val WALK_STRIDE = 0.8f
    const val GLIDE_STRIDE = 1.5f
    /** زیر این سرعت (م/ث) قدمی شمرده نمی‌شود (لرزش سر در هدست قدم حساب نمی‌شود). */
    const val MIN_SPEED = 0.25f
    /** جابه‌جایی بزرگ‌تر از این در یک فریم پرش آنی (Teleport) است، نه قدم. */
    const val MAX_JUMP = 1.5f

    /**
     * مرز قدم زدن و دویدن (متر بر ثانیه): کندتر = قدم زدن (کفش روی چوب)، این سرعت و بیشتر (متوسط و تند) = دویدن
     * (صدای دویدن روی برگ). برای جلوگیری از پریدن میان این دو، ورود به دویدن کمی بالاتر و خروج کمی پایین‌تر است.
     */
    const val RUN_SPEED = 1.3f
    const val RUN_ENTER = RUN_SPEED + 0.1f
    const val RUN_EXIT = RUN_SPEED - 0.1f
    /** هنگام دویدن در هر ثانیه حدود این‌قدر قدم برداشته می‌شود؛ پس تندتر دویدن = گام درازتر. */
    const val RUN_CADENCE = 3.1f

    /** دویدن؟ [wasRunning] = وضعیت پیشین (برای پسماند). */
    fun isRunning(speed: Float, wasRunning: Boolean): Boolean =
        if (wasRunning) speed >= RUN_EXIT else speed >= RUN_ENTER

    /** طول گام: در دویدن با سرعت بیشتر درازتر می‌شود تا شمارِ قدم‌ها در ثانیه به آهنگ دویدن برسد. */
    fun stride(base: Float, speed: Float, running: Boolean): Float =
        if (running) max(base, speed / RUN_CADENCE) else base

    /** آیا نقطهٔ (x, z) روی فرش است؟ فرش وسط تالار ±۱٫۴۵ متر پهنا دارد. */
    fun onCarpet(x: Float, z: Float): Boolean = abs(x) <= 1.45f && abs(z) <= 12.4f
}

/**
 * قدم‌های ضبط‌شده: «قدم زدن» (کفش روی چوب) و «دویدن» (روی برگ)؛ هر کدام چند نمونهٔ جدا از هم تا تکراری نشوند.
 * روی فرش، همان نمونه‌ها با نسخهٔ نرم‌تر و کم‌صداتر پخش می‌شوند. به اندروید وابسته نیست (آزمون‌پذیر).
 */
class VrStepSamples(walk: Array<FloatArray>, run: Array<FloatArray>) {
    private val walkStone = walk
    private val runStone = run
    private val walkCarpet = Array(walk.size) { muffled(walk[it]) }
    private val runCarpet = Array(run.size) { muffled(run[it]) }
    private var lastWalk = -1
    private var lastRun = -1

    val walkCount: Int get() = walkStone.size
    val runCount: Int get() = runStone.size

    /** نمونهٔ قدم؛ هیچ‌وقت دو بار پشت‌سرهم یک نمونه نیست. */
    fun pick(running: Boolean, onCarpet: Boolean, rnd: Random): FloatArray {
        val set = if (running) (if (onCarpet) runCarpet else runStone) else (if (onCarpet) walkCarpet else walkStone)
        if (set.isEmpty()) return FloatArray(0)
        var i = rnd.nextInt(set.size)
        val last = if (running) lastRun else lastWalk
        if (set.size > 1 && i == last) i = (i + 1 + rnd.nextInt(set.size - 1)) % set.size
        if (running) lastRun = i else lastWalk = i
        return set[i]
    }

    companion object {
        /** روی فرش صدا گرفته‌تر و کمی آهسته‌تر است. */
        fun muffled(a: FloatArray): FloatArray {
            val out = FloatArray(a.size)
            var lp = 0f
            for (i in a.indices) {
                lp += 0.28f * (a[i] - lp)
                out[i] = lp * 0.75f
            }
            return out
        }

        /**
         * قالب فایل: «VST1»، نرخ نمونه (int32)، شمار نمونه‌ها (int32)، و برای هر نمونه طول (int32) و
         * داده‌های int16 (همه little-endian). اگر نرخ با [rate] نخواند یا فایل خراب بود، null.
         */
        fun parse(input: java.io.InputStream, rate: Int): Array<FloatArray>? {
            return try {
                val bytes = input.readBytes()
                val bb = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                if (bytes.size < 12 || bb.get() != 'V'.code.toByte() || bb.get() != 'S'.code.toByte() ||
                    bb.get() != 'T'.code.toByte() || bb.get() != '1'.code.toByte()) return null
                if (bb.getInt() != rate) return null
                val count = bb.getInt()
                if (count !in 1..512) return null
                Array(count) {
                    val n = bb.getInt()
                    if (n < 0 || n * 2 > bb.remaining()) return null
                    FloatArray(n) { bb.getShort() / 32768f }
                }
            } catch (_: Throwable) {
                null
            }
        }
    }
}

/** نوع صدای یک قدم. */
enum class VrStepKind { STONE, CARPET, WET, SPLASH, SNOW, GRIT, DAMP }

/** ترکیب صدای یک قدم: سطح زیرپا + (اگر آب‌وهوا بخواهد) یک لایهٔ آب‌وهوایی. */
class VrStepMix(val base: VrStepKind, val baseGain: Float, val layer: VrStepKind?, val layerGain: Float)

object VrStepSounds {
    /**
     * صدای قدم برای هر آب‌وهوا. [exposure] = ۱ زیر آسمان باز، کمتر زیر سقف (باران زیر سقف
     * کمتر روی کف می‌ریزد، ولی هنوز شنیده می‌شود).
     */
    fun mix(weather: VrWeather, onCarpet: Boolean, exposure: Float): VrStepMix {
        val ex = exposure.coerceIn(0f, 1f)
        val base = if (onCarpet) VrStepKind.CARPET else VrStepKind.STONE
        val carpetK = if (onCarpet) 0.6f else 1f      // روی فرش خیسی و برف کمتر شنیده می‌شود
        return when (weather) {
            VrWeather.CLEAR -> VrStepMix(base, 1f, null, 0f)
            VrWeather.RAIN -> VrStepMix(base, 0.85f, VrStepKind.WET, 0.75f * ex * carpetK + 0.1f)
            VrWeather.STORM -> VrStepMix(base, 0.8f, VrStepKind.SPLASH, 0.95f * ex * carpetK + 0.1f)
            VrWeather.THUNDER -> VrStepMix(base, 0.8f, VrStepKind.SPLASH, 0.95f * ex * carpetK + 0.1f)
            VrWeather.SNOW -> VrStepMix(base, 0.5f, VrStepKind.SNOW, 0.95f * ex * carpetK + 0.1f)
            VrWeather.FOG -> VrStepMix(base, 0.75f, VrStepKind.DAMP, 0.6f)
            VrWeather.WIND -> VrStepMix(base, 0.9f, VrStepKind.GRIT, 0.55f * (0.5f + 0.5f * ex))
            VrWeather.SANDSTORM -> VrStepMix(base, 0.8f, VrStepKind.GRIT, 1f)
        }
    }
}

/** مشخصات صدای محیط (هر لایه ۰..۱) برای یک آب‌وهوا. */
class VrAmbienceMix(
    val rain: Float, val wind: Float, val rumble: Float, val grit: Float,
    val crackle: Float, val drops: Float, val lowpassHz: Float,
    /** آواز پرنده‌ها (روز و هوای آرام، زیر آسمان) و جیرجیرک (شب). */
    val birds: Float = 0f, val crickets: Float = 0f
) {
    companion object {
        /** [night] = ۰ روز .. ۱ نیمه‌شب (برای پرنده‌های روز و جیرجیرک‌های شب). */
        fun forWeather(w: VrWeather, exposure: Float, night: Float = 0f): VrAmbienceMix {
            val ex = exposure.coerceIn(0f, 1f)
            val nt = night.coerceIn(0f, 1f)
            // پرنده و جیرجیرک فقط جایی که آسمان باز است شنیده می‌شوند (زیر سقف چوبی خیلی کم)
            val openSky = ((ex - 0.3f) / 0.7f).coerceIn(0f, 1f)
            val birdsDay = openSky * (1f - nt) * (1f - nt)
            val cricketsNight = openSky * nt * nt
            // زیر سقف: باران و باد خفه‌تر و کم‌صداتر
            val cover = 0.55f + 0.45f * ex
            val lp = 2500f + 5500f * ex
            return when (w) {
                VrWeather.CLEAR -> VrAmbienceMix(0f, 0.04f, 0.03f, 0f, 0.12f, 0f, 9000f, 0.6f * birdsDay, 0.55f * cricketsNight)
                VrWeather.RAIN -> VrAmbienceMix(0.55f * cover, 0.08f, 0.05f, 0f, 0.03f, 0.5f * cover, lp)
                VrWeather.STORM -> VrAmbienceMix(0.8f * cover, 0.55f * cover, 0.2f, 0f, 0f, 0.4f * cover, lp)
                VrWeather.THUNDER -> VrAmbienceMix(0.9f * cover, 0.4f * cover, 0.3f, 0f, 0f, 0.55f * cover, lp)
                VrWeather.SNOW -> VrAmbienceMix(0f, 0.14f, 0.03f, 0f, 0.05f, 0f, 3500f)
                VrWeather.FOG -> VrAmbienceMix(0f, 0.06f, 0.16f, 0f, 0.04f, 0f, 2500f, 0.25f * birdsDay, 0.3f * cricketsNight)
                VrWeather.WIND -> VrAmbienceMix(0f, 0.7f * (0.7f + 0.3f * ex), 0.05f, 0.08f, 0f, 0f, 7000f, 0.15f * birdsDay, 0f)
                VrWeather.SANDSTORM -> VrAmbienceMix(0f, 0.85f, 0.14f, 0.5f, 0f, 0f, 6000f)
            }
        }
    }
}

/** خروجی خطی نرم: ورودی بزرگ را نرم می‌بُرد تا صدا نترکد. */
internal fun softClip(x: Float): Float = x / (1f + abs(x))

/** نمونه‌های آمادهٔ صدا (قدم‌ها و رعد). تک‌کاناله، بازهٔ −۱..۱؛ فقط یک‌بار ساخته می‌شود. */
class VrSoundBank(val rate: Int, seed: Long = 20261124L) {
    private val rnd = Random(seed)
    private val steps = HashMap<VrStepKind, Array<FloatArray>>()
    val thunder: Array<FloatArray>

    init {
        for (k in VrStepKind.values()) steps[k] = Array(5) { makeStep(k) }
        // رعد: ۰ نزدیک و تیز، ۱ میانه با غرش، ۲ دور و گرفته، ۳ دوتایی (دو غرش پشت هم)
        thunder = arrayOf(
            makeThunder(2.4f, crack = 1.3f, roll = 1.0f, attack = 14f, lowAlpha = 0.05f),
            makeThunder(3.6f, crack = 0.8f, roll = 1.15f, attack = 8f, lowAlpha = 0.035f),
            makeThunder(4.8f, crack = 0.0f, roll = 1.3f, attack = 2.6f, lowAlpha = 0.02f),
            makeDoubleThunder(4.2f)
        )
    }

    /** رعد مناسب فاصله: [strength] نزدیک به ۱ = نزدیک و تیز، نزدیک به ۰ = دور و گرفته. */
    fun thunderFor(strength: Float, variant: Int): FloatArray {
        val v = variant and Int.MAX_VALUE
        return when {
            strength >= 0.8f -> thunder[if (v % 2 == 0) 0 else 3]
            strength >= 0.55f -> thunder[if (v % 2 == 0) 1 else 3]
            else -> thunder[2]
        }
    }

    fun step(kind: VrStepKind, variant: Int): FloatArray {
        val v = steps[kind] ?: return FloatArray(0)
        return v[(variant and Int.MAX_VALUE) % v.size]
    }

    private fun noise(): Float = rnd.nextFloat() * 2f - 1f

    private fun normalize(a: FloatArray, peak: Float): FloatArray {
        var m = 0f
        for (v in a) m = max(m, abs(v))
        if (m > 1e-6f) { val g = peak / m; for (i in a.indices) a[i] *= g }
        return a
    }

    private fun seconds(s: Float): Int = (s * rate).toInt()

    private fun makeStep(kind: VrStepKind): FloatArray = when (kind) {
        VrStepKind.STONE -> stone()
        VrStepKind.CARPET -> carpet()
        VrStepKind.WET -> wet(0.22f, 28f, 0.55f)
        VrStepKind.SPLASH -> wet(0.32f, 16f, 0.9f)
        VrStepKind.SNOW -> crunch(0.2f, 7, 0.3f, 0.9f)
        VrStepKind.GRIT -> crunch(0.16f, 9, 0.55f, 0.7f)
        VrStepKind.DAMP -> damp()
    }

    /**
     * قدمِ کفش: دو ضربهٔ پشت‌سرهم، مثل راه رفتن واقعی. اول پاشنه می‌خورد (ضربهٔ قوی‌تر با تقِ کفش)، چند ده میلی‌ثانیه بعد
     * کف پا و پنجه «می‌افتد» (ضربهٔ نرم‌تر و کوتاه‌تر). [hard] = کف سخت (سنگ): تق روشن‌تر؛ فرش: ضربه‌های گرفته و نرم.
     * هر نمونه کمی فرق دارد (فاصلهٔ پاشنه تا پنجه، بسامد ضربه، روشنی) تا قدم‌ها تکراری نشوند.
     */
    private fun shoeStep(hard: Boolean): FloatArray {
        val out = FloatArray(seconds(if (hard) 0.26f else 0.24f))
        val heelF = 58f + rnd.nextFloat() * 30f
        val toeF = 105f + rnd.nextFloat() * 45f
        val toeDelay = 0.082f + rnd.nextFloat() * 0.03f
        val toeGain = (if (hard) 0.55f else 0.42f) * (0.85f + 0.3f * rnd.nextFloat())
        val body = 320f + rnd.nextFloat() * 260f           // طنین کفشِ چرمی
        val alpha = if (hard) 0.40f + 0.1f * rnd.nextFloat() else 0.07f + 0.04f * rnd.nextFloat()
        val heelDecay = if (hard) 58f else 34f
        val toeDecay = if (hard) 74f else 44f
        var lp = 0f
        var scuffLp = 0f
        for (i in out.indices) {
            val t = i / rate.toFloat()
            val n = noise()
            lp += alpha * (n - lp)
            scuffLp += 0.12f * (n - scuffLp)
            // سرخوردن کوتاه کف کفش درست پیش از پاشنه
            val scuff = scuffLp * 0.09f * (if (t < 0.018f) t / 0.018f else exp(-(t - 0.018f) * 60f))
            // پاشنه
            val hEnv = (1f - exp(-t * 1100f)) * exp(-t * heelDecay)
            var x = (lp * (if (hard) 1.7f else 2.8f) + sin(2.0 * PI * heelF * t).toFloat() * 0.95f) * hEnv
            x += sin(2.0 * PI * body * t).toFloat() * (if (hard) 0.2f else 0.1f) * exp(-t * 75f)
            if (hard) x += (n - lp) * 0.5f * exp(-t * 140f)       // تق تیز کفش روی سنگ
            // پنجه
            val tt = t - toeDelay
            if (tt > 0f) {
                val tEnv = (1f - exp(-tt * 1400f)) * exp(-tt * toeDecay)
                x += (lp * (if (hard) 1.3f else 2.0f) + sin(2.0 * PI * toeF * tt).toFloat() * 0.6f) * tEnv * toeGain
                if (hard) x += (n - lp) * 0.22f * exp(-tt * 160f)
            }
            out[i] = x + scuff
        }
        return normalize(out, if (hard) 0.9f else 0.78f)
    }

    private fun stone(): FloatArray = shoeStep(true)

    private fun carpet(): FloatArray = shoeStep(false)

    /** کف خیس: پاشیدن آب بعد از ضربه؛ [dur] درازا، [decay] سرعت محو شدن، [amp] شدت پاشش. */
    private fun wet(dur: Float, decay: Float, amp: Float): FloatArray {
        val out = FloatArray(seconds(dur))
        val f0 = 100f + rnd.nextFloat() * 40f
        val plink = 1500f + rnd.nextFloat() * 1500f
        var lp = 0f
        for (i in out.indices) {
            val t = i / rate.toFloat()
            val n = noise()
            lp += 0.6f * (n - lp)
            val splash = (n - lp) * (1f - exp(-t * 600f)) * exp(-t * decay) * amp
            val thump = sin(2.0 * PI * f0 * t).toFloat() * 0.5f * exp(-t * 40f)
            val plink1 = sin(2.0 * PI * plink * t).toFloat() * 0.15f * exp(-t * 140f)
            out[i] = splash + thump + plink1 + lp * 0.2f * exp(-t * 60f)
        }
        return normalize(out, 0.85f)
    }

    /** برف و شن: چند جرقهٔ ریز پشت هم (خرچ‌خرچ). [alpha] = روشنی صدای هر جرقه. */
    private fun crunch(dur: Float, clicks: Int, alpha: Float, amp: Float): FloatArray {
        val out = FloatArray(seconds(dur))
        val thumpF = 85f + rnd.nextFloat() * 25f
        for (i in out.indices) {
            val t = i / rate.toFloat()
            out[i] = sin(2.0 * PI * thumpF * t).toFloat() * 0.3f * exp(-t * 45f)
        }
        for (c in 0 until clicks) {
            val start = (rnd.nextFloat() * (out.size * 0.75f)).toInt()
            val len = seconds(0.006f + rnd.nextFloat() * 0.008f)
            val g = (0.3f + rnd.nextFloat() * 0.7f) * amp
            var lp = 0f
            for (j in 0 until len) {
                val idx = start + j
                if (idx >= out.size) break
                val n = noise()
                lp += alpha * (n - lp)
                out[idx] += lp * g * exp(-(j / rate.toFloat()) * 500f) * 2f
            }
        }
        return normalize(out, 0.8f)
    }

    /** مه: ضربهٔ گرفته و نمناک. */
    private fun damp(): FloatArray {
        val out = FloatArray(seconds(0.2f))
        var lp = 0f
        for (i in out.indices) {
            val t = i / rate.toFloat()
            lp += 0.05f * (noise() - lp)
            out[i] = lp * 4f * exp(-t * 22f) + sin(2.0 * PI * 70.0 * t).toFloat() * 0.6f * exp(-t * 26f)
        }
        return normalize(out, 0.7f)
    }

    /**
     * رعد: ترق تیز (اگر [crack] > ۰) و بعد غرش که آرام آرام خاموش می‌شود. [attack] هرچه کمتر، غرش دورتر و آهسته‌تر شروع می‌شود؛
     * [lowAlpha] تیره‌بودن غرش (کمتر = دورتر و گرفته‌تر).
     */
    private fun makeThunder(dur: Float, crack: Float, roll: Float, attack: Float, lowAlpha: Float): FloatArray {
        val out = FloatArray(seconds(dur))
        var lp = 0f
        var lp2 = 0f
        var hp = 0f
        val ph = rnd.nextFloat() * 6.28f
        val ph2 = rnd.nextFloat() * 6.28f
        for (i in out.indices) {
            val t = i / rate.toFloat()
            val n = noise()
            hp += 0.25f * (n - hp)
            val cr = (n - hp) * exp(-t * 16f) * crack
            lp += lowAlpha * (n - lp)
            lp2 += lowAlpha * 0.35f * (n - lp2)
            val rollEnv = (1f - exp(-t * attack)) * exp(-t * (3.2f / dur * 1.6f)) *
                (0.6f + 0.25f * sin(2.0 * PI * 3.1 * t + ph).toFloat() + 0.15f * sin(2.0 * PI * 7.3 * t + ph2).toFloat())
            out[i] = cr * 0.9f + lp * 5.5f * roll * rollEnv + lp2 * 9f * roll * rollEnv
        }
        return normalize(out, 0.95f)
    }

    /** رعد دوتایی: یک ترق و غرش، و کمی بعد غرشی دیگر. */
    private fun makeDoubleThunder(dur: Float): FloatArray {
        val a = makeThunder(dur, crack = 1.0f, roll = 1.0f, attack = 10f, lowAlpha = 0.04f)
        val b = makeThunder(dur * 0.75f, crack = 0.5f, roll = 1.1f, attack = 5f, lowAlpha = 0.03f)
        val out = FloatArray(a.size)
        val off = seconds(0.55f)
        for (i in out.indices) {
            val j = i - off
            out[i] = a[i] * 0.85f + (if (j >= 0 && j < b.size) b[j] * 0.8f else 0f)
        }
        return normalize(out, 0.95f)
    }
}

/**
 * صدای پیوستهٔ محیط (باد، باران، غرش دور، شن، ترق‌تروق مشعل). هر بلوک نمونه از روی نویز فیلترشده ساخته می‌شود؛
 * شدت هر لایه با مقدار هدف نرم عوض می‌شود تا با عوض شدن آب‌وهوا صدا آرام جایگزین شود. تندباد از همان
 * [VrEnvMath.gust] می‌آید که رندرر هم برای شعله‌ها و ذره‌ها می‌خواند، پس باد دیده‌شده و صدایش هم‌زمان‌اند.
 */
class VrAmbience(private val rate: Int, seed: Long = 99L) {
    @Volatile private var target = VrAmbienceMix.forWeather(VrWeather.CLEAR, 1f)

    private var rain = 0f; private var wind = 0f; private var rumble = 0f
    private var grit = 0f; private var crackle = 0f; private var drops = 0f; private var lpHz = 9000f
    private var birds = 0f; private var crickets = 0f
    // آواز پرنده: چند نُتِ کوتاه با شیب بسامد؛ جیرجیرک: دو حشرهٔ پالسی
    private var birdPhase = 0f; private var birdF = 3000f; private var birdSlope = 0f; private var birdEnv = 0f
    private var birdNotes = 0; private var birdGap = 0
    private var cricketPhaseA = 0f; private var cricketPhaseB = 0f

    private var rng = (seed.toInt() or 1)
    private var rainHp = 0f; private var rainLp = 0f
    private var svfLow = 0f; private var svfBand = 0f
    private var rumbleLp = 0f; private var gritLp = 0f; private var masterLp = 0f
    private var crackEnv = 0f
    private val pingPhase = FloatArray(4)
    private val pingInc = FloatArray(4)
    private val pingEnv = FloatArray(4)
    private var pingNext = 0

    fun setWeather(w: VrWeather, exposure: Float, night: Float = 0f) {
        target = VrAmbienceMix.forWeather(w, exposure, night)
    }

    private fun noise(): Float {
        rng = rng xor (rng shl 13)
        rng = rng xor (rng ushr 17)
        rng = rng xor (rng shl 5)
        return (rng and 0xFFFFFF) / 8388607.5f - 1f
    }

    private fun rand01(): Float = (noise() + 1f) * 0.5f

    private var scratchW = FloatArray(0)
    private var scratchC = FloatArray(0)
    private var windLp = 0f

    /** همهٔ لایه‌ها جمع‌شده در [out] (برای آزمون و پخش ساده). */
    fun render(out: FloatArray, n: Int, t: Float) {
        if (scratchW.size < n) { scratchW = FloatArray(n); scratchC = FloatArray(n) }
        render3(out, scratchW, scratchC, n, t)
        for (i in 0 until n) out[i] = softClip(out[i] + scratchW[i] + scratchC[i])
    }

    /**
     * لایه‌ها جدا: [out] = باران، غرش، شن، چکه؛ [windOut] = سوت باد (از سمت در می‌آید)؛ [crackOut] = مشعل‌ها.
     * هر منبع را [VrAudio] جداگانه جهت‌دار می‌کند. [t] = ساعت مشترک با رندرر (ثانیه).
     */
    fun render3(out: FloatArray, windOut: FloatArray, crackOut: FloatArray, n: Int, t: Float) {
        val tg = target
        // نزدیک‌شدن نرم به هدف (حدود ۱ ثانیه برای هر بلوک ۲۳ میلی‌ثانیه‌ای)
        val k = 0.03f
        rain += (tg.rain - rain) * k; wind += (tg.wind - wind) * k; rumble += (tg.rumble - rumble) * k
        grit += (tg.grit - grit) * k; crackle += (tg.crackle - crackle) * k; drops += (tg.drops - drops) * k
        lpHz += (tg.lowpassHz - lpHz) * k
        birds += (tg.birds - birds) * k; crickets += (tg.crickets - crickets) * k

        val dtS = 1f / rate
        val gust = VrEnvMath.gust(t)
        val gustMod = 0.35f + 0.65f * gust
        // فرکانس مرکزی سوت باد با تندباد بالا می‌رود
        val fc = 320f + 520f * gust + 90f * sin(t * 1.9f)
        val svfF = (2.0 * sin(PI * fc / rate)).toFloat()
        val mAlpha = (lpHz / (lpHz + rate / 6.2831853f)).coerceIn(0.02f, 0.95f)
        val dropRate = drops * 14f * dtS      // احتمال قطره در هر نمونه

        for (i in 0 until n) {
            val nz = noise()
            var wv = 0f
            var ck = 0f

            // باران: نویز میان‌بالا
            rainHp += 0.18f * (nz - rainHp)
            val rh = nz - rainHp
            rainLp += 0.55f * (rh - rainLp)
            var s = rainLp * rain * 0.9f

            // سوت باد: فیلتر باریک شناور
            svfLow += svfF * svfBand
            val high = nz - svfLow - 0.14f * svfBand
            svfBand += svfF * high
            wv = softClip(svfBand * 2.4f) * wind * gustMod * 0.75f

            // غرش دور
            rumbleLp += 0.02f * (nz - rumbleLp)
            s += rumbleLp * rumble * 7f

            // شن و گرد و غبار
            gritLp += 0.5f * (nz - gritLp)
            s += (nz - gritLp) * grit * (0.4f + 0.6f * gust) * 0.9f

            // ترق‌تروق مشعل
            if (crackle > 0.001f && rand01() < 0.0006f * (0.4f + crackle * 6f)) crackEnv = 0.3f + 0.5f * rand01()
            crackEnv *= 0.9f
            ck = nz * crackEnv * crackle * 2.5f

            // چکه‌های باران: پینگ‌های ریز
            if (dropRate > 0f && rand01() < dropRate) {
                val j = pingNext; pingNext = (pingNext + 1) and 3
                pingPhase[j] = 0f
                pingInc[j] = (2.0 * PI * (1400f + rand01() * 2800f) / rate).toFloat()
                pingEnv[j] = 0.12f + 0.12f * rand01()
            }
            for (j in 0 until 4) {
                if (pingEnv[j] > 0.001f) {
                    s += sin(pingPhase[j]) * pingEnv[j]
                    pingPhase[j] += pingInc[j]
                    pingEnv[j] *= 0.995f
                }
            }

            // آواز پرنده‌ها
            if (birds > 0.005f) {
                if (birdEnv < 0.002f) {
                    if (birdNotes > 0) {
                        if (birdGap > 0) birdGap--
                        else {
                            birdF = 2400f + rand01() * 3000f
                            birdSlope = (rand01() - 0.35f) * 5f
                            birdEnv = 0.22f + 0.2f * rand01()
                            birdNotes--
                            birdGap = (rate * (0.05f + 0.06f * rand01())).toInt()
                        }
                    } else if (rand01() < 0.55f / rate) {
                        birdNotes = 2 + (rand01() * 4f).toInt()
                        birdGap = 0
                    }
                }
                if (birdEnv > 0.002f) {
                    s += sin(birdPhase) * birdEnv * birds * 0.5f
                    birdPhase += (2.0 * PI * birdF / rate).toFloat()
                    if (birdPhase > 6.2831853f) birdPhase -= 6.2831853f
                    birdF += birdSlope * 0.9f
                    birdEnv *= 0.99825f
                }
            }
            // جیرجیرک شب
            if (crickets > 0.005f) {
                val ct = t + i * dtS
                val gateA = if (sin(ct * 2.0f * 3.1416f * 2.7f) > -0.15f) 1f else 0f
                val pulseA = if (sin(ct * 2.0f * 3.1416f * 31f) > 0.2f) 1f else 0f
                val gateB = if (sin(ct * 2.0f * 3.1416f * 1.9f + 1.4f) > 0f) 1f else 0f
                val pulseB = if (sin(ct * 2.0f * 3.1416f * 26f) > 0.25f) 1f else 0f
                cricketPhaseA += (2.0 * PI * 4300f / rate).toFloat()
                cricketPhaseB += (2.0 * PI * 3700f / rate).toFloat()
                if (cricketPhaseA > 6.2831853f) cricketPhaseA -= 6.2831853f
                if (cricketPhaseB > 6.2831853f) cricketPhaseB -= 6.2831853f
                s += (sin(cricketPhaseA) * gateA * pulseA * 0.05f + sin(cricketPhaseB) * gateB * pulseB * 0.04f) * crickets
            }

            masterLp += mAlpha * (s - masterLp)
            out[i] = softClip(masterLp * 1.2f)
            windLp += mAlpha * (wv - windLp)
            windOut[i] = softClip(windLp * 1.2f)
            crackOut[i] = ck
        }
    }
}

/**
 * صدای نفس: وقتی بیننده ایستاده نفس آرام و آهسته (حدود هر ۵ ثانیه)، و وقتی راه می‌رود نفس‌نفس تند و پرصداتر.
 * «خستگی» با راه رفتن آرام آرام بالا می‌رود (حدود ۶ ثانیه) و بعد از ایستادن آرام آرام فرو می‌نشیند (حدود ۷ ثانیه)؛
 * پس بعد از چند قدم تند، نفس‌نفس چند ثانیه می‌ماند و بعد آرام می‌شود. صدا از نویز فیلترشده ساخته می‌شود:
 * دم کوتاه‌تر و آرام‌تر، بازدم بلندتر و پرصداتر؛ نفس‌نفس روشن‌تر و کمی خش‌دار.
 */
class VrBreath(private val rate: Int, seed: Int = 424242) {
    private var rng = seed or 1
    private var phase = 0f
    private var effort = 0f
    private var env = 0f
    private var svfLow = 0f
    private var svfBand = 0f
    private var lp = 0f

    /** ۰ = آرام .. ۱ = نفس‌نفس. */
    val effortNow: Float get() = effort

    private fun noise(): Float {
        rng = rng xor (rng shl 13)
        rng = rng xor (rng ushr 17)
        rng = rng xor (rng shl 5)
        return (rng and 0xFFFFFF) / 8388607.5f - 1f
    }

    /** [n] نمونهٔ تک‌کاناله در [out]؛ [moving] = بیننده در حال راه رفتن است. خروجی بازهٔ −۱..۱. */
    fun render(out: FloatArray, n: Int, moving: Boolean) {
        val dt = n.toFloat() / rate
        effort = if (moving) min(1f, effort + dt / 6f) else max(0f, effort - dt / 7f)
        val period = 5.0f - 3.95f * effort                 // ۵ ثانیه (آرام) .. ۱٫۰۵ ثانیه (نفس‌نفس)
        val gain = 0.05f + 0.27f * effort
        val fc = 650f + 1250f * effort
        val f = (2.0 * sin(PI * fc / rate)).toFloat()
        val inhale = 0.42f
        val step = 1f / (period * rate)
        for (i in 0 until n) {
            phase += step
            if (phase >= 1f) phase -= 1f
            val target = if (phase < inhale) {
                val k = phase / inhale
                0.65f * Math.pow(sin(PI * k), 1.4).toFloat()
            } else {
                val k = (phase - inhale) / (1f - inhale)
                0.95f * Math.pow(sin(PI * k), 1.1).toFloat()
            }
            env += 0.01f * (target - env)
            val nz = noise()
            svfLow += f * svfBand
            val high = nz - svfLow - 0.35f * svfBand
            svfBand += f * high
            lp += 0.3f * (nz - lp)
            val body = svfBand * 1.9f + (nz - lp) * 0.35f * effort
            out[i] = softClip(body * env * gain * 3f)
        }
    }
}

/**
 * صدای نفس از روی دو ضبط واقعی: «نفس کشیدن» (آرام، پیوسته و تکرارشونده هنگام ایستادن) و «نفس‌نفس زدن»
 * (هنگام راه رفتن تند؛ یک دنبالهٔ ضبط‌شده که از نفس‌نفس شدید شروع می‌شود و آرام‌آرام فرو می‌نشیند).
 * نمونه‌ها را [VrBreathSamples] از فایل‌های mp3 می‌خواند؛ این کلاس به اندروید وابسته نیست تا آزمون‌پذیر باشد.
 * بلندی نفس جدا از بلندی قدم و محیط است و در [VrAudio.breathVolume] تنظیم می‌شود.
 */
class VrSampleBreath(private val rate: Int, calm: FloatArray, pant: FloatArray) {
    private val calm = prepareLoop(calm, rate, 0.5f, 0.8f)
    private val pant = normalized(pant, 0.9f)
    private var effort = 0f
    private var calmPos = 0
    private var calmEnv = 0f
    /** جای پخش دنبالهٔ نفس‌نفس؛ −۱ = در حال پخش نیست. */
    private var pantPos = -1
    private var pantStart = 0
    private val skip = (PANT_SKIP_S * rate).toInt()

    /** ۰ = آرام .. ۱ = نفس‌نفس. */
    val effortNow: Float get() = effort

    /** آیا دنبالهٔ نفس‌نفس هم‌اکنون پخش می‌شود؟ (برای آزمون) */
    val panting: Boolean get() = pantPos >= 0

    fun render(out: FloatArray, n: Int, moving: Boolean) {
        val dt = n.toFloat() / rate
        effort = if (moving) min(1f, effort + dt / 3f) else max(0f, effort - dt / 7f)
        if (pant.isNotEmpty()) {
            val canStart = pantPos < 0 && effort >= PANT_START_EFFORT
            // اگر هنوز دنبالهٔ قبلی در بخش آرامِ پایانش است و دوباره تند راه می‌رود، از نو شروع می‌شود
            val canRestart = pantPos >= 0 && moving && effort >= 0.6f && pantPos > pant.size * 0.4f
            if (canStart || canRestart) {
                pantStart = skip.coerceIn(0, pant.size - 1)
                pantPos = pantStart
            }
        }
        val calmTarget = 0.55f * (1f - 0.8f * effort)
        val fadeIn = max(1, (0.06f * rate).toInt())
        val fadeOut = max(1, rate)
        for (i in 0 until n) {
            calmEnv += 0.0005f * (calmTarget - calmEnv)
            var s = 0f
            if (calm.isNotEmpty()) {
                s = calm[calmPos] * calmEnv
                calmPos++
                if (calmPos >= calm.size) calmPos = 0
            }
            if (pantPos >= 0) {
                val fi = min(1f, (pantPos - pantStart).toFloat() / fadeIn)
                val fo = min(1f, (pant.size - pantPos).toFloat() / fadeOut)
                s += pant[pantPos] * fi * fo
                pantPos++
                if (pantPos >= pant.size) pantPos = -1
            }
            out[i] = softClip(s)
        }
    }

    companion object {
        /** ابتدای ضبط نفس‌نفس چند ثانیه سکوت دارد؛ از همان‌جا که صدا شروع می‌شود پخش کن. */
        const val PANT_SKIP_S = 1.4f
        const val PANT_START_EFFORT = 0.35f

        fun normalized(a: FloatArray, peak: Float): FloatArray {
            var m = 0f
            for (v in a) m = max(m, abs(v))
            val out = a.copyOf()
            if (m > 1e-6f) { val g = peak / m; for (i in out.indices) out[i] *= g }
            return out
        }

        /** نمونه را بلند می‌کند و با محو‌کردنِ انتها در ابتدا بی‌درز تکرارشونده می‌کند. */
        fun prepareLoop(a: FloatArray, rate: Int, fadeSeconds: Float, peak: Float): FloatArray {
            val x = normalized(a, peak)
            val f = (fadeSeconds * rate).toInt()
            if (f <= 0 || x.size < f * 3) return x
            val out = FloatArray(x.size - f)
            for (i in out.indices) out[i] = x[i]
            for (i in 0 until f) {
                val w = i.toFloat() / f
                out[i] = x[i] * w + x[x.size - f + i] * (1f - w)
            }
            return out
        }
    }
}

/** جهت و بلندی صدا نسبت به بیننده: باد از سمت در، مشعل از نزدیک‌ترین مشعل. */
object VrSpatial {
    /** −۱ (چپ) .. ۱ (راست) برای منبعی در (sx, sz) وقتی بیننده در (lx, lz) رو به (fx, fz) است. */
    fun pan(lx: Float, lz: Float, fx: Float, fz: Float, sx: Float, sz: Float): Float {
        val dx = sx - lx; val dz = sz - lz
        val dl = kotlin.math.sqrt(dx * dx + dz * dz)
        if (dl < 0.3f) return 0f
        val fl = kotlin.math.sqrt(fx * fx + fz * fz)
        if (fl < 1e-4f) return 0f
        val rx = -fz / fl; val rz = fx / fl      // راست بیننده (همان قاعدهٔ نقشه و HUD)
        return ((dx * rx + dz * rz) / dl).coerceIn(-1f, 1f)
    }

    fun gain(dist: Float, ref: Float = 6f): Float = ref / (ref + dist)

    /** نزدیک‌ترین مشعل به (x, z): [x, z, فاصله]. */
    fun nearestTorch(x: Float, z: Float): FloatArray {
        var bx = 0f; var bz = 0f; var bd = Float.MAX_VALUE
        for (l in VrHallLayout.lights) {
            val d = kotlin.math.sqrt((l[0] - x) * (l[0] - x) + (l[2] - z) * (l[2] - z))
            if (d < bd) { bd = d; bx = l[0]; bz = l[2] }
        }
        return floatArrayOf(bx, bz, bd)
    }
}

/** پژواک تالار: دو خط تأخیر استریو با بازخورد و فیلتر نرم؛ روی قدم‌ها و رعد. */
class VrEcho(rate: Int) {
    private val dl = (0.113f * rate).toInt().coerceAtLeast(2)
    private val dr = (0.171f * rate).toInt().coerceAtLeast(2)
    private val bufL = FloatArray(dl)
    private val bufR = FloatArray(dr)
    private var iL = 0
    private var iR = 0
    private var lpL = 0f
    private var lpR = 0f
    @Volatile var wet = 0.2f
    var feedback = 0.38f

    /** [bus] استریوی درهم‌تنیده؛ پژواک روی همان جمع می‌شود. */
    fun process(bus: FloatArray, frames: Int) {
        val w = wet.coerceIn(0f, 0.6f)
        for (i in 0 until frames) {
            val l = bus[2 * i]; val r = bus[2 * i + 1]
            val el = bufL[iL]; val er = bufR[iR]
            lpL += 0.45f * (el - lpL); lpR += 0.45f * (er - lpR)
            bufL[iL] = l + feedback * lpR
            bufR[iR] = r + feedback * lpL
            iL = (iL + 1) % dl; iR = (iR + 1) % dr
            bus[2 * i] = l + w * el
            bus[2 * i + 1] = r + w * er
        }
    }
}
