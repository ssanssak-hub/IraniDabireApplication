package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken

/** ساختار فایل JSON دیکشنری (مطابق سند). همهٔ فیلدها nullable‌اند چون Gson سازنده را صدا نمی‌زند. */
data class DictMeta(
    val name: String? = null,
    val description: String? = null,
    val language: String? = null,
    val script: String? = null,
    val direction: String? = null,
    val version: Int? = null,
    val createdAt: String? = null,
    val author: String? = null,
    val wordCount: Int? = null,
    val defaultFont: String? = null,
    val customFields: List<CustomFieldJson>? = null,
    /** نام پوشهٔ فایل‌های صوتیِ مجزا کنار این فایل (فقط در خروجی «صدای مجزا»)؛ بقیهٔ حالت‌ها null. */
    val audioFolder: String? = null,
    /** شناسهٔ غیرقابل‌تغییر فایل (UUID)؛ مالکیت در Firestore به همین وصل است. */
    val fileId: String? = null
)

data class CustomFieldJson(val name: String? = null, val type: String? = null)

data class WordJson(
    val term: String? = null,
    val farsi: String? = null,
    val english: String? = null,
    val phonetic: String? = null,
    val language: String? = null,
    val script: String? = null,
    val partOfSpeech: String? = null,
    val etymology: String? = null,
    val notes: String? = null,
    val examples: List<String>? = null,
    val synonyms: List<String>? = null,
    val antonyms: List<String>? = null,
    val searchTerms: List<String>? = null,
    val tags: List<String>? = null,
    val audioUrl: String? = null,
    val imageUrl: String? = null,
    val status: String? = null,
    val custom: Map<String, String>? = null,
    /** نگارش با دبیرهٔ ایرانی و انتخاب نمایش آن */
    val iranianWriting: String? = null,
    val showIranian: Boolean? = null,
    /** نگارش لاتین / عربی ویرایش‌شده، واج‌نویسی لاتین و نمایش دست‌خط */
    val latinWriting: String? = null,
    val arabicWriting: String? = null,
    val phonemic: String? = null,
    val showHandwriting: Boolean? = null,
    /** منبع (کتاب + صفحه + کلید کتابخانه) و هم‌ریشه‌ها */
    val sourceBook: String? = null,
    val sourceKey: String? = null,
    val sourcePage: Int? = null,
    val cognates: List<Cognate>? = null,
    /** فایل صوتی دستی به‌صورت Base64 (فقط وقتی کوچک باشد همراه خروجی می‌آید) و پسوند آن */
    val audioData: String? = null,
    val audioExt: String? = null,
    /** نام فایل صوتیِ مجزای این واژه (خروجی «صدای مجزا»)؛ داخل audioFolder یا هم‌سطح فایل اصلی. */
    val audioFile: String? = null
)

data class DictFile(
    val dictionary: DictMeta? = null,
    val words: List<WordJson>? = null
)

object DictionaryJson {
    private val gson = Gson()
    private val pretty: Gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    /** هم قالب کامل {dictionary, words} و هم آرایهٔ ساده‌ای از واژه‌ها را می‌پذیرد. */
    fun parse(text: String): DictFile {
        val trimmed = text.removePrefix("\uFEFF").trim()
        if (trimmed.isNotEmpty() && trimmed[0] != '{' && trimmed[0] != '[') {
            return DictFile(null, DictionaryCsv.parse(trimmed))
        }
        val el = JsonParser.parseString(trimmed)
        return if (el.isJsonArray) {
            val type = object : TypeToken<List<WordJson>>() {}.type
            DictFile(null, gson.fromJson<List<WordJson>>(el, type))
        } else {
            gson.fromJson(el, DictFile::class.java) ?: DictFile()
        }
    }

    fun toJson(file: DictFile): String = pretty.toJson(file)

    /**
     * ctx و audioLimit (بایت): اگر هر دو داده شوند، فایل صوتی دستی واژه (در صورت کوچک‌بودن) همراه خروجی می‌آید.
     * انتشار عمومی و فضای ابری بدون ctx صدا نمی‌فرستند.
     */
    fun fromWord(w: WordEntity, ctx: Context? = null, audioLimit: Int = 0): WordJson {
        val emb = if (ctx != null && audioLimit > 0 && w.audioPath.isNotBlank())
            AudioStore.embed(ctx, w.audioPath, audioLimit) else null
        return WordJson(
            term = w.term, farsi = w.farsi, english = w.english, phonetic = w.phonetic,
            language = LanguageCatalog.label(w.language), script = w.script,
            partOfSpeech = w.partOfSpeech, etymology = w.etymology, notes = w.notes,
            examples = w.examples, synonyms = w.synonyms, antonyms = w.antonyms,
            searchTerms = w.searchTerms, tags = w.tags,
            audioUrl = w.audioUrl, imageUrl = w.imageUrl, status = w.status,
            custom = w.customValues().ifEmpty { null },
            iranianWriting = w.iranianWriting.ifBlank { null },
            showIranian = w.showIranian,
            latinWriting = w.latinWriting.ifBlank { null },
            arabicWriting = w.arabicWriting.ifBlank { null },
            phonemic = w.phonemic.ifBlank { null },
            showHandwriting = w.showHandwriting,
            sourceBook = w.sourceBook.ifBlank { null },
            sourceKey = w.sourceKey.ifBlank { null },
            sourcePage = w.sourcePage.takeIf { it > 0 },
            cognates = w.cognateList().ifEmpty { null },
            audioData = emb?.second, audioExt = emb?.first
        )
    }
}
