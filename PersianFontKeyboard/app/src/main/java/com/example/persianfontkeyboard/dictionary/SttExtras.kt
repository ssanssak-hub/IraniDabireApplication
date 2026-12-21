package com.example.persianfontkeyboard.dictionary

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import com.example.persianfontkeyboard.AppLang
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/** ابزارهای کمکی عیب‌یابی: پیش‌فرض هر زبان، تاریخچه، کاهش نویز، راهنمای خطا و هشدار حافظه. */
object SttExtras {
    private fun prefs(c: Context) = c.getSharedPreferences("stt_extras", Context.MODE_PRIVATE)

    fun langDefault(c: Context, code: String): String? = prefs(c).getString("def_$code", null)
    fun setLangDefault(c: Context, code: String, id: String?) = prefs(c).edit().putString("def_$code", id).apply()

    fun addHistory(c: Context, code: String, title: String, ms: Long, score: Int?) {
        val time = SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date())
        val line = "$time | $code | $title | ${ms / 1000f}s" + (score?.let { " | $it%" } ?: "")
        val all = (listOf(line) + history(c)).take(60)
        prefs(c).edit().putString("history", all.joinToString("\n")).apply()
    }

    fun history(c: Context): List<String> =
        prefs(c).getString("history", "").orEmpty().split('\n').filter { it.isNotBlank() }

    fun clearHistory(c: Context) = prefs(c).edit().remove("history").apply()

    /** فیلتر بالاگذر و دروازهٔ نویز ساده؛ کف نویز از آرام‌ترین تکه‌ها برآورد می‌شود. */
    fun denoise(pcm: ShortArray): ShortArray {
        val hp = FloatArray(pcm.size)
        var prevIn = 0f
        var prevOut = 0f
        for (i in pcm.indices) {
            prevOut = 0.97f * (prevOut + pcm[i] - prevIn)
            prevIn = pcm[i].toFloat()
            hp[i] = prevOut
        }
        val frame = 320
        val rms = FloatArray((pcm.size + frame - 1) / frame) { f ->
            var sum = 0.0
            val end = minOf(pcm.size, (f + 1) * frame)
            for (i in f * frame until end) sum += hp[i] * hp[i]
            sqrt(sum / (end - f * frame)).toFloat()
        }
        if (rms.isEmpty()) return pcm
        val floor = rms.sortedArray()[rms.size / 10]
        var gain = 1f
        return ShortArray(pcm.size) { i ->
            val target = if (rms[i / frame] < floor * 2f) 0.2f else 1f
            gain += (target - gain) * 0.01f
            (hp[i] * gain).coerceIn(-32768f, 32767f).toInt().toShort()
        }
    }

    fun hint(error: String): String {
        val e = error.lowercase()
        val t = when {
            "silero" in e -> AppLang.t("فایل silero_vad.onnx را دانلود کنید", "Download silero_vad.onnx")
            "arm64" in e || "native" in e || "بومی" in e || "isn't in this build" in e || "در این نسخه" in e ->
                AppLang.t("برنامه باید با این موتور برای دستگاه شما ساخته شود", "The app must be built with this engine for your device")
            "load" in e || "بارگذاری" in e -> AppLang.t("فایل مدل را دوباره دانلود کنید", "Download the model again")
            "speech" in e || "گفتار" in e -> AppLang.t("نزدیک‌تر و بلندتر، یک جملهٔ کامل بگویید", "Speak a full sentence, closer and louder")
            "memory" in e || "حافظه" in e -> AppLang.t("برنامه‌های دیگر را ببندید یا مدل کوچک‌تر بردارید", "Close other apps or use a smaller model")
            else -> AppLang.t("مدل را حذف و دوباره نصب کنید و گزارش را بفرستید", "Reinstall the model and send the report")
        }
        return "💡 $t"
    }

    /** هشدار پیش از دانلود: فضای خالی کمتر از ۱ گیگابایت یا رم آزاد کمتر از ۷۰۰ مگابایت (null = مشکلی نیست). */
    fun resourceWarning(c: Context): String? {
        val free = StatFs(c.filesDir.absolutePath).availableBytes / 1_048_576
        val info = ActivityManager.MemoryInfo()
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        val ram = info.availMem / 1_048_576
        if (free >= 1024 && ram >= 700) return null
        return AppLang.t("⚠ فضای خالی: $free مگابایت، رم آزاد: $ram مگابایت؛ مدل‌های بزرگ ممکن است کار نکنند",
            "⚠ Free storage: $free MB, free RAM: $ram MB; large models may not work")
    }
}
