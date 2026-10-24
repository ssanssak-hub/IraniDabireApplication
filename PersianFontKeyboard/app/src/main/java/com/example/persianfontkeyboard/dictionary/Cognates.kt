package com.example.persianfontkeyboard.dictionary

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** یک شکل هم‌ریشه از واژه در زبان یا دورهٔ دیگر (مثلاً پارسی میانه: asp). */
data class Cognate(
    val language: String = "",
    val form: String = "",
    val note: String = ""
)

/** ذخیره/خواندن فهرست هم‌ریشه‌ها به‌صورت JSON (ستون cognates). */
object CognateJson {
    private val gson = Gson()
    private val listType = object : TypeToken<List<Cognate>>() {}.type

    fun parse(json: String?): List<Cognate> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val raw: List<Cognate?> = gson.fromJson(json, listType) ?: emptyList()
            raw.filterNotNull().mapNotNull {
                // Gson ممکن است null در فیلدهای غیرنال بگذارد؛ پاکسازی می‌شود.
                val language: String? = it.language
                val form: String? = it.form
                val note: String? = it.note
                if (form.isNullOrBlank()) null
                else Cognate(language.orEmpty().trim(), form.trim(), note.orEmpty().trim())
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** فهرست خالی ← رشتهٔ خالی (برای صرفه‌جویی در ذخیره). */
    fun toJson(list: List<Cognate>): String {
        val clean = list.filter { it.form.isNotBlank() }
        return if (clean.isEmpty()) "" else gson.toJson(clean)
    }

    /** ادغام چند فهرست بدون تکرار (زبان + شکل نرمال‌شده). */
    fun merge(first: List<Cognate>, others: List<List<Cognate>>): List<Cognate> {
        val seen = HashSet<String>()
        val out = ArrayList<Cognate>()
        for (c in first + others.flatten()) {
            val key = TextNormalizer.normalize(c.language) + "|" + TextNormalizer.normalize(c.form)
            if (c.form.isNotBlank() && seen.add(key)) out.add(c)
        }
        return out
    }
}

fun WordEntity.cognateList(): List<Cognate> = CognateJson.parse(cognates)
