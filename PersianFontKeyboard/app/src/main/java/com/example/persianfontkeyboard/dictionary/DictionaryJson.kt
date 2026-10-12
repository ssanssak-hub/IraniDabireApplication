package com.example.persianfontkeyboard.dictionary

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
    val customFields: List<CustomFieldJson>? = null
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
    val custom: Map<String, String>? = null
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

    fun fromWord(w: WordEntity): WordJson = WordJson(
        term = w.term, farsi = w.farsi, english = w.english, phonetic = w.phonetic,
        language = LanguageCatalog.label(w.language), script = w.script,
        partOfSpeech = w.partOfSpeech, etymology = w.etymology, notes = w.notes,
        examples = w.examples, synonyms = w.synonyms, antonyms = w.antonyms,
        searchTerms = w.searchTerms, tags = w.tags,
        audioUrl = w.audioUrl, imageUrl = w.imageUrl, status = w.status,
        custom = w.customValues().ifEmpty { null }
    )
}
