package com.example.persianfontkeyboard.qr

import android.content.Context
import android.graphics.Color
import com.google.gson.Gson

/** تنظیمات «متن به QR Code و برعکس»؛ در حافظهٔ برنامه ذخیره می‌شود و دفعهٔ بعد همان می‌ماند. */
class QrSettings(
    /** ۰ خودکار، ۱ L، ۲ M، ۳ Q، ۴ H */
    var ecc: Int = 0,
    /** اندازهٔ تصویر خروجی (پیکسل) */
    var sizePx: Int = 1024,
    /** حاشیهٔ سفید (تعداد خانه) */
    var margin: Int = 3,
    var fg: Int = Color.BLACK,
    var bg: Int = Color.WHITE,
    /** ۰ مربعی، ۱ نقطه‌ای، ۲ گرد */
    var shape: Int = 0,
    /** نوشتن متن زیر تصویر QR */
    var caption: Boolean = true,
    /** ۰ کوچک، ۱ متوسط، ۲ بزرگ */
    var captionSize: Int = 1,
    /** فونت انتخابیِ کاربر برای متن؛ خالی = فونت پیش‌فرض اپلیکیشن */
    var fontFile: String = "",
    var footMadeBy: Boolean = false,
    var footNotice: Boolean = false,
    var footLink: Boolean = false,
    /** زبان متن‌های افزوده: false فارسی، true انگلیسی */
    var footEnglish: Boolean = false,
    /** نمایش نتیجهٔ خوانده‌شده با فونت دبیره (true) یا فونت گوشی (false) */
    var decodeUseAppFont: Boolean = true
)

/** یک ردیف تاریخچه: [kind] برابر "enc" (ساخت QR) یا "dec" (خواندن QR). */
class QrHistoryItem(val text: String, val time: Long, val kind: String)

object QrPrefs {
    private const val PREFS = "qr_prefs"
    private const val K_HISTORY = "history_json"
    private const val MAX_HISTORY = 40

    private fun sp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context): QrSettings {
        val p = sp(c)
        val d = QrSettings()
        return QrSettings(
            ecc = p.getInt("ecc", d.ecc).coerceIn(0, 4),
            sizePx = p.getInt("size", d.sizePx).coerceIn(256, 4096),
            margin = p.getInt("margin", d.margin).coerceIn(0, 10),
            fg = p.getInt("fg", d.fg),
            bg = p.getInt("bg", d.bg),
            shape = p.getInt("shape", d.shape).coerceIn(0, 2),
            caption = p.getBoolean("caption", d.caption),
            captionSize = p.getInt("captionSize", d.captionSize).coerceIn(0, 2),
            fontFile = p.getString("font", d.fontFile).orEmpty(),
            footMadeBy = p.getBoolean("footMadeBy", d.footMadeBy),
            footNotice = p.getBoolean("footNotice", d.footNotice),
            footLink = p.getBoolean("footLink", d.footLink),
            footEnglish = p.getBoolean("footEnglish", d.footEnglish),
            decodeUseAppFont = p.getBoolean("decodeAppFont", d.decodeUseAppFont)
        )
    }

    fun save(c: Context, s: QrSettings) {
        sp(c).edit()
            .putInt("ecc", s.ecc)
            .putInt("size", s.sizePx)
            .putInt("margin", s.margin)
            .putInt("fg", s.fg)
            .putInt("bg", s.bg)
            .putInt("shape", s.shape)
            .putBoolean("caption", s.caption)
            .putInt("captionSize", s.captionSize)
            .putString("font", s.fontFile)
            .putBoolean("footMadeBy", s.footMadeBy)
            .putBoolean("footNotice", s.footNotice)
            .putBoolean("footLink", s.footLink)
            .putBoolean("footEnglish", s.footEnglish)
            .putBoolean("decodeAppFont", s.decodeUseAppFont)
            .apply()
    }

    fun reset(c: Context): QrSettings {
        val d = QrSettings()
        // فونت و گزینه‌های متن افزوده را نگه می‌داریم؛ فقط ظاهر QR به پیش‌فرض برمی‌گردد
        val cur = load(c)
        d.fontFile = cur.fontFile
        d.footMadeBy = cur.footMadeBy
        d.footNotice = cur.footNotice
        d.footLink = cur.footLink
        d.footEnglish = cur.footEnglish
        d.decodeUseAppFont = cur.decodeUseAppFont
        save(c, d)
        return d
    }

    // ---------------------------------------------------------------- تاریخچه

    fun history(c: Context): List<QrHistoryItem> {
        val json = sp(c).getString(K_HISTORY, null) ?: return emptyList()
        return try {
            Gson().fromJson(json, Array<QrHistoryItem>::class.java)?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addHistory(c: Context, text: String, kind: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val list = ArrayList(history(c).filterNot { it.text == t && it.kind == kind })
        list.add(0, QrHistoryItem(t.take(4000), System.currentTimeMillis(), kind))
        while (list.size > MAX_HISTORY) list.removeAt(list.size - 1)
        sp(c).edit().putString(K_HISTORY, Gson().toJson(list)).apply()
    }

    fun clearHistory(c: Context) {
        sp(c).edit().remove(K_HISTORY).apply()
    }
}
