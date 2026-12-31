package com.example.persianfontkeyboard.dictionary.vr

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.net.wifi.WifiManager
import android.widget.EditText
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.dictionary.InscriptionSearchActivity
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

/** کتیبه‌خوان، دیروز و امروز، تالار دونفره، معمای مُهر، تالار من و ساعت زنده. */
internal class VrPlus(private val act: Activity, private val r: VrHallRenderer, private val more: VrMore, val toPersepolis: () -> Unit) {
    private val wall = File(act.filesDir, "vr_myhall")
    @Volatile private var socket: DatagramSocket? = null
    private var lock: WifiManager.MulticastLock? = null
    private val id = (1..1_000_000).random()

    fun menu() {
        val items = arrayOf("📜 کتیبه‌خوان دوربین", "⏳ تخت جمشید: آن روز و امروز", if (socket == null) "👥 ورود به تالار دونفره" else "👥 خروج از تالار دونفره",
            "🔐 معمای مُهر داریوش", "🖼 تالار من: افزودن اثر به آلبوم", "📤 فرستادن تالار من", "📥 گرفتن تالار دوست", "🕰 نور ساعت واقعی: ${if (r.liveClock) "روشن" else "خاموش"}")
        AlertDialog.Builder(act).setTitle("پیشرفته").setItems(items) { _, i ->
            when (i) {
                0 -> act.startActivity(Intent(act, InscriptionSearchActivity::class.java))
                1 -> thenAndNow()
                2 -> if (socket == null) join() else leave()
                3 -> puzzle(0)
                4 -> pick("image/*", PICK)
                5 -> export()
                6 -> pick("application/zip", IMPORT)
                7 -> r.liveClock = !r.liveClock
            }
            Unit
        }.showPersian()
    }

    fun thenAndNow() {
        toPersepolis()
        val label = android.widget.TextView(act).apply { gravity = android.view.Gravity.CENTER; textSize = 15f }
        fun show(p: Int) { label.text = "امروز (ویرانه) ${p * 10}٪ ← → آن روز ${100 - p * 10}٪" }
        val bar = android.widget.SeekBar(act).apply {
            max = 10; progress = Math.round(r.ruin * 10)
            layoutDirection = android.view.View.LAYOUT_DIRECTION_LTR
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: android.widget.SeekBar, p: Int, user: Boolean) = show(p)
                override fun onStartTrackingTouch(s: android.widget.SeekBar) {}
                override fun onStopTrackingTouch(s: android.widget.SeekBar) { r.ruin = s.progress / 10f }
            })
        }
        show(bar.progress)
        val box = android.widget.LinearLayout(act).apply {
            orientation = android.widget.LinearLayout.VERTICAL; setPadding(48, 24, 48, 24); addView(label); addView(bar)
        }
        val d = AlertDialog.Builder(act).setTitle("تخت جمشید: آن روز و امروز (بازسازی نمادین)").setView(box)
            .setPositiveButton("بستن", null).create()
        d.window?.apply { clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND); setGravity(android.view.Gravity.BOTTOM) }
        d.showPersian()
    }

    /** فقط جا و کاراکتر روی شبکهٔ محلی پخش می‌شود. */
    private fun join() {
        val s = runCatching { DatagramSocket(PORT).apply { broadcast = true } }.getOrNull()
            ?: return more.toast("اتصال شبکه برقرار نشد.")
        socket = s
        lock = (act.applicationContext.getSystemService("wifi") as WifiManager).createMulticastLock("vr").also { it.acquire() }
        thread {
            val buf = ByteArray(128)
            while (!s.isClosed) runCatching {
                val p = DatagramPacket(buf, buf.size); s.receive(p)
                val f = String(p.data, 0, p.length).split(';')
                if (f.size == 6 && f[0] == "VRT1" && f[1].toInt() != id) {
                    val x = f[2].toFloat(); val z = f[3].toFloat()
                    if (x in -8f..8f && z in -14f..14f) {
                        r.peerX = x; r.peerZ = z; r.peerYaw = f[4].toFloat()
                        r.peerHero = f[5].toInt().coerceIn(0, 4); r.peerSeen = System.currentTimeMillis()
                    }
                }
            }
        }
        thread {
            val all = InetAddress.getByName("255.255.255.255")
            while (!s.isClosed) {
                runCatching {
                    val data = "VRT1;$id;${r.playerX};${r.playerZ};${r.playerFacing};${r.hero}".toByteArray()
                    s.send(DatagramPacket(data, data.size, all, PORT))
                }
                Thread.sleep(100)
            }
        }
        more.toast("روی گوشی دوم، در همین وای‌فای، همین گزینه را بزنید.")
    }

    fun leave() {
        socket?.close(); socket = null
        lock?.release(); lock = null
        r.peerSeen = 0
    }

    private fun puzzle(i: Int) {
        val riddles = listOf(
            "شاهی که راه شاهی را سامان داد. نامش؟" to "داریوش",
            "گِلی‌ام، به شکل بشکه، و از بابل آمده‌ام. چه هستم؟" to "استوانه",
            "کاخ ستون‌دار بارعام در تخت جمشید چه نام دارد؟" to "آپادانا")
        if (i == riddles.size) {
            r.chest = true; r.crown = true
            return more.toast("مُهر گشوده شد! صندوق گنج در انتهای تالار پدیدار شد و تاج زرین گرفتید.")
        }
        val input = EditText(act)
        AlertDialog.Builder(act).setTitle(riddles[i].first).setView(input).setPositiveButton("پاسخ") { _, _ ->
            val answer = input.text.toString().replace('ي', 'ی')
            if (answer.contains(riddles[i].second)) puzzle(i + 1) else more.toast("درست نیست؛ کتیبه‌ها و تندیس‌ها را ببینید.")
        }.showPersian()
    }

    private fun pick(type: String, code: Int) {
        runCatching { act.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type), code) }
    }

    fun onResult(code: Int, uri: Uri) {
        runCatching {
            wall.mkdirs()
            if (code == PICK) add(act.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
            if (code == IMPORT) ZipInputStream(act.contentResolver.openInputStream(uri)!!).use { zip ->
                // نام فایل‌های داخل زیپ نادیده گرفته می‌شود؛ حداکثر سه تصویر
                var n = 0
                while (n < 3 && zip.nextEntry != null) {
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (out.size() < 2_000_000) { val k = zip.read(buf); if (k < 0) break; out.write(buf, 0, k) }
                    add(out.toByteArray()); n++
                }
            }
            more.toast("به آلبوم قفسهٔ کتاب‌ها افزوده شد.")
        }.onFailure { more.toast("این فایل خوانده نشد.") }
    }

    /** تصویر را بدون کشیدگی در قاب ۲ به ۱ می‌گذارد. */
    private fun add(bytes: ByteArray) {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        val opts = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 1024) }
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: error("bad image")
        val out = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFFF1E4C3.toInt())
        val k = minOf(500f / src.width, 244f / src.height)
        val w = src.width * k; val h = src.height * k
        c.drawBitmap(src, null, RectF(256 - w / 2, 128 - h / 2, 256 + w / 2, 128 + h / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        File(wall, "${System.nanoTime()}.jpg").outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        wall.listFiles()?.sortedByDescending { it.name }?.drop(3)?.forEach { it.delete() }
    }

    private fun export() {
        val files = wall.listFiles()
        if (files.isNullOrEmpty()) return more.toast("اول چند اثر اضافه کنید.")
        val zip = File(act.cacheDir, "my_hall.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            files.forEach { z.putNextEntry(ZipEntry(it.name)); z.write(it.readBytes()); z.closeEntry() }
        }
        val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", zip)
        act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/zip")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "فرستادن تالار من"))
    }

    companion object {
        const val PICK = 7312
        const val IMPORT = 7313
        private const val PORT = 47321
    }
}
