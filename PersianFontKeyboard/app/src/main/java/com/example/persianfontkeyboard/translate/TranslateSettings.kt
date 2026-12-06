package com.example.persianfontkeyboard.translate

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.persianfontkeyboard.AppLang

/** شناسهٔ موتورهای ترجمه. */
object TEngineIds {
    const val DICT = "dict"
    const val USERPACK = "userpack"
    const val MLKIT = "mlkit"
    const val MYMEMORY = "mymemory"
    const val LIBRE = "libre"
    const val AI_CUSTOM = "ai_custom"
    const val AI_APP = "ai_app"

    val ALL = listOf(DICT, USERPACK, MLKIT, MYMEMORY, LIBRE, AI_CUSTOM, AI_APP)

    fun title(id: String): String = when (id) {
        DICT -> AppLang.t("دیکشنری‌های برنامه (آفلاین)", "App dictionaries (offline)")
        USERPACK -> AppLang.t("بسته‌های ترجمهٔ من (آفلاین)", "My translation packs (offline)")
        MLKIT -> AppLang.t("ML Kit روی گوشی (آفلاین)", "ML Kit on the phone (offline)")
        MYMEMORY -> AppLang.t("MyMemory (آنلاین، رایگان)", "MyMemory (online, free)")
        LIBRE -> AppLang.t("سرور LibreTranslate (آنلاین)", "LibreTranslate server (online)")
        AI_CUSTOM -> AppLang.t("هوش مصنوعی شخصی (OpenAI-سازگار)", "Personal AI (OpenAI-compatible)")
        AI_APP -> AppLang.t("هوش مصنوعی برنامه", "App AI")
        else -> id
    }

    fun isOffline(id: String): Boolean = id == DICT || id == USERPACK || id == MLKIT
    fun isAi(id: String): Boolean = id == AI_CUSTOM || id == AI_APP
}

/** یکی از جاهایی که آیکون ترجمه دارد؛ هر جا جداگانه روشن/خاموش و با زبان مقصد دلخواه. */
class TPlace(val id: String, val fa: String, val en: String) {
    val title: String get() = if (AppLang.isEnglish) en else fa
}

/**
 * همهٔ تنظیمات «موتور ترجمه». آیکون‌های ترجمهٔ همهٔ صفحه‌ها فقط از همین‌جا می‌خوانند؛
 * پس هر تغییری در صفحهٔ «موتور ترجمه» همه‌جا اعمال می‌شود.
 * کلیدهای API (سرور شخصی و هوش مصنوعی) در حافظهٔ رمزنگاری‌شدهٔ اندروید نگه‌داری می‌شوند.
 */
object TranslateSettings {
    private const val PREFS = "translate_engine_prefs"
    private const val SECURE = "translate_engine_secure"

    // ───────── حالت کار ─────────
    const val MODE_ORDER = 0          // دقیقاً طبق ترتیب موتورها
    const val MODE_ONLINE_FIRST = 1   // اول آنلاین، بعد آفلاین
    const val MODE_OFFLINE_ONLY = 2   // فقط آفلاین
    const val MODE_ONLINE_ONLY = 3    // فقط آنلاین (شامل هوش مصنوعی)
    const val MODE_AI_ONLY = 4        // فقط هوش مصنوعی

    val MODE_TITLES: List<String>
        get() = listOf(
            AppLang.t("خودکار: دقیقاً طبق ترتیب موتورها (پیش‌فرض: اول آفلاین)", "Automatic: strictly by engine order (default: offline first)"),
            AppLang.t("خودکار: اول آنلاین، بعد آفلاین", "Automatic: online first, then offline"),
            AppLang.t("فقط آفلاین (بدون اینترنت)", "Offline only (no internet)"),
            AppLang.t("فقط آنلاین (شامل هوش مصنوعی)", "Online only (including AI)"),
            AppLang.t("فقط هوش مصنوعی", "AI only")
        )

    // ───────── کار آیکون ترجمه ─────────
    const val TAP_POPUP = 0     // پنجرهٔ نتیجه
    const val TAP_REPLACE = 1   // جایگزین کردن متن با ترجمه
    const val TAP_APPEND = 2    // افزودن ترجمه زیر متن

    val TAP_TITLES: List<String>
        get() = listOf(
            AppLang.t("نمایش ترجمه در پنجره (با دکمه‌های جایگزین/افزودن/کپی)", "Show the translation in a window (with replace/append/copy)"),
            AppLang.t("جایگزین کردن متن با ترجمه (فوری)", "Replace the text with the translation (instant)"),
            AppLang.t("افزودن ترجمه زیر متن (فوری)", "Append the translation below the text (instant)")
        )

    val PLACES: List<TPlace> = listOf(
        TPlace("editor", "ویرایشگر اصلی اپلیکیشن", "Main editor"),
        TPlace("add_word", "افزودن / ویرایش واژه", "Add / edit a word"),
        TPlace("comments", "ارسال نظر برای واژگان", "Word comments"),
        TPlace("talar", "تالار گفتگو (عمومی)", "Public forum"),
        TPlace("talar_offline", "تالار عمومی آفلاین", "Offline public hall"),
        TPlace("saved", "پیام‌های ذخیره‌شدهٔ من", "My saved messages"),
        TPlace("ar", "ترجمه با واقعیت افزوده (AR)", "Augmented reality (AR) translation"),
        TPlace("insc_search", "جستجو با عکس کتیبه", "Search by inscription photo"),
        TPlace("my_dicts", "دیکشنری‌های من", "My dictionaries"),
        TPlace("new_dict", "ساخت دیکشنری جدید", "Create a new dictionary"),
        TPlace("library", "کتابخانه اپلیکیشن (PDF)", "App library (PDF)"),
        TPlace("speech", "موتور گفتار", "Speech engine"),
        TPlace("stt", "موتور تبدیل صدا به متن", "Speech-to-text engine"),
        TPlace("live_movie", "پخش زنده فیلم (ترجمهٔ زنده زیرنویس و صدای فیلم)", "Live movie player (live subtitle and movie-audio translation)"),
        TPlace("subtitle_create", "استخراج خودکار زیرنویس (ترجمهٔ زیرنویس ساخته‌شده)", "Auto subtitle extraction (translate the generated subtitle)")
    )

    private fun p(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ───────── زبان‌ها ─────────
    fun defaultTarget(): String = if (AppLang.isEnglish) "en" else "fa"

    fun from(c: Context): String = p(c).getString("from", TranslateLangs.AUTO) ?: TranslateLangs.AUTO
    fun setFrom(c: Context, v: String) = p(c).edit().putString("from", v).apply()

    fun to(c: Context): String = p(c).getString("to", null)?.takeIf { it.isNotBlank() } ?: defaultTarget()
    fun setTo(c: Context, v: String) = p(c).edit().putString("to", v).apply()

    /** زبان مقصد یک مکان؛ اگر برای آن‌جا چیزی تعیین نشده باشد، همان زبان مقصد کلی. */
    fun toFor(c: Context, place: String): String =
        p(c).getString("to_$place", "")?.takeIf { it.isNotBlank() } ?: to(c)

    fun placeTarget(c: Context, place: String): String = p(c).getString("to_$place", "") ?: ""
    fun setPlaceTarget(c: Context, place: String, v: String) = p(c).edit().putString("to_$place", v).apply()

    fun placeEnabled(c: Context, place: String): Boolean = p(c).getBoolean("pl_$place", true)
    fun setPlaceEnabled(c: Context, place: String, on: Boolean) = p(c).edit().putBoolean("pl_$place", on).apply()

    // ───────── حالت و ترتیب ─────────
    fun mode(c: Context): Int = p(c).getInt("mode", MODE_ORDER).coerceIn(MODE_ORDER, MODE_AI_ONLY)
    fun setMode(c: Context, v: Int) = p(c).edit().putInt("mode", v).apply()

    fun tapAction(c: Context): Int = p(c).getInt("tap", TAP_POPUP).coerceIn(TAP_POPUP, TAP_APPEND)
    fun setTapAction(c: Context, v: Int) = p(c).edit().putInt("tap", v).apply()

    fun order(c: Context): List<String> {
        val base = (p(c).getString("order", "") ?: "").split(",").filter { it in TEngineIds.ALL }.toMutableList()
        for (m in TEngineIds.ALL.filter { it !in base }) {
            // موتور تازه‌اضافه‌شدهٔ «بسته‌های من» درست بعد از دیکشنری‌های برنامه می‌نشیند
            if (m == TEngineIds.USERPACK) base.add(base.indexOf(TEngineIds.DICT) + 1, m) else base.add(m)
        }
        return base
    }

    fun setOrder(c: Context, v: List<String>) = p(c).edit().putString("order", v.joinToString(",")).apply()

    fun enabled(c: Context, id: String): Boolean {
        val def = when (id) {
            TEngineIds.LIBRE, TEngineIds.AI_CUSTOM -> false
            else -> true
        }
        return p(c).getBoolean("en_$id", def)
    }

    fun setEnabled(c: Context, id: String, on: Boolean) = p(c).edit().putBoolean("en_$id", on).apply()

    // ───────── گزینه‌های عمومی ─────────
    fun autoDownload(c: Context): Boolean = p(c).getBoolean("auto_dl", true)
    fun setAutoDownload(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_dl", v).apply()

    fun wifiOnly(c: Context): Boolean = p(c).getBoolean("wifi_only", true)
    fun setWifiOnly(c: Context, v: Boolean) = p(c).edit().putBoolean("wifi_only", v).apply()

    fun saveHistory(c: Context): Boolean = p(c).getBoolean("save_hist", true)
    fun setSaveHistory(c: Context, v: Boolean) = p(c).edit().putBoolean("save_hist", v).apply()

    fun reuseHistory(c: Context): Boolean = p(c).getBoolean("reuse_hist", true)
    fun setReuseHistory(c: Context, v: Boolean) = p(c).edit().putBoolean("reuse_hist", v).apply()

    fun autoSpeak(c: Context): Boolean = p(c).getBoolean("auto_speak", false)
    fun setAutoSpeak(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_speak", v).apply()

    fun showEngineInfo(c: Context): Boolean = p(c).getBoolean("show_info", true)
    fun setShowEngineInfo(c: Context, v: Boolean) = p(c).edit().putBoolean("show_info", v).apply()

    // ───────── تصحیح‌های جامعه ─────────
    fun communityEnabled(c: Context): Boolean = p(c).getBoolean("community", true)
    fun setCommunityEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("community", v).apply()

    // ───────── ترجمهٔ خودکار پیام‌ها ─────────
    fun autoMessages(c: Context): Boolean = p(c).getBoolean("auto_msgs", false)
    fun setAutoMessages(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_msgs", v).apply()

    // ───────── MyMemory ─────────
    /** ایمیل اختیاری؛ سقف روزانهٔ MyMemory را بالاتر می‌برد. */
    fun myMemoryEmail(c: Context): String = p(c).getString("mm_email", "") ?: ""
    fun setMyMemoryEmail(c: Context, v: String) = p(c).edit().putString("mm_email", v.trim()).apply()

    // ───────── LibreTranslate ─────────
    fun libreUrl(c: Context): String = p(c).getString("libre_url", "") ?: ""
    fun setLibreUrl(c: Context, v: String) = p(c).edit().putString("libre_url", v.trim()).apply()
    fun libreKey(c: Context): String = secretGet(c, "libre_key")
    fun setLibreKey(c: Context, v: String) = secretSet(c, "libre_key", v.trim())

    // ───────── هوش مصنوعی شخصی (OpenAI-سازگار) ─────────
    fun aiUrl(c: Context): String = p(c).getString("ai_url", "") ?: ""
    fun setAiUrl(c: Context, v: String) = p(c).edit().putString("ai_url", v.trim()).apply()
    fun aiModel(c: Context): String = p(c).getString("ai_model", "") ?: ""
    fun setAiModel(c: Context, v: String) = p(c).edit().putString("ai_model", v.trim()).apply()
    fun aiKey(c: Context): String = secretGet(c, "ai_key")
    fun setAiKey(c: Context, v: String) = secretSet(c, "ai_key", v.trim())

    /** دستور اضافه برای هوش مصنوعی (مثلاً «لحن رسمی» یا «اصطلاحات دبیره‌شناسی را حفظ کن»). */
    fun aiExtra(c: Context): String = p(c).getString("ai_extra", "") ?: ""
    fun setAiExtra(c: Context, v: String) = p(c).edit().putString("ai_extra", v.trim()).apply()

    // ───────── منبع‌های دانلود فایل زبان (GitHub / Hugging Face) ─────────
    const val HF_DEFAULT = "https://huggingface.co"

    /** نشانی پایهٔ Hugging Face؛ برای دورزدن فیلتر می‌توان یک آینه (mirror) گذاشت. */
    fun hfEndpoint(c: Context): String =
        (p(c).getString("hf_endpoint", "") ?: "").trim().trimEnd('/').takeIf { it.startsWith("https://") } ?: HF_DEFAULT
    fun setHfEndpoint(c: Context, v: String) = p(c).edit().putString("hf_endpoint", v.trim()).apply()
    fun hfToken(c: Context): String = secretGet(c, "hf_token")
    fun setHfToken(c: Context, v: String) = secretSet(c, "hf_token", v.trim())
    fun ghToken(c: Context): String = secretGet(c, "gh_token")
    fun setGhToken(c: Context, v: String) = secretSet(c, "gh_token", v.trim())

    // ───────── کلیدهای محرمانه ─────────
    @Volatile
    private var securePrefs: SharedPreferences? = null

    private fun secure(c: Context): SharedPreferences? {
        securePrefs?.let { return it }
        return try {
            val app = c.applicationContext
            val key = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                app, SECURE, key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            ).also { securePrefs = it }
        } catch (_: Exception) {
            // خرابی Keystore (مثلاً بعد از بازیابی بک‌آپ) نباید برنامه را از کار بیندازد
            null
        }
    }

    private fun secretGet(c: Context, k: String): String = try {
        secure(c)?.getString(k, "") ?: p(c).getString("plain_$k", "") ?: ""
    } catch (_: Exception) {
        ""
    }

    private fun secretSet(c: Context, k: String, v: String) {
        val s = secure(c)
        if (s != null) {
            s.edit().putString(k, v).apply()
            p(c).edit().remove("plain_$k").apply()
        } else {
            p(c).edit().putString("plain_$k", v).apply()
        }
    }

    /** بازگرداندن همهٔ تنظیمات به پیش‌فرض (کلیدها و تاریخچه دست‌نمی‌خورند). */
    fun resetAll(c: Context) {
        val keep = mapOf("libre_url" to libreUrl(c), "ai_url" to aiUrl(c), "ai_model" to aiModel(c), "hf_endpoint" to p(c).getString("hf_endpoint", "").orEmpty())
        p(c).edit().clear().apply()
        val e = p(c).edit()
        for ((k, v) in keep) if (v.isNotBlank()) e.putString(k, v)
        e.apply()
    }
}
