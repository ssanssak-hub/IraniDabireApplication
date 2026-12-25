package com.example.persianfontkeyboard.dictionary.vr

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.Toast
import com.example.persianfontkeyboard.assistant.AiRuntime
import java.io.File
import kotlin.math.atan2
import kotlin.math.hypot

/** سفر در زمان، راهنمای تور، پرسش از شاهان، کارگاه خط میخی، گالری و مناسبت‌ها. */
internal class VrMore(private val act: Activity, private val r: VrHallRenderer, private val x: VrExtras, private val setTheme: (VrTheme) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private val dir = File(act.filesDir, "vr_gallery")
    private var era = 0
    private var inGate = false
    private var stop = 0
    private var waitTicks = 0
    var plus: VrPlus? = null
    fun toast(text: String) = Toast.makeText(act, text, Toast.LENGTH_LONG).show()

    private fun style(s: VrWallStyle) = VrTheme.values().firstOrNull { it.wallStyle == s } ?: VrTheme.CLASSIC
    private val eras = listOf("هخامنشی" to 1, "اشکانی" to 2, "افشاریه" to 3, "پهلوی" to 4)

    private fun travel(i: Int) {
        era = i
        setTheme(when (i) { 0 -> VrTheme.PERSEPOLIS; 1 -> style(VrWallStyle.SAND); 2 -> style(VrWallStyle.BRICK); else -> VrTheme.CLASSIC })
        r.hero = eras[i].second
        x.musicShift(listOf(1.0, 0.89, 1.12, 1.26)[i])
        Toast.makeText(act, "دورهٔ ${eras[i].first}", Toast.LENGTH_LONG).show()
    }

    private val tour = VrCharacters.STATUES.map { floatArrayOf(it[0] + 1.3f, it[1]) to "" } + listOf(
        floatArrayOf(1.2f, 8f) to "این استوانهٔ کوروش است. نسخهٔ اصلی از گِل پخته و به خط میخی بابلی است و در موزهٔ بریتانیا نگهداری می‌شود.",
        floatArrayOf(-2f, 4f) to "این‌ها تندیس‌های نمادین فرمانروایان و سرداران ایران‌اند. چهره‌ها برداشت هنری‌اند.",
        floatArrayOf(2f, -4f) to "ستون‌ها و نقش‌های تالار از کاخ آپادانای تخت جمشید الهام گرفته‌اند.",
        floatArrayOf(0f, -10f) to "نگهبانان بالدار با سر انسان، نماد پاسداری از درگاه بودند. لوح‌های پنهان را هم پیدا کنید."
    )

    private val tick = object : Runnable {
        override fun run() {
            val gate = hypot(r.playerX - GATE_X, r.playerZ - GATE_Z) < 0.9f
            if (gate && !inGate) travel((era + 1) % eras.size)
            inGate = gate
            if (r.guideOn) guide()
            handler.postDelayed(this, 50)
        }
    }

    /** راهنما تا بازدیدکننده نزدیک باشد جلو می‌رود و در هر ایستگاه توضیح می‌دهد. */
    private fun guide() {
        if (waitTicks > 0) { waitTicks--; if (waitTicks == 0) stop++; return }
        if (stop >= tour.size) { r.guideOn = false; return }
        if (hypot(r.playerX - r.guideX, r.playerZ - r.guideZ) > 3.5f) return
        val (to, text) = tour[stop]
        val statue = if (text.isEmpty()) stop else -1
        val dx = to[0] - r.guideX; val dz = to[1] - r.guideZ
        val d = hypot(dx, dz)
        if (d < 0.1f) {
            if (statue >= 0) x.say(statue, x.intros[statue]) else { Toast.makeText(act, text, Toast.LENGTH_LONG).show(); x.speak(text) }
            waitTicks = 200
        } else {
            val step = minOf(d, 0.07f)
            r.guideX += dx / d * step; r.guideZ += dz / d * step
            r.guideYaw = Math.toDegrees(atan2(-dx, -dz).toDouble()).toFloat()
        }
    }

    fun resume() {
        val c = java.util.Calendar.getInstance()
        val m = c.get(java.util.Calendar.MONTH) + 1; val day = c.get(java.util.Calendar.DAY_OF_MONTH)
        r.season = if ((m == 3 && day >= 19) || (m == 4 && day <= 2)) 1 else if (m == 12 && day in 20..21) 2 else 0
        loadGallery()
        handler.removeCallbacks(tick); handler.post(tick)
    }

    fun pause() { handler.removeCallbacks(tick) }

    fun menu() {
        val items = arrayOf("⏳ سفر در زمان", if (r.guideOn) "✋ پایان تور" else "🧭 راهنمای تور", "💬 پرسیدن از شاه (نوشتن)",
            "🎤 پرسیدن از شاه (با صدا)", "🏺 کارگاه خط میخی", "🌸 سفرهٔ هفت‌سین", "🍉 سفرهٔ یلدا", "🖼 گالری من", "🚀 پیشرفته")
        AlertDialog.Builder(act).setTitle("بیشتر").setItems(items) { _, i ->
            when (i) {
                0 -> AlertDialog.Builder(act).setTitle("کدام دوره؟ (یا از دروازهٔ کنار ورودی بگذرید)")
                    .setItems(eras.map { it.first }.toTypedArray()) { _, k -> travel(k) }.show()
                1 -> if (r.guideOn) r.guideOn = false else {
                    stop = 0; waitTicks = 0; r.guideX = r.playerX; r.guideZ = r.playerZ - 1.5f; r.guideOn = true
                }
                2 -> typeQuestion()
                3 -> voiceQuestion()
                4 -> workshop()
                5 -> r.season = if (r.season == 1) 0 else 1
                6 -> r.season = if (r.season == 2) 0 else 2
                7 -> x.info("گالری من", "سه عکس آخرِ «حالت عکاسی» روی دیوار چپ تالار، نزدیک ورودی، آویخته می‌شوند. الان: ${r.photos.size} عکس.")
            }
            if (i == 8) plus?.menu()
            Unit
        }.show()
    }

    private fun typeQuestion() {
        val input = EditText(act).apply { hint = "پرسش شما" }
        AlertDialog.Builder(act).setTitle("از ${VrHero.values()[r.hero].title} بپرسید").setView(input)
            .setPositiveButton("بپرس") { _, _ -> ask(input.text.toString()) }.show()
    }

    private fun voiceQuestion() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
        runCatching { act.startActivityForResult(intent, VOICE) }.onFailure { typeQuestion() }
    }

    fun ask(question: String) {
        if (question.isBlank()) return
        val name = VrHero.values()[r.hero].title
        Toast.makeText(act, "در حال فکر کردن…", Toast.LENGTH_SHORT).show()
        val app = act.applicationContext
        // موتور مدل فقط روی نخ خودش امن است (هم‌زمان با دستیار اجرا نشود)
        AiRuntime.executor.execute {
            val answer = runCatching {
                AiRuntime.ask(app, "تو در یک نمایش آموزشی نقش $name را بازی می‌کنی. کوتاه و فارسی پاسخ بده. اگر چیزی را نمی‌دانی بگو.", question)
            }
            handler.post {
                if (act.isFinishing) return@post
                val text = answer.getOrNull()
                if (text.isNullOrBlank()) x.info("دستیار", "پاسخی نیامد. مدل هوش مصنوعی را در بخش دستیار برنامه دانلود کنید.")
                else { x.info("$name (پاسخ ساختگیِ هوش مصنوعی، نه سند تاریخی)", text); x.speak(text) }
            }
        }
    }

    private fun workshop() {
        val signs = listOf("𐎠" to "آ", "𐎲" to "ب", "𐎭" to "د", "𐎶" to "م", "𐏁" to "ش")
        val (sign, name) = signs.random()
        val pad = ClayPad(act, sign)
        AlertDialog.Builder(act).setTitle("نشانهٔ «$name» را روی گِل بکشید").setView(pad)
            .setPositiveButton("امتیاز") { _, _ -> x.info("امتیاز شما", "${pad.score()} از ۱۰۰") }
            .setNegativeButton("بستن", null).show()
    }

    fun save(photo: Bitmap) {
        dir.mkdirs()
        File(dir, "${System.currentTimeMillis()}.jpg").outputStream().use {
            // عکس بدون کشیدگی در قاب ۲ به ۱ می‌نشیند
            val framed = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
            val k = minOf(512f / photo.width, 256f / photo.height)
            val w = photo.width * k; val h = photo.height * k
            Canvas(framed).drawBitmap(photo, null, RectF(256 - w / 2, 128 - h / 2, 256 + w / 2, 128 + h / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            framed.compress(Bitmap.CompressFormat.JPEG, 85, it)
        }
        loadGallery()
    }

    fun loadGallery() {
        val files = dir.listFiles()?.sortedByDescending { it.name } ?: emptyList()
        files.drop(3).forEach { it.delete() }
        val own = File(act.filesDir, "vr_myhall").listFiles()?.sortedByDescending { it.name } ?: emptyList()
        r.photos = (files.take(3) + own.take(3)).mapNotNull { BitmapFactory.decodeFile(it.path) }
    }

    companion object {
        const val VOICE = 7311
        const val GATE_X = 4.6f
        const val GATE_Z = 12.4f
    }
}

/** لوح گِلی: نشانه کم‌رنگ دیده می‌شود و امتیاز از هم‌پوشانیِ خط کاربر با آن است. */
private class ClayPad(c: Context, sign: String) : View(c) {
    private val target = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
    private val drawn = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A2010.toInt(); strokeWidth = 18f; strokeCap = Paint.Cap.ROUND }
    private var px = 0f
    private var py = 0f

    init {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 200f; textAlign = Paint.Align.CENTER }
        p.textSize = minOf(200f, 200f * 260f / maxOf(1f, p.measureText(sign)))
        Canvas(target).drawText(sign, 150f, 210f, p)
    }

    override fun onMeasure(w: Int, h: Int) { val s = MeasureSpec.getSize(w); setMeasuredDimension(s, s) }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFFB27A50.toInt())
        val all = Rect(0, 0, width, height)
        canvas.drawBitmap(target, null, all, Paint().apply { alpha = 60 })
        canvas.drawBitmap(drawn, null, all, null)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val nx = e.x * 300f / width; val ny = e.y * 300f / height
        if (e.action == MotionEvent.ACTION_MOVE) Canvas(drawn).drawLine(px, py, nx, ny, pen)
        px = nx; py = ny
        parent.requestDisallowInterceptTouchEvent(true)
        invalidate()
        return true
    }

    fun score(): Int {
        var both = 0; var want = 0; var made = 0
        for (i in 0 until 300 step 4) for (j in 0 until 300 step 4) {
            val a = Color.alpha(target.getPixel(i, j)) > 100
            val b = Color.alpha(drawn.getPixel(i, j)) > 100
            if (a) want++
            if (b) made++
            if (a && b) both++
        }
        return if (want + made == 0) 0 else 200 * both / (want + made)
    }
}
