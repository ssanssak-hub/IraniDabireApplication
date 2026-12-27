package com.example.persianfontkeyboard.dictionary.vr

import android.graphics.Paint
import android.os.SystemClock
import android.graphics.Typeface
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.FontManager
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.WordEntity
import com.example.persianfontkeyboard.dictionary.ScanFeature
import com.example.persianfontkeyboard.dictionary.ScanPrefs
import com.example.persianfontkeyboard.dictionary.SmartTranslateEngine
import com.example.persianfontkeyboard.handwriting.HandwritingRepository
import com.example.persianfontkeyboard.handwriting.HandwritingShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * محتوای تالار: ساخت لوح‌ها (واژه‌های دبیرهٔ انتخابی + «کتیبه‌های من») و ترجمهٔ لوح انتخاب‌شده.
 * هم تالار عادی/عینک ([VrHallActivity]) و هم تالار واقعی OpenXR ([VrXrActivity]) از همین کلاس استفاده می‌کنند.
 */
class VrHallContent(
    private val activity: AppCompatActivity,
    private val renderer: VrHallRenderer
) {
    val script: AncientScript = VrPrefs.script(activity)

    /** فونت پیش‌فرض اپلیکیشن: واژه‌ها (روی لوح و بالای کارت) با این فونت کشیده می‌شوند. */
    private val appTf: Typeface = try {
        FontManager.createTypeface(activity, FontManager.getSelectedFontFile(activity))
    } catch (_: Throwable) {
        Typeface.DEFAULT
    }

    /** فونت پیش‌فرض (همراه) برنامه: دو نشان فروهر (U+1CB4 و U+1CB5) با همین فونت کشیده می‌شوند. */
    private val sigilTf: Typeface = try {
        FontManager.createTypeface(activity, FontManager.getDefaultFontFile(activity))
    } catch (_: Throwable) {
        appTf
    }

    private fun applySigils(t: VrTheme) {
        renderer.setSigil(0, VrPainter.sigil(sigilTf, VrPainter.FARAVAHAR_MAIN, t))
        renderer.setSigil(1, VrPainter.sigil(sigilTf, VrPainter.FARAVAHAR_EXIT, t))
    }

    /** فونت پیش‌فرض گوشی: ترجمه و متن‌های زیر واژه در کارت با این فونت کشیده می‌شوند. */
    private val phoneTf: Typeface = Typeface.DEFAULT

    private val specs = arrayOfNulls<VrPanelSpec>(VrHallLayout.TEXT_SLOTS)
    private var transJob: Job? = null

    /** داده‌های کارت باز (برای کشیدن دوبارهٔ آن وقتی بلندگو/دست‌خط عوض می‌شود). */
    private class CardState(
        val slot: Int, val spec: VrPanelSpec, val txt: CharSequence, val tf: Typeface,
        val primary: String, val secondary: String, val origin: String, val state: Int,
        val fa: String, val phon: String
    )

    private var cardState: CardState? = null
    private var speaking = false
    private var handMode = 0            // ۰ = ترجمه، ۱ = دست‌خط، ۲ = دست‌خط اختصاصی ندارد
    private var handShape: HandwritingShape? = null
    private var wordJob: Job? = null
    private var handJob: Job? = null
    private var audioHelper: AudioHelper? = null
    private fun audio(): AudioHelper = audioHelper ?: AudioHelper(activity).also { audioHelper = it }
    private var theme: VrTheme = VrPrefs.theme(activity)
    private var loaded = 0

    private val voice = VrVoice(activity).also { it.enabled = VrPrefs.voice(activity) }
    private var weather: VrWeather = VrPrefs.weather(activity)
    private var game: VrGame? = null
    private var visitedMask = 0

    /** برای پنل ⚙ روی صفحه: بازی در جریان است؟ راهنمای صوتی روشن است؟ */
    val gameRunning: Boolean get() = game != null
    val tourRunning: Boolean get() = tourJob?.isActive == true
    private var tourJob: Job? = null

    /**
     * تور راهنما: از لوحی به لوح بعدی می‌رود (دیوار چپ، لوح بزرگ، دیوار راست)، هر لوح را باز می‌کند و ترجمه‌اش
     * را با راهنمای صوتی می‌خواند. با دوباره زدن یا شروع بازی متوقف می‌شود.
     */
    fun toggleTour() {
        if (tourRunning) { stopTour(); return }
        if (game != null) stopGame()
        if (loaded == 0) return
        tourJob = activity.lifecycleScope.launch {
            val stops = (0 until minOf(6, loaded)).toList() + listOf(14) + (6 until loaded).toList()
            toast(AppLang.t("تور راهنما", "Guided tour"), AppLang.t("شروع شد", "Started"), 1800)
            for (stop in stops) {
                renderer.requestGlideTo(stop)
                kotlinx.coroutines.delay(400)
                var waited = 0
                while (renderer.isMoving() && waited < 8000) { kotlinx.coroutines.delay(100); waited += 100 }
                if (stop < loaded && stop < VrHallLayout.TEXT_SLOTS) {
                    showCard(stop)
                    kotlinx.coroutines.delay(7500)
                    showCard(-1)
                } else {
                    kotlinx.coroutines.delay(2500)
                }
            }
            toast(AppLang.t("تور راهنما", "Guided tour"), AppLang.t("پایان", "Finished"), 2500)
        }
    }

    private fun stopTour() {
        tourJob?.cancel()
        tourJob = null
        showCard(-1)
        voice.stop()
    }

    /** لوح باز را در «کتیبه‌های من» ذخیره می‌کند (در دیدارهای بعد اول می‌آید). */
    fun favoriteCurrent(): Boolean {
        val cs = cardState ?: return false
        val sp = cs.spec
        VrPrefs.addMine(
            activity,
            listOf(VrPanelSpec(sp.text, sp.scriptName, cs.fa.ifBlank { sp.fa }, sp.en, cs.phon.ifBlank { sp.phonetic }, true))
        )
        toast(AppLang.t("علاقه‌مندی", "Favorite"), AppLang.t("لوح ذخیره شد", "Plaque saved"), 2000)
        return true
    }
    val voiceOn: Boolean get() = voice.enabled

    private fun hasAncient(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (AncientGlyphs.isAncient(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    /**
     * خود واژه همیشه با فونت پیش‌فرض اپلیکیشن کشیده می‌شود؛ فقط نشانه‌هایی که آن فونت ندارد
     * (مثلاً حروف دبیرهٔ باستانی) با فونت دبیره پر می‌شوند تا مربع خالی دیده نشود.
     */
    /** متن دلخواه (نشانهٔ گنج‌یابی و دفترچه) با همان قلم‌های لوح. */
    private fun styledSigns(text: String): CharSequence = AncientGlyphs.style(activity, text) { cp -> Paint().apply { typeface = appTf }.hasGlyph(String(Character.toChars(cp))) }

    private fun panelText(spec: VrPanelSpec): Pair<CharSequence, Typeface> {
        if (spec.scriptName.isBlank()) return spec.text to appTf
        val paint = Paint().apply { typeface = appTf }
        val styled = AncientGlyphs.style(activity, spec.text) { cp -> paint.hasGlyph(String(Character.toChars(cp))) }
        return styled to appTf
    }

    private suspend fun buildSpecs(): List<VrPanelSpec> {
        val out = ArrayList<VrPanelSpec>()
        out.addAll(VrPrefs.mine(activity).take(6))
        val repo = DictionaryRepository.get(activity)
        try { repo.ensureSeeded() } catch (e: CancellationException) { throw e } catch (_: Throwable) {}
        val words = try { repo.wordsForScript(script) } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
        var cand = words.filter { it.term.isNotBlank() && it.term.length <= 18 && hasAncient(it.term) }
        if (cand.size < 4) cand = words.filter { it.term.isNotBlank() && it.term.length <= 18 }
        for (w in cand.distinctBy { it.term }.shuffled()) {
            if (out.size >= VrHallLayout.TEXT_SLOTS) break
            out.add(VrPanelSpec(w.term, script.name, w.farsi, w.english, w.phonetic))
        }
        return out
    }

    /** لوح‌ها را می‌سازد و به رندرر می‌دهد (غیرهم‌زمان). */
    fun load() {
        activity.lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) { buildSpecs() }
            loaded = list.size
            withContext(Dispatchers.Default) {
                val th = theme
                for ((i, spec) in list.withIndex()) {
                    specs[i] = spec
                    val (txt, tf) = panelText(spec)
                    renderer.setPanelBitmap(i, VrPainter.panel(txt, tf, i + 1, list.size, spec.mine, th))
                }
                renderer.setPanelBitmap(VrHallLayout.SLOT_GRAND, VrPainter.grand(script.title, script.history, appTf, th))
                renderer.setPanelBitmap(VrHallLayout.SLOT_EXIT, VrPainter.exitSign(appTf, th))
                applySigils(th)
            }
            refreshLabels()
            voice.say(
                AppLang.t(
                    "به تالار کتیبه‌ها خوش آمدید. به هر لوح نگاه کنید تا ترجمه‌اش را بشنوید.",
                    "Welcome to the hall of inscriptions. Look at a plaque to hear its translation."
                ), AppLang.isPersian
            )
            if (list.isEmpty()) {
                Toast.makeText(
                    activity,
                    AppLang.t("برای این دبیره هنوز واژه‌ای نیست؛ در صفحهٔ تالار، کتیبهٔ دلخواه اضافه کنید.", "There are no words for this script yet; add your own inscription on the hall screen."),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    /** تم تالار عوض شد (مثلاً با بلور تم): همهٔ لوح‌ها را با رنگ‌های تم تازه دوباره می‌کشد. */
    fun applyTheme(t: VrTheme) {
        theme = t
        showCard(-1)
        refreshLabels()
        activity.lifecycleScope.launch {
            withContext(Dispatchers.Default) {
                val total = loaded
                for (i in 0 until total) {
                    val spec = specs[i] ?: continue
                    val (txt, tf) = panelText(spec)
                    renderer.setPanelBitmap(i, VrPainter.panel(txt, tf, i + 1, total, spec.mine, t))
                }
                renderer.setPanelBitmap(VrHallLayout.SLOT_GRAND, VrPainter.grand(script.title, script.history, appTf, t))
                renderer.setPanelBitmap(VrHallLayout.SLOT_EXIT, VrPainter.exitSign(appTf, t))
                applySigils(t)
            }
        }
    }

    /** ترجمهٔ لوح [slot] را (با همان موتور AR) حساب می‌کند و کارتش را زیر لوح می‌گذارد؛ −۱ = بستن کارت. */
    fun showCard(slot: Int) {
        transJob?.cancel()
        resetCardExtras()
        if (slot < 0) { cardState = null; renderer.setCardBitmap(-1, null); return }
        val g = game
        if (g != null) { cardState = null; answerGame(g, slot); return }
        val spec = specs.getOrNull(slot) ?: return
        huntOpened(slot, spec.text)
        transJob = activity.lifecycleScope.launch {
            val (txt, tf) = panelText(spec)
            val loading = withContext(Dispatchers.Default) { VrPainter.card(txt, tf, "", "", "", phoneTf, 1, theme) }
            cardState = CardState(slot, spec, txt, tf, "", "", "", 1, "", "")
            renderer.setCardBitmap(slot, loading)

            val sc = AncientScript.values().firstOrNull { it.name == spec.scriptName }
            val src = ScanPrefs.source(activity, ScanFeature.VR_HALL)
            val tokens = spec.text.split(Regex("\\s+")).filter { it.isNotBlank() }.map { SmartTranslateEngine.TokenInput(it) }
            val langId = sc?.let { DictionaryRepository.get(activity).languageIdFor(it) }.orEmpty()
            val oc = try {
                SmartTranslateEngine.translate(activity, tokens, sc, langId, src, src.ai, sc?.title.orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }

            val gloss = oc?.words?.firstOrNull { it.fa.isNotBlank() || it.en.isNotBlank() }
            val faText = if (oc != null && oc.found) oc.translation else spec.fa
            val enText = gloss?.en?.takeIf { it.isNotBlank() } ?: spec.en
            val phon = gloss?.phonetic?.takeIf { it.isNotBlank() } ?: spec.phonetic
            val primary = if (AppLang.isEnglish) enText.ifBlank { faText } else faText.ifBlank { enText }
            val other = if (AppLang.isEnglish) faText else enText
            val secondary = listOf(if (phon.isBlank()) "" else "[$phon]", if (other == primary) "" else other)
                .filter { it.isNotBlank() }.joinToString("    ")
            val origin = when {
                oc != null && oc.found -> AppLang.t("منبع: ${oc.origin.fa}", "Source: ${oc.origin.fa}")
                primary.isNotBlank() -> AppLang.t("منبع: فرهنگ واژگان", "Source: dictionary")
                else -> ""
            }
            val state = if (primary.isBlank()) 2 else 0
            val cs = CardState(slot, spec, txt, tf, primary, secondary, origin, state, faText, phon)
            cardState = cs
            val bmp = withContext(Dispatchers.Default) { VrPainter.card(txt, tf, primary, secondary, origin, phoneTf, state, theme) }
            renderer.setCardBitmap(slot, bmp)

            // نقشه و ردیاب: لوح دیده‌شده؛ و خواندن واژه و ترجمه با صدا
            if (slot < VrHallLayout.TEXT_SLOTS && (visitedMask shr slot) and 1 == 0) {
                visitedMask = visitedMask or (1 shl slot)
                renderer.setVisited(visitedMask)
                val n = Integer.bitCount(visitedMask)
                val hud = withContext(Dispatchers.Default) {
                    VrPainter.hud(
                        AppLang.t("ردیاب بازدید", "Visit tracker"),
                        "${n} / ${loaded}", AppLang.t("لوح‌های دیده‌شده", "Plaques seen"), phoneTf, theme
                    )
                }
                renderer.setHud(hud, 2200)
            }
            if (state == 0) {
                voice.say(phon, false)
                voice.say(primary, AppLang.isPersian, append = phon.isNotBlank())
            }
        }
    }


    // ───────────────────────── دکمه‌های کارت: تلفظ و دست‌خط ─────────────────────────

    /** با بسته‌شدن یا عوض‌شدن کارت، پخش و نمای دست‌خطِ کارت قبلی را کنار می‌گذارد. */
    private fun resetCardExtras() {
        wordJob?.cancel(); handJob?.cancel()
        audioHelper?.stop()
        stopSigns()
        speaking = false
        handMode = 0
        handShape = null
    }

    /** کارت باز را با وضعیت فعلی بلندگو/دست‌خط دوباره می‌کشد. */
    private fun redrawCard() {
        val cs = cardState ?: return
        val word = litText(cs)
        val th = theme
        val sp = speaking
        val hm = handMode
        val hs = handShape
        activity.lifecycleScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                VrPainter.card(word, cs.tf, cs.primary, cs.secondary, cs.origin, phoneTf, cs.state, th, sp, hm, hs)
            }
            if (cardState === cs) renderer.setCardBitmap(cs.slot, bmp)
        }
    }

    // ───────────── خواندن نشانه‌به‌نشانه ─────────────
    // ───────────── گنج‌یابی نشانه و دفترچهٔ مشق ─────────────
    private var huntSign: String? = null
    private var huntFound = 0
    private val huntUsed = HashSet<Int>()

    val huntRunning: Boolean get() = huntSign != null

    fun toggleHunt() {
        if (huntSign != null) { huntSign = null; return }
        huntFound = 0; huntUsed.clear()
        nextHunt()
    }

    /** همهٔ نشانه‌های لوح‌های این تالار. */
    private fun allSigns(): List<String> =
        specs.filterNotNull().flatMap { s -> VrSigns.ranges(s.text).map { s.text.substring(it.first, it.last + 1) } }.distinct()

    fun signOfDay() {
        val now = System.currentTimeMillis()
        val day = (now + java.util.TimeZone.getDefault().getOffset(now)) / 86_400_000L
        val sign = VrSigns.ofDay(allSigns(), day) ?: return
        VrTrace.show(activity, styledSigns(sign), appTf)
    }

    val visitedCount: Int get() = Integer.bitCount(visitedMask)
    val plaqueCount: Int get() = loaded

    private fun nextHunt() {
        val signs = allSigns()
        val sign = signs.randomOrNull()
        huntSign = sign
        if (sign == null) return
        huntDialog(AppLang.t("این نشانه را روی یکی از لوح‌ها پیدا کنید و آن لوح را باز کنید (${huntFound + 1} از ۳):",
            "Find this sign on a plaque and open it (${huntFound + 1} of 3):"), sign)
    }

    private fun huntDialog(message: String, sign: String) {
        val body = android.text.SpannableStringBuilder(message).append("\n\n")
        val from = body.length
        body.append(styledSigns(sign))
        body.setSpan(android.text.style.RelativeSizeSpan(3f), from, body.length, 0)
        android.app.AlertDialog.Builder(activity).setTitle(AppLang.t("گنج‌یابی", "Treasure hunt"))
            .setMessage(body).setPositiveButton(AppLang.t("باشه", "OK"), null).show()
    }

    private fun huntOpened(slot: Int, text: String) {
        val sign = huntSign ?: return
        if (!text.contains(sign) || !huntUsed.add(slot)) return
        if (++huntFound < 3) return nextHunt()
        huntSign = null
        val p = activity.getSharedPreferences("vr_hunt", android.content.Context.MODE_PRIVATE)
        val stamps = p.getInt("stamps", 0) + 1
        p.edit().putInt("stamps", stamps).apply()
        android.app.AlertDialog.Builder(activity).setTitle("🏆")
            .setMessage(AppLang.t("گنج پیدا شد! مُهر شمارهٔ $stamps را گرفتید.", "Treasure found! You earned seal number $stamps."))
            .setPositiveButton(AppLang.t("باشه", "OK"), null).show()
    }

    fun traceNotebook() = VrTrace.notebook(activity, appTf) { styledSigns(it) }

    private var litSign = -1
    private var signJob: Job? = null
    private var signSlot: CardState? = null

    /** متن کارت با نشانهٔ در حال خوانده‌شدن. */
    private fun litText(cs: CardState): CharSequence {
        val r = VrSigns.ranges(cs.txt).getOrNull(litSign) ?: return cs.txt
        return android.text.SpannableString(cs.txt).apply {
            setSpan(android.text.style.BackgroundColorSpan(0xCCFFB300.toInt()), r.first, r.last + 1, 0)
        }
    }

    private fun showSign(cs: CardState, index: Int) {
        if (cardState !== cs || index == litSign) return
        litSign = index
        redrawCard()
        redrawPanel(cs)
    }

    private var panelSeq = 0

    /** لوح را با نشانهٔ روشنِ فعلی (یا بدون آن) دوباره می‌کشد؛ فقط تازه‌ترین نقاشی می‌ماند. */
    private fun redrawPanel(cs: CardState) {
        val word = litText(cs)
        val th = theme
        val seq = ++panelSeq
        activity.lifecycleScope.launch {
            val bmp = withContext(Dispatchers.Default) { VrPainter.panel(word, cs.tf, cs.slot + 1, loaded, cs.spec.mine, th) }
            if (seq == panelSeq) renderer.setPanelBitmap(cs.slot, bmp)
        }
    }

    /** نشانه‌ها هم‌پای صدا روشن می‌شوند؛ اگر موتور جای پخش را گزارش ندهد، با زمان‌بندیِ تقریبی. */
    private fun followSigns(cs: CardState): AudioHelper.SpeakHook {
        stopSigns()
        signSlot = cs
        val count = VrSigns.ranges(cs.txt).size
        var reported = false
        fun at(share: Float) {
            reported = true
            if (count > 0) showSign(cs, (share * count).toInt().coerceIn(0, count - 1))
        }
        val spoken = cs.phon.ifBlank { cs.fa }.length.coerceAtLeast(1)
        signJob = activity.lifecycleScope.launch {
            kotlinx.coroutines.delay(600)
            var i = 0
            while (i < count && !reported) { showSign(cs, i++); kotlinx.coroutines.delay(320) }
        }
        return AudioHelper.SpeakHook(
            onRange = { start, _ -> at(start / spoken.toFloat()) },
            onTime = { pos, dur -> if (dur > 0) at(pos / dur.toFloat()) })
    }

    private fun stopSigns() {
        signJob?.cancel()
        val cs = signSlot
        signSlot = null
        if (litSign >= 0) {
            litSign = -1
            if (cs != null) redrawPanel(cs)
        }
    }

    /** بلندگو (۰) یا دست‌خط (۱) روی کارت لمس/نگاه شد. */
    fun onCardButton(index: Int) {
        val cs = cardState ?: return
        if (cs.state == 1) return          // هنوز در حال ترجمه است
        when (index) {
            VrCard.BTN_SPEAKER -> togglePronunciation(cs)
            VrCard.BTN_HANDWRITING -> toggleHandwriting(cs)
            VrCard.BTN_TRACE -> VrTrace.show(activity, cs.txt, cs.tf)
        }
    }

    /**
     * واژهٔ فرهنگ واژگان که با این لوح می‌خواند (اگر نبود، واژه‌ای موقت از متن لوح).
     * آوانگاری و معنی‌ای که کارت پیدا کرده جای خالی‌ها را پر می‌کند تا موتور گفتار چیزی برای خواندن داشته باشد.
     */
    private suspend fun wordFor(cs: CardState): WordEntity {
        val found = try {
            DictionaryRepository.get(activity).bestMatchForTerm(cs.spec.text, cs.spec.scriptName)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        val base = found ?: WordEntity(
            id = "vr-hall", dictionaryId = "", term = cs.spec.text, farsi = cs.spec.fa,
            english = cs.spec.en, phonetic = cs.spec.phonetic, script = cs.spec.scriptName
        )
        return base.copy(phonetic = base.phonetic.ifBlank { cs.phon }, farsi = base.farsi.ifBlank { cs.fa })
    }

    /**
     * پخش تلفظ: صدای ضبط‌شده/لینک صوتیِ واژه؛ اگر نداشت، موتور گفتار گوشی (با تنظیمات «موتور گفتار» برنامه).
     * با لمس دوباره، پخش قطع می‌شود.
     */
    private fun togglePronunciation(cs: CardState) {
        if (speaking) {
            wordJob?.cancel()
            audioHelper?.stop()
            stopSigns()
            speaking = false
            redrawCard()
            return
        }
        voice.stop()   // خواندن خودکار ترجمه با تلفظ قاطی نشود
        wordJob?.cancel()
        wordJob = activity.lifecycleScope.launch {
            val w = withContext(Dispatchers.IO) { wordFor(cs) }
            if (cardState !== cs) return@launch
            speaking = true
            redrawCard()
            val hook = followSigns(cs)
            audio().playWord(
                w,
                onError = { msg ->
                    if (cardState === cs) {
                        stopSigns()
                        speaking = false
                        redrawCard()
                        toast(AppLang.t("تلفظ", "Pronunciation"), msg, 3200)
                    }
                },
                onDone = {
                    if (cardState === cs) {
                        stopSigns()
                        speaking = false
                        redrawCard()
                    }
                },
                speakHook = hook
            )
        }
    }

    /**
     * نمایش دست‌خط واژه (شکل برداری از «دست‌خط‌ها»ی برنامه) روی کارت؛ با لمس دوباره برمی‌گردد به ترجمه.
     * اگر واژه دست‌خط اختصاصی نداشت، همین را روی کارت می‌نویسد و می‌گوید.
     */
    private fun toggleHandwriting(cs: CardState) {
        if (handMode != 0) {
            handJob?.cancel()
            handMode = 0
            handShape = null
            redrawCard()
            return
        }
        handJob?.cancel()
        handJob = activity.lifecycleScope.launch {
            val shape = withContext(Dispatchers.IO) {
                try {
                    val w = wordFor(cs)
                    val repo = HandwritingRepository.get(activity)
                    val ent = repo.forWord(w) ?: repo.forTerm(cs.spec.text)
                    ent?.let { repo.shapeOf(it) }?.takeIf { !it.isEmpty }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
            }
            if (cardState !== cs) return@launch
            handShape = shape
            handMode = if (shape != null) 1 else 2
            redrawCard()
            if (shape == null) {
                val msg = AppLang.t("این واژه دست‌خط اختصاصی ندارد.", "This word has no dedicated handwriting.")
                toast(AppLang.t("دست‌خط", "Handwriting"), msg, 2600)
                voice.say(msg, AppLang.isPersian)
            }
        }
    }

    // ───────────────────────── بلورها: آب‌وهوا، بازی، صدا ─────────────────────────

    /** برچسب‌های شناور بالای چهار بلور را با نام و وضعیت فعلی دوباره می‌کشد. */
    private fun refreshLabels() {
        val th = theme
        val w = weather
        val playing = game != null
        val best = VrPrefs.bestScore(activity)
        val on = voice.enabled
        activity.lifecycleScope.launch(Dispatchers.Default) {
            val texts = arrayOf(
                AppLang.t("تم: ", "Theme: ") + th.title,
                AppLang.t("آب‌وهوا: ", "Weather: ") + w.title,
                if (playing) AppLang.t("بازی: توقف", "Game: stop")
                else AppLang.t("بازی: شروع (بهترین ${best})", "Game: start (best ${best})"),
                AppLang.t("راهنمای صوتی: ", "Voice guide: ") + (if (on) AppLang.t("روشن", "on") else AppLang.t("خاموش", "off"))
            )
            val colors = intArrayOf(th.orb, 0x8FD3FF, 0x7CFFA0, 0xE0A8FF)
            for (i in 0 until VrHallLayout.ORB_COUNT) renderer.setOrbLabel(i, VrPainter.orbLabel(texts[i], colors[i], phoneTf, th))
        }
    }

    private fun toast(title: String, body: String, ms: Long) {
        val th = theme
        activity.lifecycleScope.launch {
            val bmp = withContext(Dispatchers.Default) { VrPainter.hud(title, body, "", phoneTf, th) }
            renderer.setHud(bmp, ms)
        }
    }

    /** آب‌وهوا عوض شد (بلور آب‌وهوا). */
    fun onWeather(w: VrWeather) {
        weather = w
        refreshLabels()
        toast(AppLang.t("آب‌وهوا", "Weather"), w.title, 2000)
    }

    /** بلور بازی (۲) یا راهنمای صوتی (۳). */
    fun onOrb(index: Int) {
        when (index) {
            2 -> { if (tourRunning) stopTour(); if (game != null) stopGame() else startGame() }
            3 -> {
                voice.enabled = !voice.enabled
                VrPrefs.setVoice(activity, voice.enabled)
                if (!voice.enabled) voice.stop() else voice.say(AppLang.t("راهنمای صوتی روشن شد.", "Voice guide is on."), AppLang.isPersian)
                refreshLabels()
                toast(AppLang.t("راهنمای صوتی", "Voice guide"), if (voice.enabled) AppLang.t("روشن", "On") else AppLang.t("خاموش", "Off"), 1800)
            }
        }
    }

    private fun targetText(slot: Int): String {
        val sp = specs.getOrNull(slot) ?: return ""
        return if (AppLang.isEnglish) sp.en.ifBlank { sp.fa } else sp.fa.ifBlank { sp.en }
    }

    private fun startGame() {
        val cands = (0 until loaded).filter { targetText(it).isNotBlank() }
        if (cands.size < 3) {
            Toast.makeText(activity, AppLang.t("برای بازی واژه‌های بیشتری با ترجمه لازم است.", "The game needs more words with translations."), Toast.LENGTH_LONG).show()
            return
        }
        val g = VrGame(cands, 5)
        g.start(SystemClock.uptimeMillis())
        game = g
        renderer.setCardBitmap(-1, null)
        renderer.setHintSlot(-1)
        refreshLabels()
        voice.say(AppLang.t("بازی شروع شد. لوحِ این ترجمه را پیدا کنید.", "Game started. Find the plaque for this translation."), AppLang.isPersian)
        showQuestion(g, AppLang.t("به لوح درست نگاه کنید یا آن را لمس کنید", "Look at or tap the right plaque"))
    }

    private fun stopGame() {
        game = null
        renderer.setHintSlot(-1)
        refreshLabels()
        toast(AppLang.t("بازی", "Game"), AppLang.t("متوقف شد", "Stopped"), 1800)
    }

    private fun showQuestion(g: VrGame, footer: String) {
        val th = theme
        val title = AppLang.t("دور ${g.round + 1} از ${g.totalRounds}  •  امتیاز ${g.score}", "Round ${g.round + 1} of ${g.totalRounds}  •  score ${g.score}")
        val body = targetText(g.target)
        activity.lifecycleScope.launch {
            val bmp = withContext(Dispatchers.Default) { VrPainter.hud(title, body, footer, phoneTf, th) }
            renderer.setHud(bmp, 0)
        }
    }

    private fun answerGame(g: VrGame, slot: Int) {
        renderer.setCardBitmap(-1, null)   // انتخاب را برمی‌دارد تا لوح دوباره قابل انتخاب باشد
        if (slot >= VrHallLayout.TEXT_SLOTS) return
        val out = g.answer(slot, SystemClock.uptimeMillis())
        if (out.correct) {
            renderer.setHintSlot(-1)
            if (out.finished) finishGame(g)
            else {
                voice.say(AppLang.t("درست!", "Correct!"), AppLang.isPersian)
                showQuestion(g, AppLang.t("درست! +${out.points}", "Correct! +${out.points}"))
            }
        } else {
            if (g.needsHint) renderer.setHintSlot(g.target)
            voice.say(AppLang.t("نه، دوباره.", "No, try again."), AppLang.isPersian)
            showQuestion(g, AppLang.t("نه، لوح دیگری است", "Not that one") + if (g.needsHint) AppLang.t(" — لوح سبز را ببینید", " — look for the green glow") else "")
        }
    }

    private fun finishGame(g: VrGame) {
        val best = maxOf(VrPrefs.bestScore(activity), g.score)
        val record = g.score > VrPrefs.bestScore(activity)
        VrPrefs.setBestScore(activity, best)
        game = null
        renderer.setHintSlot(-1)
        refreshLabels()
        voice.say(AppLang.t("بازی تمام شد. امتیاز شما ${g.score}.", "Game over. Your score is ${g.score}."), AppLang.isPersian)
        val th = theme
        val title = AppLang.t("پایان بازی", "Game over")
        val body = AppLang.t("امتیاز ${g.score}", "Score ${g.score}")
        val footer = (if (record) AppLang.t("رکورد تازه! ", "New record! ") else "") +
            AppLang.t("بهترین ${best} • اشتباه‌ها ${g.totalMistakes}", "Best ${best} • mistakes ${g.totalMistakes}")
        activity.lifecycleScope.launch {
            val bmp = withContext(Dispatchers.Default) { VrPainter.hud(title, body, footer, phoneTf, th) }
            renderer.setHud(bmp, 7000)
        }
    }

    fun close() {
        tourJob?.cancel()
        transJob?.cancel(); wordJob?.cancel(); handJob?.cancel()
        audioHelper?.release(); audioHelper = null
        voice.shutdown()
    }
}
