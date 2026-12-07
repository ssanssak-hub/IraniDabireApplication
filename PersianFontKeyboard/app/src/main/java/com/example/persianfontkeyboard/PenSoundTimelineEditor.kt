package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

/** یک ضربه (یا گروه ضربه‌های هم‌زمانِ تقارن) که صدا دارد و در ویرایشگر همگام‌سازی صدا دیده می‌شود. */
class SoundEditItem(
    val strokes: List<DesignStroke>,
    val penId: String,
    val layerId: Int,
    val startMs: Long,
    val durationMs: Long
) {
    val offsetMs: Long get() = strokes.firstOrNull()?.soundOffsetMs ?: 0L
    val muted: Boolean get() = strokes.firstOrNull()?.soundMuted == true
}

/** نوار کوچکِ نمایش زمان ضربه (خاکستری) و جای صدا (رنگی، یا قرمز اگر بی‌صدا). */
private class SoundBarView(ctx: Context, private val total: Long) : View(ctx) {
    var item: SoundEditItem? = null
    private val bg = Paint().apply { color = 0x22888888 }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF90A4AE.toInt() }
    private val snd = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val it = item ?: return
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || total <= 0L) return
        c.drawRect(0f, 0f, w, h, bg)
        fun x(ms: Long) = (ms.coerceIn(0L, total).toFloat() / total) * w
        r.set(x(it.startMs), h * 0.1f, maxOf(x(it.startMs + it.durationMs), x(it.startMs) + 3f), h * 0.45f)
        c.drawRoundRect(r, 3f, 3f, stroke)
        snd.color = if (it.muted) 0xFFE53935.toInt() else 0xFF42A5F5.toInt()
        val s0 = (it.startMs + it.offsetMs).coerceAtLeast(0L)
        r.set(x(s0), h * 0.55f, maxOf(x(s0 + it.durationMs), x(s0) + 3f), h * 0.9f)
        c.drawRoundRect(r, 3f, 3f, snd)
    }
}

/**
 * همگام‌سازی صدا با ضربه‌های طراحی: صدای هر ضربه یا هر لایه را روی خط زمانی کمی جلو و عقب ببرید، یا برای یک ضربهٔ خاص
 * بی‌صدایش کنید. جابه‌جایی فقط جای صدا را عوض می‌کند، نه تصویر را؛ و در پخش، خروجی ویدیو و فایل صدا اعمال می‌شود.
 */
object PenSoundTimelineEditor {

    private const val MAX_SHIFT = 3000L
    private val STEPS = longArrayOf(-250L, -50L, 50L, 250L)

    private fun dp(a: AppCompatActivity, v: Int) = (v * a.resources.displayMetrics.density + 0.5f).toInt()
    private fun sec(ms: Long) = String.format(Locale.US, "%.2f", ms / 1000.0)
    private fun signed(ms: Long) = (if (ms > 0) "+" else "") + ms + AppLang.t(" م‌ث", " ms")

    private fun btn(a: AppCompatActivity, text: String, onClick: () -> Unit) = Button(a).apply {
        this.text = text; isAllCaps = false; textSize = 11f
        minWidth = 0; minimumWidth = 0
        setPadding(dp(a, 6), 0, dp(a, 6), 0)
        setOnClickListener { onClick() }
    }

    fun show(a: AppCompatActivity, canvas: FreeDesignCanvasView, onChanged: () -> Unit, onPlayAll: () -> Unit) {
        val items = canvas.soundEditItems().filter { PenSoundStore.isActive(a, it.penId) }.take(150)
        val total = canvas.durationMs().coerceAtLeast(400L)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 4))
        }
        if (items.isEmpty()) {
            box.addView(TextView(a).apply {
                text = AppLang.t("هنوز ضربه‌ای با صدا نیست؛ ابتدا برای یک قلم صدا بگذارید و چیزی بکشید.",
                    "No stroke has a sound yet; set a pen sound first and draw something.")
            })
        } else {
            box.addView(TextView(a).apply {
                textSize = 11f
                text = AppLang.t("نوار خاکستری = زمان ضربه، نوار آبی = جای صدا. با دکمه‌ها صدا را جلو/عقب ببرید یا بی‌صدا کنید.",
                    "Gray bar = the stroke, blue bar = the sound. Nudge the sound earlier/later or mute it.")
            })

            // جابه‌جایی کل صدای هر لایه
            val layerIds = items.map { it.layerId }.distinct()
            for (lid in layerIds) {
                val name = canvas.layers.firstOrNull { it.id == lid }?.name ?: lid.toString()
                val lab = TextView(a).apply { textSize = 12f }
                fun upd() { lab.text = AppLang.t("لایه «$name»: ${signed(canvas.layerSoundOffset[lid] ?: 0L)}", "Layer “$name”: ${signed(canvas.layerSoundOffset[lid] ?: 0L)}") }
                upd()
                val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(lab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                for (st in STEPS) row.addView(btn(a, (if (st > 0) "+" else "") + st) {
                    val v = ((canvas.layerSoundOffset[lid] ?: 0L) + st).coerceIn(-MAX_SHIFT, MAX_SHIFT)
                    if (v == 0L) canvas.layerSoundOffset.remove(lid) else canvas.layerSoundOffset[lid] = v
                    upd(); onChanged()
                })
                box.addView(row)
            }

            for ((idx, it) in items.withIndex()) {
                val head = TextView(a).apply { textSize = 12f; setPadding(0, dp(a, 8), 0, 0) }
                val bar = SoundBarView(a, total).apply { item = it }
                fun upd() {
                    head.text = "${idx + 1} · ${PenSoundDialog.penTitle(it.penId)} · " +
                        AppLang.t("شروع ${sec(it.startMs)} ث", "at ${sec(it.startMs)} s") + " · " +
                        (if (it.muted) AppLang.t("🔇 بی‌صدا", "🔇 muted") else signed(it.offsetMs))
                    bar.invalidate()
                }
                upd()
                box.addView(head)
                box.addView(bar, LinearLayout.LayoutParams(-1, dp(a, 22)))
                val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
                for (st in STEPS) row.addView(btn(a, (if (st > 0) "+" else "") + st) {
                    canvas.setSoundOffset(it, (it.offsetMs + st).coerceIn(-MAX_SHIFT, MAX_SHIFT))
                    upd(); onChanged()
                })
                row.addView(btn(a, if (true) "🔇/🔊" else "") {
                    canvas.setSoundMuted(it, !it.muted)
                    upd(); onChanged()
                })
                row.addView(btn(a, "▶") {
                    PenSoundPlayer.playTimeline(a, listOf(PenSoundEvent(it.penId, 0L, it.durationMs)), 1f)
                })
                box.addView(row)
            }
        }
        val dlg = AlertDialog.Builder(a)
            .setTitle(AppLang.t("🎚 همگام‌سازی صدا با ضربه‌ها", "🎚 Sync sound with strokes"))
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton(AppLang.t("تأیید", "OK"), null)
            .setNeutralButton(AppLang.t("▶ پخش طراحی", "▶ Play design")) { _, _ -> onPlayAll() }
            .setNegativeButton(AppLang.t("صفر کردن همه", "Reset all")) { _, _ ->
                canvas.resetSoundEdits(); onChanged()
            }
            .create()
        dlg.setOnDismissListener { PenSoundPlayer.stopTimeline() }
        dlg.showStyled()
    }
}
