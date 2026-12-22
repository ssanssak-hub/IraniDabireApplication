package com.example.persianfontkeyboard.assistant

/** در حالت مداوم فقط جمله‌ای پذیرفته می‌شود که با کلمهٔ بیدارباش شروع شود (بدون اندروید). */
class WakeGate(var word: String = "دستیار") {
    private var openUntil = 0L

    /** null: نادیده بگیر؛ خالی: فقط بیدارباش گفته شد؛ وگرنه متن دستور. */
    fun accept(raw: String, now: Long, inConversation: Boolean): String? {
        val wake = AssistantCore.normalize(word).split(' ')
        val parts = raw.trim().split(Regex("[\\s،,]+")).filter { AssistantCore.normalize(it).isNotEmpty() }
        val woke = parts.size >= wake.size && wake.indices.all { AssistantCore.normalize(parts[it]) == wake[it] }
        if (woke) {
            var rest = raw.trim()
            for (i in wake.indices) rest = rest.substring(rest.indexOf(parts[i]) + parts[i].length)
            rest = rest.trimStart(' ', '،', ',', '.', '!', '؟', ':', '\n')
            openUntil = if (rest.isEmpty()) now + 8_000 else 0
            return rest
        }
        val stop = AssistantCore.normalize(raw) in setOf("دیگه گوش نده", "دیگر گوش نده")
        if (inConversation || stop || now < openUntil) { openUntil = 0; return raw }
        return null
    }
}
