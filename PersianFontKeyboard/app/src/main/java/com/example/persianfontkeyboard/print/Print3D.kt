package com.example.persianfontkeyboard.print

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import com.example.persianfontkeyboard.AppLang

// =====================================================================================
//  مش سه‌بعدی
// =====================================================================================

class FloatList(initial: Int = 4096) {
    private var a = FloatArray(if (initial < 4) 4 else initial)
    var n = 0
        private set

    fun add(v: Float) {
        if (n == a.size) a = a.copyOf(n * 2)
        a[n++] = v
    }

    fun toArray(): FloatArray = a.copyOf(n)

    fun get(i: Int): Float = a[i]
}

/** مثلث‌ها پشت‌سرهم: برای هر مثلث ۹ عدد (x,y,z سه رأس). */
class Mesh(val tris: FloatArray, val name: String) {
    val count: Int get() = tris.size / 9
    val minX: Float
    val minY: Float
    val minZ: Float
    val maxX: Float
    val maxY: Float
    val maxZ: Float

    init {
        var a = Float.MAX_VALUE
        var b = Float.MAX_VALUE
        var c = Float.MAX_VALUE
        var d = -Float.MAX_VALUE
        var e = -Float.MAX_VALUE
        var f = -Float.MAX_VALUE
        var i = 0
        while (i < tris.size) {
            val x = tris[i]
            val y = tris[i + 1]
            val z = tris[i + 2]
            if (x < a) a = x
            if (y < b) b = y
            if (z < c) c = z
            if (x > d) d = x
            if (y > e) e = y
            if (z > f) f = z
            i += 3
        }
        if (tris.isEmpty()) {
            a = 0f; b = 0f; c = 0f; d = 0f; e = 0f; f = 0f
        }
        minX = a; minY = b; minZ = c; maxX = d; maxY = e; maxZ = f
    }

    val sizeX: Float get() = maxX - minX
    val sizeY: Float get() = maxY - minY
    val sizeZ: Float get() = maxZ - minZ
}

class MeshStats(
    val triangles: Int,
    val sizeX: Double,
    val sizeY: Double,
    val sizeZ: Double,
    val volumeMm3: Double,
    val areaMm2: Double
)

object MeshIO {

    private const val MAX_TRIS = 1_500_000

    fun load(ctx: Context, uri: Uri): Mesh {
        val name = try {
            com.example.persianfontkeyboard.FontManager.queryDisplayName(ctx, uri)
        } catch (_: Exception) {
            null
        } ?: (uri.lastPathSegment ?: "model")
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException(AppLang.t("فایل مدل خوانده نشد", "The model file couldn't be read"))
        if (bytes.size < 16) throw IllegalStateException(AppLang.t("فایل مدل خالی یا خراب است", "The model file is empty or corrupt"))
        val lower = name.lowercase(Locale.US)
        val tris: FloatArray = finiteOnly(if (lower.endsWith(".obj")) parseObj(bytes) else parseStl(bytes))
        if (tris.isEmpty()) throw IllegalStateException(AppLang.t("هیچ مثلثی در فایل پیدا نشد (فقط STL و OBJ پشتیبانی می‌شود)", "No triangle was found in the file (only STL and OBJ are supported)"))
        return Mesh(tris, name)
    }

    /** مثلث‌های دارای مختصات NaN یا بی‌نهایت (فایل خراب) کنار گذاشته می‌شوند تا ابعاد مدل خراب نشود. */
    private fun finiteOnly(t: FloatArray): FloatArray {
        var n = 0
        for (i in 0 until t.size / 9) {
            if ((0 until 9).all { !t[i * 9 + it].isNaN() && !t[i * 9 + it].isInfinite() }) {
                System.arraycopy(t, i * 9, t, n, 9)
                n += 9
            }
        }
        return if (n == t.size) t else t.copyOf(n)
    }

    private fun parseStl(b: ByteArray): FloatArray {
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        if (b.size >= 84) {
            val n = bb.getInt(80).toLong() and 0xFFFFFFFFL
            val expected = 84L + 50L * n
            val head = String(b, 0, min(5, b.size), Charsets.US_ASCII).lowercase(Locale.US)
            val looksAscii = head == "solid" && String(b, 0, min(b.size, 600), Charsets.US_ASCII).contains("facet")
            if (expected == b.size.toLong() || (!looksAscii && expected <= b.size.toLong() && n > 0)) {
                if (n > MAX_TRIS) throw IllegalStateException(AppLang.t("مدل خیلی سنگین است (بیش از ۱٫۵ میلیون مثلث)", "The model is too heavy (over 1.5 million triangles)"))
                val out = FloatArray((n * 9).toInt())
                var p = 84
                for (t in 0 until n.toInt()) {
                    p += 12
                    for (k in 0 until 9) {
                        out[t * 9 + k] = bb.getFloat(p)
                        p += 4
                    }
                    p += 2
                }
                return out
            }
        }
        val fl = FloatList()
        val text = String(b, Charsets.US_ASCII)
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("vertex")) {
                val parts = line.split(' ', '\t').filter { it.isNotEmpty() }
                if (parts.size >= 4) {
                    try {
                        fl.add(parts[1].toFloat())
                        fl.add(parts[2].toFloat())
                        fl.add(parts[3].toFloat())
                    } catch (_: Exception) {
                    }
                }
                if (fl.n / 9 > MAX_TRIS) throw IllegalStateException(AppLang.t("مدل خیلی سنگین است", "The model is too heavy"))
            }
        }
        val arr = fl.toArray()
        return if (arr.size % 9 == 0) arr else arr.copyOf(arr.size - arr.size % 9)
    }

    private fun parseObj(b: ByteArray): FloatArray {
        val v = FloatList()
        val out = FloatList()
        val text = String(b, Charsets.UTF_8)
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("v ")) {
                val p = line.split(' ', '\t').filter { it.isNotEmpty() }
                if (p.size >= 4) {
                    try {
                        v.add(p[1].toFloat()); v.add(p[2].toFloat()); v.add(p[3].toFloat())
                    } catch (_: Exception) {
                    }
                }
            }
        }
        val verts = v.toArray()
        val vc = verts.size / 3
        var seen = 0
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            // اندیس منفی در OBJ نسبت به رأس‌هایی است که «تا این خط» آمده‌اند
            if (line.startsWith("v ")) { if (line.split(' ', '\t').count { it.isNotEmpty() } >= 4) seen++; continue }
            if (!line.startsWith("f ")) continue
            val p = line.split(' ', '\t').filter { it.isNotEmpty() }.drop(1)
            val idx = ArrayList<Int>()
            for (tok in p) {
                try {
                    var i = tok.split('/')[0].toInt()
                    i = if (i < 0) seen + i else i - 1
                    if (i in 0 until vc) idx.add(i)
                } catch (_: Exception) {
                }
            }
            for (k in 1 until idx.size - 1) {
                val ids = intArrayOf(idx[0], idx[k], idx[k + 1])
                for (id in ids) {
                    out.add(verts[id * 3]); out.add(verts[id * 3 + 1]); out.add(verts[id * 3 + 2])
                }
            }
            if (out.n / 9 > MAX_TRIS) throw IllegalStateException(AppLang.t("مدل خیلی سنگین است", "The model is too heavy"))
        }
        return out.toArray()
    }

    fun stats(m: Mesh): MeshStats {
        var vol = 0.0
        var area = 0.0
        val t = m.tris
        var i = 0
        while (i < t.size) {
            val ax = t[i].toDouble(); val ay = t[i + 1].toDouble(); val az = t[i + 2].toDouble()
            val bx = t[i + 3].toDouble(); val by = t[i + 4].toDouble(); val bz = t[i + 5].toDouble()
            val cx = t[i + 6].toDouble(); val cy = t[i + 7].toDouble(); val cz = t[i + 8].toDouble()
            vol += (ax * (by * cz - bz * cy) - ay * (bx * cz - bz * cx) + az * (bx * cy - by * cx)) / 6.0
            val ux = bx - ax; val uy = by - ay; val uz = bz - az
            val vx = cx - ax; val vy = cy - ay; val vz = cz - az
            val nx = uy * vz - uz * vy
            val ny = uz * vx - ux * vz
            val nz = ux * vy - uy * vx
            area += 0.5 * sqrt(nx * nx + ny * ny + nz * nz)
            i += 9
        }
        return MeshStats(m.count, m.sizeX.toDouble(), m.sizeY.toDouble(), m.sizeZ.toDouble(), abs(vol), area)
    }

    /** STL باینری با مقیاس و چرخش اعمال‌شده، قرارگرفته روی صفحه (کمینهٔ Z = ۰). */
    fun writeBinaryStl(m: Mesh, scalePct: Int, rotateZDeg: Int, out: File) {
        val sc = scalePct.coerceIn(1, 2000) / 100f
        val rad = Math.toRadians(rotateZDeg.toDouble())
        val cs = cos(rad).toFloat()
        val sn = sin(rad).toFloat()
        val t = m.tris
        val n = m.count
        val tx = FloatArray(t.size)
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var i = 0
        while (i < t.size) {
            val x = t[i] * sc
            val y = t[i + 1] * sc
            val z = t[i + 2] * sc
            val rx = x * cs - y * sn
            val ry = x * sn + y * cs
            tx[i] = rx; tx[i + 1] = ry; tx[i + 2] = z
            if (rx < minX) minX = rx
            if (ry < minY) minY = ry
            if (z < minZ) minZ = z
            i += 3
        }
        val bb = ByteBuffer.allocate(84 + 50 * n).order(ByteOrder.LITTLE_ENDIAN)
        val header = "Dabireh Iranian - print system".toByteArray(Charsets.US_ASCII)
        bb.put(header, 0, min(header.size, 80))
        bb.position(80)
        bb.putInt(n)
        for (k in 0 until n) {
            val o = k * 9
            val ax = tx[o] - minX; val ay = tx[o + 1] - minY; val az = tx[o + 2] - minZ
            val bx = tx[o + 3] - minX; val by = tx[o + 4] - minY; val bz = tx[o + 5] - minZ
            val cx = tx[o + 6] - minX; val cy = tx[o + 7] - minY; val cz = tx[o + 8] - minZ
            val ux = bx - ax; val uy = by - ay; val uz = bz - az
            val vx = cx - ax; val vy = cy - ay; val vz = cz - az
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 0f) { nx /= len; ny /= len; nz /= len }
            bb.putFloat(nx); bb.putFloat(ny); bb.putFloat(nz)
            bb.putFloat(ax); bb.putFloat(ay); bb.putFloat(az)
            bb.putFloat(bx); bb.putFloat(by); bb.putFloat(bz)
            bb.putFloat(cx); bb.putFloat(cy); bb.putFloat(cz)
            bb.putShort(0)
        }
        FileOutputStream(out).use { it.write(bb.array()) }
    }
}

// =====================================================================================
//  تخمین زمان و مصرف
// =====================================================================================

class PrintEstimate(
    val sizeX: Double,
    val sizeY: Double,
    val sizeZ: Double,
    val layers: Int,
    val grams: Double,
    val meters: Double,
    val cost: Double,
    val seconds: Double,
    val fitsBed: Boolean,
    val warnings: List<String>
)

object Estimator3D {

    fun estimate(st: MeshStats, s: Print3DSettings): PrintEstimate {
        val k = s.scalePct.coerceIn(1, 2000) / 100.0
        val rotated = ((s.rotateZ % 180) + 180) % 180 == 90
        val sx = (if (rotated) st.sizeY else st.sizeX) * k
        val sy = (if (rotated) st.sizeX else st.sizeY) * k
        val sz = st.sizeZ * k
        val vol = st.volumeMm3 * k * k * k
        val area = st.areaMm2 * k * k

        val layerH = s.layerHeight.coerceIn(0.04f, 1.2f).toDouble()
        val lineW = s.nozzle.coerceIn(0.1f, 2f) * 1.1
        val wallT = s.walls * lineW
        val avgSection = if (sz > 0.0) vol / sz else 0.0
        var shell = area * wallT * 0.9 + (s.topLayers + s.bottomLayers) * layerH * avgSection
        if (shell > vol) shell = vol
        val patternFactor = if (s.infillPattern == InfillPattern.LIGHTNING) 0.6 else 1.0
        val infill = (vol - shell) * (s.infillPct.coerceIn(0, 100) / 100.0) * patternFactor
        val bboxVol = sx * sy * sz
        val support = when (s.support) {
            SupportMode.NONE -> 0.0
            SupportMode.BUILD_PLATE -> bboxVol * 0.02
            SupportMode.EVERYWHERE -> bboxVol * 0.04
        }
        val fl = s.firstLayerHeight.toDouble()
        val adhesion = when (s.adhesion) {
            AdhesionMode.NONE -> 0.0
            AdhesionMode.SKIRT -> 3.0 * 2.0 * (sx + sy + 20.0) * lineW * fl
            AdhesionMode.BRIM -> 2.0 * (sx + sy) * s.brimMm * fl
            AdhesionMode.RAFT -> sx * sy * 1.5 * 0.5
        }
        val total = shell + infill + support + adhesion

        val r = s.filamentDiameter.coerceIn(1f, 3f) / 2.0
        val crossSection = Math.PI * r * r
        val grams = total / 1000.0 * s.material.density
        val meters = total / crossSection / 1000.0
        val cost = grams / 1000.0 * s.pricePerKg

        val maxFlow = when (s.material) {
            Material3D.PLA -> 15.0
            Material3D.PETG -> 11.0
            Material3D.ABS, Material3D.ASA -> 12.0
            Material3D.TPU -> 4.0
            Material3D.NYLON -> 10.0
            Material3D.PC -> 9.0
        }
        val flow = min(lineW * layerH * s.printSpeed.coerceIn(5, 500) * 0.75, maxFlow)
        val layers = if (sz <= 0.0) 0 else (kotlin.math.ceil((sz - fl) / layerH)).toInt().coerceAtLeast(0) + 1
        val seconds = if (flow > 0.0) total / flow * 1.15 + layers * 2.5 else 0.0

        val fits = sx <= s.bedX && sy <= s.bedY && sz <= s.bedZ
        val w = ArrayList<String>()
        if (!fits) {
            w.add(AppLang.t("ابعاد مدل (${fmt(sx)}×${fmt(sy)}×${fmt(sz)} mm) از صفحهٔ چاپگر (${s.bedX}×${s.bedY}×${s.bedZ}) بزرگ‌تر است؛ مقیاس را کم کنید یا مدل را بچرخانید.", "The model's size (${fmt(sx)}×${fmt(sy)}×${fmt(sz)} mm) is larger than the printer bed (${s.bedX}×${s.bedY}×${s.bedZ}); reduce the scale or rotate the model."))
        }
        if (layerH > s.nozzle * 0.8) w.add(AppLang.t("ارتفاع لایه از ۸۰٪ قطر نازل بیشتر است؛ چسبندگی لایه‌ها ضعیف می‌شود.", "The layer height is more than 80% of the nozzle diameter; layer adhesion becomes weak."))
        if (layerH < 0.06) w.add(AppLang.t("لایهٔ بسیار نازک زمان چاپ را خیلی بالا می‌برد.", "A very thin layer raises the print time a lot."))
        if (s.material == Material3D.TPU && s.printSpeed > 35) w.add(AppLang.t("برای TPU سرعت زیر ۳۵ mm/s توصیه می‌شود.", "For TPU a speed under 35 mm/s is recommended."))
        if ((s.material == Material3D.ABS || s.material == Material3D.ASA || s.material == Material3D.PC || s.material == Material3D.NYLON) && s.fanPct > 40) {
            w.add(AppLang.t("برای ${s.material.title} فن زیاد باعث ترک‌خوردن و جداشدن لایه‌ها می‌شود؛ و محفظهٔ بسته توصیه می‌شود.", "For ${s.material.title} a high fan causes cracking and layer separation; an enclosed chamber is recommended."))
        }
        if (s.nozzleTemp < s.material.nozzle - 30 || s.nozzleTemp > s.material.nozzle + 40) {
            w.add(AppLang.t("دمای نازل با محدودهٔ معمول ${s.material.title} (حدود ${s.material.nozzle}°C) فاصله دارد.", "The nozzle temperature is far from the usual range of ${s.material.title} (about ${s.material.nozzle}°C)."))
        }
        if (s.support == SupportMode.NONE && st.sizeZ > 0 && sx < sz * 0.15) w.add(AppLang.t("مدل باریک و بلند است؛ دورخط/لبه برای چسبندگی بهتر مفید است.", "The model is thin and tall; a skirt/brim helps for better adhesion."))
        if (vol <= 0.0) w.add(AppLang.t("حجم مدل صفر محاسبه شد؛ احتمالاً مش بسته نیست (سوراخ دارد).", "The model volume was calculated as zero; the mesh is probably not closed (it has holes)."))
        return PrintEstimate(sx, sy, sz, layers, grams, meters, cost, seconds, fits, w)
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)

    fun formatDuration(sec: Double): String {
        val total = sec.toLong()
        val h = total / 3600
        val m = (total % 3600) / 60
        return if (h > 0) AppLang.t("$h ساعت و $m دقیقه", "$h hours and $m minutes") else AppLang.t("$m دقیقه", "$m minutes")
    }
}

// =====================================================================================
//  خروجی پروفایل اسلایسر + ارسال به OctoPrint
// =====================================================================================

object SlicerProfile {

    /** پروفایل متنی سازگار با PrusaSlicer / SuperSlicer / OrcaSlicer (قابل ایمپورت به‌صورت Config). */
    fun toIni(s: Print3DSettings): String {
        fun b(v: Boolean): Int = if (v) 1 else 0
        val sb = StringBuilder()
        sb.append(AppLang.t("; پروفایل ساخته‌شده توسط سامانه چاپگری دبیره ایرانی\n", "; profile made by the Iranian Script printing system\n"))
        sb.append(AppLang.t("; چاپگر: ${s.printerName}\n", "; Printer: ${s.printerName}\n"))
        sb.append("layer_height = ${s.layerHeight}\n")
        sb.append("first_layer_height = ${s.firstLayerHeight}\n")
        sb.append("perimeters = ${s.walls}\n")
        sb.append("top_solid_layers = ${s.topLayers}\n")
        sb.append("bottom_solid_layers = ${s.bottomLayers}\n")
        sb.append("fill_density = ${s.infillPct}%\n")
        sb.append("fill_pattern = ${s.infillPattern.slicerName}\n")
        sb.append("perimeter_speed = ${(s.printSpeed * 0.7f).toInt()}\n")
        sb.append("external_perimeter_speed = ${(s.printSpeed * 0.5f).toInt()}\n")
        sb.append("infill_speed = ${s.printSpeed}\n")
        sb.append("solid_infill_speed = ${(s.printSpeed * 0.9f).toInt()}\n")
        sb.append("travel_speed = ${s.travelSpeed}\n")
        sb.append("first_layer_speed = ${s.firstLayerSpeed}\n")
        sb.append("temperature = ${s.nozzleTemp}\n")
        sb.append("first_layer_temperature = ${s.nozzleTemp + 5}\n")
        sb.append("bed_temperature = ${s.bedTemp}\n")
        sb.append("first_layer_bed_temperature = ${s.bedTemp}\n")
        sb.append("max_fan_speed = ${s.fanPct}\n")
        sb.append("min_fan_speed = ${(s.fanPct * 0.6f).toInt()}\n")
        sb.append("bridge_fan_speed = 100\n")
        sb.append("disable_fan_first_layers = 1\n")
        sb.append("retract_length = ${s.retractionMm}\n")
        sb.append("retract_speed = ${s.retractionSpeed}\n")
        sb.append("retract_lift = ${if (s.zHop) 0.4 else 0.0}\n")
        sb.append("support_material = ${b(s.support != SupportMode.NONE)}\n")
        sb.append("support_material_auto = 1\n")
        sb.append("support_material_threshold = ${s.supportAngle}\n")
        sb.append("support_material_buildplate_only = ${b(s.support == SupportMode.BUILD_PLATE)}\n")
        sb.append("skirts = ${if (s.adhesion == AdhesionMode.NONE) 0 else 1}\n")
        sb.append("skirt_distance = 3\n")
        sb.append("brim_width = ${if (s.adhesion == AdhesionMode.BRIM) s.brimMm else 0f}\n")
        sb.append("raft_layers = ${if (s.adhesion == AdhesionMode.RAFT) 3 else 0}\n")
        sb.append("ironing = ${b(s.ironing)}\n")
        sb.append("nozzle_diameter = ${s.nozzle}\n")
        sb.append("filament_diameter = ${s.filamentDiameter}\n")
        sb.append("filament_density = ${s.material.density}\n")
        sb.append("filament_cost = ${s.pricePerKg}\n")
        sb.append("filament_type = ${s.material.name}\n")
        sb.append("bed_shape = 0x0,${s.bedX}x0,${s.bedX}x${s.bedY},0x${s.bedY}\n")
        sb.append("max_print_height = ${s.bedZ}\n")
        return sb.toString()
    }

    /** پروفایل JSON عمومی (برای ابزارها و اسکریپت‌های دیگر). */
    fun toJson(s: Print3DSettings): String = PrintStore.gson.toJson(s)
}

object OctoPrintClient {

    /** فایل را به OctoPrint می‌فرستد. در صورت موفقیت null، وگرنه پیام خطا برمی‌گرداند. بر روی ریسمان پس‌زمینه صدا بزنید. */
    fun upload(baseUrl: String, apiKey: String, file: File, startPrint: Boolean): String? {
        var base = baseUrl.trim().trimEnd('/')
        if (base.isEmpty()) return AppLang.t("نشانی OctoPrint وارد نشده است", "The OctoPrint address hasn't been entered")
        if (apiKey.isBlank()) return AppLang.t("کلید API وارد نشده است", "The API key hasn't been entered")
        if (!base.startsWith("http://") && !base.startsWith("https://")) base = "http://$base"
        return try {
            val client = OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(120, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", file.name, file.asRequestBody("application/octet-stream".toMediaType()))
                .addFormDataPart("select", if (startPrint) "true" else "false")
                .addFormDataPart("print", if (startPrint) "true" else "false")
                .build()
            val req = Request.Builder()
                .url("$base/api/files/local")
                .header("X-Api-Key", apiKey.trim())
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                when {
                    resp.isSuccessful -> null
                    resp.code == 401 || resp.code == 403 -> AppLang.t("کلید API نادرست است (${resp.code})", "The API key is wrong (${resp.code})")
                    resp.code == 409 -> AppLang.t("چاپگر مشغول است یا فایل هم‌نام در حال چاپ است (409)", "The printer is busy or a file with the same name is printing (409)")
                    else -> AppLang.t("OctoPrint خطا داد: ${resp.code}", "OctoPrint returned an error: ${resp.code}")
                }
            }
        } catch (e: Exception) {
            AppLang.t("اتصال به OctoPrint ممکن نشد: ${e.message ?: e.javaClass.simpleName}", "Connecting to OctoPrint wasn't possible: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}

// =====================================================================================
//  نمای پیش‌نمایش سه‌بعدی (چرخش با یک انگشت، بزرگ‌نمایی با دو انگشت)
// =====================================================================================

class MeshView(ctx: Context) : View(ctx) {

    private var mesh: Mesh? = null
    private var yaw = -0.7f
    private var pitch = 0.55f
    private var zoom = 1f
    private var bedX = 220f
    private var bedY = 220f
    private var scaleFactor = 1f
    private var rotZRad = 0f
    private var interacting = false

    private var lastX = 0f
    private var lastY = 0f
    private var touchMode = 0
    private val path = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scaleDetector = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoom = (zoom * d.scaleFactor).coerceIn(0.3f, 6f)
            invalidate()
            return true
        }
    })

    var baseColor: Int = Color.rgb(70, 130, 220)

    init {
        line.style = Paint.Style.STROKE
        line.strokeWidth = 1f
        text.textAlign = Paint.Align.CENTER
        text.textSize = 14f * resources.displayMetrics.density
    }

    fun setMesh(m: Mesh?) {
        mesh = m
        zoom = 1f
        yaw = -0.7f
        pitch = 0.55f
        invalidate()
    }

    fun setBed(x: Int, y: Int) {
        bedX = x.toFloat()
        bedY = y.toFloat()
        invalidate()
    }

    fun setTransform(scalePct: Int, rotZDeg: Int) {
        scaleFactor = scalePct.coerceIn(1, 2000) / 100f
        rotZRad = Math.toRadians(rotZDeg.toDouble()).toFloat()
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastX = e.x
                lastY = e.y
                touchMode = 1
                interacting = true
            }
            MotionEvent.ACTION_POINTER_DOWN -> touchMode = 2
            MotionEvent.ACTION_MOVE -> {
                if (touchMode == 1 && e.pointerCount == 1 && !scaleDetector.isInProgress) {
                    yaw += (e.x - lastX) * 0.01f
                    pitch = (pitch + (e.y - lastY) * 0.01f).coerceIn(-1.5f, 1.5f)
                    lastX = e.x
                    lastY = e.y
                    invalidate()
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                touchMode = 0
                lastX = e.x
                lastY = e.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touchMode = 0
                interacting = false
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(28, 30, 36))
        val w = width.toFloat()
        val h = height.toFloat()
        val m = mesh
        if (m == null) {
            text.color = Color.LTGRAY
            canvas.drawText(AppLang.t("یک فایل STL یا OBJ انتخاب کنید", "Choose an STL or OBJ file"), w / 2f, h / 2f, text)
            return
        }
        val cx0 = (m.minX + m.maxX) / 2f
        val cy0 = (m.minY + m.maxY) / 2f
        val cz0 = (m.minZ + m.maxZ) / 2f
        val sx = m.sizeX * scaleFactor
        val sy = m.sizeY * scaleFactor
        val sz = m.sizeZ * scaleFactor
        val radius = max(max(sx, sy), max(sz, max(bedX, bedY) * 0.6f)).coerceAtLeast(1f)
        val k = min(w, h) * 0.42f / radius * zoom

        val cyaw = cos(yaw)
        val syaw = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        val crz = cos(rotZRad)
        val srz = sin(rotZRad)
        val midX = w / 2f
        val midY = h / 2f

        // صفحهٔ چاپ (در سطح پایین مدل)
        val zBottom = -sz / 2f
        val bx = bedX / 2f
        val by = bedY / 2f
        val corners = arrayOf(floatArrayOf(-bx, -by), floatArrayOf(bx, -by), floatArrayOf(bx, by), floatArrayOf(-bx, by))
        path.reset()
        for (i in 0 until 4) {
            val x = corners[i][0]
            val y = corners[i][1]
            val x1 = x * cyaw - y * syaw
            val y1 = x * syaw + y * cyaw
            val z2 = y1 * sp + zBottom * cp
            val px = midX + x1 * k
            val py = midY - z2 * k
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        fill.style = Paint.Style.FILL
        fill.color = Color.rgb(44, 48, 58)
        canvas.drawPath(path, fill)
        line.color = Color.rgb(90, 96, 110)
        canvas.drawPath(path, line)

        val total = m.count
        val limit = if (interacting) 9000 else 45000
        val stride = max(1, total / limit)
        val n = (total + stride - 1) / stride
        val sxs = FloatArray(n * 3)
        val sys = FloatArray(n * 3)
        val shade = FloatArray(n)
        val keys = LongArray(n)
        var dmin = Float.MAX_VALUE
        var dmax = -Float.MAX_VALUE
        val depth = FloatArray(n)
        val t = m.tris
        val lx = -0.4f
        val ly = -0.6f
        val lz = 0.7f
        val ll = sqrt(lx * lx + ly * ly + lz * lz)
        val vx = FloatArray(3)
        val vy = FloatArray(3)
        val vz = FloatArray(3)
        var out = 0
        var ti = 0
        while (ti < total && out < n) {
            val o = ti * 9
            for (v in 0 until 3) {
                var x = (t[o + v * 3] - cx0) * scaleFactor
                var y = (t[o + v * 3 + 1] - cy0) * scaleFactor
                val z = (t[o + v * 3 + 2] - cz0) * scaleFactor
                val xr = x * crz - y * srz
                val yr = x * srz + y * crz
                x = xr
                y = yr
                val x1 = x * cyaw - y * syaw
                val y1 = x * syaw + y * cyaw
                vx[v] = x1
                vy[v] = y1 * cp - z * sp
                vz[v] = y1 * sp + z * cp
                sxs[out * 3 + v] = midX + x1 * k
                sys[out * 3 + v] = midY - vz[v] * k
            }
            val ux = vx[1] - vx[0]; val uy = vy[1] - vy[0]; val uz = vz[1] - vz[0]
            val wx = vx[2] - vx[0]; val wy = vy[2] - vy[0]; val wz = vz[2] - vz[0]
            var nx = uy * wz - uz * wy
            var ny = uz * wx - ux * wz
            var nz = ux * wy - uy * wx
            val nl = sqrt(nx * nx + ny * ny + nz * nz)
            if (nl > 0f) { nx /= nl; ny /= nl; nz /= nl }
            val d = abs(nx * lx + ny * ly + nz * lz) / ll
            shade[out] = 0.3f + 0.7f * d
            val dep = (vy[0] + vy[1] + vy[2]) / 3f
            depth[out] = dep
            if (dep < dmin) dmin = dep
            if (dep > dmax) dmax = dep
            out++
            ti += stride
        }
        val range = if (dmax - dmin > 1e-6f) dmax - dmin else 1f
        for (i in 0 until out) {
            val q = ((depth[i] - dmin) / range * 1_000_000f).toLong()
            // دورتر (عمق بزرگ‌تر) اول کشیده می‌شود → کلید نزولی
            keys[i] = ((1_000_000L - q) shl 32) or i.toLong()
        }
        java.util.Arrays.sort(keys, 0, out)
        fill.isAntiAlias = !interacting
        fill.style = Paint.Style.FILL
        val br = Color.red(baseColor)
        val bg = Color.green(baseColor)
        val bb = Color.blue(baseColor)
        for (j in 0 until out) {
            val i = (keys[j] and 0xFFFFFFFFL).toInt()
            val sh = shade[i]
            fill.color = Color.rgb((br * sh).toInt().coerceIn(0, 255), (bg * sh).toInt().coerceIn(0, 255), (bb * sh).toInt().coerceIn(0, 255))
            path.reset()
            path.moveTo(sxs[i * 3], sys[i * 3])
            path.lineTo(sxs[i * 3 + 1], sys[i * 3 + 1])
            path.lineTo(sxs[i * 3 + 2], sys[i * 3 + 2])
            path.close()
            canvas.drawPath(path, fill)
        }
        text.color = Color.LTGRAY
        text.textSize = 11f * resources.displayMetrics.density
        canvas.drawText(AppLang.t("چرخش: یک انگشت · بزرگ‌نمایی: دو انگشت", "Rotate: one finger · Zoom: two fingers"), w / 2f, h - 8f * resources.displayMetrics.density, text)
    }
}
