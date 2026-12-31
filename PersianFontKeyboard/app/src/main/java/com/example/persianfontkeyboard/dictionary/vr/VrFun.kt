package com.example.persianfontkeyboard.dictionary.vr

import com.example.persianfontkeyboard.physical.showPersian
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaRecorder
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import java.io.File

/** دوبله، راه شاهی، نوروز، پیک شاهی و مُهر استوانه‌ای. */
internal class VrFun(private val act: Activity, private val r: VrHallRenderer, private val x: VrExtras) {
    private val prefs = act.getSharedPreferences("vr_extras", 0)
    private var recorder: MediaRecorder? = null
    private var from = -1
    private var to = -1
    private var picked = false
    private var deadline = 0L

    private fun voice(i: Int) = File(act.filesDir, "vr_voice_$i.m4a")

    fun menu() {
        val items = arrayOf("🎙 دوبله با صدای خودم", "🗺 راه شاهی", if (r.crowd > 2) "🌸 پایان جشن نوروز" else "🌸 جشن نوروز", "🏇 بازی پیک شاهی", "🔏 کارگاه مُهر")
        AlertDialog.Builder(act).setTitle("سرگرمی‌ها").setItems(items) { _, i ->
            when (i) {
                0 -> dubbing()
                1 -> road()
                2 -> nowruz()
                3 -> courier()
                4 -> seal()
            }
            Unit
        }.showPersian()
    }

    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()

    /** صدای ضبط‌شده را پخش می‌کند و مدتش را برمی‌گرداند؛ اگر نبود ۰. */
    /** صدای ضبط‌شدهٔ معرفی، اگر باشد. */
    fun dubFile(i: Int): File? = voice(i).takeIf { it.exists() }

    fun stop() {
        recorder?.let { try { it.stop() } catch (e: RuntimeException) { } ; it.release() }
        recorder = null
    }

    private fun dubbing() {
        if (ActivityCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 71)
            toast("اجازهٔ میکروفون را بدهید و دوباره انتخاب کنید.")
            return
        }
        val names = VrHero.values().map { it.title + if (voice(it.ordinal).exists()) " ✓" else "" }.toTypedArray()
        AlertDialog.Builder(act).setTitle("صدای کدام شخصیت؟").setItems(names) { _, i -> record(i) }.showPersian()
    }

    private fun record(i: Int) {
        stop()
        val tmp = File(act.cacheDir, "vr_voice_tmp.m4a")
        try {
            @Suppress("DEPRECATION") val m = MediaRecorder()
            recorder = m
            m.setAudioSource(MediaRecorder.AudioSource.MIC)
            m.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            m.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            m.setOutputFile(tmp.path); m.prepare(); m.start()
        } catch (e: Exception) { stop(); return toast("ضبط شروع نشد.") }
        AlertDialog.Builder(act).setTitle("در حال ضبط…").setMessage(x.intros[i]).setCancelable(false)
            .setPositiveButton("ذخیره") { _, _ ->
                val ok = try { recorder?.stop(); recorder != null } catch (e: RuntimeException) { false }
                stop()
                if (ok) tmp.copyTo(voice(i), overwrite = true) else toast("ضبط ذخیره نشد.")
            }
            .setNegativeButton("لغو") { _, _ -> stop() }
            .setNeutralButton("حذف صدای قبلی") { _, _ -> stop(); voice(i).delete() }
            .showPersian()
    }

    private fun picture(title: String, b: Bitmap, share: Boolean) {
        val d = AlertDialog.Builder(act).setTitle(title)
            .setView(ImageView(act).apply { setImageBitmap(b); adjustViewBounds = true })
            .setPositiveButton("باشه", null)
        if (share) d.setNegativeButton("ارسال") { _, _ -> x.share(b) }
        d.showPersian()
    }

    private fun road() {
        val b = Bitmap.createBitmap(1000, 620, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(0xFFE6D3A8.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 34f }
        val cities = listOf(Triple("شوش", 880f, 480f), Triple("اربیل", 660f, 260f), Triple("کیلیکیه", 380f, 330f), Triple("سارد", 110f, 180f))
        p.color = 0xFF8E1F1F.toInt(); p.strokeWidth = 8f
        for (k in 0 until cities.size - 1) c.drawLine(cities[k].second, cities[k].third, cities[k + 1].second, cities[k + 1].third, p)
        p.color = 0xFF3A2410.toInt()
        for ((name, cx, cy) in cities) { c.drawCircle(cx, cy, 14f, p); c.drawText(name, cx, cy + 55f, p) }
        c.drawText("راه شاهی: از شوش تا سارد، نزدیک به ۲۵۰۰ کیلومتر", 500f, 60f, p)
        c.drawText("پیاده حدود ۹۰ روز؛ پیک‌ها بسیار زودتر می‌رسیدند.", 500f, 110f, p)
        c.drawText("نقشه طرح‌واره است.", 500f, 590f, p)
        picture("داریوش: این راه من است", b, false)
        x.speak("این راه شاهی من است، از شوش تا سارد. پیک‌هایم منزل به منزل پیام می‌بردند.", 1)
    }

    private fun nowruz() {
        val on = r.crowd <= 2
        r.crowd = if (on) 6 else 2
        r.season = if (on) 1 else 0
        x.musicShift(if (on) 1.26 else 1.0)
        if (on) toast("نوروزتان پیروز! پیشکش‌آوران در تالار تخت جمشید رژه می‌روند.")
    }

    private fun courier() {
        from = (0..4).random()
        to = (0..4).filter { it != from }.random()
        picked = false
        deadline = android.os.SystemClock.uptimeMillis() + 45000
        x.info("پیک شاهی", "در ۴۵ ثانیه پیام را از ${VrHero.values()[from].title} بگیرید و به ${VrHero.values()[to].title} برسانید.")
    }

    /** از حلقهٔ VrExtras صدا زده می‌شود. */
    fun tick() {
        if (from < 0) return
        val left = deadline - android.os.SystemClock.uptimeMillis()
        if (left < 0) { from = -1; return toast("زمان تمام شد. دوباره تلاش کنید.") }
        val goal = VrCharacters.STATUES[if (picked) to else from]
        if (kotlin.math.hypot(r.playerX - goal[0], r.playerZ - goal[1]) > 1.5f) return
        if (!picked) { picked = true; return toast("پیام را گرفتید. حالا بشتابید به سوی ${VrHero.values()[to].title}!") }
        from = -1
        val took = ((45000 - left) / 1000).toInt()
        val best = minOf(took, prefs.getInt("courier", 99))
        prefs.edit().putInt("courier", best).apply()
        x.info("پیام رسید!", "زمان شما: $took ثانیه\nبهترین زمان: $best ثانیه")
    }

    /** گواهی بازدید: همهٔ لوح‌ها در همین بازدید و دست‌کم سه نشانهٔ مشق‌شده. */
    fun certificate(seen: Int, total: Int, traced: Int) {
        if (total == 0 || seen < total || traced < 3) {
            x.info("گواهی بازدید", "برای گواهی، همهٔ لوح‌ها را در همین بازدید باز کنید و سه نشانه را مشق کنید.\n\nلوح‌ها: $seen از $total\nنشانه‌های مشق‌شده: ${minOf(traced, 3)} از ۳")
            return
        }
        val input = EditText(act).apply { hint = "نام شما"; maxLines = 1 }
        AlertDialog.Builder(act).setTitle("گواهی بازدید").setView(input)
            .setPositiveButton("ساخت گواهی") { _, _ ->
                val name = input.text.toString().take(20).trim()
                if (name.isNotEmpty()) picture("گواهی بازدید", certificateBitmap(name, total, traced), true)
            }.showPersian()
    }

    private fun certificateBitmap(name: String, total: Int, traced: Int): Bitmap {
        val b = Bitmap.createBitmap(1000, 700, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(0xFFE9D9B0.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 14f; color = 0xFF8A6420.toInt() }
        c.drawRect(30f, 30f, 970f, 670f, p)
        p.strokeWidth = 4f; c.drawRect(52f, 52f, 948f, 648f, p)
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.color = 0xFF4A2A18.toInt()
        fun line(text: String, y: Float, size: Float) {
            p.textSize = size; p.textScaleX = 1f
            p.textScaleX = minOf(1f, 860f / maxOf(1f, p.measureText(text)))
            c.drawText(text, 500f, y, p)
        }
        line("گواهی بازدید از تالار کتیبه‌ها", 160f, 56f)
        line(x.cuneiform(name), 300f, 90f)
        line(name, 400f, 60f)
        line("$total لوح را خواند و $traced نشانه را مشق کرد.", 500f, 36f)
        line(java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, java.util.Locale("fa", "IR")).format(java.util.Date()), 590f, 32f)
        return b
    }

    private fun seal() {
        val input = EditText(act).apply { hint = "نام شما"; maxLines = 1 }
        AlertDialog.Builder(act).setTitle("کارگاه مُهر").setView(input)
            .setNeutralButton("✍️ مشق نامم") { _, _ ->
                val name = input.text.toString().take(20).trim()
                if (name.isNotEmpty()) VrTrace.show(act, x.cuneiform(name), android.graphics.Typeface.DEFAULT)
            }
            .setPositiveButton("ساخت مُهر") { _, _ ->
                val name = input.text.toString().take(20).trim()
                if (name.isNotEmpty()) picture("مُهر شما", sealBitmap(x.cuneiform(name).toString(), name), true)
            }.showPersian()
    }

    /** اثر غلتیدهٔ مُهر روی گِل: نقش ماه و نخل و نام به خط میخی. */
    private fun sealBitmap(signs: String, name: String): Bitmap {
        val b = Bitmap.createBitmap(1024, 420, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(0xFF9A6238.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC58A58.toInt(); textAlign = Paint.Align.CENTER }
        c.drawRoundRect(30f, 40f, 994f, 380f, 50f, 50f, p)
        p.color = 0xFF5A3218.toInt(); p.strokeWidth = 12f
        for (cx in floatArrayOf(130f, 894f)) {
            c.drawLine(cx, 340f, cx, 130f, p)
            for (k in -3..3) c.drawLine(cx, 140f, cx + k * 28f, 90f + k * k * 8f, p)
        }
        c.drawCircle(512f, 100f, 32f, p)
        p.textSize = 70f
        p.textScaleX = minOf(1f, 620f / maxOf(1f, p.measureText(signs)))
        c.drawText(signs, 512f, 235f, p)
        p.textScaleX = 1f; p.textSize = 46f
        c.drawText(name, 512f, 330f, p)
        return b
    }
}
