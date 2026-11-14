package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.ScriptConverter

/**
 * اتصال «تبدیل متن به دبیره‌های باستانی» به فرهنگ واژگان.
 * هر واژه با واژه‌های دیکشنری (آوانگاری، فارسی، انگلیسی یا خود term) تطبیق داده می‌شود.
 */
object DictionaryConnector {

    const val MODE_RULES = 0       // فقط قواعد تبدیل خط (رفتار قبلی)
    const val MODE_SCRIPT = 1      // یافته‌ها → خط باستانی، نایافته‌ها → تبدیل با قواعد
    const val MODE_PHONETIC = 2    // یافته‌ها → آوانگاری دیکشنری، نایافته‌ها → همان متن ورودی
    const val MODE_MIXED = 3       // یافته‌ها → خط باستانی، نایافته‌ها → همان متن ورودی (فونتیک)

    /** عنوان حالت‌ها به زبان برنامه (هم‌ترتیب با MODE_*). */
    val MODE_TITLES: List<String>
        get() = listOf(
            com.example.persianfontkeyboard.AppLang.t("فقط قواعد تبدیل (پیش‌فرض)", "Conversion rules only (default)"),
            com.example.persianfontkeyboard.AppLang.t("واژه‌نامه: خط باستانی", "Dictionary: ancient script"),
            com.example.persianfontkeyboard.AppLang.t("واژه‌نامه: فونتیک", "Dictionary: phonetic"),
            com.example.persianfontkeyboard.AppLang.t("واژه‌نامه: ترکیبی (یافته‌ها خط، بقیه فونتیک)", "Dictionary: mixed (found words as script, the rest phonetic)")
        )

    private val PIECES = Regex("\\S+|\\s+")
    private val TRAIL = Regex("^(.*?)([.,;:!?،؛؟»)\\]]*)$")

    suspend fun convert(
        ctx: Context,
        text: String,
        script: AncientScript,
        mode: Int,
        simplifyDiphthongs: Boolean = false,
        bookBuiltLetters: Boolean = false
    ): String {
        if (mode == MODE_RULES || text.isBlank()) return ScriptConverter.convert(text, script, simplifyDiphthongs, bookBuiltLetters)
        val repo = DictionaryRepository.get(ctx)
        repo.ensureSeeded()
        val sb = StringBuilder()
        for (m in PIECES.findAll(text)) {
            val piece = m.value
            if (piece[0].isWhitespace()) {
                sb.append(piece)
                continue
            }
            val match = TRAIL.matchEntire(piece)
            val core = match?.groupValues?.get(1)?.ifEmpty { piece } ?: piece
            val tail = if (match != null && match.groupValues[1].isNotEmpty()) match.groupValues[2] else ""
            val hit = repo.lookupToken(core, script)
            val out = when (mode) {
                MODE_SCRIPT -> hit?.term ?: ScriptConverter.convert(core, script, simplifyDiphthongs, bookBuiltLetters)
                MODE_PHONETIC -> hit?.phonetic?.ifBlank { null } ?: core
                else -> hit?.term ?: core
            }
            sb.append(out).append(tail)
        }
        return sb.toString()
    }
}
