package com.example.persianfontkeyboard.translate

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * تنظیمات «ترجمهٔ زنده» در پلیر آنلاین فیلم.
 * زبان مقصد، مثل بقیهٔ برنامه، از «موتور ترجمه» می‌آید: مکان [PLACE] در صفحهٔ «موتور ترجمه»
 * جداگانه خاموش/روشن می‌شود و می‌تواند زبان مقصد مخصوص خودش را داشته باشد.
 */
object LiveTranslateSettings {
    /** شناسهٔ مکان در [TranslateSettings.PLACES] */
    const val PLACE = "live_movie"
    /** مکان «استخراج خودکار زیرنویس» */
    const val PLACE_SUBTITLE_CREATE = "subtitle_create"

    /** فونت نمایش زیرنویس: فونت پیش‌فرض اپلیکیشن یا فونت پیش‌فرض گوشی */
    const val FONT_APP = 0
    const val FONT_PHONE = 1

    private const val PREFS = "live_translate_prefs"

    private fun p(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** آیا ترجمهٔ این بخش در «موتور ترجمه» روشن است؟ */
    fun placeEnabled(c: Context): Boolean = TranslateSettings.placeEnabled(c, PLACE)

    fun target(c: Context): String = TranslateSettings.toFor(c, PLACE)
    fun setTarget(c: Context, v: String) = TranslateSettings.setPlaceTarget(c, PLACE, v)

    /** ترجمهٔ زیرنویسِ بارگذاری‌شده (فایل) */
    fun fileEnabled(c: Context): Boolean = p(c).getBoolean("file", false)
    fun setFileEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("file", v).apply()

    /** تشخیص و ترجمهٔ صدای فیلم */
    fun audioEnabled(c: Context): Boolean = p(c).getBoolean("audio", false)
    fun setAudioEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("audio", v).apply()

    /** دوبله: خواندن ترجمه با صدا. وقتی روشن است، صدای دوبله همیشه پخش می‌شود. */
    fun dubEnabled(c: Context): Boolean = p(c).getBoolean("dub", false)
    fun setDubEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("dub", v).apply()

    /** ضریب سرعت خواندن دوبله (نسبت به سرعت موتور گفتار برنامه): ۰٫۷ تا ۱٫۵. */
    fun dubSpeed(c: Context): Float = p(c).getFloat("dub_speed", 1.0f).coerceIn(0.7f, 1.5f)
    fun setDubSpeed(c: Context, v: Float) = p(c).edit().putFloat("dub_speed", v.coerceIn(0.7f, 1.5f)).apply()

    /** نحوهٔ نمایش: [CaptionMix.SHOW_TRANSLATED]، [CaptionMix.SHOW_BILINGUAL] یا [CaptionMix.SHOW_ORIGINAL] */
    fun display(c: Context): Int = p(c).getInt("display", CaptionMix.SHOW_TRANSLATED).coerceIn(0, 2)
    fun setDisplay(c: Context, v: Int) = p(c).edit().putInt("display", v).apply()

    /** هایلایت کلمهٔ در حال گفته‌شدن روی زیرنویس زنده (مثل تلگرام). */
    fun highlightEnabled(c: Context): Boolean = p(c).getBoolean("hl_on", true)
    fun setHighlightEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("hl_on", v).apply()

    /** هایلایت روی چه چیزی باشد: [WordHighlight.MODE_TRANSLATION]، [WordHighlight.MODE_ORIGINAL] یا [WordHighlight.MODE_BOTH]. */
    fun highlightMode(c: Context): Int = p(c).getInt("hl_mode", WordHighlight.MODE_BOTH).coerceIn(0, 2)
    fun setHighlightMode(c: Context, v: Int) = p(c).edit().putInt("hl_mode", v.coerceIn(0, 2)).apply()

    /** زبان زیرنویسِ فایل (یا [TranslateLangs.AUTO]) */
    fun fileFrom(c: Context): String = p(c).getString("file_from", TranslateLangs.AUTO) ?: TranslateLangs.AUTO
    fun setFileFrom(c: Context, v: String) = p(c).edit().putString("file_from", v).apply()

    /** زبان گفتار فیلم: «auto» یا کد زبان؛ برای مدل‌های Vosk نادیده گرفته می‌شود. */
    fun speechLang(c: Context): String = p(c).getString("speech_lang", "auto") ?: "auto"
    fun setSpeechLang(c: Context, v: String) = p(c).edit().putString("speech_lang", v).apply()

    /** شناسهٔ مدل: شناسهٔ مدل Vosk/Whisper، یا «sherpa:<id>» یا «http:openai» (نگاه کنید به [ExtAsr]). */
    fun modelId(c: Context): String = p(c).getString("model", "") ?: ""
    fun setModelId(c: Context, v: String) = p(c).edit().putString("model", v).apply()

    /** میزان آرام‌شدن صدای اصلی هنگام خواندن ترجمه (۰٫۰۵ تا ۱) — وقتی حالت «کم‌صدا» انتخاب شده باشد */
    fun duck(c: Context): Float = p(c).getFloat("duck", 0.18f).coerceIn(0.05f, 1f)
    fun setDuck(c: Context, v: Float) = p(c).edit().putFloat("duck", v.coerceIn(0.05f, 1f)).apply()

    // ─────────── صدای اصلی فیلم هنگام دوبله ───────────

    /** [LookAheadMath.ORIG_MUTE] پخش نشود، [LookAheadMath.ORIG_DUCK] کم‌صدا، [LookAheadMath.ORIG_KEEP] بدون تغییر */
    fun originalAudio(c: Context): Int = p(c).getInt("orig_audio", LookAheadMath.ORIG_DUCK).coerceIn(0, 2)
    fun setOriginalAudio(c: Context, v: Int) = p(c).edit().putInt("orig_audio", v.coerceIn(0, 2)).apply()
    fun originalLevel(c: Context): Float = LookAheadMath.originalLevel(originalAudio(c), duck(c))

    // ─────────── زبان و فونت زیرنویس ───────────

    /** «هر زبانی»: بدون ترجمه، همان زبانی که هست نشان داده می‌شود. */
    fun anyLanguage(c: Context): Boolean = p(c).getBoolean("any_lang", false)
    fun setAnyLanguage(c: Context, v: Boolean) = p(c).edit().putBoolean("any_lang", v).apply()

    /** وقتی زبان مشخصی انتخاب شده: فقط همان زبان نشان داده شود. پیش‌فرض: روشن. */
    fun strictLanguage(c: Context): Boolean = p(c).getBoolean("strict_lang", true)
    fun setStrictLanguage(c: Context, v: Boolean) = p(c).edit().putBoolean("strict_lang", v).apply()

    fun fontMode(c: Context): Int = p(c).getInt("font_mode", FONT_APP).coerceIn(FONT_APP, FONT_PHONE)
    fun setFontMode(c: Context, v: Int) = p(c).edit().putInt("font_mode", v.coerceIn(FONT_APP, FONT_PHONE)).apply()

    /** اندازهٔ زیرنویس به درصد (۸۰ تا ۱۵۰). */
    fun captionScale(c: Context): Int = p(c).getInt("caption_scale", 100).coerceIn(60, 200)
    fun setCaptionScale(c: Context, v: Int) = p(c).edit().putInt("caption_scale", v.coerceIn(60, 200)).apply()

    /** پس‌زمینهٔ تیره پشت متن زیرنویس. */
    fun captionBackground(c: Context): Boolean = p(c).getBoolean("caption_bg", false)
    fun setCaptionBackground(c: Context, v: Boolean) = p(c).edit().putBoolean("caption_bg", v).apply()

    // ─────────── پردازش جلوتر از پخش ───────────

    /** پردازش پیشاپیش صدای فیلم (بافر پویا + بافر اولیه). پیش‌فرض: روشن. */
    fun aheadEnabled(c: Context): Boolean = p(c).getBoolean("ahead", true)
    fun setAheadEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("ahead", v).apply()

    fun prerollMode(c: Context): Int = p(c).getInt("preroll", LookAheadMath.PREROLL_AUTO).coerceIn(0, LookAheadMath.PREROLL_MAX_MODE)
    fun setPrerollMode(c: Context, v: Int) = p(c).edit().putInt("preroll", v.coerceIn(0, LookAheadMath.PREROLL_MAX_MODE)).apply()

    /** تندتر پخش کردن جملهٔ دوبلهٔ بلند (تا ۱٫۲۵×) تا در بازهٔ گفتار اصلی بیاید. */
    fun dubFit(c: Context): Boolean = p(c).getBoolean("dub_fit", true)
    fun setDubFit(c: Context, v: Boolean) = p(c).edit().putBoolean("dub_fit", v).apply()

    /** ذخیرهٔ تدریجی پیش‌پردازش (ادامه از همان‌جا دفعهٔ بعد). */
    fun partialCache(c: Context): Boolean = p(c).getBoolean("partial_cache", true)
    fun setPartialCache(c: Context, v: Boolean) = p(c).edit().putBoolean("partial_cache", v).apply()

    /** پیش‌پردازش دور فقط روی شبکهٔ نامحدود (برای لینک اینترنتی). */
    fun aheadWifiOnly(c: Context): Boolean = p(c).getBoolean("ahead_wifi", false)
    fun setAheadWifiOnly(c: Context, v: Boolean) = p(c).edit().putBoolean("ahead_wifi", v).apply()

    /** با باتری کم، فاصلهٔ پیش‌پردازش کم شود. */
    fun aheadBatteryPause(c: Context): Boolean = p(c).getBoolean("ahead_battery", true)
    fun setAheadBatteryPause(c: Context, v: Boolean) = p(c).edit().putBoolean("ahead_battery", v).apply()

    // ── کانال‌های زندهٔ HLS: تأخیر عمدیِ پلیر + FFmpeg جدا ──

    /** پلیر عمداً عقب‌تر از لبهٔ زنده پخش کند و صدا را یک FFmpeg جدا از لبهٔ زنده بخواند. */
    fun liveEdgeEnabled(c: Context): Boolean = p(c).getBoolean("live_edge", true)
    fun setLiveEdgeEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("live_edge", v).apply()

    /** تأخیر پلیر از لبهٔ زنده به ثانیه؛ ۰ یعنی خودکار ([LiveEdgeDelay]). */
    fun liveEdgeDelaySec(c: Context): Int = p(c).getInt("live_edge_delay", LiveEdgeDelay.AUTO).coerceIn(0, 120)
    fun setLiveEdgeDelaySec(c: Context, v: Int) = p(c).edit().putInt("live_edge_delay", v.coerceIn(0, 120)).apply()

    /** کیفیت دریافت صدای FFmpeg جدا ([LiveEdgeQuality]). */
    fun liveEdgeQuality(c: Context): Int = p(c).getInt("live_edge_quality", LiveEdgeQuality.AUTO).coerceIn(0, LiveEdgeQuality.MAX_MODE)
    fun setLiveEdgeQuality(c: Context, v: Int) = p(c).edit().putInt("live_edge_quality", v.coerceIn(0, LiveEdgeQuality.MAX_MODE)).apply()

    /** هم‌ترازکردنِ خودکار زمانِ زیرنویس با مقایسهٔ صدای پلیر و صدای FFmpeg. */
    fun liveEdgeAutoSync(c: Context): Boolean = p(c).getBoolean("live_edge_autosync", true)
    fun setLiveEdgeAutoSync(c: Context, v: Boolean) = p(c).edit().putBoolean("live_edge_autosync", v).apply()

    /** جابه‌جایی دستی زیرنویس/دوبله (میلی‌ثانیه)؛ مثبت = دیرتر، منفی = زودتر. */
    fun liveEdgeSyncMs(c: Context): Int = p(c).getInt("live_edge_sync_ms", 0).coerceIn(-15_000, 15_000)
    fun setLiveEdgeSyncMs(c: Context, v: Int) = p(c).edit().putInt("live_edge_sync_ms", v.coerceIn(-15_000, 15_000)).apply()

    /** سقف حجم کش پیش‌پردازش به مگابایت. */
    fun cacheMaxMb(c: Context): Int = p(c).getInt("cache_max_mb", 300).coerceIn(20, 5000)
    fun setCacheMaxMb(c: Context, v: Int) = p(c).edit().putInt("cache_max_mb", v.coerceIn(20, 5000)).apply()

    /** حذف متن‌های ساختگی Whisper در سکوت یا موسیقی. */
    fun hallucinationFilter(c: Context): Boolean = p(c).getBoolean("halluc_filter", true)
    fun setHallucinationFilter(c: Context, v: Boolean) = p(c).edit().putBoolean("halluc_filter", v).apply()

    // ─────────── دوبلهٔ پیشرفته ───────────

    /** دوبلهٔ پیشرفته: بافر بلندتر + (با مدل نصب‌شده) حذف گفتار بازیگر و نگه‌داشتن صدای محیط. */
    fun advDub(c: Context): Boolean = p(c).getBoolean("adv_dub", false)
    fun setAdvDub(c: Context, v: Boolean) = p(c).edit().putBoolean("adv_dub", v).apply()

    /** استفاده از مدل جداسازی صدا (اگر نصب باشد). */
    fun advSeparation(c: Context): Boolean = p(c).getBoolean("adv_sep", true)
    fun setAdvSeparation(c: Context, v: Boolean) = p(c).edit().putBoolean("adv_sep", v).apply()

    /** شناسهٔ مدل جداسازی؛ خالی = نخستین مدل نصب‌شده. */
    fun advModelId(c: Context): String = p(c).getString("adv_sep_model", "") ?: ""
    fun setAdvModelId(c: Context, v: String) = p(c).edit().putString("adv_sep_model", v).apply()

    /** بلندی صدای محیط زیر دوبله (۰٫۳ تا ۱). */
    fun advAmbienceLevel(c: Context): Float = p(c).getFloat("adv_amb_level", 1.0f).coerceIn(0.3f, 1f)
    fun setAdvAmbienceLevel(c: Context, v: Float) = p(c).edit().putFloat("adv_amb_level", v.coerceIn(0.3f, 1f)).apply()

    /** «حداقل فاصله»: حالت خودکار هیچ‌وقت از این مقدار (ثانیه) کمتر نمی‌شود؛ ۰ = خاموش. */
    fun advMinLeadSec(c: Context): Int = p(c).getInt("adv_min_lead", 120).coerceIn(0, 600)
    fun setAdvMinLeadSec(c: Context, v: Int) = p(c).edit().putInt("adv_min_lead", v.coerceIn(0, 600)).apply()

    // ─────────── ضبط شبکه‌های تلویزیونی و رادیویی و کار بعد از ضبط ───────────

    /** بعد از پایان ضبط چه شود: [REC_NONE] فقط ذخیره، [REC_SUBTITLE] ساخت زیرنویس، [REC_DUB] دوبله، [REC_BOTH] هر دو. */
    const val REC_NONE = 0
    const val REC_SUBTITLE = 1
    const val REC_DUB = 2
    const val REC_BOTH = 3

    /** صف یک‌کلیکی: زیرنویس + ترجمه + سوزاندن روی فیلم در استودیو. */
    const val REC_ONECLICK = 4

    fun recordAfter(c: Context): Int = p(c).getInt("record_after", REC_NONE).coerceIn(REC_NONE, REC_ONECLICK)
    fun setRecordAfter(c: Context, v: Int) = p(c).edit().putInt("record_after", v.coerceIn(REC_NONE, REC_ONECLICK)).apply()

    /** هنگام ساخت زیرنویسِ فیلم ضبط‌شده، آن را به زبان مقصد هم ترجمه کن. */
    fun recordTranslate(c: Context): Boolean = p(c).getBoolean("record_translate", true)
    fun setRecordTranslate(c: Context, v: Boolean) = p(c).edit().putBoolean("record_translate", v).apply()

    /** ضبط به‌صورت خودکار بعد از این مدت (دقیقه) تمام شود؛ ۰ = تا توقف دستی. */
    fun recordLimitMin(c: Context): Int = p(c).getInt("record_limit_min", 0).coerceIn(0, 720)
    fun setRecordLimitMin(c: Context, v: Int) = p(c).edit().putInt("record_limit_min", v.coerceIn(0, 720)).apply()

    // ─────────── پیش‌تنظیم‌های آماده ───────────

    const val PRESET_OFF = "off"
    const val PRESET_SUBTITLE = "subtitle"
    const val PRESET_DUB = "dub"
    const val PRESET_LEARN = "learn"

    /**
     * یک چیدمان آمادهٔ تنظیمات را یک‌جا اعمال می‌کند (مورد‌های پیشرفتهٔ دیگر دست‌نخورده می‌مانند):
     *  • [PRESET_OFF] ترجمه و دوبله خاموش
     *  • [PRESET_SUBTITLE] شنیدن صدا و زیرنویس ترجمه‌شده، بدون دوبله
     *  • [PRESET_DUB] زیرنویس ترجمه‌شده + دوبلهٔ صوتی با صدای اصلی کم‌صدا
     *  • [PRESET_LEARN] یادگیری زبان: زیرنویس دوزبانه (اصلی + ترجمه)، بدون دوبله
     */
    fun applyPreset(c: Context, id: String) {
        when (id) {
            PRESET_OFF -> {
                setFileEnabled(c, false); setAudioEnabled(c, false); setDubEnabled(c, false); setAdvDub(c, false)
            }
            PRESET_SUBTITLE -> {
                setFileEnabled(c, true); setAudioEnabled(c, true); setDubEnabled(c, false); setAdvDub(c, false)
                setAnyLanguage(c, false); setStrictLanguage(c, true); setDisplay(c, CaptionMix.SHOW_TRANSLATED)
            }
            PRESET_DUB -> {
                setFileEnabled(c, true); setAudioEnabled(c, true); setDubEnabled(c, true)
                setAnyLanguage(c, false); setStrictLanguage(c, true); setDisplay(c, CaptionMix.SHOW_TRANSLATED)
                setOriginalAudio(c, LookAheadMath.ORIG_DUCK); setDubFit(c, true); setAheadEnabled(c, true)
            }
            PRESET_LEARN -> {
                setFileEnabled(c, true); setAudioEnabled(c, true); setDubEnabled(c, false); setAdvDub(c, false)
                setAnyLanguage(c, false); setStrictLanguage(c, false); setDisplay(c, CaptionMix.SHOW_BILINGUAL)
            }
        }
        // پیش‌تنظیم‌ها وقتی معنی دارند که ترجمهٔ همین بخش در «موتور ترجمه» روشن باشد
        if (id != PRESET_OFF) TranslateSettings.setPlaceEnabled(c, PLACE, true)
    }

    // ─────────── سرویس تشخیص گفتار سازگار با OpenAI ───────────

    fun httpAsrUrl(c: Context): String = p(c).getString("http_asr_url", "") ?: ""
    fun httpAsrModel(c: Context): String = p(c).getString("http_asr_model", "") ?: ""

    /** کلید API رمزنگاری‌شده ذخیره می‌شود (اگر رمزنگاری روی این دستگاه در دسترس نباشد، معمولی). */
    private fun secure(c: Context): SharedPreferences = try {
        val app = c.applicationContext
        val key = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            app, "live_asr_secure", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Throwable) {
        plain(c)
    }

    /** جایگزین وقتی رمزنگاری در دسترس نیست؛ فایل جدا تا وارد پشتیبان گوگل نشود. */
    private fun plain(c: Context): SharedPreferences {
        val s = c.applicationContext.getSharedPreferences("live_asr_plain", Context.MODE_PRIVATE)
        val old = p(c)
        if (old.contains("http_asr_key")) {
            if (!s.contains("http_asr_key")) s.edit().putString("http_asr_key", old.getString("http_asr_key", "")).apply()
            old.edit().remove("http_asr_key").apply()
        }
        return s
    }

    fun httpAsrKey(c: Context): String = secure(c).getString("http_asr_key", "") ?: ""

    fun setHttpAsr(c: Context, url: String, model: String, key: String) {
        p(c).edit().putString("http_asr_url", url).putString("http_asr_model", model).apply()
        secure(c).edit().putString("http_asr_key", key).apply()
    }
}
