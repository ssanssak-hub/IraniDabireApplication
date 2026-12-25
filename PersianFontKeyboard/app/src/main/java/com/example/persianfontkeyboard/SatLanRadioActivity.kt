package com.example.persianfontkeyboard

import android.Manifest
import android.content.pm.PackageManager
import android.media.*
import android.os.Bundle
import android.text.InputType
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.net.*
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * «رادیوی محله»: میکروفون این گوشی روی همان وای‌فای (یا هات‌اسپات) برای گوشی‌های دیگر پخش می‌شود.
 * بدون اینترنت و سرور؛ صدا رمزنگاری می‌شود ([LanCrypto]) و فقط وقتی همین صفحه باز است کار می‌کند.
 */
class SatLanRadioActivity : AppCompatActivity() {
    private val port = 47200
    private val rate = 16000
    @Volatile private var session = 0
    private var server: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<ArrayBlockingQueue<ByteArray>>()
    private val sockets = CopyOnWriteArrayList<Socket>()
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32); fitsSystemWindows = true }
        status = TextView(this).apply {
            textSize = 18f
            text = AppLang.t("همه باید به یک وای‌فای یا هات‌اسپات وصل باشند.", "Everyone must be on the same Wi-Fi or hotspot.")
        }
        val address = EditText(this).apply { hint = AppLang.t("نشانی فرستنده (مثل 192.168.1.5)", "Sender address"); inputType = InputType.TYPE_CLASS_PHONE }
        val code = EditText(this).apply { hint = AppLang.t("رمز ۱۰ نویسه‌ای", "10-character code")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
        fun button(label: String, click: () -> Unit) = root.addView(Button(this).apply { text = label; setOnClickListener { click() } })
        root.addView(status)
        button("🎙 " + AppLang.t("فرستنده شو", "Start broadcasting")) { broadcast() }
        root.addView(address)
        root.addView(code)
        button("🎧 " + AppLang.t("گوش بده", "Listen")) { listen(address.text.toString().trim(), LanCrypto.cleanCode(code.text.toString())) }
        button("■ " + AppLang.t("توقف", "Stop")) { stopAll(); status.text = AppLang.t("متوقف شد", "Stopped") }
        setContentView(root)
    }

    private fun show(id: Int, s: String) = runOnUiThread { if (id == session) status.text = s }

    private fun myAddress(): String = NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && (it.name.startsWith("wlan") || it.name.startsWith("ap") || it.name.startsWith("swlan")) }
        .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().joinToString(" / ") { it.hostAddress.orEmpty() }

    private fun broadcast() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        stopAll()
        val id = session
        val pass = LanCrypto.newCode()
        val salt = LanCrypto.random(16)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        try {
            val ss = ServerSocket(port)
            server = ss
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val mic = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400))
            mic.startRecording()
            status.text = AppLang.t("در حال پخش\nنشانی: ${myAddress()}\nرمز: $pass", "On air\nAddress: ${myAddress()}\nCode: $pass")
            thread {
                val buf = ByteArray(1280)
                while (id == session) {
                    val n = mic.read(buf, 0, buf.size)
                    if (n <= 0) break
                    val copy = buf.copyOf(n)
                    // شنوندهٔ کند تکه‌ها را از دست می‌دهد ولی بقیه معطل نمی‌شوند
                    clients.forEach { if (!it.offer(copy)) { it.poll(); it.offer(copy) } }
                }
                mic.release()
            }
            thread {
                // کلید یک بار برای هر پخش ساخته می‌شود (کمی زمان می‌برد؛ روی نخ پس‌زمینه)
                val master = LanCrypto.deriveKey(pass, salt)
                while (id == session) {
                    val s = try { ss.accept() } catch (_: Exception) { break }
                    if (sockets.size >= 8) { s.close(); continue }
                    sockets.add(s)
                    // دست‌دهی روی نخ خودش، تا یک اتصال کند بقیه را معطل نکند
                    thread { serve(s, id, salt, master) }
                }
            }
        } catch (_: Exception) {
            stopAll()
            status.text = AppLang.t("پخش شروع نشد (میکروفون یا شبکه در دسترس نیست)", "Couldn't start broadcasting")
        }
    }

    private fun serve(s: Socket, id: Int, salt: ByteArray, master: ByteArray) {
        var q: ArrayBlockingQueue<ByteArray>? = null
        try {
            s.soTimeout = 15_000
            val out = s.getOutputStream()
            val key = LanCrypto.accept(s.getInputStream(), out, salt, master)
            // رمز غلط با مکث بسته می‌شود تا حدس زدنش کند شود
            if (key == null) { Thread.sleep(1000); return }
            val queue = ArrayBlockingQueue<ByteArray>(25)
            q = queue
            clients.add(queue)
            var counter = 0L
            while (id == session) queue.poll(1, TimeUnit.SECONDS)?.let { LanCrypto.writeChunk(out, key, counter++, it) }
        } catch (_: Exception) {
        } finally {
            q?.let { clients.remove(it) }
            sockets.remove(s)
            try { s.close() } catch (_: Exception) {}
        }
    }

    private fun listen(host: String, pass: String) {
        if (host.isEmpty() || pass.length != LanCrypto.CODE_LENGTH) { status.text = AppLang.t("نشانی و رمز ۱۰ نویسه‌ای را وارد کنید", "Enter the address and code"); return }
        stopAll()
        val id = session
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status.text = AppLang.t("در حال اتصال…", "Connecting…")
        thread {
            var track: AudioTrack? = null
            var chunks = 0L
            try {
                val s = Socket()
                sockets.add(s)
                s.connect(InetSocketAddress(host, port), 5000)
                s.soTimeout = 15_000
                val input = s.getInputStream()
                val key = LanCrypto.connect(input, s.getOutputStream(), pass)
                val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                @Suppress("DEPRECATION")
                val t = AudioTrack(AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400), AudioTrack.MODE_STREAM)
                track = t
                t.play()
                while (id == session) {
                    val audio = LanCrypto.readChunk(input, key, chunks)
                    if (chunks++ == 0L) show(id, AppLang.t("در حال شنیدن 🎧 (رمزنگاری‌شده 🔒)", "Listening 🎧 (encrypted 🔒)"))
                    t.write(audio, 0, audio.size)
                }
            } catch (_: Exception) {
                show(id, if (chunks > 0) AppLang.t("پخش تمام شد یا اتصال قطع شد", "Broadcast ended or connection lost")
                    else AppLang.t("وصل نشد: نشانی یا رمز نادرست، ظرفیت پر، یا نسخهٔ قدیمی برنامه", "Couldn't connect: wrong address or code, room full, or an old app version"))
            } finally {
                track?.release()
            }
        }
    }

    private fun stopAll() {
        session++
        try { server?.close() } catch (_: Exception) {}
        server = null
        sockets.forEach { try { it.close() } catch (_: Exception) {} }
        sockets.clear()
        clients.clear()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onStop() {
        stopAll()
        status.text = AppLang.t("متوقف شد", "Stopped")
        super.onStop()
    }
}
