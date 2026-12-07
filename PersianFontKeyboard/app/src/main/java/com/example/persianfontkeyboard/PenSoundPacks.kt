package com.example.persianfontkeyboard

import android.content.Context
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * بسته‌های صدای آمادهٔ درون برنامه: با یک ضربه روی همهٔ قلم‌ها اعمال می‌شوند.
 *
 * هر بسته یک «صدای پیش‌فرضِ همهٔ قلم‌ها» می‌سازد (صدای اصلی + صدای شروع و پایان ضربه + چند نمونهٔ تصادفی).
 * قلم‌هایی که صدای مخصوص خودشان دارند دست‌نخورده می‌مانند، مگر اینکه کاربر «جایگزینی همه» را بزند.
 *
 * هیچ فایل صوتی داخل اپ نمی‌ماند؛ صداها هنگام اعمال با کد ساخته می‌شوند (مثل [PenSoundSynth]) و مثل صداهای
 * خود کاربر ثبت می‌شوند، پس با ویرایش، بسته‌ها، پشتیبان و پروژه کاملاً سازگارند.
 */
object PenSoundPacks {

    enum class Pack(val fa: String, val en: String, val descFa: String, val descEn: String) {
        KIDS(
            "🧸 کودکانه", "🧸 Kids",
            "نت‌های شادِ ماریمبا؛ هر ضربه یک نت تصادفی، با «پیپ» هنگام گذاشتن و «تینگ» هنگام برداشتن",
            "Cheerful marimba notes, a random one per stroke, with a “pip” at the start and a “ting” at the end"
        ),
        NATURE(
            "🌿 طبیعت", "🌿 Nature",
            "خش‌خش برگ هنگام کشیدن، جیک‌جیک پرنده هنگام گذاشتن و قطرهٔ آب هنگام برداشتن",
            "Leaf rustle while drawing, a bird chirp at the start and a water drop at the end"
        ),
        RADIO(
            "📻 رادیو قدیمی", "📻 Old radio",
            "پارازیت رادیو لامپی، بیپ تنظیم ایستگاه هنگام گذاشتن و «تق» رله هنگام برداشتن",
            "Tube-radio static, a tuning bleep at the start and a relay click at the end"
        )
    }

    private const val SR = 44100

    private class Spec(
        val base: PenSound,
        val main: File,
        val start: File?,
        val end: File?,
        val variants: List<File>
    )

    /**
     * بسته را برای همهٔ قلم‌ها اعمال می‌کند. روی نخ پس‌زمینه صدا بزنید (ساخت صداها کمی زمان می‌برد).
     * با [replaceOwn] = true صدای مخصوص تک‌تک قلم‌ها پاک می‌شود تا همه فقط صدای بسته را داشته باشند.
     * خروجی false یعنی ساخت یا ثبت صدا ناموفق بود (و چیزی عوض نشده است).
     */
    fun apply(ctx: Context, pack: Pack, replaceOwn: Boolean): Boolean {
        val app = ctx.applicationContext
        val temps = ArrayList<File>()
        try {
            val spec = build(app, pack, temps) ?: return false
            val installed = PenSoundStore.installSet(
                app, PenSoundStore.DEFAULT_ID, AppLang.t(pack.fa, pack.en),
                spec.base, spec.main, spec.start, spec.end, spec.variants
            ) ?: return false
            if (replaceOwn) PenSoundStore.removeAllExcept(app, installed.penId)
            return true
        } catch (_: Throwable) {
            return false
        } finally {
            for (f in temps) runCatching { f.delete() }
        }
    }

    private fun base(label: String, mode: PenSoundMode, volume: Float, fadeMs: Int, jitter: Float,
                     speed: Boolean = false, pressure: Boolean = false): PenSound =
        PenSound(
            penId = PenSoundStore.DEFAULT_ID, file = "", label = label, durationMs = 0L,
            volume = volume, mode = mode, fadeOutMs = fadeMs,
            speedReactive = speed, pressureReactive = pressure, pitchJitter = jitter
        )

    private fun build(app: Context, pack: Pack, temps: MutableList<File>): Spec? {
        fun file(pcm: FloatArray, tag: String, gain: Float): File {
            val f = File(app.cacheDir, "pack_${tag}_${System.nanoTime()}.wav")
            PenSoundMixer.writeWav(f, shorts(pcm, gain), SR, 1)
            temps.add(f)
            return f
        }
        val label = AppLang.t(pack.fa, pack.en)
        return when (pack) {
            Pack.KIDS -> Spec(
                base(label, PenSoundMode.ONCE, 0.9f, 120, 0.05f),
                file(marimba(523.25, 0.6f), "k0", 0.8f),
                file(pip(), "kpip", 0.6f),
                file(ting(), "kting", 0.6f),
                listOf(
                    file(marimba(659.25, 0.6f), "k1", 0.8f),
                    file(marimba(783.99, 0.6f), "k2", 0.8f),
                    file(marimba(880.0, 0.6f), "k3", 0.8f)
                )
            )
            Pack.NATURE -> Spec(
                base(label, PenSoundMode.LOOP, 0.85f, 260, 0.03f, speed = true),
                file(rustle(11, 1.6f), "n0", 0.7f),
                file(chirp(), "nchirp", 0.55f),
                file(drop(), "ndrop", 0.6f),
                listOf(file(rustle(23, 1.4f), "n1", 0.7f), file(rustle(37, 1.8f), "n2", 0.7f))
            )
            Pack.RADIO -> Spec(
                base(label, PenSoundMode.LOOP, 0.8f, 200, 0f, pressure = true),
                file(staticNoise(5, 1.6f), "r0", 0.6f),
                file(tuneBleep(), "rbleep", 0.55f),
                file(relayClick(), "rclick", 0.6f),
                listOf(file(staticNoise(9, 1.6f), "r1", 0.6f))
            )
        }
    }

    // ------------------------------------------------------------ ابزار

    /** نرمال‌سازی به قلهٔ [gain] و تبدیل به PCM شانزده‌بیتی. */
    private fun shorts(f: FloatArray, gain: Float): ShortArray {
        var peak = 1e-6f
        for (v in f) { val a = if (v < 0f) -v else v; if (a > peak) peak = a }
        val k = gain / peak
        return ShortArray(f.size) { (f[it] * k * 32767f).toInt().coerceIn(-32768, 32767).toShort() }
    }

    /** نرم‌کردن دو سر صدا تا هنگام تکرار یا قطع، «تق» ناخواسته نیاید. */
    private fun softEdges(x: FloatArray, ms: Int) {
        val edge = minOf(SR * ms / 1000, x.size / 2)
        for (i in 0 until edge) {
            val k = i / edge.toFloat()
            x[i] *= k
            x[x.size - 1 - i] *= k
        }
    }

    // ------------------------------------------------------------ کودکانه

    private fun marimba(freq: Double, sec: Float): FloatArray {
        val n = (SR * sec).toInt()
        val out = FloatArray(n)
        for (i in 0 until n) {
            val t = i / SR.toFloat()
            val a = (t / 0.003f).coerceAtMost(1f)
            val v = sin(2.0 * PI * freq * t) * exp(-7.0 * t) +
                0.35 * sin(2.0 * PI * freq * 4.0 * t) * exp(-22.0 * t) +
                0.15 * sin(2.0 * PI * freq * 10.0 * t) * exp(-45.0 * t)
            out[i] = (v * a).toFloat()
        }
        return out
    }

    private fun pip(): FloatArray {
        val n = (SR * 0.08f).toInt()
        val out = FloatArray(n)
        var ph = 0.0
        for (i in 0 until n) {
            val t = i / SR.toFloat()
            ph += 2.0 * PI * (700.0 + 9000.0 * t) / SR
            out[i] = (sin(ph) * exp(-30.0 * t) * (t / 0.002f).coerceAtMost(1f)).toFloat()
        }
        return out
    }

    private fun ting(): FloatArray {
        val n = (SR * 0.4f).toInt()
        val out = FloatArray(n)
        for (i in 0 until n) {
            val t = i / SR.toFloat()
            val v = sin(2.0 * PI * 2093.0 * t) * exp(-14.0 * t) + 0.4 * sin(2.0 * PI * 3136.0 * t) * exp(-18.0 * t)
            out[i] = (v * (t / 0.002f).coerceAtMost(1f)).toFloat()
        }
        return out
    }

    // ------------------------------------------------------------ طبیعت

    /** خش‌خش برگ: نویز میان‌گذر با چند «موج» نرمِ تصادفی؛ مناسب تکرار پیوسته. */
    private fun rustle(seed: Int, sec: Float): FloatArray {
        val n = (SR * sec).toInt()
        val rnd = Random(seed)
        val out = FloatArray(n)
        val bursts = 14
        val centers = FloatArray(bursts) { rnd.nextFloat() }
        val widths = FloatArray(bursts) { 0.02f + rnd.nextFloat() * 0.05f }
        val amps = FloatArray(bursts) { 0.4f + rnd.nextFloat() * 0.6f }
        var lp1 = 0f
        var lp2 = 0f
        for (i in 0 until n) {
            val p = i / n.toFloat()
            var env = 0.15f
            for (b in 0 until bursts) {
                val d = (p - centers[b]) / widths[b]
                env += amps[b] * exp(-d * d)
            }
            val x = rnd.nextFloat() * 2f - 1f
            lp1 += 0.35f * (x - lp1)
            lp2 += 0.02f * (lp1 - lp2)
            out[i] = (lp1 - lp2) * env
        }
        softEdges(out, 20)
        return out
    }

    /** سه «جیک» کوتاهِ پرنده با صعودِ بسامد. */
    private fun chirp(): FloatArray {
        val n = (SR * 0.45f).toInt()
        val out = FloatArray(n)
        val starts = doubleArrayOf(0.0, 0.11, 0.22)
        val base = doubleArrayOf(3200.0, 3700.0, 3000.0)
        val len = 0.08
        val slope = 1800.0 / len
        for (i in 0 until n) {
            val t = i / SR.toDouble()
            var v = 0.0
            for (k in starts.indices) {
                val tt = t - starts[k]
                if (tt >= 0.0 && tt <= len) {
                    val w = sin(PI * tt / len)
                    v += sin(2.0 * PI * (base[k] * tt + 0.5 * slope * tt * tt)) * w * w
                }
            }
            out[i] = v.toFloat()
        }
        return out
    }

    private fun drop(): FloatArray {
        val n = (SR * 0.5f).toInt()
        val out = FloatArray(n)
        var ph = 0.0
        for (i in 0 until n) {
            val t = i / SR.toFloat()
            ph += 2.0 * PI * (350.0 + 1100.0 * exp(-9.0 * t)) / SR
            out[i] = (sin(ph) * exp(-11.0 * t) * (t / 0.002f).coerceAtMost(1f)).toFloat()
        }
        return out
    }

    // ------------------------------------------------------------ رادیو قدیمی

    /** پارازیت رادیو: خش نرم + وزوز برق ۱۰۰ هرتز + ترق‌های پراکنده. طول ۱٫۶ ثانیه مضرب کامل دورهٔ وزوز است. */
    private fun staticNoise(seed: Int, sec: Float): FloatArray {
        val n = (SR * sec).toInt()
        val rnd = Random(seed)
        val out = FloatArray(n)
        var lp = 0f
        var lp2 = 0f
        var pop = 0f
        for (i in 0 until n) {
            val t = i / SR.toFloat()
            val x = rnd.nextFloat() * 2f - 1f
            lp += 0.45f * (x - lp)
            lp2 += 0.03f * (lp - lp2)
            val hiss = (lp - lp2) * 0.35f
            val hum = sin(2.0 * PI * 100.0 * t).toFloat() * 0.04f
            if (rnd.nextFloat() < 0.00018f) pop = (rnd.nextFloat() * 2f - 1f) * 1.4f
            pop *= 0.93f
            out[i] = hiss + hum + pop * 0.5f
        }
        softEdges(out, 10)
        return out
    }

    private fun tuneBleep(): FloatArray {
        val n = (SR * 0.22f).toInt()
        val out = FloatArray(n)
        var ph = 0.0
        for (i in 0 until n) {
            val t = i / SR.toFloat()
            val f = if (t < 0.09f) 420.0 + 6500.0 * t else 1000.0
            ph += 2.0 * PI * f / SR
            val env = (t / 0.004f).coerceAtMost(1f) * exp(-9.0 * t).toFloat()
            out[i] = sin(ph).toFloat() * env
        }
        return out
    }

    /** «تق-تق» رله: دو کلیک کوتاه پشت‌سرهم. */
    private fun relayClick(): FloatArray {
        val n = (SR * 0.16f).toInt()
        val out = FloatArray(n)
        val rnd = Random(77)
        fun click(at: Float, amp: Float, f: Double) {
            val s0 = (at * SR).toInt()
            val len = (SR * 0.05f).toInt()
            for (j in 0 until len) {
                if (s0 + j >= n) break
                val t = j / SR.toFloat()
                val body = (sin(2.0 * PI * f * t) * exp(-120.0 * t)).toFloat()
                val grit = (rnd.nextFloat() * 2f - 1f) * exp(-300.0 * t).toFloat()
                out[s0 + j] += amp * body + amp * 0.3f * grit
            }
        }
        click(0f, 0.9f, 1800.0)
        click(0.06f, 0.6f, 1200.0)
        return out
    }
}
