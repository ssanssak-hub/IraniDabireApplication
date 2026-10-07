package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * ذخیره و بازیابی «پروژهٔ قابل ویرایش» طراحی آزاد.
 *
 * هر پروژه یک پوشه است:
 *   project.json  ← ضربه‌ها، حروف، رنگ‌ها و تنظیمات (مختصات نسبی به اندازهٔ بوم)
 *   bg.jpg        ← عکس پس‌زمینه (اگر داشته باشد)
 *   thumb.jpg     ← پیش‌نمایش برای گالری
 *
 * همین قالب برای «پیش‌نویس خودکار» هم استفاده می‌شود تا با بسته‌شدن ناگهانی برنامه
 * یا کشته‌شدن پردازه، طراحی از بین نرود.
 */
object FreeDesignProject {

    const val JSON_NAME = "project.json"
    const val BG_NAME = "bg.jpg"
    const val THUMB_NAME = "thumb.jpg"
    private const val VERSION = 2

    class Loaded(
        val designMode: Boolean,
        val script: AncientScript,
        val letters: List<String>
    )

    fun isProject(dir: File): Boolean = dir.isDirectory && File(dir, JSON_NAME).exists()

    fun getName(dir: File): String {
        val fallback = "طراحی بدون نام"
        return try {
            val value = JSONObject(File(dir, JSON_NAME).readText(Charsets.UTF_8))
                .optString("name", "")
                .trim()
            if (value.isNotEmpty()) value else fallback
        } catch (_: Exception) {
            fallback
        }
    }

    fun rename(dir: File, name: String): Boolean {
        if (!isProject(dir)) return false
        val clean = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (clean.isEmpty()) return false
        return try {
            val file = File(dir, JSON_NAME)
            val root = JSONObject(file.readText(Charsets.UTF_8))
            root.put("name", clean)
            val tmp = File(dir, "$JSON_NAME.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun r4(v: Float): Double = (v * 10000f).roundToInt() / 10000.0

    /**
     * پروژه را در پوشهٔ dir می‌نویسد. باید روی ترد پس‌زمینه صدا زده شود؛
     * اما snapshot لازم (strokes) را از ترد اصلی بگیرید: فهرست ضربه‌ها کپی می‌شود.
     */
    fun write(
        dir: File,
        canvas: FreeDesignCanvasView,
        designMode: Boolean,
        script: AncientScript,
        letters: List<String>,
        strokesSnapshot: List<DesignStroke>,
        bgSnapshot: Bitmap?,
        writeBackground: Boolean,
        thumb: Bitmap?,
        projectName: String = "طراحی بدون نام"
    ): Boolean {
        val w = canvas.width.toFloat()
        val h = canvas.height.toFloat()
        if (w <= 0f || h <= 0f) return false
        dir.mkdirs()

        val root = JSONObject()
        root.put("v", VERSION)
        root.put("name", projectName.trim().ifEmpty { "طراحی بدون نام" })
        root.put("w", w.toInt())
        root.put("h", h.toInt())
        root.put("designMode", designMode)
        root.put("script", script.name)
        root.put("letters", JSONArray(letters))
        root.put("letterSize", r4(canvas.letterSizePx / w))
        root.put("letterAlpha", canvas.letterAlpha)
        root.put("letterColor", canvas.letterColor)
        root.put("letterGap", r4(canvas.letterGap))
        root.put("offX", r4(canvas.letterOffsetX / w))
        root.put("offY", r4(canvas.letterOffsetY / h))
        root.put("bgColor", canvas.bgColor)
        root.put("bgAlpha", canvas.bgAlpha)
        root.put("penId", canvas.pen.id)
        root.put("penColor", canvas.penColor)
        root.put("penSize", r4(canvas.penSize / w))
        root.put("penAlpha", canvas.penAlpha)
        root.put("symmetry", canvas.symmetry.name)

        val base = strokesSnapshot.firstOrNull()?.startTime ?: 0L
        val arr = JSONArray()
        for (s in strokesSnapshot) {
            val o = JSONObject()
            o.put("g", s.group)
            o.put("pen", s.penId)
            o.put("c", s.color)
            o.put("s", r4(s.size / w))
            o.put("a", s.alpha)
            o.put("seed", s.seed)
            o.put("st", s.startTime - base)
            val p = JSONArray()
            for (pt in s.points) {
                p.put(r4(pt.x / w))
                p.put(r4(pt.y / h))
                p.put(pt.t - s.startTime)
            }
            o.put("p", p)
            arr.put(o)
        }
        root.put("strokes", arr)

        val tmp = File(dir, "$JSON_NAME.tmp")
        tmp.writeText(root.toString(), Charsets.UTF_8)
        val target = File(dir, JSON_NAME)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }

        val bgFile = File(dir, BG_NAME)
        if (bgSnapshot == null) {
            if (bgFile.exists()) bgFile.delete()
        } else if (writeBackground || !bgFile.exists()) {
            FileOutputStream(bgFile).use { bgSnapshot.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }

        if (thumb != null) {
            FileOutputStream(File(dir, THUMB_NAME)).use { thumb.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        }
        return true
    }

    /**
     * پروژه را روی بوم برمی‌گرداند. آنچه به اندازهٔ بوم وابسته است بعد از اندازه‌گیری بوم
     * اعمال می‌شود؛ سپس onApplied روی ترد اصلی صدا زده می‌شود تا رابط کاربری هم به‌روز شود.
     */
    fun load(dir: File, canvas: FreeDesignCanvasView, onApplied: (Loaded) -> Unit): Boolean {
        val file = File(dir, JSON_NAME)
        if (!file.exists()) return false
        val root = try {
            JSONObject(file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            return false
        }

        val script = try {
            AncientScript.valueOf(root.optString("script", AncientScript.OLD_PERSIAN.name))
        } catch (_: Exception) {
            AncientScript.OLD_PERSIAN
        }
        val letters = ArrayList<String>()
        root.optJSONArray("letters")?.let { a ->
            for (i in 0 until a.length()) letters.add(a.getString(i))
        }
        val designMode = root.optBoolean("designMode", true)

        canvas.letterAlpha = root.optInt("letterAlpha", 255)
        canvas.letterColor = root.optInt("letterColor", canvas.letterColor)
        canvas.letterGap = root.optDouble("letterGap", 0.18).toFloat()
        canvas.bgColor = root.optInt("bgColor", canvas.bgColor)
        canvas.bgAlpha = root.optInt("bgAlpha", 255)
        canvas.pen = FreeDesignPens.byId(root.optString("penId", "marker"))
        canvas.penColor = root.optInt("penColor", canvas.penColor)
        canvas.penAlpha = root.optInt("penAlpha", 255)
        canvas.symmetry = try {
            FreeDesignCanvasView.Symmetry.valueOf(root.optString("symmetry", "OFF"))
        } catch (_: Exception) {
            FreeDesignCanvasView.Symmetry.OFF
        }

        val bgFile = File(dir, BG_NAME)
        val oldBackground = canvas.bgBitmap
        canvas.bgBitmap = if (bgFile.exists()) {
            try { BitmapFactory.decodeFile(bgFile.absolutePath) } catch (_: Exception) { null }
        } else null
        if (oldBackground != null && oldBackground !== canvas.bgBitmap) {
            try { oldBackground.recycle() } catch (_: Exception) {}
        }

        val loaded = Loaded(designMode, script, letters)

        canvas.runWhenSized {
            val w = canvas.width.toFloat()
            val h = canvas.height.toFloat()
            canvas.letterSizePx = (root.optDouble("letterSize", 0.2) * w).toFloat()
            canvas.letterOffsetX = (root.optDouble("offX", 0.0) * w).toFloat()
            canvas.letterOffsetY = (root.optDouble("offY", 0.0) * h).toFloat()
            canvas.penSize = (root.optDouble("penSize", 0.02) * w).toFloat().coerceAtLeast(2f)

            val now = SystemClock.uptimeMillis()
            val list = ArrayList<DesignStroke>()
            val arr = root.optJSONArray("strokes")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val st = now + o.optLong("st", 0L)
                    val p = o.getJSONArray("p")
                    val pts = ArrayList<StrokePoint>(p.length() / 3)
                    var k = 0
                    while (k + 2 < p.length()) {
                        pts.add(
                            StrokePoint(
                                (p.getDouble(k) * w).toFloat(),
                                (p.getDouble(k + 1) * h).toFloat(),
                                st + p.getLong(k + 2)
                            )
                        )
                        k += 3
                    }
                    if (pts.isEmpty()) continue
                    list.add(
                        DesignStroke(
                            points = pts,
                            penId = o.optString("pen", "marker"),
                            color = o.optInt("c", canvas.penColor),
                            size = (o.optDouble("s", 0.02) * w).toFloat().coerceAtLeast(2f),
                            alpha = o.optInt("a", 255),
                            seed = o.optInt("seed", i),
                            startTime = st,
                            group = o.optInt("g", 0)
                        )
                    )
                }
            }
            canvas.replaceStrokes(list)
            onApplied(loaded)
        }
        return true
    }
}
