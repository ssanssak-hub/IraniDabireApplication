package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.SpeechQuick
import android.app.Activity
import android.widget.Toast

/** گفت‌وگوی صوتی: گوش می‌دهد، پاسخ را می‌خواند و دوباره گوش می‌دهد. مدل‌های دانلودشده اولویت دارند. */
class VoiceChat(private val act: Activity, private val heard: (String) -> Unit) {
    var on = false
        private set
    var lang = "fa-IR"
    private val ear = VoiceAssistant(act, {}, AssistantCore(object : DictationTarget {
        override fun insert(text: String, glue: Boolean) {}
        override fun undo() = false
    })) {}
    private val speaker = AssistantSpeaker(act)

    private var last = ""
    private var silent = 0

    fun toggle() {
        if (on) { stop(); toast("گفت‌وگوی صوتی خاموش شد"); return }
        on = true
        silent = 0
        listen()
    }

    private fun listen() {
        if (!on) return
        toast("بفرمایید…")
        ear.listenOnce(lang) { said ->
            if (!on) return@listenOnce
            if (said == null) {
                // یک مکث کوتاه گفت‌وگو را قطع نکند
                if (++silent < 2) listen() else { stop(); toast("چیزی نشنیدم؛ گفت‌وگوی صوتی خاموش شد") }
                return@listenOnce
            }
            silent = 0
            val word = said.trim().trimEnd('.', '!', '؟', '?')
            when {
                word in STOP -> { stop(); toast("گفت‌وگوی صوتی خاموش شد") }
                word in REPEAT && last.isNotEmpty() -> answered(last)
                else -> heard(said)
            }
        }
    }

    /** [force] برای پاسخِ پیام صوتی است. */
    fun answered(text: String, force: Boolean = false) {
        if (!on && !force) return
        last = text
        // علامت‌های قالب‌بندی، منابع و مراحل خوانده نشوند
        val body = Markdown.parse(ChatCards.parse(text).body).text.trim().take(3500)
        val plan = SpeechQuick.planFor(act, body)
        // فارسی با صدای دانلودشده؛ زبان‌های دیگر مثل قبل با «موتور گفتار»
        if (plan?.farsi == true) speaker.speak(plan.text) { listen() }
        else SpeechQuick.speakHighlighted(act, body, {}) { act.runOnUiThread { listen() } }
    }

    fun stop() { on = false; ear.cancel(); speaker.stop(); SpeechQuick.stop() }
    fun release() { on = false; ear.release(); speaker.release() }
    private fun toast(t: String) = Toast.makeText(act, t, Toast.LENGTH_SHORT).show()

    private companion object {
        val STOP = setOf("خداحافظ", "تمام", "تموم", "بس کن", "کافیه", "پایان گفتگو", "پایان گفت‌وگو")
        val REPEAT = setOf("دوباره بگو", "تکرار کن", "یک بار دیگه بگو", "یه بار دیگه بگو")
    }
}
