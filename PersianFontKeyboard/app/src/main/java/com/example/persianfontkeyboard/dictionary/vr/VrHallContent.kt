package com.example.persianfontkeyboard.dictionary.vr

import android.graphics.Paint
import android.graphics.Typeface
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.FontManager
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.ScanFeature
import com.example.persianfontkeyboard.dictionary.ScanPrefs
import com.example.persianfontkeyboard.dictionary.SmartTranslateEngine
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

    /** فونت پیش‌فرض گوشی: ترجمه و متن‌های زیر واژه در کارت با این فونت کشیده می‌شوند. */
    private val phoneTf: Typeface = Typeface.DEFAULT

    private val specs = arrayOfNulls<VrPanelSpec>(VrHallLayout.TEXT_SLOTS)
    private var transJob: Job? = null
    private var theme: VrTheme = VrPrefs.theme(activity)
    private var loaded = 0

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
            }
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
            }
        }
    }

    /** ترجمهٔ لوح [slot] را (با همان موتور AR) حساب می‌کند و کارتش را زیر لوح می‌گذارد؛ −۱ = بستن کارت. */
    fun showCard(slot: Int) {
        transJob?.cancel()
        if (slot < 0) { renderer.setCardBitmap(-1, null); return }
        val spec = specs.getOrNull(slot) ?: return
        transJob = activity.lifecycleScope.launch {
            val (txt, tf) = panelText(spec)
            val loading = withContext(Dispatchers.Default) { VrPainter.card(txt, tf, "", "", "", phoneTf, 1, theme) }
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
            val bmp = withContext(Dispatchers.Default) { VrPainter.card(txt, tf, primary, secondary, origin, phoneTf, state, theme) }
            renderer.setCardBitmap(slot, bmp)
        }
    }

    fun close() { transJob?.cancel() }
}
