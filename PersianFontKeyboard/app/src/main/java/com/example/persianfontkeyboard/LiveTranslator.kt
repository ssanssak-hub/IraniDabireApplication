package com.example.persianfontkeyboard

import android.content.Context
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.WordEntity
import kotlinx.coroutines.CancellationException

/**
 * «ترجمهٔ زنده» در صفحهٔ تبدیل متن به دبیره‌های باستانی.
 *
 * ۱) تشخیص خودکار خط: از روی بلوک Unicode نشانه‌ها (پارسی باستان، اوستایی، پارتی، پهلوی سنگ‌نبشته‌ای،
 *    پهلوی زبوری، مانوی، آرامی امپراتوری). پهلوی کتابی و دبیره ایرانی یونی‌کد اختصاصی ندارند (روی عبری/PUA
 *    و حروف لاتین ساخته شده‌اند)، پس برای آن‌ها تشخیص خودکار انجام نمی‌شود و همان دبیرهٔ مقصدِ انتخاب‌شده
 *    به‌کار می‌رود.
 * ۲) زبان از روی خط (و جدول زبان‌های برنامه) تعیین می‌شود.
 * ۳) ترجمه واژه‌به‌واژه و از روی دیکشنری‌های داخل اپلیکیشن (فرهنگ واژگان) انجام می‌شود؛ برای این زبان‌های
 *    باستانی هیچ مترجم ماشینی‌ای وجود ندارد. واژه‌ای که در دیکشنری نباشد به‌صورت آوانویسی داخل ‹ › می‌آید.
 */
object LiveTranslator {

    /** نتیجهٔ تشخیص خط و زبان. [auto] = true یعنی از روی کدپوینت‌های Unicode تشخیص داده شده است. */
    data class Detection(
        val script: AncientScript,
        val auto: Boolean,
        val languageName: String
    )

    data class Result(
        val detection: Detection,
        val persian: String,
        val english: String,
        /** تعداد واژه‌های متن */
        val total: Int,
        /** تعداد واژه‌هایی که در دیکشنری پیدا شدند */
        val found: Int,
        /** اگر خطایی رخ داده باشد، پیام آن */
        val error: String? = null
    )

    // جداکنندهٔ واژه در پارسی باستان (U+103D0) هم مثل فاصله است
    private fun isSeparator(cp: Int): Boolean = Character.isWhitespace(cp) || cp == 0x103D0

    private val TRAIL = Regex("^(.*?)([.,;:!?،؛؟»)\\]]*)$")
    private val MEANING_SEP = Regex("[،,؛;/|\\n]+")

    /** دبیره‌ای که فقط از روی Unicode قابل تشخیص است؛ پهلوی کتابی و ایرانی عمداً نیستند. */
    private fun unicodeScriptOf(cp: Int): AncientScript? = when (cp) {
        in 0x103A0..0x103DF -> AncientScript.OLD_PERSIAN
        in 0x10B00..0x10B3F, 0xFBCE -> AncientScript.AVESTAN
        in 0x10B40..0x10B5F -> AncientScript.INSCR_PARTHIAN
        in 0x10B60..0x10B7F -> AncientScript.INSCR_PAHLAVI
        in 0x10B80..0x10BAF -> AncientScript.PSALTER_PAHLAVI
        in 0x10AC0..0x10AFF -> AncientScript.MANICHAEAN
        in 0x10840..0x1085F -> AncientScript.IMPERIAL_ARAMAIC
        in 0x10F00..0x10F2F -> AncientScript.OLD_SOGDIAN
        in 0x10F30..0x10F6F -> AncientScript.SOGDIAN
        in 0x10FB0..0x10FDF -> AncientScript.CHORASMIAN
        in 0x10FE0..0x10FFF -> AncientScript.ELYMAIC
        else -> null
    }

    fun languageNameOf(script: AncientScript): String = when (script) {
        AncientScript.OLD_PERSIAN -> AppLang.t("پارسی باستان", "Old Persian")
        AncientScript.AVESTAN -> AppLang.t("اوستایی", "Avestan")
        AncientScript.INSCR_PARTHIAN -> AppLang.t("پارتی (اشکانی)", "Parthian (Arsacid)")
        AncientScript.INSCR_PAHLAVI,
        AncientScript.PSALTER_PAHLAVI,
        AncientScript.BOOK_PAHLAVI -> AppLang.t("پارسی میانه (پهلوی)", "Middle Persian (Pahlavi)")
        AncientScript.MANICHAEAN -> AppLang.t(
            "ایرانی میانهٔ مانوی (پارسی میانه، پارتی یا سغدی)",
            "Manichaean Middle Iranian (Middle Persian, Parthian or Sogdian)"
        )
        AncientScript.IMPERIAL_ARAMAIC -> AppLang.t("آرامی", "Aramaic")
        AncientScript.OLD_SOGDIAN -> AppLang.t("سغدی باستان", "Old Sogdian")
        AncientScript.SOGDIAN -> AppLang.t("سغدی", "Sogdian")
        AncientScript.CHORASMIAN -> AppLang.t("خوارزمی", "Khwarezmian")
        AncientScript.ELYMAIC -> AppLang.t("الیمایی", "Elymaic")
        AncientScript.IRANI -> AppLang.t("فارسی و زبان‌های ایرانی (با دبیره ایرانی)", "Persian and Iranian languages (in Iranian script)")
    }

    /**
     * خط را از روی نشانه‌های متن تشخیص می‌دهد؛ دبیره‌ای که بیشترین نشانه را دارد برنده است.
     * اگر هیچ نشانهٔ قابل‌تشخیصی نبود (مثلاً پهلوی کتابی یا دبیره ایرانی)، [fallback] برمی‌گردد.
     */
    fun detect(text: String, fallback: AncientScript): Detection {
        val counts = HashMap<AncientScript, Int>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            unicodeScriptOf(cp)?.let { counts[it] = (counts[it] ?: 0) + 1 }
            i += Character.charCount(cp)
        }
        val best = counts.maxByOrNull { it.value }?.key
        return if (best != null) Detection(best, true, languageNameOf(best))
        else Detection(fallback, false, languageNameOf(fallback))
    }

    private class Piece(val text: String, val separator: Boolean)

    private fun pieces(text: String): List<Piece> {
        val out = ArrayList<Piece>()
        val sb = StringBuilder()
        var sepMode: Boolean? = null
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val n = Character.charCount(cp)
            val sep = isSeparator(cp)
            if (sepMode != null && sep != sepMode) {
                out.add(Piece(sb.toString(), sepMode))
                sb.setLength(0)
            }
            sepMode = sep
            sb.append(text, i, i + n)
            i += n
        }
        if (sepMode != null && sb.isNotEmpty()) out.add(Piece(sb.toString(), sepMode))
        return out
    }

    private fun firstMeaning(s: String): String =
        s.split(MEANING_SEP).map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()

    private fun translit(token: String, script: AncientScript, persian: Boolean): String = try {
        val r = ScriptReverse.reverse(token, script)
        if (persian) r.persian
        else if (script == AncientScript.IRANI) IraniDabireh.toPlainLatin(r.latin)
        else r.latin
    } catch (_: Exception) {
        token
    }

    /**
     * متن دبیره را واژه‌به‌واژه با دیکشنری‌های برنامه ترجمه می‌کند.
     * @param text متن دبیرهٔ تبدیل‌شده (همان که در «نمایش متن به دبیره» دیده می‌شود)
     * @param source متن اولیه‌ای که کاربر نوشته (برای تطبیق با آوانگاری دیکشنری)؛ اگر متن مستقیم از
     *               ویرایشگر درج شده باشد null است.
     * @param fallbackScript دبیرهٔ مقصدِ انتخاب‌شده
     */
    suspend fun translate(
        ctx: Context,
        text: String,
        source: String?,
        fallbackScript: AncientScript
    ): Result {
        val detection = detect(text, fallbackScript)
        if (text.isBlank()) return Result(detection, "", "", 0, 0)
        val script = detection.script
        return try {
            val repo = DictionaryRepository.get(ctx)
            repo.ensureSeeded()

            val parts = pieces(text)
            // اگر شمار واژه‌های متن اولیه و دبیره برابر باشد، هر واژه با واژهٔ اولیهٔ خودش هم جستجو می‌شود
            val srcTokens = source?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }.orEmpty()
            val wordCount = parts.count { !it.separator }
            val useSource = srcTokens.size == wordCount

            val fa = StringBuilder()
            val en = StringBuilder()
            var found = 0
            var index = 0
            for (p in parts) {
                if (p.separator) {
                    // جداکنندهٔ پارسی باستان در فونت گوشی دیده نمی‌شود؛ فاصلهٔ معمولی می‌گذاریم
                    val sepText = if (p.text.contains("\uD800\uDFD0")) " " else p.text
                    fa.append(sepText)
                    en.append(sepText)
                    continue
                }
                val m = TRAIL.matchEntire(p.text)
                val core = m?.groupValues?.get(1)?.ifEmpty { p.text } ?: p.text
                val tail = if (m != null && m.groupValues[1].isNotEmpty()) m.groupValues[2] else ""
                val srcToken = if (useSource) srcTokens[index] else null
                index++

                var hit: WordEntity? = repo.lookupToken(core, script)
                if (hit == null && srcToken != null) hit = repo.lookupToken(srcToken, script)

                val faMeaning = hit?.let { firstMeaning(it.farsi) }.orEmpty()
                val enMeaning = hit?.let { firstMeaning(it.english) }.orEmpty()
                if (faMeaning.isNotEmpty() || enMeaning.isNotEmpty()) found++

                fa.append(
                    when {
                        faMeaning.isNotEmpty() -> faMeaning
                        hit != null -> "—"
                        else -> "‹" + translit(core, script, true) + "›"
                    }
                ).append(tail)
                en.append(
                    when {
                        enMeaning.isNotEmpty() -> enMeaning
                        hit != null -> "—"
                        else -> "‹" + translit(core, script, false) + "›"
                    }
                ).append(tail)
            }
            Result(detection, fa.toString(), en.toString(), wordCount, found)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result(detection, "", "", 0, 0, e.message ?: AppLang.t("خطای نامشخص", "Unknown error"))
        }
    }
}
