package com.example.persianfontkeyboard

/** یک واژهٔ کاربردی برای یک دبیره. */
data class CommonWord(
    val script: AncientScript,
    /** ورودی تبدیل (آوانویسی لاتین یا فارسی) */
    val input: String,
    /** آوانویسی لاتین (transcription) برای نمایش */
    val latin: String,
    /** معنی فارسی */
    val meaning: String,
    /** واج‌نویسی (phonemic) میان دو خط مورب با نمادهای IPA، مثلاً /maːdar/؛ برای دبیره‌هایی که ندارند خالی */
    val phonemic: String = ""
) {
    /** شناسهٔ یکتا برای علاقه‌مندی‌ها و آزمون */
    val key: String get() = "${script.name}:$input"

    /** شکل واژه به خط همان دبیره */
    fun converted(): String = try {
        ScriptConverter.convert(input, script)
    } catch (e: Exception) {
        ""
    }
}

object CommonWords {

    fun forScript(script: AncientScript): List<CommonWord> =
        CommonWordsAncientIran.forScript(script)
}
