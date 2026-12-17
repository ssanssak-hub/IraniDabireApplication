package com.example.persianfontkeyboard.glyphrender

import com.example.persianfontkeyboard.AncientScript

/**
 * آیا حرف‌های این دبیره در نوشتار به هم می‌چسبند؟
 * برای دبیره‌های متصل (پهلوی کتابی، پهلوی زبوری، مانوی، سغدی و …) هرگز نشانه را «برش نمی‌زنیم»؛ چون برش وسط
 * اتصال شکل حرف را خراب می‌کند. فقط دبیره‌هایی که حتماً منفصل‌اند در فهرست زیر آمده‌اند؛ هر دبیرهٔ ناشناخته
 * (و هر دبیرهٔ تازه) به‌طور پیش‌فرض «متصل» حساب می‌شود تا آسیبی نبیند.
 */
object ScriptJoining {
    private val SEPARATE = setOf(
        "OLD_PERSIAN", "AVESTAN", "INSCR_PARTHIAN", "INSCR_PAHLAVI", "IMPERIAL_ARAMAIC", "OLD_SOGDIAN", "ELYMAIC"
    )

    fun isJoined(a: AncientScript): Boolean = a.name !in SEPARATE
}
