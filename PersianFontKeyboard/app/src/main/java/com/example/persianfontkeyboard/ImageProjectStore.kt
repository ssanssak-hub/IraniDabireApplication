package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** همهٔ آنچه برای ادامهٔ ویرایش لازم است (متن‌ها قابل ویرایش می‌مانند). */
class ImageProject(
    val base: Bitmap,
    val baseKind: Int,
    val rot90: Int,
    val flipH: Boolean,
    val flipV: Boolean,
    val cropIndex: Int,
    val filterId: String,
    /** روشنایی، کنتراست، اشباع، گرمی */
    val adjust: IntArray,
    /** محو، پیکسلی، درخشش، وینیت، دانه */
    val effects: IntArray,
    val layers: List<ImageOverlayView.Layer>
)

/**
 * پروژه‌ها فایل zip با پسوند .irproj در حافظهٔ خصوصی برنامه‌اند: project.json و تصویرهای PNG.
 * چیزی روی دیسک از داخل zip «باز» نمی‌شود؛ فقط مدخل‌های با نام معلوم خوانده می‌شوند.
 */
object ImageProjectStore {

    /** نوشتن‌ها پشت سر هم، تا پیش‌نویس و ذخیره با هم قاطی نشوند. */
    val io = Executors.newSingleThreadExecutor()

    private fun dir(c: Context) = File(c.filesDir, "image_projects").apply { mkdirs() }

    fun file(c: Context, name: String) = File(dir(c), name + ImageProjectNames.EXT)

    /** تازه‌ترین اول؛ پیش‌نویس هم اگر باشد در فهرست است. */
    fun list(c: Context): List<File> =
        dir(c).listFiles { f -> f.name.endsWith(ImageProjectNames.EXT) }?.sortedByDescending { it.lastModified() }.orEmpty()

    /** روی ریسمان پس‌زمینه صدا بزنید. اول در فایل موقت، تا خرابی نیمه‌کاره پروژهٔ قبلی را از بین نبرد. */
    fun save(c: Context, name: String, p: ImageProject) {
        val target = file(c, name)
        val tmp = File(target.parentFile, target.name + ".tmp")
        try {
            ZipOutputStream(FileOutputStream(tmp)).use { zip ->
                fun png(entry: String, b: Bitmap) {
                    zip.putNextEntry(ZipEntry(entry))
                    check(b.compress(Bitmap.CompressFormat.PNG, 100, zip))
                    zip.closeEntry()
                }
                png("base.png", p.base)
                val layers = JSONArray()
                p.layers.forEachIndexed { i, l ->
                    val o = JSONObject()
                        .put("x", l.x.toDouble()).put("y", l.y.toDouble())
                        .put("rotation", l.rotation.toDouble()).put("opacity", l.opacity)
                    when (l) {
                        is ImageOverlayView.TextLayer -> o.put("type", "text").put("text", l.text)
                            .put("font", l.fontFile ?: "").put("size", l.sizeSp.toDouble()).put("color", l.color)
                            .put("bold", l.bold).put("italic", l.italic).put("align", l.align)
                            .put("outline", l.outlineWidth).put("outlineColor", l.outlineColor).put("shadow", l.shadow)
                            .put("box", l.boxEnabled).put("boxColor", l.boxColor).put("spacing", l.letterSpacing)
                            .put("fx", l.fx.name)
                        is ImageOverlayView.ImageLayer -> {
                            png("layer_$i.png", l.bitmap)
                            o.put("type", "image").put("width", l.widthFrac.toDouble()).put("file", "layer_$i.png")
                        }
                    }
                    layers.put(o)
                }
                val root = JSONObject()
                    .put("version", 1).put("baseKind", p.baseKind).put("rot90", p.rot90)
                    .put("flipH", p.flipH).put("flipV", p.flipV).put("crop", p.cropIndex)
                    .put("filter", p.filterId)
                    .put("adjust", JSONArray(p.adjust.toList())).put("effects", JSONArray(p.effects.toList()))
                    .put("layers", layers)
                zip.putNextEntry(ZipEntry("project.json"))
                zip.write(root.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            check(tmp.renameTo(target))
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    fun load(c: Context, f: File): ImageProject? = try {
        ZipFile(f).use { zip ->
            fun bytes(entry: String) = zip.getInputStream(zip.getEntry(entry)).use { it.readBytes() }
            fun bitmap(entry: String): Bitmap {
                val b = bytes(entry)
                return BitmapFactory.decodeByteArray(b, 0, b.size)!!
            }
            val root = JSONObject(String(bytes("project.json"), Charsets.UTF_8))
            val arr = root.getJSONArray("layers")
            val layers = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val layer: ImageOverlayView.Layer = if (o.getString("type") == "text") {
                    ImageOverlayView.TextLayer(o.getString("text")).also { t ->
                        t.fontFile = o.getString("font").ifEmpty { null }
                        t.typeface = FontManager.createTypeface(c, t.fontFile)
                        t.sizeSp = o.getDouble("size").toFloat()
                        t.color = o.getInt("color")
                        t.bold = o.getBoolean("bold")
                        t.italic = o.getBoolean("italic")
                        t.align = o.getInt("align")
                        t.outlineWidth = o.getInt("outline")
                        t.outlineColor = o.getInt("outlineColor")
                        t.shadow = o.getInt("shadow")
                        t.boxEnabled = o.getBoolean("box")
                        t.boxColor = o.getInt("boxColor")
                        t.letterSpacing = o.getInt("spacing")
                        t.fx = SubtitleEffect.values().firstOrNull { it.name == o.getString("fx") } ?: SubtitleEffect.NONE
                    }
                } else {
                    ImageOverlayView.ImageLayer(bitmap(o.getString("file"))).also { it.widthFrac = o.getDouble("width").toFloat() }
                }
                layer.x = o.getDouble("x").toFloat()
                layer.y = o.getDouble("y").toFloat()
                layer.rotation = o.getDouble("rotation").toFloat()
                layer.opacity = o.getInt("opacity")
                layer
            }
            fun ints(key: String) = root.getJSONArray(key).let { a -> IntArray(a.length()) { a.getInt(it) } }
            ImageProject(
                bitmap("base.png"), root.getInt("baseKind"), root.getInt("rot90"),
                root.getBoolean("flipH"), root.getBoolean("flipV"), root.getInt("crop"),
                root.getString("filter"), ints("adjust"), ints("effects"), layers
            )
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}
