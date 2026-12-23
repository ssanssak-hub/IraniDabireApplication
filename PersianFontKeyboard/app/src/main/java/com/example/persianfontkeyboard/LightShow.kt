package com.example.persianfontkeyboard

import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.view.View
import android.widget.*
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * لایهٔ نور پارتی روی صفحهٔ آهنگ‌سازی؛ لمس‌ها از آن رد می‌شوند.
 * تنظیمات برای هر پروژه (آهنگ) جدا ذخیره می‌شود.
 */
class LightShowView(
    context: Context,
    private val song: () -> String,
    private val playFrame: () -> Long,   // منفی یعنی پخش متوقف است
    private val bpm: () -> Int,
    private val length: () -> Long      // طول آهنگ به فریم
) : View(context) {
    private val prefs = context.getSharedPreferences("composer_lights", Context.MODE_PRIVATE)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    private val effects = listOf("🎉 پارتی (همه با هم)", "نورافکن دیسکو", "لیزر", "موج رنگ با ضرب", "جرقه با هر نت", "اکولایزر")
    private val palettes = listOf(
        "رنگین‌کمان" to intArrayOf(0xFF1744, 0xFF9100, 0xFFEA00, 0x00E676, 0x2979FF, 0xD500F9),
        "نئون" to intArrayOf(0x00E5FF, 0xFF00E5, 0x76FF03),
        "گرم" to intArrayOf(0xFF3D00, 0xFFAB00, 0xFF4081),
        "سرد" to intArrayOf(0x2962FF, 0x00B8D4, 0x7C4DFF),
        "طلایی" to intArrayOf(0xFFD54F, 0xFFF8E1, 0xFFA000))
    private val modes = listOf("خاموش", "فقط موقع پخش آهنگ", "همیشه (موقع نواختن هم)")

    private class Spark(val x: Float, val y: Float, val color: Int, val born: Long)
    private val sparks = ArrayList<Spark>()
    private val bars = FloatArray(12)
    private var previewUntil = 0L

    private fun get(key: String, def: Int) = prefs.getInt("${song()}|$key", def)
    private fun set(key: String, v: Int) { prefs.edit().putInt("${song()}|$key", v).apply(); invalidate() }

    private fun active(): Boolean {
        if (System.currentTimeMillis() < previewUntil) return true
        return when (get("mode", 0)) { 1 -> playFrame() >= 0; 2 -> true; else -> false }
    }

    /** با هر نت صدا زده می‌شود (روی رشتهٔ اصلی). */
    fun hit(pitch: Float) {
        if (!active()) return
        bars[pitch.toInt().mod(12)] = 1f
        val colors = palettes[get("palette", 0)].second
        if (sparks.size > 60) sparks.removeAt(0)
        sparks.add(Spark(Random.nextFloat(), Random.nextFloat() * 0.8f, colors.random(), System.currentTimeMillis()))
    }

    private fun argb(alpha: Float, rgb: Int) = (alpha.coerceIn(0f, 1f) * 255).toInt().shl(24) or rgb

    override fun onDraw(c: Canvas) {
        if (!active()) { sparks.clear(); torch(false); postInvalidateDelayed(150); return }
        val w = width.toFloat(); val h = height.toFloat()
        val now = System.currentTimeMillis()
        // صحنه: ربع اول = شروع، یک‌پنجم آخر = پایان، میانه = اوج
        val at = if (playFrame() >= 0 && length() > 0) playFrame().toFloat() / length() else 0.5f
        val scene = if (at < 0.25f) "intro" else if (at > 0.8f) "outro" else ""
        val effect = get(scene + "Effect", 0).let { if (scene != "" && it > 0) it - 1 else get("effect", 0) }
        val colors = palettes[get(scene + "Palette", 0).let { if (scene != "" && it > 0) it - 1 else get("palette", 0) }].second
        val power = get("power", 60) / 100f
        val time = now % 1_000_000 / 1000f * (0.3f + get("speed", 50) / 50f)
        // ضرب آهنگ؛ در سرعت بالا هر دو ضرب یک بار، تا چشمک تند نشود
        val frame = playFrame()
        var beats = if (frame >= 0) frame / 44100f * bpm() / 60f else now % 1_000_000 / 1000f * bpm() / 60f
        if (bpm() > 120) beats /= 2
        val pulse = (1f - beats.mod(1f)).let { it * it }
        fun color(i: Int) = colors[i.mod(colors.size)]
        fun on(i: Int) = effect == i || effect == 0
        paint.shader = null; paint.style = Paint.Style.FILL
        if (on(3)) { paint.color = argb(power * (0.05f + 0.2f * pulse), color(beats.toInt())); c.drawRect(0f, 0f, w, h, paint) }
        if (on(1)) for (i in 0..3) {
            val x = w * (0.5f + 0.45f * sin(time * (0.7f + i * 0.23f) + i * 2))
            val y = h * (0.45f + 0.4f * cos(time * (0.5f + i * 0.17f) + i))
            val r = w * 0.38f
            paint.shader = RadialGradient(x, y, r, argb(power * 0.55f, color(i)), argb(0f, color(i)), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, paint)
        }
        paint.shader = null
        if (on(2)) for (i in 0..5) {
            val from = if (i % 2 == 0) 0f else w
            val x = w * (0.5f + 0.5f * sin(time * 0.8f + i * 1.1f))
            paint.color = argb(power * 0.25f, color(i)); paint.strokeWidth = 9 * d
            c.drawLine(from, 0f, x, h, paint)
            paint.color = argb(power, color(i)); paint.strokeWidth = 2 * d
            c.drawLine(from, 0f, x, h, paint)
        }
        if (on(4)) {
            sparks.removeAll { now - it.born > 700 }
            for (s in sparks) {
                val age = (now - s.born) / 700f
                paint.color = argb(power * (1 - age), s.color)
                for (k in 0..7) {
                    val a = k * 0.785f
                    c.drawCircle(s.x * w + cos(a) * age * 60 * d, s.y * h + sin(a) * age * 60 * d, 4 * d * (1 - age) + d, paint)
                }
            }
        }
        if (on(5)) for (i in bars.indices) {
            paint.color = argb(power * 0.7f, color(i))
            c.drawRect(i * w / 12 + d, h - h * 0.18f * bars[i], (i + 1) * w / 12 - d, h, paint)
            bars[i] *= 0.9f
        }
        torch(get("torch", 0) == 1 && beats.mod(1f) < 0.5f)
        postInvalidateOnAnimation()
    }

    private var lit = false
    fun torch(on: Boolean) {
        if (on == lit) return
        lit = on
        try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            manager.setTorchMode(id, on)
        } catch (_: Exception) {}
    }
    override fun onDetachedFromWindow() { torch(false); super.onDetachedFromWindow() }

    fun showSettings() {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding((20 * d).toInt(), 0, (20 * d).toInt(), 0) }
        fun label(text: String) = box.addView(TextView(context).apply { this.text = text })
        fun pick(title: String, key: String, items: List<String>) {
            label(title)
            box.addView(Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, items)
                setSelection(get(key, 0))
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) { if (i != get(key, 0)) set(key, i) }
                    override fun onNothingSelected(p: AdapterView<*>?) {}
                }
            })
        }
        fun slider(title: String, key: String, def: Int) {
            label(title)
            box.addView(SeekBar(context).apply {
                max = 100; progress = get(key, def)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) set(key, p) }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            })
        }
        pick("کی روشن باشد", "mode", modes)
        pick("جلوه", "effect", effects)
        pick("رنگ‌ها", "palette", palettes.map { it.first })
        slider("شدت نور", "power", 60)
        slider("سرعت حرکت", "speed", 50)
        for ((scene, title) in listOf("intro" to "شروع", "outro" to "پایان")) {
            pick("جلوهٔ $title آهنگ", scene + "Effect", listOf("مثل اوج") + effects)
            pick("رنگ $title آهنگ", scene + "Palette", listOf("مثل اوج") + palettes.map { it.first })
        }
        pick("فلش گوشی با ضرب", "torch", listOf("خاموش", "روشن"))
        label("⚠ اگر به نور متحرک حساس هستید، خاموش بگذارید.")
        AlertDialog.Builder(context).setTitle("💡 نور آهنگ «${song()}»")
            .setView(ScrollView(context).apply { addView(box) })
            .setPositiveButton("باشه", null)
            .setNeutralButton("پیش‌نمایش ۸ ثانیه") { _, _ -> previewUntil = System.currentTimeMillis() + 8000; invalidate() }
            .show()
    }
}
