package com.example.persianfontkeyboard.dictionary.vr

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.media.*
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/** گفت‌وگوی شاهان، شکار کتیبه، نام میخی، عکاسی، کوییز و صداهای محیط. */
internal class VrExtras(private val act: Activity, private val r: VrHallRenderer, private val gl: GLSurfaceView, private val hud: View) {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = act.getSharedPreferences("vr_extras", 0)
    private var helper: AudioHelper? = null
    var more: VrMore? = null
    private val extraFun by lazy { VrFun(act, r, this) }
    private var shift = 1.0
    fun musicShift(k: Double) { shift = k; music?.release(); music = null; if (!muted) startMusic() }
    private var music: AudioTrack? = null
    private var step: AudioTrack? = null
    private var lastNear = -1
    private var lastX = 0f
    private var lastZ = 0f
    private var muted = prefs.getBoolean("muted", false)
    private var subtitlesOn = prefs.getBoolean("subtitle", false)
    private val lips = VrLipSync(act.applicationContext).also { r.lips = it }


    val intros = listOf(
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
        typing?.let { handler.removeCallbacks(it) }; caption?.visibility = View.GONE
        helper?.stop(); lips.stop(); extraFun.stop()
        music?.release(); music = null
    }

    fun destroy() { pause(); lips.release(); step?.release(); step = null }

    private val tick = object : Runnable {
        override fun run() {
            val x = r.playerX; val z = r.playerZ
            val moved = kotlin.math.hypot(x - lastX, z - lastZ)
            if (!muted && moved in 0.25f..2f) footstep()
            lastX = x; lastZ = z
            val here = r.heroesPresent()
            // رفتن به ویرانه وسطِ معرفی: صدا و زیرنویس همان‌جا قطع شود
            if (!here && r.speaker >= 0) {
                r.speaker = -1; helper?.stop(); lips.stop()
                typing?.let { handler.removeCallbacks(it) }; caption?.visibility = View.GONE
            }
            val near = if (!here) -1 else VrCharacters.STATUES.indexOfFirst { kotlin.math.hypot(x - it[0], z - it[1]) < 1.5f }
            if (near != lastNear && near >= 0) {
                prefs.edit().putInt("seen", prefs.getInt("seen", 0) or (1 shl near)).apply()
                say(near, greeting(near))
            }
            lastNear = near
            VrCharacters.TABLETS.forEachIndexed { i, t ->
                if (r.found and (1 shl i) == 0 && kotlin.math.hypot(x - t[0], z - t[1]) < 1f) {
                    r.found = r.found or (1 shl i)
                    prefs.edit().putInt("found", r.found).apply()
                    info("کتیبه پیدا شد (${Integer.bitCount(r.found)} از ${words.size})", "${words[i].first}\n${words[i].second}")
                }
            }
            extraFun.tick()
            handler.postDelayed(this, 420)
        }
    }

    fun say(who: Int, text: String) {
        if (!r.heroesPresent()) return
        if (subtitlesOn) subtitle(VrHero.values()[who].title + ": ", text)
        if (muted) return
        // صدای ضبط‌شدهٔ کاربر به‌جای معرفی ماشینی
        val dub = if (text.startsWith(intros[who])) extraFun.dubFile(who) else null
        if (dub != null) { helper?.stop(); r.speaker = who; lips.playFile(dub) } else speak(text, who)
    }

    private var caption: android.widget.TextView? = null
    private var typing: Runnable? = null

    /** زیرنویس پایین صفحه که هم‌پای گفتار پر می‌شود. */
    private fun subtitle(name: String, text: String) {
        val v = caption ?: android.widget.TextView(act).apply {
            setTextColor(android.graphics.Color.WHITE); setBackgroundColor(0xB0000000.toInt())
            textSize = 16f; setPadding(32, 20, 32, 20); gravity = android.view.Gravity.CENTER
            act.addContentView(this, android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM))
        }.also { caption = it }
        typing?.let { handler.removeCallbacks(it) }
        v.visibility = View.VISIBLE
        val start = android.os.SystemClock.uptimeMillis()
        typing = object : Runnable {
            override fun run() {
                val n = ((android.os.SystemClock.uptimeMillis() - start) / 70L).toInt()
                v.text = name + text.take(n)
                if (n < text.length + 40) handler.postDelayed(this, 70) else v.visibility = View.GONE
            }
        }.also { handler.post(it) }
    }

    /** مأموریت هر شخصیت: لوح گمشده‌اش را پیدا کن تا داستان تازه‌ای بشنوی. */
    private fun greeting(i: Int): String {
        val hint = listOf("سمت راست، نزدیک ورودی", "سمت چپ، نزدیک ورودی", "سمت راست، میانهٔ تالار", "سمت چپ، انتهای تالار", "انتهای تالار، کنار گنج")
        val story = listOf(
            "آفرین! پس بشنو: پس از گشودن بابل، مردمانی را که دور از خانه بودند به سرزمین‌هایشان بازگرداندم.",
            "آفرین! راه شاهی از شوش تا سارد کشیده شد و پیک‌ها آن را بسیار زود می‌پیمودند.",
            "آفرین! در حران، شترها تیر تازه می‌رساندند و کمان‌داران من از تیر نمی‌ماندند.",
            "آفرین! پیش از پادشاهی، سرداری بودم که اصفهان را از چنگ اشغالگران بازپس گرفت.",
            "آفرین! راه‌آهن سراسری دریای خزر را به خلیج فارس پیوند داد.")
        return intros[i] + if (r.found and (1 shl i) == 0) " مأموریت تو: لوح گمشده‌ام را پیدا کن. " + hint[i] + " را بگرد."
            else " " + story[i]
    }

    private val answers = listOf(
        "بابل را چگونه گرفتی؟" to "سپاه من بی‌جنگ بزرگی به بابل درآمد و پرستشگاه‌ها را پاس داشتم.",
        "بیستون چیست؟" to "کتیبهٔ من بر کوه بیستون است، به سه زبان پارسی باستان، ایلامی و بابلی.",
        "در حران چه کردی؟" to "سواران کمان‌دار و زره‌پوش من سپاه بزرگ‌تر روم را در هم شکستند.",
        "هند چه شد؟" to "در سال ۱۷۳۹ میلادی در کرنال پیروز شدم و به دهلی رسیدم.",
        "چه ساختی؟" to "راه‌آهن سراسری و دانشگاه تهران از کارهای روزگار من است.")

    private fun talk() {
        if (!r.heroesPresent()) return info("گفت‌وگو", "در ویرانهٔ امروز کسی نیست. در «آن روز و امروز» به «آن روز» برگردید.")
        val x = r.playerX; val z = r.playerZ
        val i = VrCharacters.STATUES.indexOfFirst { kotlin.math.hypot(x - it[0], z - it[1]) < 2f }
        if (i < 0) return info("گفت‌وگو", "اول کنار یکی از تندیس‌ها بایستید.")
        AlertDialog.Builder(act).setTitle(VrHero.values()[i].title)
            .setItems(arrayOf("کیستی؟", answers[i].first)) { _, k -> say(i, if (k == 0) intros[i] else answers[i].second) }.showPersian()
    }

    private fun journal() {
        val seen = Integer.bitCount(prefs.getInt("seen", 0))
        val found = Integer.bitCount(r.found)
        val done = seen == intros.size && found == words.size
        if (done) { r.crown = true; prefs.edit().putBoolean("crown", true).apply() }
        info("دفترچهٔ کاوشگر", "شخصیت‌های دیده‌شده: $seen از ${intros.size}\nلوح‌های پیداشده: $found از ${words.size}\n" +
            if (done) "آفرین! تاج زرین باز شد." else "همه را کامل کنید تا تاج زرین باز شود.")
    }

    /** اول مدلی که کاربر دانلود یا اضافه کرده، بعد صدای گوشی، بعد eSpeak NG. لب‌ها همراه همین صدا می‌جنبند. */
    fun speak(text: String, who: Int = -1) {
        if (muted) return
        r.speaker = who
        lips.stop(); helper?.stop()
        val plan = if (SpeechSettings.isNeural(act)) SpeechQuick.planFor(act, text) else null
        if (plan == null) return speakSystem(text)
        val h = helper ?: AudioHelper(act.applicationContext).also { helper = it }
        h.speakPlan(plan, onError = { handler.post { speakSystem(text) } }, onDone = { lips.stop() },
            speakHook = AudioHelper.SpeakHook(onTime = { pos, _ -> lips.external(pos) }))
    }

    private fun speakSystem(text: String) {
        lips.speak(text) { Toast.makeText(act, "موتور گفتار فارسی پیدا نشد؛ eSpeak NG را نصب کنید.", Toast.LENGTH_LONG).show() }
    }

    /** کارهای آموزشی که به محتوای لوح‌ها نیاز دارند؛ صفحهٔ تالار پرشان می‌کند. */
    var learning: List<Pair<String, () -> Unit>> = emptyList()

    /** منو در چهار دستهٔ ساده. */
    fun menu() {
        fun item(label: String, code: Int): Pair<String, () -> Unit> = label to { perform(code) }
        choose("امکانات", listOf(
            "📚 آموزش" to { choose("آموزش", learning + listOf(
                item("🔎 شکار کتیبه", 0), item("📔 دفترچهٔ کاوشگر", 7), item("❓ کوییز تاریخ", 3), item("💬 گفت‌وگو با تندیس", 5))) },
            "🎉 سرگرمی و عکس" to { choose("سرگرمی و عکس", listOf(
                item("🎉 بازی‌ها و کارگاه مُهر", 11), item("✍️ نام من به خط میخی", 1), item("📷 حالت عکاسی", 2), item("📸 عکس یادگاری", 10), item("🖼 عکس «دیروز و امروز»", 13))) },
            "🏛 تالار" to { choose("تالار", listOf(
                item("🏛 تخت جمشید: آن روز و امروز", 8), item("🌙 شب تخت جمشید", 9), item("➕ سفر، تور و پیشرفته", 6))) },
            "🔊 صدا و راهنما" to { choose("صدا و راهنما", listOf(
                item(if (muted) "🔊 وصل صدا" else "🔇 قطع صدا", 4),
                item(if (subtitlesOn) "📝 زیرنویس معرفی: خاموش کن" else "📝 زیرنویس معرفی: روشن کن", 12),
                "🧭 راهنمای امکانات" to { showGuide() })) }))
    }

    private fun choose(title: String, items: List<Pair<String, () -> Unit>>) {
        AlertDialog.Builder(act).setTitle(title).setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }.showPersian()
    }

    fun showGuide() = info("راهنمای تالار",
        "• روی هر لوح بزنید تا ترجمه‌اش باز شود؛ دکمه‌های کارت: تلفظ، دست‌خط و مشق.\n\n" +
        "• دکمهٔ «امکانات»: آموزش، سرگرمی، تالار و صدا.\n\n" +
        "• پنل ⚙: تم، آب‌وهوا، گنج‌یابی، دفترچهٔ مشق و گرافیک سبک (برای گوشی‌های کندتر).\n\n" +
        "• در تخت جمشید ستون‌ها، لاماسوها و آتشدان‌ها را لمس کنید.")

    fun certificate(seen: Int, total: Int, traced: Int) = extraFun.certificate(seen, total, traced)

    private fun perform(i: Int) {
        when (i) {
                0 -> info("کتیبه‌ها: ${Integer.bitCount(r.found)} از ${words.size}",
                    words.indices.joinToString("\n") { if (r.found and (1 shl it) != 0) "${words[it].first}  ${words[it].second}" else "؟ هنوز پنهان است" })
                1 -> askName()
                2 -> photo()
                3 -> quiz(0, 0)
                4 -> { muted = !muted; prefs.edit().putBoolean("muted", muted).apply(); pause(); resume() }
                6 -> more?.menu()
                5 -> talk()
                7 -> journal()
                9 -> r.festival = !r.festival
                10 -> if (!r.heroesPresent()) info("عکس یادگاری", "در ویرانهٔ امروز کسی نیست.") else {
                    val px = r.playerX; val pz = r.playerZ
                    val s = VrCharacters.STATUES.indexOfFirst { kotlin.math.hypot(px - it[0], pz - it[1]) < 2.5f }
                    if (s < 0) info("عکس یادگاری", "اول کنار یکی از تندیس‌ها بایستید.") else photo("یادگاری با " + VrHero.values()[s].title)
                }
                11 -> extraFun.menu()
                8 -> more?.plus?.thenAndNow()
                13 -> thenAndNowPhoto()
                12 -> {
                    subtitlesOn = !subtitlesOn; prefs.edit().putBoolean("subtitle", subtitlesOn).apply()
                    if (!subtitlesOn) { typing?.let { handler.removeCallbacks(it) }; caption?.visibility = View.GONE }
                }
        }
    }

    fun info(title: String, text: String) {
        AlertDialog.Builder(act).setTitle(title).setMessage(text).setPositiveButton("باشه", null).showPersian()
    }

    private fun askName() {
        val input = EditText(act).apply { hint = "نام شما"; maxLines = 1 }
        AlertDialog.Builder(act).setTitle("نام من به خط میخی").setView(input)
            .setPositiveButton("ساخت لوح") { _, _ -> tablet(input.text.toString().take(20).trim()) }.showPersian()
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
            .setNegativeButton("بستن", null).showPersian()
    }

    /** آوانگاری تقریبی؛ خط پارسی باستان همهٔ صداهای امروز را ندارد. */
    fun cuneiform(name: String): String {
        val map = mapOf('ا' to 0x103A0, 'آ' to 0x103A0, 'ع' to 0x103A0, 'ی' to 0x103A1, 'و' to 0x103BA, 'ک' to 0x103A3,
            'ق' to 0x103A5, 'گ' to 0x103A5, 'غ' to 0x103A5, 'خ' to 0x103A7, 'چ' to 0x103A8, 'ج' to 0x103A9, 'ژ' to 0x103C0,
            'ت' to 0x103AB, 'ط' to 0x103AB, 'د' to 0x103AD, 'ث' to 0x103B0, 'پ' to 0x103B1, 'ب' to 0x103B2, 'ف' to 0x103B3,
            'ن' to 0x103B4, 'م' to 0x103B6, 'ر' to 0x103BC, 'ل' to 0x103BE, 'س' to 0x103BF, 'ص' to 0x103BF, 'ز' to 0x103C0,
            'ذ' to 0x103C0, 'ض' to 0x103C0, 'ظ' to 0x103C0, 'ش' to 0x103C1, 'ه' to 0x103C3, 'ح' to 0x103C3)
        return name.mapNotNull { ch -> map[ch]?.let { String(Character.toChars(it)) } ?: if (ch == ' ') "𐏐" else null }.joinToString("")
    }

    fun share(b: Bitmap) {
        val f = File(act.cacheDir, "vr_share.png")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", f)
        act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "ذخیره / ارسال"))
    }

    private fun photo(title: String? = null) {
        hud.visibility = View.GONE
        Toast.makeText(act, "تا ۳ ثانیه دیگر عکس گرفته می‌شود", Toast.LENGTH_SHORT).show()
        handler.postDelayed({
            if (gl.width == 0 || !gl.holder.surface.isValid) { hud.visibility = View.VISIBLE; return@postDelayed }
            val b = Bitmap.createBitmap(gl.width, gl.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(gl, b, { result ->
                hud.visibility = View.VISIBLE
                if (result == PixelCopy.SUCCESS) {
                    if (title != null) android.graphics.Canvas(b).drawText(title, b.width / 2f, b.height - b.height * 0.06f,
                        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.WHITE; textSize = b.width * 0.05f
                            textAlign = android.graphics.Paint.Align.CENTER; setShadowLayer(8f, 0f, 0f, android.graphics.Color.BLACK)
                        })
                    more?.save(b); share(b)
                    Toast.makeText(act, "در آلبوم قفسهٔ کتاب‌ها هم ذخیره شد.", Toast.LENGTH_SHORT).show()
                } else info("عکاسی", "گرفتن عکس ناموفق بود.")
            }, handler)
        }, 3000)
    }

    /** از یک زاویه دو عکس (آن روز و امروز) می‌گیرد و کنار هم می‌گذارد. */
    private fun thenAndNowPhoto() {
        val plus = more?.plus ?: return
        plus.toPersepolis()
        val before = r.ruin
        hud.visibility = View.GONE
        Toast.makeText(act, "چند ثانیه گوشی را تکان ندهید…", Toast.LENGTH_LONG).show()
        fun restore() { r.ruin = before; hud.visibility = View.VISIBLE }
        fun shot(ruin: Float, done: (Bitmap) -> Unit) {
            r.ruin = ruin
            // صبر تا صحنه دوباره ساخته شود
            handler.postDelayed({
                if (gl.width == 0 || !gl.holder.surface.isValid) return@postDelayed restore()
                val b = Bitmap.createBitmap(gl.width, gl.height, Bitmap.Config.ARGB_8888)
                PixelCopy.request(gl, b, { result ->
                    if (result == PixelCopy.SUCCESS) done(b) else { restore(); info("عکاسی", "گرفتن عکس ناموفق بود.") }
                }, handler)
            }, 2500)
        }
        shot(0f) { past ->
            shot(1f) { today ->
                restore()
                val out = Bitmap.createBitmap(past.width * 2, past.height, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(out)
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE; textSize = past.width * 0.06f
                    textAlign = android.graphics.Paint.Align.CENTER; setShadowLayer(8f, 0f, 0f, android.graphics.Color.BLACK)
                }
                // راست‌به‌چپ: دیروز سمت راست
                canvas.drawBitmap(today, 0f, 0f, null)
                canvas.drawBitmap(past, past.width.toFloat(), 0f, null)
                canvas.drawText("امروز", past.width * 0.5f, past.height * 0.94f, paint)
                canvas.drawText("دیروز", past.width * 1.5f, past.height * 0.94f, paint)
                more?.save(out); share(out)
            }
        }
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
        }.showPersian()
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
