package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.view.MotionEvent
import android.view.View
import android.widget.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** تایم‌لاین چندترک: ترک ۱ سازها، ترک ۲ تا ۴ صدا. */
class TimelineDialog(private val host: Activity, private val engine: ComposerEngine, private val library: File?, private val onChange: () -> Unit) {
    private val dir = File(host.filesDir, "timeline").apply { mkdirs() }
    private val store = File(dir, "arrangement.tsv")
    private val song = Arrangement().apply { load(store) }
    private var head = 0L
    private var punchIn = -1L
    private var punchOut = -1L
    private var automate = false
    private var erase = false
    private var generation = 0   // با هر توقف عوض می‌شود تا میکسِ دیررسیده پخش/ضبط را شروع نکند
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var cancelCalibration: (() -> Unit)? = null
    private var player: MediaPlayer? = null
    private var recorder: MediaRecorder? = null
    private var take: Clip? = null
    private lateinit var view: Lanes

    private fun toast(s: String) = Toast.makeText(host, s, Toast.LENGTH_SHORT).show()

    fun show() {
        val box = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        view = Lanes()
        var row = LinearLayout(host)
        val actions = listOf<Pair<String, () -> Unit>>(
            "+ کلیپ" to { addClip() }, "▶ پخش" to { preview() }, "● صدا" to { record() }, "■" to { stop() },
            "Punch ورود" to { punchIn = head }, "Punch خروج" to { punchOut = head },
            "اتوماسیون" to { automate = !automate; toast(if (automate) "لمس ترک: نقطهٔ بلندی" else "جابه‌جایی کلیپ") },
            "🗑 حذف" to { erase = !erase; toast(if (erase) "لمس کلیپ یا نقطه: حذف" else "حالت حذف خاموش شد") },
            "Bus/افکت" to { effects() }, "تنظیم تأخیر" to { calibrate() }, "خروجی" to { export() })
        actions.forEachIndexed { i, (label, action) ->
            if (i % 4 == 0) { row = LinearLayout(host); box.addView(row) }
            row.addView(Button(host).apply { text = label; textSize = 11f; setOnClickListener { action(); view.invalidate() } },
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        box.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        android.app.Dialog(host, android.R.style.Theme_DeviceDefault_NoActionBar).apply {
            setContentView(box)
            setOnDismissListener { stop(); song.save(store); onChange() }
            show()
        }
    }

    private fun addClip() {
        val files = library?.listFiles()?.sortedBy { it.name } ?: emptyList()
        AlertDialog.Builder(host).setTitle("کلیپ از کتابخانه")
            .setItems(files.map { it.name.substringAfter("__") }.toTypedArray()) { _, i ->
                AlertDialog.Builder(host).setItems(arrayOf("ترک ۲", "ترک ۳", "ترک ۴")) { _, t ->
                    song.clips.add(Clip(files[i].path, t + 1, head)); view.invalidate()
                }.show()
            }.show()
    }

    private fun mix(bits: Int, done: (File) -> Unit) {
        toast("در حال میکس…")
        Thread {
            try {
                val synthFile = File(host.cacheDir, "synth.wav")
                engine.exportWav(synthFile, effects = false)
                val raw = synthFile.readBytes()
                val shorts = ByteBuffer.wrap(raw, 44, raw.size - 44).slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val synth = ShortArray(shorts.remaining()).also { shorts.get(it) }
                val out = File(host.cacheDir, "mix_${System.currentTimeMillis()}.wav")
                song.render(out, if (engine.notes().isEmpty()) ShortArray(0) else synth, bits, engine.bpm) { Samples.decode(it, 44100) }
                host.runOnUiThread { done(out) }
            } catch (_: Throwable) { host.runOnUiThread { toast("میکس ممکن نشد") } }
        }.start()
    }

    private fun play(file: File, from: Long) {
        player?.release(); player = null
        val p = MediaPlayer()
        try { p.setDataSource(file.path); p.prepare(); p.seekTo(from.toInt()); p.start(); player = p }
        catch (_: Exception) { p.release(); toast("پخش ممکن نشد") }
    }

    private fun preview() { stop(); val id = generation; mix(16) { if (id == generation) play(it, head) } }

    private fun record() {
        stop()
        val mic = android.Manifest.permission.RECORD_AUDIO
        if (host.checkSelfPermission(mic) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            host.requestPermissions(arrayOf(mic), 7); return
        }
        val punch = punchIn >= 0 && punchOut > punchIn
        val from = if (punch) maxOf(0L, punchIn - 2000) else head
        val id = generation
        mix(16) { backing ->
            if (id != generation) return@mix
            val file = File(dir, "take_${System.currentTimeMillis()}.m4a")
            @Suppress("DEPRECATION") val r = MediaRecorder()
            try {
                r.setAudioSource(MediaRecorder.AudioSource.MIC)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioSamplingRate(44100); r.setAudioEncodingBitRate(160000)
                r.setOutputFile(file.path); r.prepare(); r.start()
                recorder = r
                val late = latency()   // ابتدای ضبط به اندازهٔ تأخیر گوشی جلو کشیده می‌شود
                take = if (punch) Clip(file.path, 1, punchIn, punchIn - from + late, punchOut - punchIn)
                    else Clip(file.path, 1, from, late)
                play(backing, from)
                if (punch) view.postDelayed({ if (recorder === r) { stop(); view.invalidate() } }, punchOut - from + latency() + 300)
            } catch (_: Exception) { r.release(); toast("میکروفون در دسترس نیست") }
        }
    }

    /** هنگام ترک صفحه: ضبط و پخش قطع و برداشت نگه داشته می‌شود. */
    fun pause() { stop(); song.save(store) }

    private fun stop() {
        generation++
        cancelCalibration?.invoke()
        player?.release(); player = null
        recorder?.let { r ->
            try { r.stop(); take?.let { song.clips.add(it) } } catch (_: Exception) {}
            r.release()
        }
        recorder = null; take = null
    }

    private fun prefs() = host.getSharedPreferences("composer_timeline", android.content.Context.MODE_PRIVATE)
    private fun latency() = prefs().getLong("latency", 0L)

    /** یک تق از بلندگو پخش و با همان مسیر ضبط، دوباره شنیده می‌شود. */
    private fun calibrate() {
        stop()
        val mic = android.Manifest.permission.RECORD_AUDIO
        if (host.checkSelfPermission(mic) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            host.requestPermissions(arrayOf(mic), 7); return
        }
        toast("هدفون را جدا کنید و ساکت بمانید…")
        val click = File(host.cacheDir, "click.wav")
        val heard = File(host.cacheDir, "heard.m4a")
        val tone = ShortArray(44100 * 2) { if (it in 44100 until 44541) (if (it / 22 % 2 == 0) 28000 else -28000).toShort() else 0 }
        Arrangement().render(click, tone, 16, 90) { ShortArray(0) }
        @Suppress("DEPRECATION") val r = MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100); r.setAudioEncodingBitRate(160000)
            r.setOutputFile(heard.path); r.prepare(); r.start()
            play(click, 0)
        } catch (_: Exception) { r.release(); toast("میکروفون در دسترس نیست"); return }
        val finish = Runnable {
            cancelCalibration = null
            try { r.stop() } catch (_: Exception) {}
            r.release()
            Thread {
                val late = try { Latency.find(Samples.decode(heard, 44100), 1000) } catch (_: Exception) { null }
                host.runOnUiThread {
                    if (late != null) prefs().edit().putLong("latency", late).apply()
                    toast(if (late != null) "تأخیر تنظیم شد: $late میلی‌ثانیه" else "صدای تق شنیده نشد؛ بلندی را بیشتر کنید")
                }
            }.start()
        }
        cancelCalibration = { cancelCalibration = null; main.removeCallbacks(finish); r.release() }
        main.postDelayed(finish, 2600)
    }

    private fun effects() {
        val names = listOf("chorus", "flanger", "phaser", "distortion", "gate")
        val labels = listOf("سازها", "صدا").flatMap { bus -> names.map { "$bus: $it" } + "$bus: دیلی ping-pong" } + "سایدچین (صدا سازها را کم می‌کند)"
        val checked = BooleanArray(labels.size) {
            if (it == 12) song.sidechain else if (it % 6 == 5) song.send[it / 6] > 0 else names[it % 6] in song.inserts[it / 6]
        }
        AlertDialog.Builder(host).setMultiChoiceItems(labels.toTypedArray(), checked) { _, i, on ->
            if (i == 12) song.sidechain = on
            else if (i % 6 == 5) song.send[i / 6] = if (on) 0.35f else 0f
            else if (on) song.inserts[i / 6].add(names[i % 6]) else song.inserts[i / 6].remove(names[i % 6])
        }.setPositiveButton("بستن", null).setOnDismissListener { song.save(store); onChange() }.show()
    }

    private fun export() {
        AlertDialog.Builder(host).setItems(arrayOf("WAV 16 بیت", "WAV 24 بیت", "WAV 32 بیت")) { _, i ->
            mix(16 + i * 8) { file ->
                val target = File(File(host.filesDir, "composer_outbox").apply { mkdirs() }, file.name)
                toast(if (file.renameTo(target)) "با برگشت، در کتابخانهٔ استودیو دیده می‌شود" else "ذخیره نشد")
            }
        }.show()
    }

    /** هر dp = ۱۰۰ میلی‌ثانیه. کلیپ را بکشید؛ لمس خالی = جای پخش. */
    private inner class Lanes : View(host) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val scale = resources.displayMetrics.density / 100f
        private var drag: Clip? = null
        private var grab = 0L
        private var scroll = 0L
        private var lastX = 0f

        private fun x(ms: Long) = (ms - scroll) * scale

        override fun onDraw(c: Canvas) {
            val h = height / 4f
            paint.textSize = h / 7
            for (t in 0..3) {
                paint.color = if (t % 2 == 0) Color.rgb(40, 40, 48) else Color.rgb(52, 52, 60)
                c.drawRect(0f, t * h, width.toFloat(), (t + 1) * h, paint)
                paint.color = Color.LTGRAY
                c.drawText(if (t == 0) "سازها" else "صدا $t", 8f, t * h + paint.textSize, paint)
            }
            for (k in song.clips) {
                paint.color = Color.rgb(70, 140, 220)
                val len = if (k.lengthMs > 0) k.lengthMs else 4000L
                c.drawRoundRect(x(k.startMs), k.track * h + h * 0.25f, x(k.startMs + len), (k.track + 1) * h - 6, 8f, 8f, paint)
            }
            paint.color = Color.YELLOW; paint.strokeWidth = 4f
            for (t in 0..3) {
                val list = song.points.filter { it.track == t }.sortedBy { it.ms }
                var px = 0f; var py = -1f
                for (step in 0..60) {
                    if (list.isEmpty()) break
                    val sx = width * step / 60f
                    val sy = (t + 1) * h - song.gain(t, scroll + (sx / scale).toLong()) / 1.5f * h
                    if (py >= 0) c.drawLine(px, py, sx, sy, paint)
                    px = sx; py = sy
                }
                list.forEach { c.drawCircle(x(it.ms), (t + 1) * h - it.gain / 1.5f * h, 9f, paint) }
            }
            for ((ms, color) in listOf(head to Color.RED, punchIn to Color.GREEN, punchOut to Color.GREEN)) if (ms >= 0) {
                paint.color = color; c.drawLine(x(ms), 0f, x(ms), height.toFloat(), paint)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val h = height / 4f
            val t = (e.y / h).toInt().coerceIn(0, 3)
            val ms = maxOf(0L, scroll + (e.x / scale).toLong())
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = e.x
                    if (erase) {
                        drag = null
                        val point = song.points.lastOrNull { it.track == t && kotlin.math.abs(x(it.ms) - e.x) < 20 * resources.displayMetrics.density }
                        if (point != null) song.points.remove(point)
                        else song.clips.lastOrNull { it.track == t && ms >= it.startMs && ms <= it.startMs + (if (it.lengthMs > 0) it.lengthMs else 4000L) }
                            ?.let { song.clips.remove(it) }
                    }
                    else if (automate) song.points.add(Point(t, ms, ((t + 1) * h - e.y) / h * 1.5f))
                    else {
                        drag = song.clips.lastOrNull { it.track == t && ms >= it.startMs && ms <= it.startMs + (if (it.lengthMs > 0) it.lengthMs else 4000L) }
                        grab = ms - (drag?.startMs ?: 0L)
                        if (drag == null) head = ms
                    }
                }
                MotionEvent.ACTION_MOVE -> if (!automate && !erase) {
                    val clip = drag
                    if (clip != null) { clip.startMs = maxOf(0L, ms - grab); if (t > 0) clip.track = t }
                    else scroll = maxOf(0L, scroll - ((e.x - lastX) / scale).toLong())
                    lastX = e.x
                }
                MotionEvent.ACTION_UP -> drag = null
            }
            invalidate()
            return true
        }
    }
}
