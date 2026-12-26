package com.example.persianfontkeyboard.handwriting

import android.content.Context
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.showStyled

/** دکمه‌های قابل انتخابِ نوار «نوشتن روی صفحه» و راهنمای کوتاه آن. */
object ScreenInkBar {

    const val SPACE = "space"
    const val DELETE = "delete"
    const val MARKS = "marks"
    const val NEWLINE = "newline"
    const val UNDO = "undo"
    const val LANG = "lang"
    const val CONVERT = "convert"
    const val SPEAK = "speak"
    const val PAUSE = "pause"
    const val SETTINGS = "settings"

    private fun titles(): List<Pair<String, String>> = listOf(
        SPACE to AppLang.t("␣ فاصله", "␣ Space"),
        DELETE to AppLang.t("⌫ پاک کردن", "⌫ Delete"),
        MARKS to AppLang.t("نشانه‌ها . ، - ( )", "Punctuation . , - ( )"),
        NEWLINE to AppLang.t("⏎ خط بعد", "⏎ New line"),
        UNDO to AppLang.t("↶ برگرداندن", "↶ Undo"),
        LANG to AppLang.t("🌐 زبان", "🌐 Language"),
        CONVERT to AppLang.t("⇄ تبدیل هنگام نوشتن", "⇄ Convert while writing"),
        SPEAK to AppLang.t("🔊 خواندن واژه", "🔊 Read aloud"),
        PAUSE to AppLang.t("✋ توقف نوشتن", "✋ Pause writing"),
        SETTINGS to AppLang.t("⚙ تنظیمات", "⚙ Settings")
    )

    fun chooseButtons(act: AppCompatActivity) {
        val items = titles()
        val hidden = HandwritingSettings.screenHiddenKeys(act).toMutableSet()
        val checked = BooleanArray(items.size) { items[it].first !in hidden }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("دکمه‌های نوار", "Bar buttons"))
            .setMultiChoiceItems(items.map { it.second }.toTypedArray(), checked) { _, i, on ->
                if (on) hidden.remove(items[i].first) else hidden.add(items[i].first)
            }
            .setPositiveButton(AppLang.t("ثبت", "Save")) { _, _ -> HandwritingSettings.setScreenHiddenKeys(act, hidden) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    fun showGuide(c: Context) {
        AlertDialog.Builder(c)
            .setTitle(AppLang.t("نوشتن روی صفحه", "Writing on the screen"))
            .setMessage(
                AppLang.t(
                    "✍ با انگشت یا قلم روی صفحه بنویسید؛ بعد از مکثی کوتاه درج می‌شود.\n\n" +
                        "👆 لمس کوتاه همان کلیک است.\n\n" +
                        "✌ با دو انگشت صفحه را پیمایش کنید.\n\n" +
                        "〰 خط‌خطی رفت‌وبرگشتی: پاک کردن.\n\n" +
                        "⭕ دایره دور واژهٔ داخل کادر: انتخاب آن. پایین و سپس چپ: خط بعد.\n\n" +
                        "✕ بستن   ▾ کوچک کردن نوار   ⠿ جابه‌جایی نوار",
                    "✍ Write with a finger or stylus; the word is inserted after a short pause.\n\n" +
                        "👆 A short tap still clicks.\n\n" +
                        "✌ Scroll with two fingers.\n\n" +
                        "〰 Scribble back and forth to delete.\n\n" +
                        "⭕ Circle a word in a text box to select it. Down then left: new line.\n\n" +
                        "✕ close   ▾ shrink the bar   ⠿ move the bar"
                )
            )
            .setPositiveButton(AppLang.t("فهمیدم", "Got it"), null)
            .showStyled()
    }
}
