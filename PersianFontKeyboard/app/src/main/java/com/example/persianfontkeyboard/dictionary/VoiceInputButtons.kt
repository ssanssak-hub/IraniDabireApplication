package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.ThemeManager

/**
 * دو آیکون «موتور تبدیل صدا به متن» (میکروفون) و «موتور گفتار» (خواندن متن) برای کادرهای نوشتنِ فرهنگ واژگان
 * (تالار عمومی، تالار عمومی آفلاین، ارسال نظر برای واژگان، پیام‌های ذخیره‌شدهٔ من).
 * همان آیکون‌ها و همان موتورهای دکمه‌های بالای ویرایشگر صفحهٔ اصلی‌اند.
 *
 * [stt] باید هنگام ساخت صفحه ساخته شده باشد: `private val speechInput = SttDialog(this)`.
 */
object VoiceInputButtons {

    private fun icon(ctx: Context, res: Int, desc: String, sizeDp: Int, onClick: () -> Unit): ImageView {
        val d = ctx.resources.displayMetrics.density
        return ImageView(ctx).apply {
            setImageResource(res)
            imageTintList = ColorStateList.valueOf(ThemeManager.themeColor(ctx, R.attr.appAccent))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = (8 * d).toInt()
            setPadding(pad, pad, pad, pad)
            contentDescription = desc
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams((sizeDp * d).toInt(), (sizeDp * d).toInt())
        }
    }

    /** نتیجهٔ گفتار را در جای مکان‌نما (یا جایگزین بخش انتخاب‌شده) می‌نویسد. */
    fun insertAtCursor(box: EditText, text: String) {
        val e = box.text ?: return
        val a = box.selectionStart.coerceIn(0, e.length)
        val b = box.selectionEnd.coerceIn(0, e.length)
        val lo = minOf(a, b)
        val hi = maxOf(a, b)
        e.replace(lo, hi, text)
        box.setSelection((lo + text.length).coerceAtMost(e.length))
        box.requestFocus()
    }

    /** آیکون موتور تبدیل صدا به متن؛ نتیجه در [box] نوشته می‌شود. */
    fun micButton(ctx: Context, stt: SttDialog, box: EditText, sizeDp: Int = 40): ImageView =
        icon(ctx, R.drawable.ic_btn_mic, AppLang.t("موتور تبدیل صدا به متن", "Speech to text"), sizeDp) {
            SpeechQuick.listen(ctx, stt) { insertAtCursor(box, it) }
        }

    /** آیکون میکروفون با کارِ دلخواه (مثلاً پنل ضبط وویس تالار آفلاین). */
    fun micButton(ctx: Context, sizeDp: Int = 40, onClick: () -> Unit): ImageView =
        icon(ctx, R.drawable.ic_btn_mic, AppLang.t("ضبط صدا (متن، وویس یا هر دو)", "Record voice (text, voice or both)"), sizeDp, onClick)

    /** آیکون موتور گفتار؛ متن انتخاب‌شدهٔ [box] (وگرنه همهٔ متن) خوانده می‌شود. */
    fun speakButton(ctx: Context, box: EditText, sizeDp: Int = 40): ImageView =
        icon(ctx, R.drawable.ic_btn_speak, AppLang.t("موتور گفتار (خواندن متن)", "Speech engine (read the text)"), sizeDp) {
            SpeechQuick.speak(ctx, SpeechQuick.textOf(box))
        }

    /** هر دو آیکون را کنار هم در یک ردیف می‌گذارد (برای جاهایی که یک جای واحد لازم است). */
    fun pair(ctx: Context, stt: SttDialog, box: EditText, sizeDp: Int = 40): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(micButton(ctx, stt, box, sizeDp))
            addView(speakButton(ctx, box, sizeDp))
            visibility = View.VISIBLE
        }
}
