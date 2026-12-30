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
    const val TINY = "tinytranslate"
    const val MLKIT = "mlkit"
    const val MYMEMORY = "mymemory"
    const val MICROSOFT = "microsoft"
    const val LIBRE = "libre"
    const val AI_CUSTOM = "ai_custom"
    const val AI_APP = "ai_app"
    const val AI_LOCAL = "ai_local"

    val ALL = listOf(DICT, USERPACK, TINY, MLKIT, AI_LOCAL, MICROSOFT, MYMEMORY, LIBRE, AI_CUSTOM, AI_APP)

    fun title(id: String): String = when (id) {
        DICT -> AppLang.t("دیکشنری‌های برنامه (آفلاین)", "App dictionaries (offline)")
        USERPACK -> AppLang.t("بسته‌های ترجمهٔ من (آفلاین)", "My translation packs (offline)")
        TINY -> AppLang.t("tinytranslate روی گوشی (آفلاین)", "tinytranslate on the phone (offline)")
        MLKIT -> AppLang.t("ML Kit روی گوشی (آفلاین)", "ML Kit on the phone (offline)")
        AI_LOCAL -> AppLang.t("مدل هوش مصنوعی روی گوشی (دانلودی/واردشده)", "On-device AI model (downloaded/imported)")
        MICROSOFT -> AppLang.t("مایکروسافت ترنسلیتور (آنلاین)", "Microsoft Translator (online)")
        MYMEMORY -> AppLang.t("MyMemory (آنلاین، رایگان)", "MyMemory (online, free)")
        LIBRE -> AppLang.t("سرور LibreTranslate (آنلاین)", "LibreTranslate server (online)")
        AI_CUSTOM -> AppLang.t("هوش مصنوعی شخصی (OpenAI-سازگار)", "Personal AI (OpenAI-compatible)")
        AI_APP -> AppLang.t("هوش مصنوعی برنامه", "App AI")
        else -> id
    }

    fun isOffline(id: String): Boolean = id == DICT || id == USERPACK || id == TINY || id == MLKIT || id == AI_LOCAL
    fun isAi(id: String): Boolean = id == AI_CUSTOM || id == AI_APP || id == AI_LOCAL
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

    /**
     * پنجرهٔ ترجمه (معنی، زبان مبدأ و مقصد، دکمه‌های کپی/اصلاح/مقایسه …) در همهٔ جاهایی که موتور ترجمه به کار می‌رود.
     * اگر خاموش شود، ترجمه مستقیم نشان داده می‌شود: در کادرهای متنی نوشته می‌شود (با [keepOriginal] زیر متن اصلی یا به‌جای آن)
     * و برای متن‌های ثابت (پیام، کتابخانه …) در یک کارت شناور کوچک بدون پنجره دیده می‌شود.
     */
    fun popupEnabled(c: Context): Boolean {
        val sp = p(c)
        if (sp.contains("popup")) return sp.getBoolean("popup", true)
        return sp.getInt("tap", TAP_POPUP) == TAP_POPUP   // سازگاری با تنظیم قدیمی «کار آیکون ترجمه»
    }

    /** پنجرهٔ ترجمهٔ یک بخش: «۱» روشن، «۰» خاموش، خالی = همان تنظیم کلی. */
    fun popupFor(c: Context, place: String): Boolean = when (p(c).getString("popup_$place", "")) {
        "1" -> true
        "0" -> false
        else -> popupEnabled(c)
    }

    fun placePopup(c: Context, place: String): String = p(c).getString("popup_$place", "") ?: ""
    fun setPlacePopup(c: Context, place: String, v: String) = p(c).edit().putString("popup_$place", v).apply()

    fun setPopupEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("popup", v).apply()

    /** با خاموش بودن پنجره: true = متن اصلی بماند و ترجمه کنارش بیاید؛ false = ترجمه جای متن اصلی بنشیند. */
    fun keepOriginal(c: Context): Boolean {
        val sp = p(c)
        if (sp.contains("keep_orig")) return sp.getBoolean("keep_orig", true)
        return sp.getInt("tap", TAP_POPUP) != TAP_REPLACE
    }

    fun setKeepOriginal(c: Context, v: Boolean) = p(c).edit().putBoolean("keep_orig", v).apply()

    /** نمای یکپارچهٔ قدیمی برای کدهایی که هنوز [TAP_POPUP] / [TAP_REPLACE] / [TAP_APPEND] می‌خوانند. */
    fun tapAction(c: Context): Int = when {
        popupEnabled(c) -> TAP_POPUP
        keepOriginal(c) -> TAP_APPEND
        else -> TAP_REPLACE
    }

    fun setTapAction(c: Context, v: Int) {
        val e = p(c).edit()
        e.putBoolean("popup", v == TAP_POPUP)
        if (v == TAP_REPLACE) e.putBoolean("keep_orig", false) else if (v == TAP_APPEND) e.putBoolean("keep_orig", true)
        e.apply()
    }

    fun order(c: Context): List<String> {
        val base = (p(c).getString("order", "") ?: "").split(",").filter { it in TEngineIds.ALL }.toMutableList()
        for (m in TEngineIds.ALL.filter { it !in base }) {
            // موتور تازه‌اضافه‌شدهٔ «بسته‌های من» درست بعد از دیکشنری‌های برنامه می‌نشیند
            when {
                m == TEngineIds.USERPACK -> base.add((base.indexOf(TEngineIds.DICT) + 1).coerceAtLeast(0), m)
                // مایکروسافت (کیفیت بهتر از MyMemory) درست پیش از MyMemory می‌نشیند
                m == TEngineIds.MICROSOFT && TEngineIds.MYMEMORY in base -> base.add(base.indexOf(TEngineIds.MYMEMORY), m)
                // tinytranslate (فقط وقتی فایل‌هایش دانلود شده باشد کار می‌کند) پیش از ML Kit
                m == TEngineIds.TINY && TEngineIds.MLKIT in base -> base.add(base.indexOf(TEngineIds.MLKIT), m)
                else -> base.add(m)
            }
        }
        return base
    }

    /** آیا مدل روی گوشی موتور اول است؟ در این حالت بافر پخش بزرگ‌تر گرفته می‌شود. */
    fun localAiFirst(c: Context): Boolean = order(c).firstOrNull { enabled(c, it) } == TEngineIds.AI_LOCAL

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

    // ───────── ترجمهٔ لحظه‌ای هنگام نوشتن ─────────
    /** اگر روشن باشد، مترجم (صفحهٔ موتور ترجمه و پنجرهٔ سریع) با هر تغییر متن خودکار ترجمه می‌کند و نیازی به دکمهٔ «ترجمه» نیست. */
    fun liveTyping(c: Context): Boolean = p(c).getBoolean("live_typing", true)
    fun setLiveTyping(c: Context, v: Boolean) = p(c).edit().putBoolean("live_typing", v).apply()

    /** مکث پس از آخرین نویسه (میلی‌ثانیه) پیش از ترجمهٔ لحظه‌ای؛ بین ۳۰۰ تا ۳۰۰۰. */
    fun liveDelayMs(c: Context): Long = p(c).getInt("live_delay_ms", 700).coerceIn(300, 3000).toLong()
    fun setLiveDelayMs(c: Context, v: Int) = p(c).edit().putInt("live_delay_ms", v.coerceIn(300, 3000)).apply()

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

    // ───────── Microsoft Translator ─────────
    /**
     * نشانی سرویس. خالی = سرویس رسمی Azure (api.cognitive.microsofttranslator.com).
     * برای کلودفلر ورکر: نشانی ورکر خودتان را اینجا بگذارید؛ آن وقت کلید و ناحیه لازم نیست (ورکر کلید را نگه می‌دارد).
     */
    fun msUrl(c: Context): String = p(c).getString("ms_url", "") ?: ""
    fun setMsUrl(c: Context, v: String) = p(c).edit().putString("ms_url", v.trim()).apply()
    fun msKey(c: Context): String = secretGet(c, "ms_key")
    fun setMsKey(c: Context, v: String) = secretSet(c, "ms_key", v.trim())

    /** ناحیهٔ منبع Azure (مثلاً westeurope)؛ برای منبع «global» لازم نیست. */
    fun msRegion(c: Context): String = p(c).getString("ms_region", "") ?: ""
    fun setMsRegion(c: Context, v: String) = p(c).edit().putString("ms_region", v.trim()).apply()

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

    /** جایگزین وقتی رمزنگاری در دسترس نیست؛ فایل جدا تا وارد پشتیبان گوگل نشود. */
    private fun plain(c: Context): SharedPreferences {
        val s = c.applicationContext.getSharedPreferences("translate_plain_secrets", Context.MODE_PRIVATE)
        val old = p(c)
        val keys = old.all.keys.filter { it.startsWith("plain_") }
        if (keys.isNotEmpty()) {
            val to = s.edit()
            val from = old.edit()
            keys.forEach { key ->
                if (!s.contains(key)) to.putString(key, old.getString(key, ""))
                from.remove(key)
            }
            to.apply()
            from.apply()
        }
        return s
    }

    private fun secretGet(c: Context, k: String): String = try {
        secure(c)?.getString(k, "") ?: plain(c).getString("plain_$k", "") ?: ""
    } catch (_: Exception) {
        ""
    }

    private fun secretSet(c: Context, k: String, v: String) {
        val s = secure(c)
        if (s != null) {
            s.edit().putString(k, v).apply()
            plain(c).edit().remove("plain_$k").apply()
        } else {
            plain(c).edit().putString("plain_$k", v).apply()
        }
    }

    /** بازگرداندن همهٔ تنظیمات به پیش‌فرض (کلیدها و تاریخچه دست‌نمی‌خورند). */
    fun resetAll(c: Context) {
        val keep = mapOf("libre_url" to libreUrl(c), "ai_url" to aiUrl(c), "ai_model" to aiModel(c), "hf_endpoint" to p(c).getString("hf_endpoint", "").orEmpty(), "ms_url" to msUrl(c), "ms_region" to msRegion(c))
        p(c).edit().clear().apply()
        val e = p(c).edit()
        for ((k, v) in keep) if (v.isNotBlank()) e.putString(k, v)
        e.apply()
    }
}
