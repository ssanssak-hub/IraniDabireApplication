package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.assistant.AiRuntime
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.AdapterView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * مترجم مکالمهٔ صوتی دوطرفه: دو نفر روبه‌روی هم؛ هر طرف دکمهٔ میکروفون خودش را می‌زند، گفته‌اش تشخیص داده،
 * ترجمه و با صدا برای طرف دیگر خوانده می‌شود. (گفتار → موتور ترجمه → موتور گفتار)
 */
class TranslateConversationActivity : BaseDictActivity() {

    private val codes = TranslateLangs.targetCodes()
    private lateinit var spA: Spinner
    private lateinit var spB: Spinner
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var autoSpeak: SwitchCompat
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var listenSide = 0
    private val log = ArrayList<String>()

    private val recog = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) {
            val t = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!t.isNullOrBlank()) handle(listenSide, t.trim())
        }
    }

    override fun screenTitle(): String = AppLang.t("مترجم مکالمهٔ صوتی", "Voice conversation translator")

    private fun prefs() = getSharedPreferences("translate_conversation", Context.MODE_PRIVATE)
    private fun code(side: Int): String = codes[(if (side == 0) spA else spB).selectedItemPosition.coerceIn(0, codes.size - 1)]

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // چرخش صفحه هنگام گوش‌دادن نباید طرفِ گوینده را عوض کند
        listenSide = savedInstanceState?.getInt("side", 0) ?: 0
        tts = TextToSpeech(this) { ttsReady = it == TextToSpeech.SUCCESS }
        addBarAction(AppLang.t("کپی گفتگو", "Copy chat")) {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("conversation", log.joinToString("\n\n")))
            toast(AppLang.t("گفتگو کپی شد.", "Conversation copied."))
        }
        addBarAction(AppLang.t("پاک کردن", "Clear")) {
            list.removeAllViews()
            log.clear()
        }

        val names = codes.map { TranslateLangs.nameOf(it) }
        spA = spinner(names)
        spB = spinner(names)
        spA.setSelection(codes.indexOf(prefs().getString("a", TranslateSettings.defaultTarget())).coerceAtLeast(0))
        spB.setSelection(codes.indexOf(prefs().getString("b", if (TranslateSettings.defaultTarget() == "fa") "en" else "fa")).coerceAtLeast(0))
        val save = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                prefs().edit().putString("a", code(0)).putString("b", code(1)).apply()
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spA.onItemSelectedListener = save
        spB.onItemSelectedListener = save

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), 0)
        }
        top.addView(spA, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(button("⇄", filled = false) {
            val a = spA.selectedItemPosition
            spA.setSelection(spB.selectedItemPosition)
            spB.setSelection(a)
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(4); marginEnd = dp(4) })
        top.addView(spB, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(top, LinearLayout.LayoutParams(-1, -2))
        root.addView(localAi)

        autoSpeak = SwitchCompat(this).apply {
            text = AppLang.t("ترجمه را با صدا بخوان", "Read the translation aloud")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = true
            setPadding(dp(14), dp(4), dp(14), dp(4))
        }
        root.addView(autoSpeak, LinearLayout.LayoutParams(-1, -2))

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        scroll = ScrollView(this)
        scroll.addView(list, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), dp(6), dp(10), dp(10))
        }
        fun side(s: Int): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(button("🎤", filled = true) { listen(s) }.apply { textSize = 26f }, LinearLayout.LayoutParams(-1, dp(72)))
            addView(button("⌨ " + AppLang.t("تایپ", "Type"), filled = false) { typeFor(s) }, LinearLayout.LayoutParams(-1, -2))
        }
        bottom.addView(side(0), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        bottom.addView(side(1), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        root.addView(bottom, LinearLayout.LayoutParams(-1, -2))

        list.addView(label(
            AppLang.t(
                "هر طرف دکمهٔ میکروفون زبان خودش را بزند و صحبت کند. ترجمه برای طرف دیگر خوانده می‌شود.\nتشخیص گفتار از سرویس گفتار خود گوشی استفاده می‌کند (برای کار آفلاین، بستهٔ زبان را در تنظیمات گوشی دانلود کنید).",
                "Each person taps the microphone of their own language and speaks. The translation is read to the other person.\nSpeech recognition uses the phone's own speech service (download the language pack in the phone settings to use it offline)."
            ), 12f, secondary = true
        ))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("side", listenSide)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        try { tts?.shutdown() } catch (_: Throwable) { }
        SpeechQuick.stop()
        super.onDestroy()
    }

    private fun listen(side: Int) {
        listenSide = side
        val c = code(side)
        val tag = when (c) { "fa" -> "fa-IR"; "en" -> "en-US"; else -> c }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !TranslateHttp.isOnline(this))
            .putExtra(RecognizerIntent.EXTRA_PROMPT, TranslateLangs.nameOf(c))
        try {
            recog.launch(i)
        } catch (_: ActivityNotFoundException) {
            toast(AppLang.t("سرویس تشخیص گفتار روی این گوشی نیست؛ از دکمهٔ «تایپ» استفاده کنید.", "No speech recognition service on this phone; use the “Type” button."))
        }
    }

    private fun typeFor(side: Int) {
        val box = EditText(this).apply {
            setTextColor(textColor())
            minLines = 2
            hint = AppLang.t("متن را بنویسید…", "Type the text…")
        }
        AlertDialog.Builder(this)
            .setTitle(TranslateLangs.nameOf(code(side)))
            .setView(LinearLayout(this).apply { setPadding(dp(18), dp(8), dp(18), 0); addView(box, LinearLayout.LayoutParams(-1, -2)) })
            .setPositiveButton(AppLang.t("ترجمه", "Translate")) { _, _ ->
                val t = box.text.toString().trim()
                if (t.isNotEmpty()) handle(side, t)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private val localAi by lazy {
        android.widget.CheckBox(this).apply { this.text = AppLang.t("🤖 ترجمه با مدل هوش مصنوعی روی گوشی", "🤖 Translate with the on-device AI model")
            setOnCheckedChangeListener { _, on -> if (on) AiRuntime.warm(context) } }
    }

    private fun handle(side: Int, text: String) {
        val from = code(side)
        val to = code(1 - side)
        val pending = label("⏳ " + text, 13f, secondary = true)
        list.addView(pending, lp(6))
        scroll.post { scroll.fullScroll(android.view.View.FOCUS_DOWN) }
        lifecycleScope.launch {
            try {
                val r = TranslateEngine.translate(this@TranslateConversationActivity, text, from, to, if (localAi.isChecked) TEngineIds.AI_LOCAL else null)
                list.removeView(pending)
                addBubble(side, text, r.text, to)
                log.add(TranslateLangs.nameOf(from) + ": " + text + "\n" + TranslateLangs.nameOf(to) + ": " + r.text)
                if (autoSpeak.isChecked) speak(r.text, to)
            } catch (ce: CancellationException) {
                throw ce
            } catch (f: TranslateEngine.Failure) {
                list.removeView(pending)
                toast((f.message ?: "") + (f.details.firstOrNull()?.let { "\n$it" } ?: ""))
            } catch (e: Throwable) {
                list.removeView(pending)
                toast(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun addBubble(side: Int, original: String, translated: String, toLang: String) {
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = if (side == 0) roundBg(color(R.attr.appAccent), 0, 14) else roundBg(color(R.attr.appSurface), 0, 14)
            setOnClickListener { speak(translated, toLang) }
        }
        val fg = if (side == 0) color(R.attr.appOnAccent) else textColor()
        b.addView(label(original, 12f).apply { setTextColor(fg); alpha = 0.75f })
        b.addView(label(translated, 17f, bold = true).apply {
            setTextColor(fg)
            setTextIsSelectable(false)
        }, lp(3))
        list.addView(b, LinearLayout.LayoutParams(-2, -2).apply {
            topMargin = dp(6)
            gravity = if (side == 0) Gravity.START else Gravity.END
        })
        scroll.post { scroll.fullScroll(android.view.View.FOCUS_DOWN) }
    }

    private fun speak(text: String, lang: String) {
        if (lang == "fa") {
            SpeechQuick.speak(this, text)
            return
        }
        val t = tts
        if (t != null && ttsReady) {
            val r = t.setLanguage(Locale.forLanguageTag(lang))
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                SpeechQuick.speak(this, text)
            } else {
                t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "conv")
            }
        } else {
            SpeechQuick.speak(this, text)
        }
    }
}
