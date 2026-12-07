package com.example.persianfontkeyboard.translate

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * نمایش مستقیم ترجمه «بدون پنجرهٔ ترجمه» برای متن‌های ثابت (پیام، صفحهٔ کتاب، نتیجهٔ AR …) که کادر نوشتنی ندارند.
 * وقتی کاربر در «موتور ترجمه ← پنجرهٔ ترجمه» را خاموش کرده باشد، به‌جای دیالوگ، یک کارت کوچک پایین صفحه می‌آید:
 *  • «حفظ متن اصلی» روشن: متن اصلی (کم‌رنگ) + ترجمه؛ خاموش: فقط ترجمه.
 *  • لمس = بستن، لمس طولانی = کپی ترجمه؛ پس از مدتی متناسب با طول متن خودش بسته می‌شود.
 */
object TranslateDirect {

    private const val TAG = "translate_direct_card"

    /** مدت نمایش (میلی‌ثانیه) بر پایهٔ طول متن؛ بین ۴ تا ۲۵ ثانیه. */
    fun showMillis(len: Int): Long = (4_000L + len * 45L).coerceIn(4_000L, 25_000L)

    /** [text] را ترجمه می‌کند و نتیجه را مستقیم نشان می‌دهد. */
    fun run(act: Activity, text: String, place: String) {
        val scope: CoroutineScope =
            (act as? LifecycleOwner)?.lifecycleScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main)
        Toast.makeText(act, AppLang.t("در حال ترجمه…", "Translating…"), Toast.LENGTH_SHORT).show()
        scope.launch {
            try {
                val r = TranslateEngine.translate(act, text, TranslateSettings.from(act), TranslateSettings.toFor(act, place))
                if (!act.isFinishing) show(act, text, r, TranslateSettings.keepOriginal(act))
            } catch (ce: CancellationException) {
                throw ce
            } catch (f: TranslateEngine.Failure) {
                Toast.makeText(act, (f.message ?: "") + (f.details.firstOrNull()?.let { "\n$it" } ?: ""), Toast.LENGTH_LONG).show()
            } catch (e: Throwable) {
                Toast.makeText(act, e.message ?: e.javaClass.simpleName, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun show(act: Activity, original: String, r: TranslateEngine.Result, keepOriginal: Boolean) {
        val host = act.findViewById<ViewGroup>(android.R.id.content) ?: return
        host.findViewWithTag<View>(TAG)?.let { host.removeView(it) }

        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val txt = TextColorManager.getColor(act)
        val sec = ThemeManager.themeColor(act, R.attr.appSecondaryText)
        val bg = ThemeManager.themeColor(act, R.attr.appSurface)

        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = AppLang.layoutDirection
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val info = StringBuilder(TranslateLangs.nameOf(r.from) + " → " + TranslateLangs.nameOf(r.to))
        if (TranslateSettings.showEngineInfo(act) && r.engineId != "same") info.append("  ·  ").append(r.engineTitle)
        col.addView(TextView(act).apply {
            text = info.toString()
            textSize = 10.5f
            setTextColor(sec)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        })
        if (keepOriginal) {
            col.addView(TextView(act).apply {
                text = original.trim()
                textSize = 12.5f
                setTextColor(sec)
                maxLines = 4
                ellipsize = android.text.TextUtils.TruncateAt.END
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                gravity = Gravity.START
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        col.addView(TextView(act).apply {
            text = r.text
            textSize = 15f
            setTextColor(txt)
            setLineSpacing(0f, 1.2f)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            gravity = Gravity.START
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

        val scroll = ScrollView(act).apply { addView(col, -1, -2) }
        val card = FrameLayout(act).apply {
            tag = TAG
            elevation = dp(8).toFloat()
            background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), sec)
            }
            addView(scroll, FrameLayout.LayoutParams(-1, -2))
            isClickable = true
            setOnClickListener { host.removeView(this) }
            setOnLongClickListener {
                (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("translation", r.text))
                Toast.makeText(act, AppLang.t("ترجمه کپی شد.", "Translation copied."), Toast.LENGTH_SHORT).show()
                true
            }
        }
        val maxH = (act.resources.displayMetrics.heightPixels * 0.42f).toInt()
        host.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(dp(10), dp(10), dp(10), dp(24))
        })
        card.post {
            if (card.height > maxH) card.layoutParams = card.layoutParams.apply { height = maxH }
        }
        card.postDelayed({ if (card.parent != null) host.removeView(card) }, showMillis(r.text.length + original.length / 2))
    }
}
