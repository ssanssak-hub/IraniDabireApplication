package com.example.persianfontkeyboard.translate

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** ترجمهٔ خودکار پیام‌های غیرهمزبان زیر خود پیام (تالار، تالار آفلاین، پیام‌های ذخیره‌شده). */
object TranslateInline {

    private val gate = Semaphore(2)
    private val URL_ONLY = Regex("^\\s*(https?://\\S+|@\\w+|[\\p{So}\\p{Sk}\\s\\d]+)\\s*$")

    /** اگر «ترجمهٔ خودکار پیام‌ها» روشن باشد، زیر [bubble] ترجمهٔ [text] را (در صورت لزوم) اضافه می‌کند. */
    fun attach(act: Activity, bubble: LinearLayout, text: String, color: Int, place: String) {
        if (!TranslateSettings.autoMessages(act) || !TranslateSettings.placeEnabled(act, place)) return
        val t = text.trim()
        if (t.length < 2 || t.length > 500 || URL_ONLY.matches(t)) return
        val owner = act as? LifecycleOwner ?: return
        val to = TranslateSettings.toFor(act, place)
        val tv = TextView(act).apply {
            textSize = 12.5f
            setTextColor(color)
            alpha = 0.85f
            setTextIsSelectable(false)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            visibility = View.GONE
        }
        bubble.addView(tv, LinearLayout.LayoutParams(-2, -2).apply { topMargin = (3 * act.resources.displayMetrics.density).toInt() })
        owner.lifecycleScope.launch {
            try {
                gate.withPermit {
                    val from = TranslateDetect.detect(act, t)
                    if (from == to || from == TranslateLangs.ANCIENT) return@withPermit
                    val r = TranslateEngine.translate(act, t, from, to)
                    if (r.engineId != "same" && r.text.isNotBlank() && !r.text.equals(t, true)) {
                        tv.text = "🌐 " + r.text
                        tv.visibility = View.VISIBLE
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // ترجمهٔ خودکار هرگز نباید مزاحم نمایش پیام شود
            }
        }
    }
}
