package com.example.persianfontkeyboard

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.hypot
import kotlin.random.Random

/** «کهکشان رادیو»: هر ستاره یک ایستگاه است؛ با کشیدن انگشت موج را پیدا کنید. */
class TvrRadioGalaxyActivity : AppCompatActivity() {
    private var noise: AudioTrack? = null
    private lateinit var sky: Sky

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sky = Sky(this)
        setContentView(sky)
        Thread {
            val items = try { TvrRepo.load(applicationContext, false).items } catch (_: Exception) { emptyList() }
            val radios = items.filter { it.info.category == StreamCategory.RADIO && !it.info.adult }
            val mine = RadioStore.get(this, "mine").map { it.name }.toSet()
            runOnUiThread { sky.fill(radios.sortedByDescending { it.name in mine }.take(220), mine) }
        }.start()
    }

    /** خش‌خشِ بین موج‌ها */
    private fun static(volume: Float) {
        if (volume <= 0f) { noise?.pause(); return }
        val t = noise ?: run {
            val data = ShortArray(22050) { (Random.nextInt(-2500, 2500) * if (Random.nextInt(400) == 0) 5 else 1).toShort() }
            @Suppress("DEPRECATION")
            AudioTrack(AudioManager.STREAM_MUSIC, 22050, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, data.size * 2, AudioTrack.MODE_STATIC).also {
                it.write(data, 0, data.size)
                it.setLoopPoints(0, data.size, -1)
                noise = it
            }
        }
        t.setVolume(volume)
        t.play()
    }

    override fun onStop() {
        noise?.release()
        noise = null
        super.onStop()
    }

    private inner class Star(val item: StreamItem, val x: Float, val y: Float, val color: Int)

    private inner class Sky(c: Context) : View(c) {
        private var stars = emptyList<Star>()
        private var camX = 0f
        private var camY = 0f
        private var lastX = 0f
        private var lastY = 0f
        private var locked: Star? = null
        private val d = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val lock = Runnable {
            val s = nearest() ?: return@Runnable
            if (distance(s) > 45 * d) return@Runnable
            locked = s
            static(0f)
            RadioStore.play(context, listOf(s.item.toStation()), 0)
            invalidate()
        }

        fun fill(items: List<StreamItem>, mine: Set<String>) {
            // جای هر ستاره از روی نام ساخته می‌شود تا هر بار همان‌جا باشد
            stars = items.map {
                val r = Random(it.name.hashCode())
                val color = when {
                    it.name in mine -> Color.rgb(255, 214, 90)
                    it.info.origin == StreamOrigin.IRANIAN -> Color.rgb(120, 255, 190)
                    it.info.origin == StreamOrigin.AFGHAN -> Color.rgb(255, 150, 130)
                    else -> Color.rgb(150, 190, 255)
                }
                Star(it, (r.nextFloat() - 0.5f) * 1600 * d, (r.nextFloat() - 0.5f) * 2200 * d, color)
            }
            invalidate()
        }

        private fun distance(s: Star) = hypot(s.x - camX, s.y - camY)
        private fun nearest() = stars.minByOrNull { distance(it) }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.action == MotionEvent.ACTION_MOVE) {
                camX = (camX - (e.x - lastX)).coerceIn(-800 * d, 800 * d)
                camY = (camY - (e.y - lastY)).coerceIn(-1100 * d, 1100 * d)
                removeCallbacks(lock)
                val s = nearest()
                if (locked != null && s != locked) {
                    locked = null
                    RadioStore.start(context, Intent(context, TvrRadioService::class.java).setAction("stop"))
                }
                if (locked == null && s != null) static((distance(s) / (220 * d)).coerceIn(0.05f, 0.5f))
            }
            if (e.action == MotionEvent.ACTION_UP && locked == null) postDelayed(lock, 700)
            lastX = e.x
            lastY = e.y
            invalidate()
            return true
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Color.rgb(6, 4, 22))
            val cx = width / 2f
            val cy = height / 2f
            val time = System.currentTimeMillis() / 400.0
            stars.forEachIndexed { i, s ->
                val x = cx + s.x - camX
                val y = cy + s.y - camY
                if (x < -50 || y < -50 || x > width + 50 || y > height + 50) return@forEachIndexed
                val twinkle = (3 + kotlin.math.sin(time + i).toFloat()) * d
                paint.color = s.color
                paint.alpha = 60
                canvas.drawCircle(x, y, twinkle * 3, paint)
                paint.alpha = 255
                canvas.drawCircle(x, y, twinkle, paint)
                if (distance(s) < 130 * d) {
                    paint.textSize = 13 * d
                    canvas.drawText(s.item.name, x, y - 16 * d, paint)
                }
            }
            paint.color = Color.WHITE
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * d
            canvas.drawCircle(cx, cy, if (locked == null) 45 * d else 52 * d, paint)
            paint.style = Paint.Style.FILL
            paint.textSize = 18 * d
            val title = locked?.let { "📡 " + it.item.name }
                ?: if (stars.isEmpty()) AppLang.t("در حال ساختن کهکشان…", "Building the galaxy…")
                else AppLang.t("بکشید و روی یک ستاره بمانید", "Drag and rest on a star")
            canvas.drawText(title, cx, height - 70 * d, paint)
            postInvalidateDelayed(60)
        }
    }
}
