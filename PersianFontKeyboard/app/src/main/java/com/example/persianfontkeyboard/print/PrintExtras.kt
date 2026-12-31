package com.example.persianfontkeyboard.print

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.TehranTime
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import com.example.persianfontkeyboard.AppLang

// =====================================================================================
//  گزارش خطای داخلی (بدون محتوای فایل‌ها)
// =====================================================================================

object PrintLog {
    private const val MAX_BYTES = 150_000

    private fun file(ctx: Context) = File(ctx.filesDir, "print_errors.log")

    private fun summary(s: PrintSettings?): String {
        if (s == null) return ""
        return "کاغذ=${s.paper.name} رنگ=${s.colorMode.name} کیفیت=${s.quality.dpi} چیدمان=${s.layout.name} دورو=${s.duplex.name} برداری=${s.vectorPassThrough}"
    }

    /** خطا را (با تنظیمات خلاصه، بدون نام و محتوای فایل) ذخیره می‌کند. */
    fun e(ctx: Context, where: String, err: Throwable?, msg: String? = null, s: PrintSettings? = null) {
        try {
            val sb = StringBuilder()
            sb.append("[").append(TehranTime.jalaliDate(System.currentTimeMillis())).append(" ").append(TehranTime.time(System.currentTimeMillis())).append("] ")
            sb.append(where)
            if (msg != null) sb.append(" — ").append(msg)
            if (err != null) sb.append(" — ").append(err.javaClass.simpleName).append(": ").append(err.message ?: "")
            sb.append(AppLang.t("\n   دستگاه: ", "\n   Device: ")).append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append(" / Android ").append(Build.VERSION.SDK_INT)
            val su = summary(s)
            if (su.isNotEmpty()) sb.append(AppLang.t("\n   تنظیمات: ", "\n   Settings: ")).append(su)
            sb.append("\n")
            val f = file(ctx)
            var old = if (f.exists()) f.readText() else ""
            old += sb.toString()
            if (old.length > MAX_BYTES) old = old.substring(old.length - MAX_BYTES)
            f.writeText(old)
        } catch (_: Exception) {
        }
    }

    fun read(ctx: Context): String = try {
        val f = file(ctx)
        if (f.exists()) f.readText() else ""
    } catch (_: Exception) {
        ""
    }

    fun clear(ctx: Context) {
        try { file(ctx).delete() } catch (_: Exception) {}
    }

    fun show(activity: Activity) {
        val text = read(activity)
        val shown = if (text.isBlank()) AppLang.t("تا حالا خطایی ثبت نشده است.", "No error has been recorded so far.") else text.takeLast(3500)
        val b = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("گزارش خطای چاپ", "Print error report"))
            .setMessage(shown)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
        if (text.isNotBlank()) {
            b.setNeutralButton(AppLang.t("اشتراک", "Share")) { _, _ ->
                try {
                    val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file(activity))
                    val i = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    activity.startActivity(Intent.createChooser(i, AppLang.t("اشتراک گزارش خطا", "Share error report")))
                } catch (_: Exception) {
                }
            }
            b.setNegativeButton(AppLang.t("پاک کردن", "Clear")) { _, _ -> clear(activity) }
        }
        b.show()
    }
}

// =====================================================================================
//  پروفایل‌های رنگ (منحنی + کانال‌ها)
// =====================================================================================

object ColorProfiles {
    private const val PREFS = "print_color_profiles"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun all(ctx: Context): JSONObject = try {
        JSONObject(prefs(ctx).getString("p", "{}") ?: "{}")
    } catch (_: Exception) {
        JSONObject()
    }

    fun names(ctx: Context): List<String> {
        val it = all(ctx).keys()
        val out = ArrayList<String>()
        while (it.hasNext()) out.add(it.next())
        out.sort()
        return out
    }

    fun save(ctx: Context, name: String, s: PrintSettings) {
        val o = all(ctx)
        val p = JSONObject()
        p.put("r", s.calR); p.put("g", s.calG); p.put("b", s.calB); p.put("gm", s.calGamma)
        val arr = JSONArray()
        for (v in s.curvePts) arr.put(v)
        p.put("c", arr)
        o.put(name, p)
        prefs(ctx).edit().putString("p", o.toString()).apply()
    }

    fun load(ctx: Context, name: String, s: PrintSettings): Boolean {
        return try {
            val p = all(ctx).getJSONObject(name)
            s.calR = p.optInt("r"); s.calG = p.optInt("g"); s.calB = p.optInt("b"); s.calGamma = p.optInt("gm")
            val arr = p.getJSONArray("c")
            if (arr.length() == 5) s.curvePts = IntArray(5) { arr.getInt(it) }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun delete(ctx: Context, name: String) {
        val o = all(ctx)
        o.remove(name)
        prefs(ctx).edit().putString("p", o.toString()).apply()
    }
}

// =====================================================================================
//  چرخاندن خودکار مدل برای کمترین ساپورت
// =====================================================================================

object AutoOrient {
    class Result(val mesh: Mesh, val text: String)

    private fun score(t: FloatArray, ux: Double, uy: Double, uz: Double, limit: Double): DoubleArray {
        var minH = Double.MAX_VALUE
        var maxH = -Double.MAX_VALUE
        var i = 0
        while (i < t.size) {
            val h = t[i] * ux + t[i + 1] * uy + t[i + 2] * uz
            if (h < minH) minH = h
            if (h > maxH) maxH = h
            i += 3
        }
        var over = 0.0
        var contact = 0.0
        i = 0
        while (i < t.size) {
            val ax = t[i].toDouble(); val ay = t[i + 1].toDouble(); val az = t[i + 2].toDouble()
            val bx = t[i + 3].toDouble(); val by = t[i + 4].toDouble(); val bz = t[i + 5].toDouble()
            val cx = t[i + 6].toDouble(); val cy = t[i + 7].toDouble(); val cz = t[i + 8].toDouble()
            val nx = (by - ay) * (cz - az) - (bz - az) * (cy - ay)
            val ny = (bz - az) * (cx - ax) - (bx - ax) * (cz - az)
            val nz = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-9) {
                val area = len / 2.0
                val nUp = (nx * ux + ny * uy + nz * uz) / len
                val ha = ax * ux + ay * uy + az * uz
                val hb = bx * ux + by * uy + bz * uz
                val hc = cx * ux + cy * uy + cz * uz
                val lo = min(ha, min(hb, hc))
                val hi = max(ha, max(hb, hc))
                if (nUp < limit && lo > minH + 0.3) over += area
                if (nUp < -0.999 && hi <= minH + 0.1) contact += area
            }
            i += 9
        }
        return doubleArrayOf(over, contact, maxH - minH)
    }

    fun best(m: Mesh, angleDeg: Int): Result {
        val limit = -sin(Math.toRadians(angleDeg.toDouble().coerceIn(10.0, 80.0)))
        val t = m.tris
        val cands = ArrayList<DoubleArray>()
        val axes = arrayOf(
            doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(0.0, 0.0, -1.0), doubleArrayOf(1.0, 0.0, 0.0),
            doubleArrayOf(-1.0, 0.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, -1.0, 0.0)
        )
        for (a in axes) cands.add(a)
        // خوشه‌بندی نرمال‌ها: بزرگ‌ترین وجه‌های تخت
        val acc = HashMap<Long, DoubleArray>()
        var i = 0
        while (i < t.size) {
            val ax = t[i].toDouble(); val ay = t[i + 1].toDouble(); val az = t[i + 2].toDouble()
            val nx = (t[i + 4] - ay) * (t[i + 8] - az) - (t[i + 5] - az) * (t[i + 7] - ay)
            val ny = (t[i + 5] - az) * (t[i + 6] - ax) - (t[i + 3] - ax) * (t[i + 8] - az)
            val nz = (t[i + 3] - ax) * (t[i + 7] - ay) - (t[i + 4] - ay) * (t[i + 6] - ax)
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-9) {
                val key = ((Math.round(nx / len * 8) + 16) shl 16) or ((Math.round(ny / len * 8) + 16) shl 8) or (Math.round(nz / len * 8) + 16)
                val e = acc.getOrPut(key) { DoubleArray(4) }
                e[0] += len / 2.0
                e[1] += nx / len * len / 2.0
                e[2] += ny / len * len / 2.0
                e[3] += nz / len * len / 2.0
            }
            i += 9
        }
        val top = acc.values.sortedByDescending { it[0] }.take(4)
        for (e in top) {
            val l = sqrt(e[1] * e[1] + e[2] * e[2] + e[3] * e[3])
            if (l > 1e-9) cands.add(doubleArrayOf(-e[1] / l, -e[2] / l, -e[3] / l))
        }
        val before = score(t, 0.0, 0.0, 1.0, limit)
        var bestUp = doubleArrayOf(0.0, 0.0, 1.0)
        var bestScore = before[0] - 0.3 * before[1] + 0.02 * before[2]
        var bestOver = before[0]
        for (c in cands) {
            val sc = score(t, c[0], c[1], c[2], limit)
            val cost = sc[0] - 0.3 * sc[1] + 0.02 * sc[2]
            if (cost < bestScore - 1e-6) {
                bestScore = cost
                bestUp = c
                bestOver = sc[0]
            }
        }
        if (bestUp[0] == 0.0 && bestUp[1] == 0.0 && bestUp[2] == 1.0) {
            return Result(m, AppLang.t("جهت فعلی از نظر بیرون‌زدگی بهترین گزینه است (حدود ${String.format(Locale.US, "%.0f", before[0])} mm² بیرون‌زدگی).", "The current orientation is the best option in terms of overhang (about ${String.format(Locale.US, "%.0f", before[0])} mm² of overhang)."))
        }
        // پایهٔ راست‌گرد (ex, ey, up)
        val up = bestUp
        val a = if (abs(up[0]) < 0.9) doubleArrayOf(1.0, 0.0, 0.0) else doubleArrayOf(0.0, 1.0, 0.0)
        val d = a[0] * up[0] + a[1] * up[1] + a[2] * up[2]
        var ex = doubleArrayOf(a[0] - d * up[0], a[1] - d * up[1], a[2] - d * up[2])
        val el = sqrt(ex[0] * ex[0] + ex[1] * ex[1] + ex[2] * ex[2])
        ex = doubleArrayOf(ex[0] / el, ex[1] / el, ex[2] / el)
        val ey = doubleArrayOf(up[1] * ex[2] - up[2] * ex[1], up[2] * ex[0] - up[0] * ex[2], up[0] * ex[1] - up[1] * ex[0])
        val out = FloatArray(t.size)
        i = 0
        while (i < t.size) {
            val x = t[i].toDouble(); val y = t[i + 1].toDouble(); val z = t[i + 2].toDouble()
            out[i] = (x * ex[0] + y * ex[1] + z * ex[2]).toFloat()
            out[i + 1] = (x * ey[0] + y * ey[1] + z * ey[2]).toFloat()
            out[i + 2] = (x * up[0] + y * up[1] + z * up[2]).toFloat()
            i += 3
        }
        val txt = AppLang.t("مدل چرخانده شد: بیرون‌زدگی نیازمند ساپورت از ${String.format(Locale.US, "%.0f", before[0])} به ${String.format(Locale.US, "%.0f", bestOver)} mm² کم شد.", "The model was rotated: overhang needing support dropped from ${String.format(Locale.US, "%.0f", before[0])} to ${String.format(Locale.US, "%.0f", bestOver)} mm².")
        return Result(Mesh(out, m.name), txt)
    }
}

// =====================================================================================
//  OctoPrint: وضعیت زنده، توقف/لغو، نمودار مصرف فیلامنت
// =====================================================================================

class OctoStatus(
    val state: String,
    val file: String,
    val completion: Double,
    val leftSec: Long,
    val elapsedSec: Long,
    val filamentMm: Double,
    val nozzle: Double?,
    val nozzleTarget: Double?,
    val bed: Double?,
    val bedTarget: Double?
)

object OctoPrintApi {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    }

    private fun base(u: String): String {
        var b = u.trim().trimEnd('/')
        if (!b.startsWith("http://") && !b.startsWith("https://")) b = "http://$b"
        return b
    }

    private fun get(url: String, key: String, path: String): Pair<Int, String> {
        val req = Request.Builder().url(base(url) + path).header("X-Api-Key", key.trim()).build()
        client.newCall(req).execute().use { r -> return Pair(r.code, r.body.string()) }
    }

    fun status(url: String, key: String): Pair<OctoStatus?, String?> {
        if (url.isBlank() || key.isBlank()) return Pair(null, AppLang.t("نشانی یا کلید API وارد نشده است", "The address or API key hasn't been entered"))
        return try {
            val (code, body) = get(url, key, "/api/job")
            if (code == 401 || code == 403) return Pair(null, AppLang.t("کلید API نادرست است", "The API key is wrong"))
            if (code != 200) return Pair(null, AppLang.t("OctoPrint خطا داد: $code", "OctoPrint returned an error: $code"))
            val j = JSONObject(body)
            val prog = j.optJSONObject("progress")
            // وقتی فایلی انتخاب نشده مقدار null است و optString کلمهٔ «null» برمی‌گرداند
            val file = j.optJSONObject("job")?.optJSONObject("file")?.let { if (it.isNull("name")) "" else it.optString("name", "") } ?: ""
            val fil = j.optJSONObject("job")?.optJSONObject("filament")?.optJSONObject("tool0")?.optDouble("length", 0.0) ?: 0.0
            var nz: Double? = null; var nzT: Double? = null; var bd: Double? = null; var bdT: Double? = null
            try {
                val (c2, b2) = get(url, key, "/api/printer")
                if (c2 == 200) {
                    val t = JSONObject(b2).optJSONObject("temperature")
                    t?.optJSONObject("tool0")?.let { nz = it.optDouble("actual"); nzT = it.optDouble("target") }
                    t?.optJSONObject("bed")?.let { bd = it.optDouble("actual"); bdT = it.optDouble("target") }
                }
            } catch (_: Exception) {
            }
            Pair(
                OctoStatus(
                    j.optString("state", "?"), file,
                    prog?.optDouble("completion", 0.0) ?: 0.0,
                    prog?.optLong("printTimeLeft", 0L) ?: 0L,
                    prog?.optLong("printTime", 0L) ?: 0L,
                    fil, nz, nzT, bd, bdT
                ), null
            )
        } catch (e: Exception) {
            Pair(null, AppLang.t("اتصال ممکن نشد: ${e.message ?: e.javaClass.simpleName}", "Connecting wasn't possible: ${e.message ?: e.javaClass.simpleName}"))
        }
    }

    /** cmd: "pause" (تغییر حالت توقف/ادامه) یا "cancel". */
    fun command(url: String, key: String, cmd: String): String? {
        return try {
            val json = if (cmd == "pause") "{\"command\":\"pause\",\"action\":\"toggle\"}" else "{\"command\":\"$cmd\"}"
            val req = Request.Builder().url(base(url) + "/api/job").header("X-Api-Key", key.trim())
                .post(json.toRequestBody("application/json".toMediaType())).build()
            client.newCall(req).execute().use { r -> if (r.isSuccessful) null else AppLang.t("OctoPrint خطا داد: ${r.code}", "OctoPrint returned an error: ${r.code}") }
        } catch (e: Exception) {
            AppLang.t("ارسال فرمان ممکن نشد: ${e.message ?: ""}", "Sending the command wasn't possible: ${e.message ?: ""}")
        }
    }
}

/** نمودار ساده: مصرف تجمعی فیلامنت (متر) بر حسب زمان، با نشانگر پیشرفت چاپ. */
class MiniChartView(ctx: Context) : View(ctx) {
    private var times = DoubleArray(0)
    private var fil = DoubleArray(0)
    private var marker = -1.0
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setData(t: DoubleArray, f: DoubleArray) { times = t; fil = f; invalidate() }
    fun setMarker(frac: Double) { marker = frac; invalidate() }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.rgb(30, 32, 40))
        if (times.size < 2) return
        val padL = 46f
        val padB = 22f
        val w = width - padL - 10f
        val h = height - padB - 10f
        val tMax = times[times.size - 1].coerceAtLeast(1.0)
        val fMax = fil[fil.size - 1].coerceAtLeast(1.0)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1f
        p.color = Color.rgb(80, 86, 100)
        c.drawRect(padL, 10f, padL + w, 10f + h, p)
        val path = Path()
        for (i in times.indices) {
            val x = padL + (times[i] / tMax * w).toFloat()
            val y = 10f + h - (fil[i] / fMax * h).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        p.color = Color.rgb(90, 200, 255)
        p.strokeWidth = 3f
        c.drawPath(path, p)
        if (marker >= 0.0) {
            val x = padL + (marker.coerceIn(0.0, 1.0) * w).toFloat()
            p.color = Color.rgb(255, 160, 60)
            c.drawLine(x, 10f, x, 10f + h, p)
        }
        p.style = Paint.Style.FILL
        p.textSize = 11f * resources.displayMetrics.density
        p.color = Color.LTGRAY
        c.drawText(String.format(Locale.US, "%.1f m", fMax / 1000.0), 4f, 22f, p)
        c.drawText(AppLang.t("زمان ←", "Time →"), padL, height - 4f, p)
    }
}

object OctoMonitor {
    fun show(activity: Activity, url: String, key: String, res: SliceResult?) {
        val handler = Handler(Looper.getMainLooper())
        val exec = Executors.newSingleThreadExecutor()
        var running = true
        val d = activity.resources.displayMetrics.density
        val info = TextView(activity).apply { textSize = 13f; text = AppLang.t("در حال اتصال…", "Connecting…") }
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
        val chart = MiniChartView(activity)
        if (res != null) {
            val sec = DoubleArray(res.layerSeconds.size) { res.layerSeconds[it] }
            chart.setData(sec, res.layerFilamentMm)
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * d).toInt(), (14 * d).toInt(), (18 * d).toInt(), (6 * d).toInt())
            addView(info)
            addView(bar)
            if (res != null) addView(chart, LinearLayout.LayoutParams(-1, (150 * d).toInt()).apply { topMargin = (8 * d).toInt() })
        }
        val dlg = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("وضعیت چاپ OctoPrint", "OctoPrint print status"))
            .setView(box)
            .setPositiveButton(AppLang.t("توقف / ادامه", "Pause / Resume"), null)
            .setNeutralButton(AppLang.t("لغو چاپ", "Cancel print"), null)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dlg.setOnDismissListener {
            running = false
            exec.shutdownNow()
        }
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            exec.execute { val e = OctoPrintApi.command(url, key, "pause"); if (e != null) handler.post { info.text = e } }
        }
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            AlertDialog.Builder(activity).setTitle(AppLang.t("لغو چاپ؟", "Cancel the print?")).setMessage(AppLang.t("چاپ در حال انجام متوقف و رها می‌شود.", "The print in progress is stopped and abandoned."))
                .setPositiveButton(AppLang.t("بله، لغو", "Yes, cancel")) { _, _ -> exec.execute { val e = OctoPrintApi.command(url, key, "cancel"); if (e != null) handler.post { Toast.makeText(activity, e, Toast.LENGTH_LONG).show() } } }
                .setNegativeButton(AppLang.t("نه", "No"), null).show()
        }
        fun fmt(sec: Long): String = String.format(Locale.US, "%d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
        fun poll() {
            if (!running) return
            try {
                exec.execute {
                    val (st, err) = OctoPrintApi.status(url, key)
                    handler.post {
                        if (!running) return@post
                        if (st == null) {
                            info.text = err ?: AppLang.t("نامشخص", "Unknown")
                        } else {
                            val sb = StringBuilder()
                            sb.append(AppLang.t("وضعیت: ${st.state}\n", "Status: ${st.state}\n"))
                            if (st.file.isNotEmpty()) sb.append(AppLang.t("فایل: ${st.file}\n", "File: ${st.file}\n"))
                            sb.append(AppLang.t("پیشرفت: ${String.format(Locale.US, "%.1f", st.completion)}٪  ·  گذشته ${fmt(st.elapsedSec)}  ·  مانده ${if (st.leftSec > 0) fmt(st.leftSec) else "—"}\n", "Progress: ${String.format(Locale.US, "%.1f", st.completion)}%  ·  elapsed ${fmt(st.elapsedSec)}  ·  remaining ${if (st.leftSec > 0) fmt(st.leftSec) else "—"}\n"))
                            if (st.nozzle != null) sb.append(AppLang.t("نازل: ${String.format(Locale.US, "%.0f", st.nozzle)}/${String.format(Locale.US, "%.0f", st.nozzleTarget ?: 0.0)}°C", "Nozzle: ${String.format(Locale.US, "%.0f", st.nozzle)}/${String.format(Locale.US, "%.0f", st.nozzleTarget ?: 0.0)}°C"))
                            if (st.bed != null) sb.append(AppLang.t("  ·  صفحه: ${String.format(Locale.US, "%.0f", st.bed)}/${String.format(Locale.US, "%.0f", st.bedTarget ?: 0.0)}°C", "  ·  Bed: ${String.format(Locale.US, "%.0f", st.bed)}/${String.format(Locale.US, "%.0f", st.bedTarget ?: 0.0)}°C"))
                            if (res != null) sb.append(AppLang.t("\nفیلامنت مصرف‌شده تا اینجا: ${String.format(Locale.US, "%.2f", res.filamentMm * st.completion / 100.0 / 1000.0)} از ${String.format(Locale.US, "%.2f", res.filamentMm / 1000.0)} متر", "\nFilament used so far: ${String.format(Locale.US, "%.2f", res.filamentMm * st.completion / 100.0 / 1000.0)} of ${String.format(Locale.US, "%.2f", res.filamentMm / 1000.0)} m"))
                            else if (st.filamentMm > 0.0) sb.append(AppLang.t("\nفیلامنت کل: ${String.format(Locale.US, "%.2f", st.filamentMm / 1000.0)} متر", "\nTotal filament: ${String.format(Locale.US, "%.2f", st.filamentMm / 1000.0)} m"))
                            info.text = sb.toString()
                            bar.progress = (st.completion * 10).toInt().coerceIn(0, 1000)
                            chart.setMarker(st.completion / 100.0)
                        }
                        handler.postDelayed({ poll() }, 3000)
                    }
                }
            } catch (_: Exception) {
            }
        }
        poll()
    }
}
