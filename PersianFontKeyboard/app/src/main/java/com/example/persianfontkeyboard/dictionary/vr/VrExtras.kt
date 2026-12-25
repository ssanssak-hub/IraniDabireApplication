package com.example.persianfontkeyboard.dictionary.vr

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.media.*
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.PixelCopy
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/** گفت‌وگوی شاهان، شکار کتیبه، نام میخی، عکاسی، کوییز و صداهای محیط. */
internal class VrExtras(private val act: Activity, private val r: VrHallRenderer, private val gl: GLSurfaceView, private val hud: View) {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = act.getSharedPreferences("vr_extras", 0)
    private var helper: AudioHelper? = null
    var more: VrMore? = null
    private var shift = 1.0
    fun musicShift(k: Double) { shift = k; music?.release(); music = null; if (!muted) startMusic() }
    private var system: TextToSpeech? = null
    private var music: AudioTrack? = null
    private var step: AudioTrack? = null
    private var lastNear = -1
    private var lastX = 0f
    private var lastZ = 0f
    private var muted = prefs.getBoolean("muted", false)

    private val intros = listOf(
        "من کوروش، بنیادگذار شاهنشاهی هخامنشی هستم. در سال ۵۳۹ پیش از میلاد به بابل درآمدم.",
        "من داریوش هخامنشی هستم. راه شاهی را سامان دادم و ساخت تخت جمشید را آغاز کردم.",
        "من سورنا، سردار اشکانی هستم. در سال ۵۳ پیش از میلاد سپاه کراسوس را در نبرد حران شکست دادم.",
        "من نادر شاه افشار هستم. ایران را دوباره یکپارچه کردم و در سال ۱۷۳۶ میلادی به پادشاهی رسیدم.",
        "من رضا شاه پهلوی هستم. از سال ۱۳۰۴ تا ۱۳۲۰ خورشیدی پادشاه ایران بودم و راه آهن سراسری در دوران من ساخته شد."
    )
    private val words = listOf("𐎧𐏁𐎠𐎹𐎰𐎡𐎹" to "خشایثیَه: شاه", "𐎠𐎱𐎡" to "آپی: آب", "𐎲𐎢𐎷𐎡" to "بومی: زمین",
        "𐎠𐎿𐎶𐎠𐎴𐎶" to "اسمانَم: آسمان", "𐏁𐎡𐎹𐎠𐎫𐎡" to "شیاتی: شادی")

    fun resume() {
        r.found = prefs.getInt("found", 0)
        r.crown = prefs.getBoolean("crown", false)
        if (!muted) startMusic()
        handler.removeCallbacks(tick); handler.post(tick)
    }

    fun pause() {
        handler.removeCallbacks(tick)
        helper?.stop(); system?.stop()
        music?.release(); music = null
    }

    fun destroy() { pause(); system?.shutdown(); system = null; step?.release(); step = null }

    private val tick = object : Runnable {
        override fun run() {
            val x = r.playerX; val z = r.playerZ
            val moved = kotlin.math.hypot(x - lastX, z - lastZ)
            if (!muted && moved in 0.25f..2f) footstep()
            lastX = x; lastZ = z
            val near = VrCharacters.STATUES.indexOfFirst { kotlin.math.hypot(x - it[0], z - it[1]) < 1.5f }
            if (near != lastNear && near >= 0) {
                Toast.makeText(act, intros[near], Toast.LENGTH_LONG).show()
                speak(intros[near])
            }
            lastNear = near
            VrCharacters.TABLETS.forEachIndexed { i, t ->
                if (r.found and (1 shl i) == 0 && kotlin.math.hypot(x - t[0], z - t[1]) < 1f) {
                    r.found = r.found or (1 shl i)
                    prefs.edit().putInt("found", r.found).apply()
                    info("کتیبه پیدا شد (${Integer.bitCount(r.found)} از ${words.size})", "${words[i].first}\n${words[i].second}")
                }
            }
            handler.postDelayed(this, 420)
        }
    }

    /** اول مدلی که کاربر دانلود یا اضافه کرده، بعد صدای گوشی، بعد eSpeak NG. */
    fun speak(text: String) {
        if (muted) return
        val plan = if (SpeechSettings.isNeural(act)) SpeechQuick.planFor(act, text) else null
        if (plan == null) return speakSystem(text, null)
        val h = helper ?: AudioHelper(act.applicationContext).also { helper = it }
        h.speakPlan(plan, onError = { handler.post { speakSystem(text, null) } })
    }

    private fun speakSystem(text: String, engine: String?) {
        system?.shutdown()
        system = TextToSpeech(act.applicationContext, { status ->
            handler.post {
                val t = system ?: return@post
                if (status == TextToSpeech.SUCCESS && t.setLanguage(Locale("fa", "IR")) >= TextToSpeech.LANG_AVAILABLE) {
                    t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vr")
                } else if (engine == null) speakSystem(text, "com.reecedunn.espeak")
                else Toast.makeText(act, "موتور گفتار فارسی پیدا نشد؛ eSpeak NG را نصب کنید.", Toast.LENGTH_LONG).show()
            }
        }, engine)
    }

    fun menu() {
        val items = arrayOf("🔎 شکار کتیبه", "✍️ نام من به خط میخی", "📷 حالت عکاسی", "❓ کوییز تاریخ",
            if (muted) "🔊 وصل صدا" else "🔇 قطع صدا", "👥 رفتن پیش شاهان", "➕ بیشتر")
        AlertDialog.Builder(act).setTitle("امکانات").setItems(items) { _, i ->
            when (i) {
                0 -> info("کتیبه‌ها: ${Integer.bitCount(r.found)} از ${words.size}",
                    words.indices.joinToString("\n") { if (r.found and (1 shl it) != 0) "${words[it].first}  ${words[it].second}" else "؟ هنوز پنهان است" })
                1 -> askName()
                2 -> photo()
                3 -> quiz(0, 0)
                4 -> { muted = !muted; prefs.edit().putBoolean("muted", muted).apply(); pause(); resume() }
                6 -> more?.menu()
                5 -> info("شاهان", "تندیس‌ها در سمت چپ تالار ایستاده‌اند. نزدیک هرکدام بروید تا خودش را معرفی کند.")
            }
        }.show()
    }

    fun info(title: String, text: String) {
        AlertDialog.Builder(act).setTitle(title).setMessage(text).setPositiveButton("باشه", null).show()
    }

    private fun askName() {
        val input = EditText(act).apply { hint = "نام شما"; maxLines = 1 }
        AlertDialog.Builder(act).setTitle("نام من به خط میخی").setView(input)
            .setPositiveButton("ساخت لوح") { _, _ -> tablet(input.text.toString().take(20).trim()) }.show()
    }

    private fun tablet(name: String) {
        if (name.isEmpty()) return
        val signs = cuneiform(name)
        val b = Bitmap.createBitmap(1024, 640, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        p.color = 0xFFB27A50.toInt(); c.drawRoundRect(20f, 20f, 1004f, 620f, 90f, 90f, p)
        p.color = 0xFF4A2A18.toInt(); p.textSize = 120f
        p.textSize = minOf(120f, 120f * 920f / maxOf(1f, p.measureText(signs)))
        c.drawText(signs, 512f, 320f, p)
        p.textSize = 52f; c.drawText(name, 512f, 500f, p)
        val view = android.widget.ImageView(act).apply { setImageBitmap(b); adjustViewBounds = true }
        AlertDialog.Builder(act).setView(view).setPositiveButton("ذخیره / ارسال") { _, _ -> share(b) }
            .setNegativeButton("بستن", null).show()
    }

    /** آوانگاری تقریبی؛ خط پارسی باستان همهٔ صداهای امروز را ندارد. */
    private fun cuneiform(name: String): String {
        val map = mapOf('ا' to 0x103A0, 'آ' to 0x103A0, 'ع' to 0x103A0, 'ی' to 0x103A1, 'و' to 0x103BA, 'ک' to 0x103A3,
            'ق' to 0x103A5, 'گ' to 0x103A5, 'غ' to 0x103A5, 'خ' to 0x103A7, 'چ' to 0x103A8, 'ج' to 0x103A9, 'ژ' to 0x103C0,
            'ت' to 0x103AB, 'ط' to 0x103AB, 'د' to 0x103AD, 'ث' to 0x103B0, 'پ' to 0x103B1, 'ب' to 0x103B2, 'ف' to 0x103B3,
            'ن' to 0x103B4, 'م' to 0x103B6, 'ر' to 0x103BC, 'ل' to 0x103BE, 'س' to 0x103BF, 'ص' to 0x103BF, 'ز' to 0x103C0,
            'ذ' to 0x103C0, 'ض' to 0x103C0, 'ظ' to 0x103C0, 'ش' to 0x103C1, 'ه' to 0x103C3, 'ح' to 0x103C3)
        return name.mapNotNull { ch -> map[ch]?.let { String(Character.toChars(it)) } ?: if (ch == ' ') "𐏐" else null }.joinToString("")
    }

    private fun share(b: Bitmap) {
        val f = File(act.cacheDir, "vr_share.png")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", f)
        act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "ذخیره / ارسال"))
    }

    private fun photo() {
        hud.visibility = View.GONE
        Toast.makeText(act, "تا ۳ ثانیه دیگر عکس گرفته می‌شود", Toast.LENGTH_SHORT).show()
        handler.postDelayed({
            if (gl.width == 0 || !gl.holder.surface.isValid) { hud.visibility = View.VISIBLE; return@postDelayed }
            val b = Bitmap.createBitmap(gl.width, gl.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(gl, b, { result ->
                hud.visibility = View.VISIBLE
                if (result == PixelCopy.SUCCESS) { more?.save(b); share(b) } else info("عکاسی", "گرفتن عکس ناموفق بود.")
            }, handler)
        }, 3000)
    }

    private fun quiz(i: Int, score: Int) {
        // پاسخ درست همیشه گزینهٔ اول است و هنگام نمایش جابه‌جا می‌شود
        val q = listOf(
            "کوروش در چه سالی به بابل درآمد؟" to listOf("۵۳۹ پ.م", "۳۳۰ پ.م", "۲۲۴ م"),
            "ساخت تخت جمشید به فرمان چه کسی آغاز شد؟" to listOf("داریوش یکم", "نادر شاه", "اردشیر بابکان"),
            "سورنا سردار کدام دودمان بود؟" to listOf("اشکانیان", "ساسانیان", "صفویان"),
            "نادر شاه از کدام دودمان است؟" to listOf("افشاریه", "زندیه", "قاجاریه"),
            "استوانهٔ کوروش اکنون کجاست؟" to listOf("موزهٔ بریتانیا", "موزهٔ ملی ایران", "موزهٔ لوور"))
        if (i == q.size) {
            if (score == q.size) { r.crown = true; prefs.edit().putBoolean("crown", true).apply() }
            return info("نتیجه: $score از ${q.size}", if (score == q.size) "تاج زرین برای کاراکتر شما باز شد!" else "برای تاج زرین همه را درست پاسخ دهید.")
        }
        val options = q[i].second.shuffled()
        AlertDialog.Builder(act).setTitle(q[i].first).setItems(options.toTypedArray()) { _, k ->
            quiz(i + 1, score + if (options[k] == q[i].second[0]) 1 else 0)
        }.show()
    }

    private fun tone(data: ShortArray, loop: Boolean): AudioTrack? = runCatching {
        AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(22050)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(data.size * 2).build()
            .also { it.write(data, 0, data.size); if (loop) it.setLoopPoints(0, data.size, -1) }
    }.getOrNull()

    /** نغمهٔ آرام زخمه‌ای در حال‌وهوای دشتی، ساخته‌شده در خود برنامه. */
    private fun startMusic() {
        if (music != null) return
        val notes = doubleArrayOf(293.7, 320.2, 349.2, 392.0, 440.0, 392.0, 349.2, 320.2, 293.7, 261.6, 293.7, 349.2, 320.2, 293.7)
        val len = 13000
        val data = ShortArray(len * notes.size) { i ->
            val t = (i % len) / 22050.0
            val w = 2 * PI * notes[i / len] * shift * t
            ((sin(w) + 0.4 * sin(2 * w) + 0.2 * sin(3 * w)) * kotlin.math.exp(-5 * t) * minOf(1.0, t * 200) * 3000).toInt().toShort()
        }
        music = tone(data, true)?.also { it.play() }
    }

    private fun footstep() {
        if (step == null) {
            val rnd = java.util.Random(3)
            var low = 0.0
            step = tone(ShortArray(2200) { i -> low += (rnd.nextGaussian() - low) * 0.12; (low * (1 - i / 2200.0) * 6000).toInt().toShort() }, false)
        }
        step?.let { it.stop(); it.reloadStaticData(); it.play() }
    }
}
