package com.example.persianfontkeyboard.translate

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.SpeechModels
import com.example.persianfontkeyboard.WhisperNative
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.dictionary.SpeechEngineActivity
import com.example.persianfontkeyboard.dictionary.SttEngineActivity
import com.example.persianfontkeyboard.mediatext.MediaTranscriber

/**
 * «تنظیمات ترجمه و دوبله» (پیش‌تر پنجرهٔ «ترجمهٔ زنده» داخل پلیر).
 *
 * یک صفحهٔ مشترک برای این بخش‌هاست و همهٔ تغییرها همان لحظه ذخیره می‌شوند (دکمهٔ «اعمال» لازم نیست):
 *  • پخش زنده فیلم  • پخش زنده شبکه‌های تلویزیونی و رادیویی  • تبدیل چندرسانه به متن و برعکس + ترجمه
 *  • ساخت زیرنویس و دوبلهٔ فیلم‌های ضبط‌شده
 *
 * همهٔ مقدارها در [LiveTranslateSettings] نگه داشته می‌شوند، پس همین پنجرهٔ داخل پلیر
 * ([LiveTranslateController.showDialog]) هم همان‌ها را می‌خواند و می‌نویسد.
 * خودِ ترجمه با «موتور ترجمه»، تشخیص گفتار با «موتور تبدیل صدا به متن» و صدای دوبله با «موتور گفتار» انجام می‌شود؛
 * این صفحه میان‌بر هر سه را هم دارد و وضعیتشان را نشان می‌دهد.
 */
class TranslateDubSettingsActivity : BaseDictActivity() {

    override fun screenTitle(): String = AppLang.t("تنظیمات ترجمه و دوبله", "Translation and dubbing settings")
    override fun menuTarget(): MenuTarget = MenuTarget.SUBTITLE_CREATE

    private lateinit var content: LinearLayout
    private var summaryView: TextView? = null
    private var engineView: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(28))
        }
        val sv = ScrollView(this)
        sv.addView(content, -1, -2)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))
        build()
    }

    override fun onResume() {
        super.onResume()
        // برگشت از صفحهٔ موتورها: وضعیت موتورها تازه شود
        if (::content.isInitialized) refreshStatus()
    }

    private fun rebuild() {
        content.removeAllViews()
        build()
    }

    // ═════════════════════════════ سازنده‌های کوچک ═════════════════════════════

    private fun section(title: String, hint: String? = null): LinearLayout {
        val c = card()
        c.addView(label(title, 14f, bold = true))
        if (hint != null) c.addView(label(hint, 11.5f, secondary = true), lp(2))
        content.addView(c, lp(10))
        return c
    }

    private fun switchRow(parent: LinearLayout, text: String, on: Boolean, top: Int = 8, onChange: (Boolean) -> Unit): SwitchCompat {
        val sw = SwitchCompat(this).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = on
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        parent.addView(sw, lp(top))
        return sw
    }

    private fun choice(parent: LinearLayout, title: String, items: List<String>, selected: Int, onPick: (Int) -> Unit): Spinner {
        parent.addView(label(title, 11.5f, secondary = true), lp(10))
        val sp = spinner(items)
        sp.setSelection(selected.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
        var last = sp.selectedItemPosition
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos != last) {
                    last = pos
                    onPick(pos)
                    refreshStatus()
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        parent.addView(sp, lp(2))
        return sp
    }

    // ═════════════════════════════ صفحه ═════════════════════════════

    private fun build() {
        val c = this

        // ── خلاصهٔ وضعیت ──
        val top = card()
        top.addView(label(AppLang.t("وضعیت فعلی", "Current status"), 14f, bold = true))
        summaryView = label("", 12.5f).also { top.addView(it, lp(4)) }
        engineView = label("", 12f, secondary = true).also { top.addView(it, lp(4)) }
        top.addView(
            label(
                AppLang.t(
                    "این تنظیمات برای «پخش زنده فیلم»، «پخش زنده شبکه‌های تلویزیونی و رادیویی»، «تبدیل چندرسانه به متن و برعکس + ترجمه» و فیلم‌های ضبط‌شده مشترک است و همان لحظه ذخیره می‌شود.",
                    "These settings are shared by the Live movie player, TV and radio channels, Media ↔ text + translation and recorded videos, and are saved instantly."
                ), 11.5f, secondary = true
            ), lp(6)
        )
        content.addView(top, lp(0))

        // ── پیش‌تنظیم‌های آماده ──
        val presets = section(
            AppLang.t("⚡ پیش‌تنظیم‌های آماده", "⚡ Quick presets"),
            AppLang.t("با یک لمس چیدمان مناسب را بگیرید؛ بعد می‌توانید هر مورد را جداگانه تغییر دهید.", "Pick a ready layout with one tap; you can still change each item below.")
        )
        val flow = flowRow()
        flow.addView(button(AppLang.t("💬 فقط زیرنویس ترجمه‌شده", "💬 Translated subtitles only"), false) { preset(LiveTranslateSettings.PRESET_SUBTITLE) })
        flow.addView(button(AppLang.t("🎙 زیرنویس + دوبله", "🎙 Subtitles + dubbing"), false) { preset(LiveTranslateSettings.PRESET_DUB) })
        flow.addView(button(AppLang.t("📚 یادگیری زبان (دوزبانه)", "📚 Language learning (bilingual)"), false) { preset(LiveTranslateSettings.PRESET_LEARN) })
        flow.addView(button(AppLang.t("⛔ خاموش", "⛔ Off"), false) { preset(LiveTranslateSettings.PRESET_OFF) })
        presets.addView(flow, lp(6))

        // ── کجا اعمال شود ──
        val where = section(
            AppLang.t("📍 کجا اعمال شود", "📍 Where it applies"),
            AppLang.t("همین دو کلید در صفحهٔ «موتور ترجمه ← مکان‌ها» هم هست.", "The same two switches also exist in Translation engine → Places.")
        )
        switchRow(where, AppLang.t("پخش زنده فیلم و پخش زنده شبکه‌های تلویزیونی و رادیویی", "Live movie player and TV and radio channels"),
            TranslateSettings.placeEnabled(c, LiveTranslateSettings.PLACE)) {
            TranslateSettings.setPlaceEnabled(c, LiveTranslateSettings.PLACE, it); refreshStatus()
        }
        switchRow(where, AppLang.t("تبدیل چندرسانه به متن، استخراج زیرنویس و ترجمهٔ آن", "Media → text, subtitle extraction and its translation"),
            TranslateSettings.placeEnabled(c, LiveTranslateSettings.PLACE_SUBTITLE_CREATE)) {
            TranslateSettings.setPlaceEnabled(c, LiveTranslateSettings.PLACE_SUBTITLE_CREATE, it); refreshStatus()
        }

        // ── زیرنویس ──
        val sub = section(AppLang.t("💬 زیرنویس زنده", "💬 Live subtitles"))
        switchRow(sub, AppLang.t("ترجمهٔ زیرنویسِ بارگذاری‌شده (خط‌به‌خط، هم‌زمان با پخش)", "Translate the loaded subtitle (line by line, while playing)"),
            LiveTranslateSettings.fileEnabled(c)) { LiveTranslateSettings.setFileEnabled(c, it); refreshStatus() }
        switchRow(sub, AppLang.t("شنیدن صدای فیلم/شبکه و ترجمهٔ لحظه‌ای (بدون فایل زیرنویس)", "Listen to the movie/channel audio and translate instantly (no subtitle file)"),
            LiveTranslateSettings.audioEnabled(c)) { LiveTranslateSettings.setAudioEnabled(c, it); refreshStatus() }

        val targets = TranslateLangs.targetCodes()
        val langItems = listOf(AppLang.t("🌍 هر زبانی (همان زبانی که هست؛ بدون ترجمه)", "🌍 Any language (as it is; no translation)")) +
            targets.map { TranslateLangs.nameOf(it) }
        val curLang = if (LiveTranslateSettings.anyLanguage(c)) 0 else targets.indexOf(LiveTranslateSettings.target(c)).let { if (it < 0) 1 else it + 1 }
        choice(sub, AppLang.t("زبان زیرنویس", "Subtitle language"), langItems, curLang) { i ->
            if (i <= 0) LiveTranslateSettings.setAnyLanguage(c, true)
            else {
                LiveTranslateSettings.setAnyLanguage(c, false)
                LiveTranslateSettings.setTarget(c, targets[(i - 1).coerceIn(0, targets.size - 1)])
            }
        }
        switchRow(sub, AppLang.t("فقط به همان زبان نشان بده (زیرنویس به زبان دیگر دیده نشود)", "Show only that language (never a subtitle in another language)"),
            LiveTranslateSettings.strictLanguage(c)) { LiveTranslateSettings.setStrictLanguage(c, it) }
        choice(sub, AppLang.t("نمایش (وقتی «فقط همان زبان» خاموش است)", "Display (when “Show only that language” is off)"),
            listOf(AppLang.t("فقط ترجمه", "Translation only"), AppLang.t("دوزبانه (ترجمه + متن اصلی)", "Bilingual (translation + original)"), AppLang.t("فقط متن اصلی", "Original only")),
            LiveTranslateSettings.display(c)) { LiveTranslateSettings.setDisplay(c, it) }
        switchRow(sub, AppLang.t("✨ هایلایت کلمهٔ در حال گفته‌شدن (مثل تلگرام)", "✨ Highlight the word being spoken (like Telegram)"),
            LiveTranslateSettings.highlightEnabled(c)) { LiveTranslateSettings.setHighlightEnabled(c, it) }
        choice(sub, AppLang.t("هایلایت روی چه چیزی باشد", "What to highlight"),
            listOf(AppLang.t("فقط ترجمه", "Translation only"), AppLang.t("فقط متنِ تبدیل‌شدهٔ صدا (متن اصلی)", "Speech-to-text (original) only"), AppLang.t("هر دو", "Both")),
            LiveTranslateSettings.highlightMode(c)) { LiveTranslateSettings.setHighlightMode(c, it) }
        choice(sub, AppLang.t("فونت زیرنویس", "Subtitle font"),
            listOf(AppLang.t("فونت پیش‌فرض اپلیکیشن", "App's default font"), AppLang.t("فونت پیش‌فرض گوشی", "Phone's default font")),
            LiveTranslateSettings.fontMode(c)) { LiveTranslateSettings.setFontMode(c, it) }
        val scales = listOf(80, 100, 125, 150)
        choice(sub, AppLang.t("اندازهٔ زیرنویس", "Subtitle size"),
            listOf(AppLang.t("کوچک", "Small"), AppLang.t("معمولی", "Normal"), AppLang.t("بزرگ", "Large"), AppLang.t("خیلی بزرگ", "Extra large")),
            scales.indexOfFirst { it >= LiveTranslateSettings.captionScale(c) }.let { if (it < 0) scales.size - 1 else it }) {
            LiveTranslateSettings.setCaptionScale(c, scales[it.coerceIn(0, scales.size - 1)])
        }
        switchRow(sub, AppLang.t("پس‌زمینهٔ تیره پشت زیرنویس", "Dark background behind subtitles"),
            LiveTranslateSettings.captionBackground(c)) { LiveTranslateSettings.setCaptionBackground(c, it) }

        // ── دوبله ──
        val dub = section(
            AppLang.t("🎙 دوبله", "🎙 Dubbing"),
            AppLang.t("صدای دوبله را «موتور گفتار» برنامه می‌سازد (صدا و لحن آن‌جا تنظیم می‌شود).", "The dub voice comes from the app's Speech engine (voice and pitch are set there).")
        )
        switchRow(dub, AppLang.t("دوبلهٔ صوتی: خواندن ترجمه با موتور گفتار", "Voice dubbing: read the translation with the speech engine"),
            LiveTranslateSettings.dubEnabled(c)) {
            LiveTranslateSettings.setDubEnabled(c, it)
            if (!it) LiveTranslateSettings.setAdvDub(c, false)
            refreshStatus()
        }
        switchRow(dub, AppLang.t("🎬 دوبلهٔ پیشرفته: بافر خیلی بلند و (با مدل جداسازی) حذف گفتار بازیگر با نگه‌داشتن صدای محیط", "🎬 Advanced dubbing: very long buffer and (with a separation model) removing the actor's speech while keeping ambience"),
            LiveTranslateSettings.advDub(c)) {
            LiveTranslateSettings.setAdvDub(c, it)
            if (it) LiveTranslateSettings.setDubEnabled(c, true)
            refreshStatus()
        }
        choice(dub, AppLang.t("صدای اصلی هنگام دوبله", "Original sound during dubbing"),
            listOf(
                AppLang.t("پخش نشود (فقط در جمله‌های دوبله‌شده بی‌صدا؛ موسیقی و افکت می‌ماند)", "Don't play (silent only during dubbed lines; music and effects stay)"),
                AppLang.t("پخش شود؛ کم‌صدا هنگام دوبله", "Play, lowered during dubbing"),
                AppLang.t("پخش شود بدون کم‌کردن", "Play without lowering")
            ), LiveTranslateSettings.originalAudio(c)) { LiveTranslateSettings.setOriginalAudio(c, it) }
        switchRow(dub, AppLang.t("دوبلهٔ بلند را کمی تندتر بخوان تا در بازهٔ گفتار اصلی بیاید (تا ۱٫۲۵×)", "Speak long dub lines slightly faster to fit the original slot (up to 1.25×)"),
            LiveTranslateSettings.dubFit(c)) { LiveTranslateSettings.setDubFit(c, it) }
        val dubSpeeds = listOf(0.8f, 1.0f, 1.2f, 1.4f)
        choice(dub, AppLang.t("سرعت خواندن دوبله", "Dubbing speed"),
            listOf(AppLang.t("آهسته (۰٫۸×)", "Slow (0.8×)"), AppLang.t("معمولی (۱×)", "Normal (1×)"), AppLang.t("تند (۱٫۲×)", "Fast (1.2×)"), AppLang.t("خیلی تند (۱٫۴×)", "Very fast (1.4×)")),
            dubSpeeds.indexOfFirst { it >= LiveTranslateSettings.dubSpeed(c) - 0.01f }.let { if (it < 0) dubSpeeds.size - 1 else it }) {
            LiveTranslateSettings.setDubSpeed(c, dubSpeeds[it.coerceIn(0, dubSpeeds.size - 1)])
        }
        dub.addView(button(AppLang.t("🗣 موتور گفتار (صدا، سرعت، موتور عصبی)", "🗣 Speech engine (voice, speed, neural engine)"), false) {
            startActivity(Intent(this, SpeechEngineActivity::class.java))
        }, lp(10))

        // ── تشخیص گفتار ──
        val stt = section(
            AppLang.t("🎧 تشخیص گفتار (صدا ← متن)", "🎧 Speech recognition (audio → text)"),
            AppLang.t("برای ترجمهٔ لحظه‌ای صدای فیلم یا شبکه، و ساخت زیرنویس خودکار.", "For instant translation of movie or channel audio, and for automatic subtitles.")
        )
        val speechLangs = listOf("auto", "fa", "en", "ar", "tr", "ru", "de", "fr", "es", "it", "pt", "zh", "ja", "ko", "hi", "ur", "nl", "pl", "uk", "el")
        choice(stt, AppLang.t("زبان گفتار (برای مدل‌های Whisper و چندزبانه)", "Speech language (for Whisper and multilingual models)"),
            speechLangs.map { TranslateLangs.nameOf(it) }, speechLangs.indexOf(LiveTranslateSettings.speechLang(c)).coerceAtLeast(0)) {
            LiveTranslateSettings.setSpeechLang(c, speechLangs[it.coerceIn(0, speechLangs.size - 1)])
        }
        buildModelChoice(stt)
        switchRow(stt, AppLang.t("حذف متن‌های ساختگی Whisper در سکوت یا موسیقی", "Drop Whisper's made-up text during silence or music"),
            LiveTranslateSettings.hallucinationFilter(c)) { LiveTranslateSettings.setHallucinationFilter(c, it) }
        stt.addView(button(AppLang.t("🎤 مدیریت و دانلود مدل‌ها (موتور تبدیل صدا به متن)", "🎤 Manage and download models (Speech-to-text engine)"), false) {
            startActivity(Intent(this, SttEngineActivity::class.java))
        }, lp(10))

        // ── پردازش جلوتر ──
        val ahead = section(
            AppLang.t("⏩ پردازش جلوتر از پخش", "⏩ Look-ahead processing"),
            AppLang.t("بافر و پردازش جلوتر روی فیلم‌های ذخیره‌شده، لینک‌های مستقیم و «ضبط‌های شبکه‌ها» کار می‌کند. کانال‌های زندهٔ HLS با «تأخیر عمدی + FFmpeg جدا» (بخش پایین‌تر) پردازش می‌شوند.", "Buffering and look-ahead work on saved movies, direct links and recordings of channels. Live HLS channels use the deliberate delay + separate FFmpeg (section below).")
        )
        switchRow(ahead, AppLang.t("صدا را پیش از پخش پردازش کن (بافر پویا)", "Process the audio ahead of playback (dynamic buffer)"),
            LiveTranslateSettings.aheadEnabled(c)) { LiveTranslateSettings.setAheadEnabled(c, it) }
        choice(ahead, AppLang.t("بافر اولیه پیش از شروع پخش", "Initial buffer before playback starts"),
            listOf(
                AppLang.t("خودکار (زیرنویس ۳۰ ثانیه، دوبله ۹۰ ثانیه)", "Auto (subtitles 30 s, dubbing 90 s)"),
                AppLang.t("کم (شروع سریع‌تر)", "Short (faster start)"),
                AppLang.t("زیاد (پخش روان‌تر)", "Long (smoother playback)"),
                AppLang.t("خیلی بلند (دوبله ۶۰۰ ثانیه؛ شروع دیرتر، پخش بسیار روان)", "Very long (dubbing 600 s; later start, very smooth playback)")
            ), LiveTranslateSettings.prerollMode(c)) { LiveTranslateSettings.setPrerollMode(c, it) }
        switchRow(ahead, AppLang.t("ذخیرهٔ تدریجی پیش‌پردازش (دفعهٔ بعد از همان‌جا ادامه می‌یابد)", "Save look-ahead progress (resume next time)"),
            LiveTranslateSettings.partialCache(c)) { LiveTranslateSettings.setPartialCache(c, it) }
        switchRow(ahead, AppLang.t("پیش‌پردازش دور فقط روی Wi‑Fi (برای لینک‌های اینترنتی)", "Far look-ahead on Wi‑Fi only (for online links)"),
            LiveTranslateSettings.aheadWifiOnly(c)) { LiveTranslateSettings.setAheadWifiOnly(c, it) }
        switchRow(ahead, AppLang.t("با باتری کم (۱۵٪ و کم‌تر) فاصلهٔ پیش‌پردازش را کم کن", "Shorten look-ahead on low battery (15% or less)"),
            LiveTranslateSettings.aheadBatteryPause(c)) { LiveTranslateSettings.setAheadBatteryPause(c, it) }
        val cacheSizes = listOf(100, 300, 1000, 3000)
        choice(ahead, AppLang.t("سقف حجم ذخیرهٔ پیش‌پردازش", "Pre-processing storage limit"),
            cacheSizes.map { if (it >= 1000) "${it / 1000} GB" else "$it MB" },
            cacheSizes.indexOfFirst { it >= LiveTranslateSettings.cacheMaxMb(c) }.let { if (it < 0) cacheSizes.size - 1 else it }) {
            LiveTranslateSettings.setCacheMaxMb(c, cacheSizes[it.coerceIn(0, cacheSizes.size - 1)])
        }

        // ── کانال‌های زندهٔ HLS: تأخیر عمدی + FFmpeg جدا ──
        val edgeSec = section(
            AppLang.t("📡 ترجمه و دوبلهٔ کانال‌های زنده (تأخیر عمدی)", "📡 Live channel translation and dubbing (deliberate delay)"),
            AppLang.t(
                "پلیر چند ثانیه عقب‌تر از لبهٔ زنده پخش می‌کند و یک FFmpeg جدا صدای لبهٔ زنده را می‌خواند؛ این فاصله زمانِ تشخیص گفتار، ترجمه و ساخت دوبله را می‌دهد. تأخیر حداکثر برابر پنجرهٔ زندهٔ کانال است (خیلی از کانال‌ها ۲۰ تا ۶۰ ثانیه). برای زیرنویس ۱۰ تا ۱۵ ثانیه کافی است و برای دوبلهٔ روان ۳۰ تا ۹۰ ثانیه بهتر است. FFmpeg جدا یک اتصال دوم به کانال می‌گیرد؛ کیفیتش را پایین بگذارید تا مصرف اینترنت کم شود.",
                "The player plays a few seconds behind the live edge while a separate FFmpeg reads the live edge; that gap gives speech recognition, translation and dubbing time. The delay is at most the channel's live window (many channels have only 20–60 s). 10–15 s is enough for subtitles; 30–90 s is better for smooth dubbing. The separate FFmpeg opens a second connection to the channel; lower its quality to save data."
            )
        )
        switchRow(edgeSec, AppLang.t("پلیر را عقب‌تر ببر و صدا را با FFmpeg جدا بخوان", "Delay the player and read the audio with a separate FFmpeg"),
            LiveTranslateSettings.liveEdgeEnabled(c)) { LiveTranslateSettings.setLiveEdgeEnabled(c, it) }
        choice(edgeSec, AppLang.t("تأخیر پلیر از پخش زنده", "Player delay behind live"),
            LiveEdgeUi.delayLabels(), LiveEdgeUi.delayIndex(LiveTranslateSettings.liveEdgeDelaySec(c))) {
            LiveTranslateSettings.setLiveEdgeDelaySec(c, LiveEdgeUi.delayValues()[it.coerceIn(0, LiveEdgeUi.delayValues().size - 1)])
        }
        choice(edgeSec, AppLang.t("کیفیت دریافت صدای FFmpeg جدا", "Quality of the separate FFmpeg download"),
            LiveEdgeUi.qualityLabels(), LiveTranslateSettings.liveEdgeQuality(c)) { LiveTranslateSettings.setLiveEdgeQuality(c, it) }
        switchRow(edgeSec, AppLang.t("هم‌ترازی خودکار زیرنویس/دوبله با صدای شبکه (پیش‌فرض؛ بر پایهٔ تأخیر عمدی و بافر؛ مقایسهٔ صدای پلیر با صدای FFmpeg)", "Automatic subtitle/dubbing sync with the channel's audio (default; based on the deliberate delay and buffer; compares the player's audio with FFmpeg's)"),
            LiveTranslateSettings.liveEdgeAutoSync(c)) { LiveTranslateSettings.setLiveEdgeAutoSync(c, it) }
        choice(edgeSec, AppLang.t("جابه‌جایی دستی زیرنویس/دوبله (علاوه بر حالت خودکار؛ برای تنظیم دقیق‌تر)", "Manual subtitle/dubbing shift (on top of auto mode, for fine tuning)"),
            LiveEdgeUi.syncLabels(), LiveEdgeUi.syncIndex(LiveTranslateSettings.liveEdgeSyncMs(c))) {
            LiveTranslateSettings.setLiveEdgeSyncMs(c, LiveEdgeUi.syncChoicesMs[it.coerceIn(0, LiveEdgeUi.syncChoicesMs.size - 1)])
        }

        // ── ضبط شبکه‌ها ──
        val rec = section(
            AppLang.t("⏺ ضبط شبکه‌های تلویزیونی و رادیویی", "⏺ Recording TV and radio channels"),
            AppLang.t(
                "در پخش‌کنندهٔ شبکه‌ها دکمهٔ «ضبط» هست. ضبط بدون افت کیفیت ذخیره می‌شود و بعد از پایان می‌توانید زیرنویس یا دوبله بسازید.",
                "The channel player has a Record button. Recordings are saved losslessly and, once finished, you can make subtitles or dubbing from them."
            )
        )
        choice(rec, AppLang.t("بعد از پایان ضبط", "After recording ends"),
            listOf(
                AppLang.t("فقط ذخیره کن", "Just save"),
                AppLang.t("ساخت زیرنویس (و ترجمهٔ آن)", "Make subtitles (and translate them)"),
                AppLang.t("ساخت دوبله", "Make dubbing"),
                AppLang.t("هر دو: زیرنویس و دوبله", "Both: subtitles and dubbing"),
                AppLang.t("⚡ یک‌کلیکی: زیرنویس + ترجمه + سوزاندن روی فیلم", "⚡ One click: subtitles + translation + burn into the video")
            ), LiveTranslateSettings.recordAfter(c)) { LiveTranslateSettings.setRecordAfter(c, it) }
        switchRow(rec, AppLang.t("زیرنویس ساخته‌شده به زبان مقصد هم ترجمه شود", "Also translate the generated subtitles into the target language"),
            LiveTranslateSettings.recordTranslate(c)) { LiveTranslateSettings.setRecordTranslate(c, it) }
        val limits = listOf(0, 15, 30, 60, 120, 240)
        choice(rec, AppLang.t("پایان خودکار ضبط", "Automatic stop"),
            limits.map { if (it == 0) AppLang.t("فقط با توقف دستی", "Manual stop only") else AppLang.t("بعد از $it دقیقه", "After $it minutes") },
            limits.indexOf(LiveTranslateSettings.recordLimitMin(c)).coerceAtLeast(0)) {
            LiveTranslateSettings.setRecordLimitMin(c, limits[it.coerceIn(0, limits.size - 1)])
        }

        // ── موتورها ──
        val eng = section(AppLang.t("⚙ موتورها", "⚙ Engines"))
        eng.addView(button(AppLang.t("🌐 موتور ترجمه (ترتیب موتورها، آفلاین/آنلاین/هوش مصنوعی، واژه‌نامه)", "🌐 Translation engine (order, offline/online/AI, glossary)"), false) {
            startActivity(Intent(this, TranslateEngineActivity::class.java))
        }, lp(6))
        eng.addView(button(AppLang.t("🎤 موتور تبدیل صدا به متن", "🎤 Speech-to-text engine"), false) {
            startActivity(Intent(this, SttEngineActivity::class.java))
        }, lp(4))
        eng.addView(button(AppLang.t("🗣 موتور گفتار", "🗣 Speech engine"), false) {
            startActivity(Intent(this, SpeechEngineActivity::class.java))
        }, lp(4))

        refreshStatus()
    }

    /** مدل تشخیص گفتار: «مدل انتخاب‌شده در موتور STT» یا یک مدل مستقل. */
    private fun buildModelChoice(parent: LinearLayout) {
        val c = this
        val models = SpeechModels.all.filter {
            SpeechModels.isInstalled(c, it) && (it.engine != SpeechModels.Engine.WHISPER || WhisperNative.available)
        }
        val packs = LiveSpeechSources.livePacks(c)
        val exts = ExtAsrRegistry.installed(c)
        val speechCode = LiveTranslateSettings.speechLang(c)
        val ids = listOf(LiveSpeechSources.STT_SELECTED) + models.map { it.id } +
            packs.map { LiveSpeechSources.PACK_PREFIX + it.id } + exts.map { it.id }
        val titles = listOf(LiveSpeechSources.sttSelectedTitle(c, speechCode)) + models.map { it.title } +
            packs.map { LiveSpeechSources.packTitle(it) } + exts.map { it.title }
        val cur = LiveTranslateSettings.modelId(c).takeIf { it in ids } ?: LiveSpeechSources.STT_SELECTED
        choice(parent, AppLang.t("مدل تشخیص گفتار", "Speech recognition model"), titles, ids.indexOf(cur).coerceAtLeast(0)) {
            LiveTranslateSettings.setModelId(c, ids[it.coerceIn(0, ids.size - 1)])
        }
        if (models.isEmpty() && packs.isEmpty() && exts.isEmpty()) {
            parent.addView(
                label(
                    AppLang.t(
                        "هیچ مدل گفتاری جداگانه نصب نیست. «مدل انتخاب‌شده در موتور تبدیل صدا به متن» از همان صفحه می‌آید؛ اگر آن‌جا هم مدلی نیست، یک‌بار یک مدل دانلود کنید (بعدش بدون اینترنت کار می‌کند).",
                        "No separate speech model is installed. “Model chosen in the Speech-to-text engine” comes from that page; if there's none there either, download a model once (it then works offline)."
                    ), 11.5f, secondary = true
                ), lp(4)
            )
        }
    }

    private fun preset(id: String) {
        LiveTranslateSettings.applyPreset(this, id)
        toast(AppLang.t("پیش‌تنظیم اعمال شد.", "The preset was applied."))
        rebuild()
    }

    // ═════════════════════════════ وضعیت ═════════════════════════════

    private fun refreshStatus() {
        val c = this
        val on = TranslateSettings.placeEnabled(c, LiveTranslateSettings.PLACE)
        val parts = ArrayList<String>()
        parts.add(
            if (!on) AppLang.t("ترجمهٔ زنده: خاموش (در «موتور ترجمه ← مکان‌ها»)", "Live translation: off (in Translation engine → Places)")
            else if (LiveTranslateSettings.anyLanguage(c)) AppLang.t("زبان زیرنویس: هر زبانی (بدون ترجمه)", "Subtitle language: any (no translation)")
            else AppLang.t("زبان زیرنویس: ", "Subtitle language: ") + TranslateLangs.nameOf(LiveTranslateSettings.target(c))
        )
        val feats = ArrayList<String>()
        if (LiveTranslateSettings.audioEnabled(c)) feats.add(AppLang.t("گوش‌دادن به صدا", "listening"))
        if (LiveTranslateSettings.fileEnabled(c)) feats.add(AppLang.t("ترجمهٔ فایل زیرنویس", "subtitle-file translation"))
        if (LiveTranslateSettings.dubEnabled(c)) feats.add(if (LiveTranslateSettings.advDub(c)) AppLang.t("دوبلهٔ پیشرفته", "advanced dubbing") else AppLang.t("دوبله", "dubbing"))
        parts.add(AppLang.t("فعال: ", "Active: ") + if (feats.isEmpty()) "—" else feats.joinToString(AppLang.t("، ", ", ")))
        summaryView?.text = parts.joinToString("\n")

        engineView?.text = AppLang.t("در حال بررسی موتور تشخیص گفتار…", "Checking the speech-recognition engine…")
        val code = LiveTranslateSettings.speechLang(c)
        Thread {
            val e = try { MediaTranscriber.engines(c, code) } catch (_: Throwable) { emptyList() }
            val why = if (e.isEmpty()) MediaTranscriber.noEngineMessage(c, code) else ""
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                engineView?.text = if (e.isEmpty()) "⚠ " + why
                else AppLang.t("موتور تشخیص گفتار: ", "Speech engine: ") + e.first().title +
                    if (e.size > 1) AppLang.t(" (+${e.size - 1} پشتیبان)", " (+${e.size - 1} fallback)") else ""
            }
        }.start()
    }
}
