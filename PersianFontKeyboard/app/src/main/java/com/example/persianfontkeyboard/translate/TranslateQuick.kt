package com.example.persianfontkeyboard.translate

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.ThemeManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * آیکون «ترجمه» برای همهٔ جاهای برنامه. با لمس، متن انتخاب‌شدهٔ کادر (وگرنه همهٔ متن) طبق تنظیمات صفحهٔ
 * «موتور ترجمه» ترجمه می‌شود؛ ضربهٔ طولانی همیشه پنجرهٔ کامل مترجم را باز می‌کند.
 */
object TranslateQuick {

    /** آیکون ترجمه برای کنار کادر نوشتن؛ اگر این بخش در تنظیمات خاموش شده باشد پنهان است. */
    fun button(ctx: Context, box: EditText, place: String, sizeDp: Int = 40): ImageView {
        val d = ctx.resources.displayMetrics.density
        return ImageView(ctx).apply {
            setImageResource(R.drawable.ic_btn_translate)
            imageTintList = ColorStateList.valueOf(ThemeManager.themeColor(ctx, R.attr.appAccent))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = (8 * d).toInt()
            setPadding(pad, pad, pad, pad)
            contentDescription = AppLang.t("موتور ترجمه", "Translation engine")
            isClickable = true
            isFocusable = true
            setOnClickListener { run(ctx, box, place) }
            setOnLongClickListener {
                openSheet(ctx, SpeechQuick.textOf(box), place, box)
                true
            }
            layoutParams = LinearLayout.LayoutParams((sizeDp * d).toInt(), (sizeDp * d).toInt())
            visibility = if (TranslateSettings.placeEnabled(ctx, place)) View.VISIBLE else View.GONE
        }
    }

    /** پنجرهٔ مترجم برای متنی که کادر ندارد (مثلاً پیام یا نتیجهٔ AR). */
    fun openSheet(ctx: Context, text: String, place: String, target: EditText? = null) {
        val act = SpeechQuick.activityOf(ctx) ?: return
        TranslateSheet.show(act, text, place, target, autoRun = text.isNotBlank())
    }

    /** ترجمهٔ متنِ ثابت (پیام، نتیجهٔ AR …) با پنجرهٔ سریع؛ اگر آن بخش خاموش شده باشد کاری نمی‌کند. */
    fun translateText(ctx: Context, text: String, place: String) {
        if (!TranslateSettings.placeEnabled(ctx, place)) {
            Toast.makeText(
                ctx.applicationContext,
                AppLang.t("ترجمه برای این بخش در «موتور ترجمه» خاموش است.", "Translation is turned off for this part in “Translation engine”."),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (text.isBlank()) {
            Toast.makeText(ctx.applicationContext, AppLang.t("متنی برای ترجمه نیست.", "There's no text to translate."), Toast.LENGTH_SHORT).show()
            return
        }
        // پنجرهٔ ترجمه خاموش است ← ترجمهٔ مستقیم (کارت شناور کوچک، بدون پنجره)
        val act = SpeechQuick.activityOf(ctx)
        if (act != null && !TranslateSettings.popupFor(act, place)) {
            TranslateDirect.run(act, text, place)
            return
        }
        openSheet(ctx, text, place, null)
    }

    /**
     * آیکون ترجمهٔ «از یک کادر به کادر دیگر» (مثلاً معنی فارسی → انگلیسی در افزودن واژه).
     * لمس: ترجمهٔ فوری و نوشتن در [dest]؛ ضربهٔ طولانی: پنجرهٔ کامل مترجم.
     */
    fun crossButton(ctx: Context, source: EditText, dest: EditText, from: String, to: String, place: String, sizeDp: Int = 40): ImageView {
        val b = button(ctx, source, place, sizeDp)
        b.contentDescription = AppLang.t("ترجمه به ", "Translate to ") + TranslateLangs.nameOf(to)
        b.setOnClickListener {
            val text = SpeechQuick.textOf(source)
            val act = SpeechQuick.activityOf(ctx)
            if (text.isBlank() || act == null) {
                Toast.makeText(ctx.applicationContext, AppLang.t("ابتدا متنی بنویسید.", "Write some text first."), Toast.LENGTH_SHORT).show()
            } else {
                val scope: CoroutineScope =
                    (act as? LifecycleOwner)?.lifecycleScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main)
                Toast.makeText(act, AppLang.t("در حال ترجمه…", "Translating…"), Toast.LENGTH_SHORT).show()
                scope.launch {
                    try {
                        val r = TranslateEngine.translate(act, text, from, to)
                        val cur = dest.text.toString().trim()
                        if (cur.isEmpty()) dest.setText(r.text)
                        else if (!cur.contains(r.text)) dest.setText(cur + AppLang.t("، ", ", ") + r.text)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (f: TranslateEngine.Failure) {
                        Toast.makeText(act, (f.message ?: "") + (f.details.firstOrNull()?.let { "\n$it" } ?: ""), Toast.LENGTH_LONG).show()
                    } catch (e: Throwable) {
                        Toast.makeText(act, e.message ?: e.javaClass.simpleName, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        b.setOnLongClickListener {
            openSheet(ctx, SpeechQuick.textOf(source), place, dest)
            true
        }
        return b
    }

    /** کادر + آیکون ترجمه کنار هم در یک ردیف. */
    fun withIcon(ctx: Context, box: View, icon: ImageView): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(icon)
    }

    /** کار آیکون هنگام لمس، طبق «کار آیکون ترجمه» در تنظیمات. */
    fun run(ctx: Context, box: EditText, place: String) {
        val text = SpeechQuick.textOf(box)
        if (text.isBlank()) {
            Toast.makeText(ctx.applicationContext, AppLang.t("ابتدا متنی بنویسید.", "Write some text first."), Toast.LENGTH_SHORT).show()
            return
        }
        val act = SpeechQuick.activityOf(ctx) ?: return
        if (TranslateSettings.popupFor(act, place)) {
            TranslateSheet.show(act, text, place, box, autoRun = true)
        } else {
            // بدون پنجره: ترجمه مستقیم در همان کادر؛ «حفظ متن اصلی» = زیر متن، وگرنه جای متن
            instant(act, box, text, place, TranslateSettings.keepOriginal(act))
        }
    }

    private fun instant(act: Activity, box: EditText, text: String, place: String, append: Boolean) {
        val scope: CoroutineScope =
            (act as? LifecycleOwner)?.lifecycleScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main)
        Toast.makeText(act, AppLang.t("در حال ترجمه…", "Translating…"), Toast.LENGTH_SHORT).show()
        scope.launch {
            try {
                val r = TranslateEngine.translate(act, text, TranslateSettings.from(act), TranslateSettings.toFor(act, place))
                TranslatePad.applyText(box, r.text, append)
            } catch (ce: CancellationException) {
                throw ce
            } catch (f: TranslateEngine.Failure) {
                Toast.makeText(act, (f.message ?: "") + (f.details.firstOrNull()?.let { "\n$it" } ?: ""), Toast.LENGTH_LONG).show()
            } catch (e: Throwable) {
                Toast.makeText(act, e.message ?: e.javaClass.simpleName, Toast.LENGTH_LONG).show()
            }
        }
    }
}
