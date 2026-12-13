package com.example.persianfontkeyboard.mediatext

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.MediaExport
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.handwriting.HandwritingHubActivity
import com.example.persianfontkeyboard.handwriting.HandwritingRender
import com.example.persianfontkeyboard.handwriting.HandwritingRepository
import com.example.persianfontkeyboard.handwriting.HandwritingShape
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.translate.TranslateDetect
import com.example.persianfontkeyboard.translate.TranslateEngine
import com.example.persianfontkeyboard.translate.TranslateEngineActivity
import com.example.persianfontkeyboard.translate.TranslateLangs
import com.example.persianfontkeyboard.translate.TranslateSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * کارهایی که آیکون‌های «دست‌خط شخصی» و «موتور ترجمه» روی متنِ کادر «متن ← صدا» انجام می‌دهند.
 *
 *  - ترجمه: متن کادر با «موتور ترجمه» به زبان دلخواه ترجمه می‌شود؛ می‌شود جایگزین متن کادر کرد یا زیر آن گذاشت.
 *  - دست‌خط: هر واژهٔ متن با دست‌خط ذخیره‌شدهٔ خودِ کاربر روی یک تصویر چیده می‌شود (واژه‌های بی‌دست‌خط به‌صورت
 *    متن ساده و کم‌رنگ می‌آیند)؛ تصویر قابل ذخیره در دانلودها و اشتراک‌گذاری است.
 */
object TextEngineActions {

    private const val MAX_WORDS = 800

    private fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()
    private fun toast(c: Context, m: String) = Toast.makeText(c, m, Toast.LENGTH_LONG).show()
    private fun boxText(edit: EditText): String = edit.text.toString().trim()

    private fun chooser(act: AppCompatActivity, title: String, labels: List<String>, actions: List<() -> Unit>) {
        AlertDialog.Builder(act)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, i -> actions.getOrNull(i)?.invoke() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ═════════════════════════════ منوی آیکون‌ها ═════════════════════════════

    fun handwritingMenu(act: AppCompatActivity, edit: EditText) {
        chooser(
            act,
            AppLang.t("دست‌خط شخصی", "Personal handwriting"),
            listOf(
                AppLang.t("✍ نوشتن متن کادر با دست‌خط من", "✍ Write the box text in my handwriting"),
                AppLang.t("📚 ساخت و مدیریت دست‌خط‌ها", "📚 Create and manage handwritings")
            ),
            listOf<() -> Unit>(
                { handwrite(act, edit) },
                { act.startActivity(Intent(act, HandwritingHubActivity::class.java)) }
            )
        )
    }

    /** [onApplied] بعد از «جایگزین متن کادر» با کد زبان ترجمه صدا زده می‌شود (مثلاً برای هماهنگ‌کردن زبان صدا). */
    fun translateMenu(act: AppCompatActivity, edit: EditText, onApplied: (String) -> Unit) {
        chooser(
            act,
            AppLang.t("موتور ترجمه", "Translation engine"),
            listOf(
                AppLang.t("🌐 ترجمهٔ متن کادر", "🌐 Translate the box text"),
                AppLang.t("⚙ تنظیمات موتور ترجمه", "⚙ Translation engine settings")
            ),
            listOf<() -> Unit>(
                { translate(act, edit, onApplied) },
                { act.startActivity(Intent(act, TranslateEngineActivity::class.java)) }
            )
        )
    }

    // ═════════════════════════════ ترجمهٔ متن کادر ═════════════════════════════

    private fun translate(act: AppCompatActivity, edit: EditText, onApplied: (String) -> Unit) {
        val text = boxText(edit)
        if (text.isEmpty()) {
            toast(act, AppLang.t("ابتدا متن را در کادر بنویسید.", "Write the text in the box first."))
            return
        }
        val codes = TranslateLangs.targetCodes()
        val names = codes.map { TranslateLangs.nameOf(it) }.toTypedArray()
        val saved = TranslateSettings.to(act).split(',').firstOrNull { it in codes }
        var sel = if (saved == null) 0 else codes.indexOf(saved).coerceAtLeast(0)
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("ترجمهٔ متن کادر به…", "Translate the box text to…"))
            .setSingleChoiceItems(names, sel) { _, i -> sel = i }
            .setPositiveButton(AppLang.t("ترجمه", "Translate")) { _, _ -> runTranslate(act, edit, text, codes[sel], onApplied) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun progressView(act: AppCompatActivity, indeterminate: Boolean): Triple<LinearLayout, TextView, ProgressBar> {
        val status = TextView(act).apply {
            textSize = 13f
            setTextColor(TextColorManager.getColor(act))
        }
        val bar = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = indeterminate
        }
        val lay = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 20), dp(act, 14), dp(act, 20), dp(act, 6))
            addView(status)
            addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 10) })
        }
        return Triple(lay, status, bar)
    }

    private fun runTranslate(act: AppCompatActivity, edit: EditText, text: String, to: String, onApplied: (String) -> Unit) {
        val (lay, status, bar) = progressView(act, false)
        var job: Job? = null
        val dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("ترجمه به ", "Translating to ") + TranslateLangs.nameOf(to))
            .setView(lay)
            .setCancelable(false)
            .setNegativeButton(AppLang.t("توقف", "Stop")) { _, _ -> job?.cancel() }
            .showStyled()
        job = act.lifecycleScope.launch {
            try {
                status.text = AppLang.t("تشخیص زبان متن…", "Detecting the text language…")
                var from = try {
                    TranslateDetect.detect(act, text.take(600))
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    TranslateLangs.AUTO
                }
                if (from.isBlank()) from = TranslateLangs.AUTO
                if (from == to) {
                    safeDismiss(dlg)
                    toast(act, AppLang.t("متن از قبل به همین زبان است.", "The text is already in this language."))
                    return@launch
                }
                // هر خط جدا ترجمه می‌شود تا ساختار بندها حفظ شود؛ خط‌های خیلی بلند تکه‌تکه می‌شوند
                val plan = text.split('\n').map { line ->
                    when {
                        line.isBlank() -> emptyList()
                        line.length > 500 -> TranscriptFormats.splitForSpeech(line, 500)
                        else -> listOf(line)
                    }
                }
                val total = plan.sumOf { it.size }.coerceAtLeast(1)
                var done = 0
                val sb = StringBuilder()
                for ((li, parts) in plan.withIndex()) {
                    if (li > 0) sb.append('\n')
                    val outParts = ArrayList<String>()
                    for (p in parts) {
                        status.text = AppLang.t("ترجمه: ${done + 1} از $total", "Translating: ${done + 1} of $total")
                        bar.progress = done * 100 / total
                        outParts.add(TranslateEngine.translate(act, p, from, to, useHistory = true, record = false).text)
                        done++
                    }
                    sb.append(outParts.joinToString(" "))
                }
                safeDismiss(dlg)
                showTranslation(act, edit, sb.toString(), to, onApplied)
            } catch (ce: CancellationException) {
                safeDismiss(dlg)
                toast(act, AppLang.t("ترجمه متوقف شد.", "Translation stopped."))
                throw ce
            } catch (t: Throwable) {
                safeDismiss(dlg)
                toast(act, "⚠ " + AppLang.t("ترجمه ناموفق بود: ", "Translation failed: ") +
                    ((t as? TranslateEngine.Failure)?.details?.firstOrNull() ?: t.message ?: ""))
            }
        }
    }

    private fun showTranslation(act: AppCompatActivity, edit: EditText, result: String, to: String, onApplied: (String) -> Unit) {
        val tv = TextView(act).apply {
            text = result
            textSize = 14f
            setTextIsSelectable(true)
            setTextColor(TextColorManager.getColor(act))
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            setLineSpacing(0f, 1.2f)
            setPadding(dp(act, 20), dp(act, 12), dp(act, 20), dp(act, 12))
        }
        val sv = ScrollView(act).apply { addView(tv) }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("ترجمه: ", "Translation: ") + TranslateLangs.nameOf(to))
            .setView(sv)
            .setPositiveButton(AppLang.t("جایگزین متن کادر", "Replace the box text")) { _, _ ->
                edit.setText(result)
                onApplied(to)
            }
            .setNeutralButton(AppLang.t("افزودن زیر متن", "Add below")) { _, _ ->
                edit.setText(edit.text.toString().trimEnd() + "\n\n" + result)
            }
            .setNegativeButton(AppLang.t("کپی", "Copy")) { _, _ ->
                (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("translation", result))
                toast(act, AppLang.t("ترجمه کپی شد.", "The translation was copied."))
            }
            .showStyled()
    }

    private fun safeDismiss(d: AlertDialog) {
        try { d.dismiss() } catch (_: Throwable) { }
    }

    // ═════════════════════════════ نوشتن متن کادر با دست‌خط ═════════════════════════════

    /** یک تکه از یک واژه: متن ساده (علامت‌ها یا واژهٔ بی‌دست‌خط) یا شکل دست‌خط. */
    private class Piece(val text: String, val shape: HandwritingShape?, val w: Float, val h: Float)

    /** یک واژه (با علامت‌های اول و آخرش) و جایی که در تصویر می‌نشیند. */
    private class Tok(val pieces: List<Piece>, val w: Float) {
        var line = 0
        var offset = 0f
    }

    private fun isRtl(text: String): Boolean {
        var ar = 0
        var la = 0
        for (c in text) {
            when {
                c.code in 0x0590..0x08FF -> ar++
                c in 'a'..'z' || c in 'A'..'Z' -> la++
            }
        }
        return ar >= la
    }

    private fun handwrite(act: AppCompatActivity, edit: EditText) {
        val text = boxText(edit)
        if (text.isEmpty()) {
            toast(act, AppLang.t("ابتدا متن را در کادر بنویسید.", "Write the text in the box first."))
            return
        }
        val (lay, status, _) = progressView(act, true)
        status.text = AppLang.t("در حال یافتن دست‌خط واژه‌ها…", "Looking up the handwriting of the words…")
        var job: Job? = null
        val dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("دست‌خط شخصی", "Personal handwriting"))
            .setView(lay)
            .setCancelable(false)
            .setNegativeButton(AppLang.t("توقف", "Stop")) { _, _ -> job?.cancel() }
            .showStyled()

        job = act.lifecycleScope.launch {
            try {
                val repo = HandwritingRepository.get(act)
                val rtl = isRtl(text)

                // ۱) واژه‌ها و دست‌خطشان
                val cache = HashMap<String, HandwritingShape?>()
                val missing = LinkedHashSet<String>()
                var total = 0
                var found = 0
                var truncated = false
                val lineWords = ArrayList<List<String>>()
                var count = 0
                for (line in text.split('\n')) {
                    val ws = line.split(Regex("\\s+")).filter { it.isNotEmpty() }
                    if (count + ws.size > MAX_WORDS) {
                        lineWords.add(ws.take((MAX_WORDS - count).coerceAtLeast(0)))
                        truncated = true
                        break
                    }
                    count += ws.size
                    lineWords.add(ws)
                }
                val rawLines = ArrayList<List<Triple<String, String, String>>>() // (lead, core, trail)
                for (ws in lineWords) {
                    val toks = ArrayList<Triple<String, String, String>>()
                    for (w in ws) {
                        val core = w.trim { !it.isLetterOrDigit() }
                        if (core.isEmpty()) {
                            toks.add(Triple(w, "", ""))
                        } else {
                            val at = w.indexOf(core)
                            toks.add(Triple(w.substring(0, at), core, w.substring(at + core.length)))
                            total++
                            if (!cache.containsKey(core)) cache[core] = repo.shapeForTerm(core)
                            if (cache[core] != null) found++ else missing.add(core)
                        }
                    }
                    rawLines.add(toks)
                }

                if (found == 0) {
                    safeDismiss(dlg)
                    AlertDialog.Builder(act)
                        .setTitle(AppLang.t("دست‌خطی پیدا نشد", "No handwriting found"))
                        .setMessage(AppLang.t(
                            "برای هیچ‌کدام از واژه‌های این متن دست‌خطی ذخیره نشده. اول در صفحهٔ دست‌خط، واژه‌ها را با دست‌خط خودت بساز.",
                            "None of the words in this text has a saved handwriting. First create the words in your own handwriting."
                        ))
                        .setPositiveButton(AppLang.t("باز کردن صفحهٔ دست‌خط", "Open the handwriting page")) { _, _ ->
                            act.startActivity(Intent(act, HandwritingHubActivity::class.java))
                        }
                        .setNegativeButton(AppLang.t("بستن", "Close"), null)
                        .showStyled()
                    return@launch
                }

                // ۲) چیدن و کشیدن روی تصویر (کار سنگین، دور از نخ اصلی)
                val bmp = withContext(Dispatchers.Default) { render(rawLines, cache, rtl) }
                safeDismiss(dlg)
                showHandwriting(act, bmp, found, total, missing.toList(), truncated)
            } catch (ce: CancellationException) {
                safeDismiss(dlg)
                throw ce
            } catch (t: Throwable) {
                safeDismiss(dlg)
                toast(act, "⚠ " + AppLang.t("نوشتن با دست‌خط ناموفق بود: ", "Writing in handwriting failed: ") + (t.message ?: ""))
            }
        }
    }

    private fun render(
        rawLines: List<List<Triple<String, String, String>>>,
        shapes: Map<String, HandwritingShape?>,
        rtl: Boolean
    ): Bitmap {
        val pageW = 1080f
        val margin = 64f
        val contentW = pageW - 2 * margin
        val lineH = 150f
        val gap = 34f
        val charW = 46f
        val minW = 64f
        val maxPage = 9000

        // رنگ زمینه: اگر جوهرِ دست‌خط روشن است زمینهٔ تیره
        var ink = Color.BLACK
        loop@ for (s in shapes.values) {
            val st = s?.strokes?.firstOrNull() ?: continue
            ink = st.color
            break@loop
        }
        val lum = (0.299f * Color.red(ink) + 0.587f * Color.green(ink) + 0.114f * Color.blue(ink)) / 255f
        val dark = lum > 0.6f
        val bg = if (dark) 0xFF1B1B1F.toInt() else Color.WHITE
        val plain = if (dark) 0xFFB5B5B5.toInt() else 0xFF7A7A7A.toInt()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = lineH * 0.36f
            color = plain
            typeface = Typeface.DEFAULT
        }

        // ۱) ساخت واژه‌ها
        val perLine = ArrayList<List<Tok>>()
        for (toks in rawLines) {
            val out = ArrayList<Tok>()
            for ((lead, core, trail) in toks) {
                val pieces = ArrayList<Piece>()
                if (core.isEmpty()) {
                    pieces.add(Piece(lead, null, paint.measureText(lead), lineH))
                } else {
                    if (lead.isNotEmpty()) pieces.add(Piece(lead, null, paint.measureText(lead), lineH))
                    val shape = shapes[core]
                    if (shape != null && !shape.isEmpty) {
                        var pw = max(minW, core.length * charW).coerceAtMost(contentW)
                        var ph = pw * shape.h / shape.w
                        val maxH = lineH * 0.92f
                        if (ph > maxH) {
                            val k = maxH / ph
                            pw *= k
                            ph *= k
                        }
                        pieces.add(Piece(core, shape, pw, ph))
                    } else {
                        pieces.add(Piece(core, null, paint.measureText(core), lineH))
                    }
                    if (trail.isNotEmpty()) pieces.add(Piece(trail, null, paint.measureText(trail), lineH))
                }
                out.add(Tok(pieces, pieces.sumOf { it.w.toDouble() }.toFloat()))
            }
            perLine.add(out)
        }

        // ۲) شکستن به خط‌های تصویر
        var visual = 0
        for (toks in perLine) {
            var cursor = 0f
            var any = false
            for (t in toks) {
                if (cursor > 0f && cursor + t.w > contentW) {
                    visual++
                    cursor = 0f
                }
                t.line = visual
                t.offset = cursor
                cursor += t.w + gap
                any = true
            }
            visual++
            if (!any) { /* خط خالی هم یک سطر جا می‌گیرد */ }
        }

        val height = (2 * margin + visual * lineH).toInt().coerceIn(200, maxPage)
        val bmp = Bitmap.createBitmap(pageW.toInt(), height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(bg)

        // ۳) کشیدن
        for (toks in perLine) {
            for (t in toks) {
                val top = margin + t.line * lineH
                if (top + lineH > height) continue
                var cur = if (rtl) pageW - margin - t.offset else margin + t.offset
                for (p in t.pieces) {
                    val left = if (rtl) cur - p.w else cur
                    cur = if (rtl) left else cur + p.w
                    if (p.shape != null) {
                        val y = top + (lineH - p.h) / 2f
                        HandwritingRender.draw(canvas, p.shape, RectF(left, y, left + p.w, y + p.h), null)
                    } else {
                        canvas.drawText(p.text, left, top + lineH / 2f + paint.textSize * 0.35f, paint)
                    }
                }
            }
        }
        return bmp
    }

    private fun showHandwriting(act: AppCompatActivity, bmp: Bitmap, found: Int, total: Int, missing: List<String>, truncated: Boolean) {
        val info = StringBuilder(
            AppLang.t("$found از $total واژه با دست‌خط شما نوشته شد.", "$found of $total words were written in your handwriting.")
        )
        if (missing.isNotEmpty()) {
            info.append("\n").append(AppLang.t("بدون دست‌خط (به‌صورت متن کم‌رنگ آمد): ", "No handwriting (shown as light text): "))
                .append(missing.take(10).joinToString("، "))
            if (missing.size > 10) info.append(AppLang.t(" و ${missing.size - 10} واژهٔ دیگر", " and ${missing.size - 10} more"))
        }
        if (truncated) info.append("\n").append(AppLang.t("فقط $MAX_WORDS واژهٔ اول نوشته شد.", "Only the first $MAX_WORDS words were written."))

        val infoView = TextView(act).apply {
            text = info
            textSize = 12.5f
            setTextColor(TextColorManager.getColor(act))
            setLineSpacing(0f, 1.2f)
            setPadding(dp(act, 16), dp(act, 10), dp(act, 16), dp(act, 8))
        }
        val iv = ImageView(act).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(bmp)
        }
        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            addView(infoView)
            addView(iv, LinearLayout.LayoutParams(-1, -2).apply {
                marginStart = dp(act, 8); marginEnd = dp(act, 8)
            })
        }
        val sv = ScrollView(act).apply { addView(col) }

        var file: File? = null
        fun ensureFile(): File? {
            file?.let { return it }
            return try {
                val f = File(act.cacheDir, "handwritten_${System.currentTimeMillis()}.png")
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                file = f
                f
            } catch (_: Throwable) {
                null
            }
        }
        fun share() {
            val f = ensureFile() ?: run { toast(act, AppLang.t("ساخت فایل ناموفق بود.", "Making the file failed.")); return }
            try {
                val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", f)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                act.startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری تصویر", "Share the image")))
            } catch (e: Exception) {
                toast(act, AppLang.t("اشتراک‌گذاری ناموفق بود: ", "Sharing failed: ") + (e.message ?: ""))
            }
        }

        val d = AlertDialog.Builder(act)
            .setTitle(AppLang.t("متن با دست‌خط من", "Text in my handwriting"))
            .setView(sv)
            .setPositiveButton(AppLang.t("ذخیره در دانلودها", "Save to Downloads"), null)
            .setNeutralButton(AppLang.t("اشتراک‌گذاری", "Share"), null)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
        // با کلیک روی ذخیره/اشتراک، پنجره بسته نشود
        d.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            if (!MediaExport.isSupported()) {
                share()
            } else {
                val f = ensureFile()
                val ok = f != null && try { MediaExport.saveToDownloads(act, f, "image/png", "Handwriting") } catch (_: Throwable) { false }
                toast(act, if (ok) AppLang.t("ذخیره شد: دانلودها ← DabireIrani ← Handwriting", "Saved: Downloads → DabireIrani → Handwriting")
                else AppLang.t("ذخیره ناموفق بود", "Saving failed"))
            }
        }
        d.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { share() }
    }
}
