package com.example.persianfontkeyboard.assistant

/** در حالت مداوم فقط جمله‌ای پذیرفته می‌شود که با کلمهٔ بیدارباش شروع شود (بدون اندروید). */
class WakeGate(var word: String = "دستیار") {
    private var openUntil = 0L

    /** null: نادیده بگیر؛ خالی: فقط بیدارباش گفته شد؛ وگرنه متن دستور. */
    fun accept(raw: String, now: Long, inConversation: Boolean): String? {
        val wake = AssistantCore.normalize(word).split(' ')
        var parts = raw.trim().split(Regex("[\\s،,]+")).filter { AssistantCore.normalize(it).isNotEmpty() }
        var source = raw.trim()
        if (wake.size == 1 && parts.size > 1 && AssistantCore.normalize(parts[0] + parts[1]) == wake[0]) {
            source = source.replaceFirst(Regex(Regex.escape(parts[0]) + "[\\s،,]+"), parts[0])
            parts = listOf(parts[0] + parts[1]) + parts.drop(2)
        }
        val woke = parts.size >= wake.size && wake.indices.all { AssistantCore.normalize(parts[it]) == wake[it] }
        if (woke) {
            var rest = source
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
