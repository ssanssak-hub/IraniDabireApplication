package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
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
    const val FILL_NAME = "fill.png"
    const val THUMB_NAME = "thumb.jpg"
    const val NAME_FILE = "name.txt"
    private const val VERSION = 2

    class Loaded(
        val designMode: Boolean,
        val script: AncientScript,
        val letters: List<String>,
        /** true یعنی دبیرهٔ «کیبورد اپلیکیشن» انتخاب بوده (حروف مستقیم از کیبورد برنامه آمده‌اند). */
        val useAppFont: Boolean = false
    )

    fun isProject(dir: File): Boolean = dir.isDirectory && File(dir, JSON_NAME).exists()

    /** نام دلخواه پروژه (اگر کاربر نام گذاشته باشد). */
    fun readName(dir: File): String? = try {
        val f = File(dir, NAME_FILE)
        if (!f.exists()) null else f.readText(Charsets.UTF_8).trim().ifEmpty { null }
    } catch (_: Exception) {
        null
    }

    /** نام نمایشی پروژه؛ اگر نام سفارشی وجود نداشته باشد نام پوشه برگردانده می‌شود. */
    fun getName(dir: File): String =
        readName(dir)?.takeIf { it.isNotBlank() } ?: dir.name

    fun writeName(dir: File, name: String) {
        dir.mkdirs()
        val clean = name.trim()
        if (clean.isEmpty()) {
            File(dir, NAME_FILE).delete()
        } else {
            File(dir, NAME_FILE).writeText(clean, Charsets.UTF_8)
        }
    }

    /** تغییر نام نمایشی پروژه؛ پوشه و project.json دست‌نخورده می‌مانند. */
    fun rename(dir: File, newName: String): Boolean {
        if (!isProject(dir)) return false
        val clean = FreeDesignStore.cleanName(newName)
        if (clean.isEmpty()) return false
        return try {
            writeName(dir, clean)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun kindOf(i: Int): PenColorStyle.Kind =
        PenColorStyle.Kind.values().getOrElse(i) { PenColorStyle.Kind.SOLID }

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
        useAppFont: Boolean = false
    ): Boolean {
        val w = canvas.width.toFloat()
        val h = canvas.height.toFloat()
        if (w <= 0f || h <= 0f) return false
        dir.mkdirs()

        // کپی از فهرست‌ها؛ نوشتن روی ترد پس‌زمینه است و رابط کاربری ممکن است همزمان تغییرشان دهد
        val layersCopy = ArrayList(canvas.layers)
        val textsCopy = ArrayList(canvas.textObjects)
        val shapesCopy = ArrayList(canvas.shapes)

        val root = JSONObject()
        root.put("v", VERSION)
        root.put("w", w.toInt())
        root.put("h", h.toInt())
        root.put("designMode", designMode)
        root.put("script", script.name)
        root.put("letters", JSONArray(letters))
        root.put("letterSize", r4(canvas.letterSizePx / w))
        root.put("letterAlpha", canvas.letterAlpha)
        root.put("letterColor", canvas.letterColor)
        root.put("letterKind", canvas.letterStyle.kind.ordinal)
        root.put("letterPal", canvas.letterStyle.palette)
        root.put("letterGap", r4(canvas.letterGap))
        root.put("offX", r4(canvas.letterOffsetX / w))
        root.put("offY", r4(canvas.letterOffsetY / h))
        root.put("bgColor", canvas.bgStyle.color)
        root.put("bgKind", canvas.bgStyle.kind.ordinal)
        root.put("bgPal", canvas.bgStyle.palette)
        root.put("bgDir", canvas.bgDir)
        root.put("bgAlpha", canvas.bgAlpha)
        root.put("bgPresetId", canvas.bgPresetId ?: JSONObject.NULL)
        root.put("useAppFont", useAppFont)
        root.put("penId", canvas.pen.id)
        root.put("penDefault", canvas.useDefaultPenStyle)
        root.put("penKind", canvas.penStyle.kind.ordinal)
        root.put("penColor", canvas.penStyle.color)
        root.put("penPal", canvas.penStyle.palette)
        root.put("penSize", r4(canvas.penSize / w))
        root.put("penAlpha", canvas.penAlpha)
        root.put("symmetry", canvas.symmetry.name)
        root.put("textAlign", canvas.textSettings.alignment)
        root.put("textLineSpacing", canvas.textSettings.lineSpacing.toDouble())
        root.put("textLineNumbering", canvas.textSettings.lineNumbering)
        root.put("textEffect", canvas.textSettings.effect)
        root.put("textShadow", canvas.textSettings.shadow)
        root.put("textShadowRadius", canvas.textSettings.shadowRadius.toDouble())
        root.put("textShadowDx", canvas.textSettings.shadowDx.toDouble())
        root.put("textShadowDy", canvas.textSettings.shadowDy.toDouble())
        root.put("textShadowColor", canvas.textSettings.shadowColor)
        root.put("textFancyScale", canvas.textSettings.fancyScale)
        root.put("textLineMult", canvas.textSettings.lineSpacingMult.toDouble())
        root.put("textLetterSpacing", canvas.textSettings.letterSpacing.toDouble())
        root.put("textDecoration", canvas.textSettings.decoration)
        root.put("textStyleExtra", canvas.textSettings.styleExtra)
        root.put("textColorEffect", canvas.textSettings.colorEffect)
        root.put("textColorA", canvas.textSettings.colorA)
        root.put("textColorB", canvas.textSettings.colorB)
        root.put("textHighlight", canvas.textSettings.highlight)
        root.put("textHighlightColor", canvas.textSettings.highlightColor)
        root.put("textOutlineWidth", canvas.textSettings.outlineWidth.toDouble())
        root.put("textOutlineColor", canvas.textSettings.outlineColor)
        root.put("textWordSpacing", canvas.textSettings.wordSpacing.toDouble())
        root.put("textIndentFirst", canvas.textSettings.indentFirst.toDouble())
        root.put("textIndentRest", canvas.textSettings.indentRest.toDouble())
        root.put("textParagraphGap", canvas.textSettings.paragraphGap.toDouble())
        root.put("textAlphaPercent", canvas.textSettings.textAlpha)
        root.put("textGradientAngle", canvas.textSettings.gradientAngle)

        val layers = JSONArray()
        for (layer in layersCopy) {
            layers.put(JSONObject().apply {
                put("id", layer.id); put("name", layer.name)
                put("visible", layer.visible); put("locked", layer.locked)
            })
        }
        root.put("layers", layers)
        root.put("activeLayer", canvas.activeLayerId)
        root.put("showGrid", canvas.showGrid)
        root.put("showGuides", canvas.showGuides)
        root.put("snapToGrid", canvas.snapToGrid)
        root.put("gridSize", canvas.gridSizePx / w)
        root.put("aspect", canvas.aspectRatio.toDouble())

        val texts = JSONArray()
        for (obj in textsCopy) texts.put(JSONObject().apply {
            put("id", obj.id); put("text", obj.text)
            put("x", r4(obj.x / w)); put("y", r4(obj.y / h))
            put("scale", obj.scale); put("rotation", obj.rotation)
            put("color", obj.color); put("alpha", obj.alpha)
            put("layer", obj.layerId); put("visible", obj.visible); put("locked", obj.locked)
            put("outlineWidth", obj.outlineWidth.toDouble())
            put("outlineColor", obj.outlineColor)
            put("useShadow", obj.useShadow)
            put("curveAngle", obj.curveAngle.toDouble())
            if (obj.pathKind.isNotEmpty()) { put("pathKind", obj.pathKind); put("pathAmp", obj.pathAmp.toDouble()) }
            put("fx", obj.fxName)
            put("link", obj.link); put("fpc", obj.followPenColor)
            obj.style?.let { st ->
                put("sk", st.kind.ordinal); put("spal", st.palette); put("sph", st.phase.toDouble())
            }
            obj.brush?.let { b -> put("brush", b.toJson()) }
            obj.narration?.let { n -> put("narr", n.toJson()) }
        })
        root.put("letterFx", canvas.letterFx.name)
        root.put("textObjects", texts)

        val shapes = JSONArray()
        for (s in shapesCopy) shapes.put(JSONObject().apply {
            put("id", s.id); put("type", s.type.name)
            put("x1", r4(s.x1 / w)); put("y1", r4(s.y1 / h))
            put("x2", r4(s.x2 / w)); put("y2", r4(s.y2 / h))
            put("color", s.color); put("stroke", r4(s.strokeWidth / w))
            put("alpha", s.alpha); put("layer", s.layerId); put("filled", s.filled)
            put("visible", s.visible); put("locked", s.locked); put("link", s.link)
            put("relief3d", s.relief3d)
            s.rot3d?.let { put("rm", FreeDesign3DRotate.toJson(it)) }
            s.material?.let { put("mat", it.toJson()) }
            s.style?.takeIf { !it.isSolid() }?.let {
                put("k", it.kind.ordinal); put("sc", it.color)
                put("pal", it.palette); put("ph", it.phase.toDouble())
            }
        })
        root.put("shapes", shapes)

        val base = strokesSnapshot.firstOrNull()?.startTime ?: 0L
        val arr = JSONArray()
        val usedMaterials = HashSet<String>()
        for (sh in shapesCopy) sh.material?.let { usedMaterials.add(it.id) }
        for (t in textsCopy) t.brush?.material?.let { usedMaterials.add(it.id) }
        for (s in strokesSnapshot) {
            val o = JSONObject()
            s.material?.let { o.put("mat", it.toJson()); usedMaterials.add(it.id) }
            s.rot3d?.let { o.put("rm", FreeDesign3DRotate.toJson(it)) }
            s.relief?.let { o.put("rl", it.toJson()) }
            o.put("g", s.group)
            o.put("layer", s.layerId)
            o.put("pen", s.penId)
            o.put("c", s.color)
            o.put("k", s.style.kind.ordinal)
            o.put("sc", s.style.color)
            o.put("pal", s.style.palette)
            o.put("ph", s.style.phase.toDouble())
            o.put("lk", s.link)
            o.put("s", r4(s.size / w))
            o.put("a", s.alpha)
            o.put("seed", s.seed)
            if (s.soundOffsetMs != 0L) o.put("so", s.soundOffsetMs)
            if (s.soundMuted) o.put("sm", true)
            o.put("st", s.startTime - base)
            val p = JSONArray()
            for (pt in s.points) {
                p.put(r4(pt.x / w))
                p.put(r4(pt.y / h))
                p.put(pt.t - s.startTime)
            }
            o.put("p", p)
            // ★ فشار و شیب قلم هم ذخیره می‌شود (قبلاً فشار ذخیره نمی‌شد و بعد از بازکردن طرح همه ۱ بود)
            if (s.points.any { it.pressure != 1f || it.tilt >= 0f }) {
                val pa = JSONArray()
                val ta = JSONArray()
                for (pt in s.points) {
                    pa.put((pt.pressure * 100f).roundToInt() / 100.0)
                    ta.put(if (pt.tilt < 0f) -1.0 else (pt.tilt * 100f).roundToInt() / 100.0)
                    ta.put(if (pt.orient.isNaN()) 9.0 else (pt.orient * 100f).roundToInt() / 100.0)
                }
                o.put("pr", pa)
                o.put("tl", ta)
            }
            arr.put(o)
        }
        root.put("strokes", arr)
        // صدای مخصوص لایه‌ها
        if (canvas.layerSounds.isNotEmpty()) {
            val ls = JSONObject()
            for ((lid, pid) in HashMap(canvas.layerSounds)) ls.put(lid.toString(), pid)
            root.put("layerSounds", ls)
        }
        if (canvas.layerSoundOffset.isNotEmpty()) {
            val lo = JSONObject()
            for ((lid, ms) in HashMap(canvas.layerSoundOffset)) lo.put(lid.toString(), ms)
            root.put("layerSoundOffsets", lo)
        }
        canvas.rot3dDefault?.let { root.put("rot3dDef", FreeDesign3DRotate.toJson(it)) }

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
            // عکس شفاف (PNG) با JPEG سیاه می‌شد؛ اگر پیکسل شفاف دارد بدون افت ذخیره می‌شود
            // (BitmapFactory نوع فایل را از محتوا می‌شناسد، نه از پسوند)
            val fmt = if (hasTransparentPixels(bgSnapshot)) Bitmap.CompressFormat.PNG
            else Bitmap.CompressFormat.JPEG
            FileOutputStream(bgFile).use { bgSnapshot.compress(fmt, 90, it) }
        }

        if (usedMaterials.isNotEmpty()) FreeDesignMaterials.bundleInto(canvas.context, dir, usedMaterials)

        // صدای قلم‌های استفاده‌شده همراه پروژه می‌رود (اشتراک، پشتیبان، ارسال به ویرایشگر اصلی)
        try {
            val usedPens = HashSet<String>()
            for (s in strokesSnapshot) usedPens.add(s.penId)
            usedPens.addAll(canvas.layerSounds.values)
            for (t in textsCopy) t.brush?.let { usedPens.add(it.penId); it.soundPen?.let { sp -> usedPens.add(sp) } }
            PenSoundStore.bundleInto(canvas.context, dir, usedPens)
            TextNarrationStore.bundleInto(canvas.context, dir, textsCopy.mapNotNull { it.narration?.file })
        } catch (_: Exception) {}

        val fillFile = File(dir, FILL_NAME)
        val fill = canvas.fillBitmap
        if (fill != null && !fill.isRecycled) {
            FileOutputStream(fillFile).use { fill.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } else if (fillFile.exists()) fillFile.delete()

        if (thumb != null) {
            FileOutputStream(File(dir, THUMB_NAME)).use { thumb.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        }
        return true
    }

    /**
     * پروژه را روی بوم برمی‌گرداند. آنچه به اندازهٔ بوم وابسته است بعد از اندازه‌گیری بوم
     * اعمال می‌شود؛ سپس onApplied روی ترد اصلی صدا زده می‌شود تا رابط کاربری هم به‌روز شود.
     */
    /**
     * سازگاری با FreeDesignActivity قدیمی/فعلی که نام پروژه را به‌عنوان آرگومان آخر می‌فرستد.
     * این overload همان write اصلی را صدا می‌زند و سپس نام نمایشی را ذخیره می‌کند.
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
        projectName: String
    ): Boolean {
        val ok = write(
            dir = dir,
            canvas = canvas,
            designMode = designMode,
            script = script,
            letters = letters,
            strokesSnapshot = strokesSnapshot,
            bgSnapshot = bgSnapshot,
            writeBackground = writeBackground,
            thumb = thumb,
            useAppFont = false
        )
        if (!ok) return false
        return try {
            writeName(dir, projectName)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun hasTransparentPixels(bmp: Bitmap): Boolean {
        if (!bmp.hasAlpha() || bmp.isRecycled) return false
        val w = bmp.width
        val h = bmp.height
        val stepX = (w / 64).coerceAtLeast(1)
        val stepY = (h / 64).coerceAtLeast(1)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if ((bmp.getPixel(x, y) ushr 24) < 250) return true
                x += stepX
            }
            y += stepY
        }
        return false
    }

    fun load(dir: File, canvas: FreeDesignCanvasView, onApplied: (Loaded) -> Unit): Boolean {
        val file = File(dir, JSON_NAME)
        if (!file.exists()) return false
        val root = try {
            JSONObject(file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            return false
        }

        try { FreeDesignMaterials.restoreFrom(canvas.context, dir) } catch (_: Exception) {}
        try { PenSoundStore.restoreFrom(canvas.context, dir) } catch (_: Exception) {}
        try { TextNarrationStore.restoreFrom(canvas.context, dir) } catch (_: Exception) {}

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
        val useAppFont = root.optBoolean("useAppFont", false)

        canvas.letterAlpha = root.optInt("letterAlpha", 255)
        run {
            val savedColor = root.optInt("letterColor", canvas.letterColor)
            val savedKind = kindOf(root.optInt("letterKind", 0))
            canvas.letterStyle = PenColorStyle(savedKind, savedColor, root.optString("letterPal", ""))
        }
        canvas.letterGap = root.optDouble("letterGap", 0.0).toFloat()
        canvas.bgStyle = PenColorStyle(
            kindOf(root.optInt("bgKind", 0)),
            root.optInt("bgColor", Color.WHITE),
            root.optString("bgPal", "")
        )
        canvas.bgDir = root.optInt("bgDir", 0)
        canvas.bgAlpha = root.optInt("bgAlpha", 255)
        canvas.bgPresetId = root.optString("bgPresetId", "").takeIf { it.isNotBlank() }
        canvas.pen = FreeDesignPens.byId(root.optString("penId", "marker"))
        canvas.useDefaultPenStyle = root.optBoolean("penDefault", true)
        canvas.penStyle = PenColorStyle(
            kindOf(root.optInt("penKind", 0)),
            root.optInt("penColor", Color.RED),
            root.optString("penPal", "")
        )
        canvas.penAlpha = root.optInt("penAlpha", 255)
        canvas.symmetry = try {
            FreeDesignCanvasView.Symmetry.valueOf(root.optString("symmetry", "OFF"))
        } catch (_: Exception) {
            FreeDesignCanvasView.Symmetry.OFF
        }
        canvas.textSettings = TextSettings(
            alignment = root.optInt("textAlign", 0),
            lineSpacing = root.optDouble("textLineSpacing", 0.0).toFloat(),
            lineNumbering = root.optBoolean("textLineNumbering", false),
            effect = root.optInt("textEffect", 0),
            shadow = root.optBoolean("textShadow", false),
            shadowRadius = root.optDouble("textShadowRadius", 5.0).toFloat(),
            shadowDx = root.optDouble("textShadowDx", 2.0).toFloat(),
            shadowDy = root.optDouble("textShadowDy", 2.0).toFloat(),
            shadowColor = root.optInt("textShadowColor", android.graphics.Color.DKGRAY),
            fancyScale = root.optInt("textFancyScale", 0),
            lineSpacingMult = root.optDouble("textLineMult", 1.0).toFloat(),
            letterSpacing = root.optDouble("textLetterSpacing", 0.0).toFloat(),
            decoration = root.optInt("textDecoration", 0),
            styleExtra = root.optInt("textStyleExtra", 0),
            colorEffect = root.optInt("textColorEffect", 0),
            colorA = root.optInt("textColorA", 0xFFD32F2F.toInt()),
            colorB = root.optInt("textColorB", 0xFF1565C0.toInt()),
            highlight = root.optBoolean("textHighlight", false),
            highlightColor = root.optInt("textHighlightColor", 0x80FFEB3B.toInt()),
            outlineWidth = root.optDouble("textOutlineWidth", 0.0).toFloat(),
            outlineColor = root.optInt("textOutlineColor", 0xFF000000.toInt()),
            wordSpacing = root.optDouble("textWordSpacing", 0.0).toFloat(),
            indentFirst = root.optDouble("textIndentFirst", 0.0).toFloat(),
            indentRest = root.optDouble("textIndentRest", 0.0).toFloat(),
            paragraphGap = root.optDouble("textParagraphGap", 0.0).toFloat(),
            textAlpha = root.optInt("textAlphaPercent", 100),
            gradientAngle = root.optInt("textGradientAngle", 0)
        ).normalized()

        // اجزای مستقل نسخهٔ جدید؛ اگر در پروژه‌های قدیمی نباشند، همان لایهٔ پیش‌فرض حفظ می‌شود.
        canvas.layers.clear()
        root.optJSONArray("layers")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                canvas.layers.add(FreeDesignLayer(o.optInt("id", i), o.optString("name", AppLang.t("لایه ${i+1}", "Layer ${i+1}")),
                    o.optBoolean("visible", true), o.optBoolean("locked", false)))
            }
        }
        if (canvas.layers.isEmpty()) {
            canvas.layers.add(FreeDesignLayer(0, AppLang.t("نقاشی", "Drawing")))
            canvas.layers.add(FreeDesignLayer(1, AppLang.t("متن", "Text")))
        }
        canvas.activeLayerId = root.optInt("activeLayer", canvas.layers.first().id)
        canvas.layerSounds.clear()
        root.optJSONObject("layerSounds")?.let { ls ->
            val it = ls.keys()
            while (it.hasNext()) {
                val k = it.next()
                val lid = k.toIntOrNull() ?: continue
                val pid = ls.optString(k, "")
                if (pid.isNotEmpty() && pid.length <= 80) canvas.layerSounds[lid] = pid
            }
        }
        canvas.layerSoundOffset.clear()
        root.optJSONObject("layerSoundOffsets")?.let { lo ->
            val keys = lo.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val lid = k.toIntOrNull() ?: continue
                canvas.layerSoundOffset[lid] = lo.optLong(k, 0L).coerceIn(-3000L, 3000L)
            }
        }
        canvas.aspectRatio = root.optDouble("aspect", 0.0).toFloat()
        canvas.showGrid = root.optBoolean("showGrid", false)
        canvas.showGuides = root.optBoolean("showGuides", true)
        canvas.snapToGrid = root.optBoolean("snapToGrid", true)
        canvas.runWhenSized {
            canvas.gridSizePx = (root.optDouble("gridSize", 0.03) * canvas.width).toFloat().coerceAtLeast(8f)
        }
        val savedW = root.optDouble("w", 1000.0).toFloat().coerceAtLeast(1f)
        val savedH = root.optDouble("h", 1000.0).toFloat().coerceAtLeast(1f)
        canvas.letterFx = TextEffectCatalog.fromName(root.optString("letterFx", "NONE"))
        canvas.textObjects.clear()
        var maxObjectId = 0L
        root.optJSONArray("textObjects")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val id = o.optLong("id", i.toLong()+1); maxObjectId = maxOf(maxObjectId, id)
                canvas.textObjects.add(FreeDesignTextObject(
                    id, o.optString("text", ""),
                    (o.optDouble("x", .5) * savedW).toFloat(),
                    (o.optDouble("y", .5) * savedH).toFloat(),
                    o.optDouble("scale", 1.0).toFloat(), o.optDouble("rotation", 0.0).toFloat(),
                    o.optInt("color", Color.BLACK), o.optInt("alpha", 255), o.optInt("layer", 1),
                    o.optBoolean("visible", true), o.optBoolean("locked", false),
                    o.optDouble("outlineWidth", -1.0).toFloat(),
                    o.optInt("outlineColor", Color.BLACK),
                    o.optBoolean("useShadow", true),
                    o.optDouble("curveAngle", 0.0).toFloat(),
                    fxName = TextEffectCatalog.fromName(o.optString("fx", "NONE")).name,
                    link = o.optInt("link", 0),
                    followPenColor = o.optBoolean("fpc", false),
                    style = if (o.has("sk")) PenColorStyle(
                        kindOf(o.optInt("sk", 0)), o.optInt("color", Color.BLACK),
                        o.optString("spal", ""), o.optDouble("sph", 0.0).toFloat()
                    ) else null,
                    brush = BrushTextSpec.fromJson(o.optJSONObject("brush")),
                    pathKind = o.optString("pathKind", ""),
                    pathAmp = o.optDouble("pathAmp", 1.0).toFloat().coerceIn(0.2f, 3f),
                    narration = TextNarration.fromJson(o.optJSONObject("narr"))
                ))
            }
        }
        canvas.shapes.clear()
        root.optJSONArray("shapes")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val id = o.optLong("id", i.toLong()+1); maxObjectId = maxOf(maxObjectId, id)
                val type = try { FreeDesignShapeType.valueOf(o.optString("type", "LINE")) } catch (_: Exception) { FreeDesignShapeType.LINE }
                canvas.shapes.add(FreeDesignShape(id, type,
                    (o.optDouble("x1", 0.2) * savedW).toFloat(), (o.optDouble("y1", .2) * savedH).toFloat(),
                    (o.optDouble("x2", .8) * savedW).toFloat(), (o.optDouble("y2", .8) * savedH).toFloat(),
                    o.optInt("color", Color.BLACK), (o.optDouble("stroke", .02) * savedW).toFloat(),
                    o.optInt("alpha", 255), o.optInt("layer", 0), o.optBoolean("filled", false),
                    o.optBoolean("visible", true), o.optBoolean("locked", false),
                    o.optInt("link", 0), relief3d = o.optBoolean("relief3d", false),
                    style = if (o.has("k")) PenColorStyle(
                        kindOf(o.optInt("k", 0)), o.optInt("sc", Color.WHITE),
                        o.optString("pal", ""), o.optDouble("ph", 0.0).toFloat()
                    ).takeIf { !it.isSolid() } else null,
                    rot3d = FreeDesign3DRotate.fromJson(o.optJSONArray("rm")),
                    material = o.optJSONObject("mat")?.let { MaterialSpec.fromJson(it) }))
            }
        }
        // شمارندهٔ شناسه برای اشیای جدید
        while (canvas.nextObjectId() <= maxObjectId) { /* advance */ }

        val fillFile = File(dir, FILL_NAME)
        canvas.fillBitmap = if (fillFile.exists()) {
            try { BitmapFactory.decodeFile(fillFile.absolutePath) } catch (_: Exception) { null }
        } else null

        val bgFile = File(dir, BG_NAME)
        canvas.bgBitmap = if (bgFile.exists()) {
            try { BitmapFactory.decodeFile(bgFile.absolutePath) } catch (_: Exception) { null }
        } else null

        val loaded = Loaded(designMode, script, letters, useAppFont)

        canvas.runWhenSized {
            val w = canvas.width.toFloat()
            val h = canvas.height.toFloat()
            val sx = w / savedW
            val sy = h / savedH
            for (obj in canvas.textObjects) { obj.x *= sx; obj.y *= sy; obj.scale *= (sx + sy) * .5f }
            for (s in canvas.shapes) { s.x1 *= sx; s.x2 *= sx; s.y1 *= sy; s.y2 *= sy; s.strokeWidth *= (sx + sy) * .5f }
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
                    val pra = o.optJSONArray("pr")
                    if (pra != null && pra.length() == pts.size) {
                        val tla = o.optJSONArray("tl")
                        val hasTl = tla != null && tla.length() == pts.size * 2
                        for (q in pts.indices) {
                            val p0 = pts[q]
                            val tl0 = if (hasTl) tla!!.optDouble(q * 2, -1.0).toFloat() else -1f
                            val or0 = if (hasTl) tla!!.optDouble(q * 2 + 1, 9.0).toFloat() else 9f
                            pts[q] = StrokePoint(p0.x, p0.y, p0.t, pra.optDouble(q, 1.0).toFloat(), tl0, if (or0 > 5f) Float.NaN else or0)
                        }
                    }
                    if (pts.isEmpty()) continue
                    val sc = o.optInt("sc", o.optInt("c", Color.WHITE))
                    val style = PenColorStyle(kindOf(o.optInt("k", 0)), sc, o.optString("pal", ""), o.optDouble("ph", 0.0).toFloat())
                    list.add(
                        DesignStroke(
                            points = pts,
                            penId = o.optString("pen", "marker"),
                            color = style.firstColor(),
                            size = (o.optDouble("s", 0.02) * w).toFloat().coerceAtLeast(2f),
                            alpha = o.optInt("a", 255),
                            seed = o.optInt("seed", i),
                            startTime = st,
                            group = o.optInt("g", 0),
                            layerId = o.optInt("layer", 0),
                            style = style,
                            link = o.optInt("lk", 0),
                            material = o.optJSONObject("mat")?.let { MaterialSpec.fromJson(it) }
                        ).also {
                            it.rot3d = FreeDesign3DRotate.fromJson(o.optJSONArray("rm"))
                            it.relief = o.optJSONObject("rl")?.let { r -> ReliefSpec.fromJson(r) }
                            it.soundOffsetMs = o.optLong("so", 0L).coerceIn(-3000L, 3000L)
                            it.soundMuted = o.optBoolean("sm", false)
                        }
                    )
                }
            }
            canvas.rot3dDefault = FreeDesign3DRotate.fromJson(root.optJSONArray("rot3dDef"))
            canvas.replaceStrokes(list)
            onApplied(loaded)
        }
        return true
    }
}
