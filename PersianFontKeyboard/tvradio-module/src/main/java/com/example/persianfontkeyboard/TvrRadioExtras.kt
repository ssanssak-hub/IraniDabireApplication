package com.example.persianfontkeyboard

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/** دو دقیقهٔ آخرِ صدای دریافت‌شده در حافظه، برای «چی گفت؟». */
class RadioRewind {
    private val chunks = ArrayDeque<Pair<Long, ByteArray>>()
    private var size = 0

    @Synchronized fun add(b: ByteArray) {
        val now = System.currentTimeMillis()
        chunks.addLast(now to b)
        size += b.size
        while (chunks.isNotEmpty() && (size > 8_000_000 || now - chunks.first().first > 150_000)) size -= chunks.removeFirst().second.size
    }

    @Synchronized fun since(time: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        chunks.filter { it.first >= time }.forEach { out.write(it.second) }
        return out.toByteArray()
    }

    @Synchronized fun clear() { chunks.clear(); size = 0 }
}

/** همان منبع شبکه که داده‌های صوتی (نه فهرست پخش) را در [buffer] هم نگه می‌دارد. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RewindSource(private val inner: DataSource, private val buffer: RadioRewind) : DataSource {
    private var record = false
    override fun addTransferListener(transferListener: TransferListener) = inner.addTransferListener(transferListener)
    override fun open(dataSpec: DataSpec): Long {
        val u = dataSpec.uri.toString()
        record = !u.contains(".m3u8") && !u.contains(".mpd")
        return inner.open(dataSpec)
    }
    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        val n = inner.read(target, offset, length)
        if (record && n > 0) buffer.add(target.copyOfRange(offset, offset + n))
        return n
    }
    override fun getUri(): Uri? = inner.uri
    override fun getResponseHeaders(): Map<String, List<String>> = inner.responseHeaders
    override fun close() = inner.close()
}

/** «طلوع»: هنگام زنگ رادیویی صفحه در یک دقیقه آرام روشن می‌شود. */
class TvrSunriseActivity : AppCompatActivity() {
    private var animator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = LinearLayout(this).apply { gravity = Gravity.CENTER }
        root.addView(Button(this).apply {
            text = "☀️ " + AppLang.t("بیدار شدم", "I'm awake")
            textSize = 30f
            setOnClickListener {
                val i = Intent(this@TvrSunriseActivity, TvrRadioService::class.java).setAction("stop")
                RadioStore.start(this@TvrSunriseActivity, i)
                finish()
            }
        })
        setContentView(root)
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 60_000
            addUpdateListener {
                val f = it.animatedValue as Float
                root.setBackgroundColor(android.animation.ArgbEvaluator().evaluate(f, Color.rgb(26, 8, 0), Color.rgb(255, 233, 176)) as Int)
                window.attributes = window.attributes.apply { screenBrightness = 0.02f + 0.98f * f }
            }
            start()
        }
    }

    override fun onDestroy() {
        animator?.cancel()
        super.onDestroy()
    }
}
