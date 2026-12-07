package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs

/** افکت‌های قابل‌پخته‌شدن روی صدای یک قلم (با FFmpeg). فایل اصلی می‌ماند و «بازگردانی اصل» دارد. */
object PenSoundFx {

    enum class Fx(val fa: String, val en: String, val filter: String) {
        ECHO("پژواک", "Echo", "aecho=0.8:0.88:70|140:0.4|0.25"),
        MUFFLED("خفه و دور", "Muffled", "lowpass=f=1400"),
        BRIGHT("نازک و روشن", "Bright", "highpass=f=700"),
        PITCH_UP("زیرتر", "Higher pitch", "aresample=44100,asetrate=55125,aresample=44100,atempo=0.8"),
        PITCH_DOWN("بم‌تر", "Lower pitch", "aresample=44100,asetrate=35280,aresample=44100,atempo=1.25"),
        REVERSE("معکوس", "Reverse", "areverse"),
        EVEN("یکنواخت و بلندتر", "Even out and louder", "dynaudnorm")
    }

    fun parse(names: String): Set<Fx> =
        names.split(',').mapNotNull { n -> Fx.values().firstOrNull { it.name == n.trim() } }.toSet()

    /**
     * صدا را همیشه از فایل اصلی با برش [startMs]..[endMs] (۰ و ۰ = بدون برش) و مجموعهٔ افکت‌های [fx] دوباره می‌سازد؛
     * پس افکت‌ها بدون افت کیفیت روشن و خاموش می‌شوند و با هم ترکیب می‌شوند. روی نخ پس‌زمینه صدا بزنید.
     */
    fun render(ctx: Context, penId: String, fx: Set<Fx>, startMs: Long, endMs: Long): Boolean {
        val app = ctx.applicationContext
        val cur = PenSoundStore.own(app, penId) ?: return false
        val origDur = PenSoundStore.durationOf(File(PenSoundStore.dir(app), cur.orig ?: cur.file))
        if (origDur <= 0L) return false
        val s = startMs.coerceIn(0L, origDur)
        val e = if (endMs <= 0L) origDur else endMs.coerceIn(0L, origDur)
        val trimActive = s > 20L || e < origDur - 40L
        if (trimActive && e - s < 50L) return false
        val parts = ArrayList<String>()
        if (trimActive) {
            parts.add(String.format(Locale.US, "atrim=start=%.3f:end=%.3f", s / 1000.0, e / 1000.0))
            parts.add("asetpts=PTS-STARTPTS")
        }
        for (f in Fx.values()) if (f in fx) parts.add(f.filter)
        if (parts.isEmpty()) return if (cur.orig != null) PenSoundStore.revertOriginal(app, penId) else true
        val chain = parts.joinToString(",")
        val names = Fx.values().filter { it in fx }.joinToString(",") { it.name }
        return PenSoundStore.bake(app, penId, { p ->
            p.copy(fx = names, trimStartMs = if (trimActive) s else 0L, trimEndMs = if (trimActive) e else 0L)
        }) { i, o -> "-y -i \"$i\" -vn -af \"$chain\" -c:a aac -b:a 128k \"$o\"" }
    }
}

/** نمایش شکل موج با دو دستگیرهٔ شروع و پایانِ قابل‌کشیدن. */
class WaveformView(context: Context, private val peaks: FloatArray) : View(context) {

    var start = 0f   // ۰..۱
    var end = 1f
    var onChange: (() -> Unit)? = null
    private var drag = 0  // 1 = شروع، 2 = پایان
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF90A4AE.toInt() }
    private val barOn = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF42A5F5.toInt() }
    private val dim = Paint().apply { color = 0x55000000 }
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 4f * resources.displayMetrics.density }
    private val rect = RectF()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || peaks.isEmpty()) return
        val step = w / peaks.size
        for (i in peaks.indices) {
            val x = i * step
            val frac = (i + 0.5f) / peaks.size
            val half = (peaks[i].coerceIn(0.02f, 1f)) * h * 0.45f
            rect.set(x + step * 0.15f, h / 2f - half, x + step * 0.85f, h / 2f + half)
            c.drawRoundRect(rect, step * 0.3f, step * 0.3f, if (frac in start..end) barOn else bar)
        }
        c.drawRect(0f, 0f, start * w, h, dim)
        c.drawRect(end * w, 0f, w, h, dim)
        c.drawLine(start * w, 0f, start * w, h, handle)
        c.drawLine(end * w, 0f, end * w, h, handle)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val w = width.toFloat().coerceAtLeast(1f)
        val f = (e.x / w).coerceIn(0f, 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                drag = if (abs(f - start) <= abs(f - end)) 1 else 2
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { drag = 0; return true }
        }
        val min = 0.02f
        if (drag == 1) start = f.coerceAtMost(end - min).coerceAtLeast(0f)
        else if (drag == 2) end = f.coerceAtLeast(start + min).coerceAtMost(1f)
        onChange?.invoke()
        invalidate()
        return true
    }
}

/** پنجره‌های کمکیِ صدا: برش با شکل موج، افکت، بسته‌های صدا، انتخاب منبع صدا. */
object PenSoundTools {

    private fun dp(a: AppCompatActivity, v: Int) = (v * a.resources.displayMetrics.density + 0.5f).toInt()
    private fun toast(a: AppCompatActivity, fa: String, en: String, long: Boolean = false) =
        Toast.makeText(a, AppLang.t(fa, en), if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    private fun busy(a: AppCompatActivity, fa: String, en: String): AlertDialog =
        AlertDialog.Builder(a).setMessage(AppLang.t(fa, en))
            .setView(ProgressBar(a).apply { isIndeterminate = true }).setCancelable(false).create().also { it.show() }

    /** انتخاب سند با هر نوع MIME بدون نیاز به ثبت launcher پیش از شروع صفحه. */
    fun pickDocument(a: AppCompatActivity, mimes: Array<String>, onUri: (Uri?) -> Unit) {
        val holder = arrayOfNulls<ActivityResultLauncher<Array<String>>>(1)
        val launcher = a.activityResultRegistry.register(
            "pen_sound_doc_${System.nanoTime()}", ActivityResultContracts.OpenDocument()
        ) { uri -> holder[0]?.unregister(); onUri(uri) }
        holder[0] = launcher
        try { launcher.launch(mimes) } catch (_: Throwable) {
            launcher.unregister()
            toast(a, "برنامه‌ای برای انتخاب فایل پیدا نشد", "No app found to pick a file")
        }
    }

    // ------------------------------------------------------------ برش با شکل موج

    fun showTrim(a: AppCompatActivity, penId: String, onDone: () -> Unit) {
        val cur = PenSoundStore.own(a, penId) ?: return
        // همیشه روی فایل اصلی کار می‌کنیم تا برش و افکت‌ها روی هم انباشته نشوند
        val file = File(PenSoundStore.dir(a), cur.orig ?: cur.file)
        val wait = busy(a, "در حال خواندن صدا…", "Reading the sound…")
        thread {
            val wave = PenSoundMixer.decodeWave(a, file)
            val origDur = PenSoundStore.durationOf(file)
            a.runOnUiThread {
                wait.dismiss()
                if (a.isFinishing || a.isDestroyed) return@runOnUiThread
                if (wave == null || origDur <= 0L) { toast(a, "خواندن صدا ممکن نشد", "Couldn't read the sound"); return@runOnUiThread }
                buildTrim(a, penId, cur, wave, origDur, onDone)
            }
        }
    }

    private fun buildTrim(a: AppCompatActivity, penId: String, cur: PenSound, wave: ShortArray, origDur: Long, onDone: () -> Unit) {
        val peaks = PenSoundMixer.peaks(wave, 96, 1)
        val view = WaveformView(a, peaks)
        if (cur.trimEndMs > 0L) {
            view.start = (cur.trimStartMs.toFloat() / origDur).coerceIn(0f, 0.95f)
            view.end = (cur.trimEndMs.toFloat() / origDur).coerceIn(view.start + 0.02f, 1f)
        }
        val info = TextView(a).apply { textSize = 12f; setTextColor(ThemeManager.themeColor(a, R.attr.appSecondaryText)) }
        fun upd() {
            val st = (view.start * origDur).toLong(); val en = (view.end * origDur).toLong()
            info.text = AppLang.t("از ${st / 1000.0} تا ${en / 1000.0} ثانیه  ·  مدت ${(en - st) / 1000.0} ثانیه",
                "From ${st / 1000.0} to ${en / 1000.0} s  ·  length ${(en - st) / 1000.0} s")
        }
        view.onChange = { upd() }
        upd()
        val auto = Button(a).apply {
            isAllCaps = false; textSize = 12f
            text = AppLang.t("✂ حذف خودکار سکوتِ ابتدا و انتها", "✂ Auto-trim silence at both ends")
            setOnClickListener {
                var i0 = 0; var i1 = wave.size - 1
                val th = 900
                while (i0 < i1 && abs(wave[i0].toInt()) < th) i0++
                while (i1 > i0 && abs(wave[i1].toInt()) < th) i1--
                val total = wave.size.coerceAtLeast(1)
                view.start = (i0.toFloat() / total).coerceIn(0f, 0.95f)
                view.end = ((i1 + 1).toFloat() / total).coerceIn(view.start + 0.02f, 1f)
                view.invalidate(); upd()
            }
        }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 14), dp(a, 8), dp(a, 14), dp(a, 4))
            addView(view, LinearLayout.LayoutParams(-1, dp(a, 120)))
            addView(info)
            addView(auto)
            addView(TextView(a).apply {
                textSize = 11f; setTextColor(ThemeManager.themeColor(a, R.attr.appSecondaryText))
                text = AppLang.t("دستگیره‌های سفید را بکشید. برش همیشه روی صدای اصلی انجام می‌شود (افکت‌ها حفظ می‌شوند).",
                    "Drag the white handles. Trimming always works on the original (effects are kept).")
            })
        }
        AlertDialog.Builder(a)
            .setTitle(AppLang.t("✂ برش صدا", "✂ Trim sound"))
            .setView(box)
            .setPositiveButton(AppLang.t("برش و ذخیره", "Trim and save")) { _, _ ->
                val st = (view.start * origDur).toLong()
                val en = if (view.end >= 0.999f) 0L else (view.end * origDur).toLong()
                val fx = PenSoundFx.parse(PenSoundStore.own(a, penId)?.fx ?: "")
                val w = busy(a, "در حال برش…", "Trimming…")
                thread {
                    val ok = try { PenSoundFx.render(a, penId, fx, st, en) } catch (_: Throwable) { false }
                    a.runOnUiThread {
                        w.dismiss()
                        if (ok) onDone() else toast(a, "برش ناموفق بود", "Trimming failed")
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------ افکت

    /** افکت‌ها را می‌توان روشن/خاموش و ترکیب کرد؛ هر بار از صدای اصلی ساخته می‌شود. */
    fun showFx(a: AppCompatActivity, penId: String, onDone: () -> Unit) {
        val cur = PenSoundStore.own(a, penId) ?: return
        val all = PenSoundFx.Fx.values()
        val on = PenSoundFx.parse(cur.fx)
        val checked = BooleanArray(all.size) { all[it] in on }
        AlertDialog.Builder(a)
            .setTitle(AppLang.t("🎛 افکت‌های صدا (قابل ترکیب)", "🎛 Sound effects (combinable)"))
            .setMultiChoiceItems(all.map { AppLang.t(it.fa, it.en) }.toTypedArray(), checked) { _, w, c -> checked[w] = c }
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                val sel = all.filterIndexed { i, _ -> checked[i] }.toSet()
                val now = PenSoundStore.own(a, penId) ?: return@setPositiveButton
                val w2 = busy(a, "در حال اعمال افکت…", "Applying the effects…")
                thread {
                    val ok = try { PenSoundFx.render(a, penId, sel, now.trimStartMs, now.trimEndMs) } catch (_: Throwable) { false }
                    a.runOnUiThread {
                        w2.dismiss()
                        if (ok) { onDone(); PenSoundPlayer.playOnce(a, penId) }
                        else toast(a, "اعمال افکت ناموفق بود", "Applying the effects failed")
                    }
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------ انتخاب منبع صدا (برای متن و لایه)

    /**
     * فهرست قلم‌هایی که صدای مخصوص دارند؛ [onPick] با شناسهٔ قلم، یا null برای «همان صدای پیش‌فرض (قلم)».
     */
    fun pickSoundSource(a: AppCompatActivity, title: String, onPick: (String?) -> Unit) {
        val owners = PenSoundStore.all(a).filter { it.penId != PenSoundStore.DEFAULT_ID }
        val labels = ArrayList<String>()
        labels.add(AppLang.t("↩ همان صدای قلم (بدون صدای مخصوص)", "↩ The pen's own sound (no override)"))
        for (s in owners) labels.add("🔊 ${PenSoundDialog.penTitle(s.penId)} — ${s.label}")
        if (owners.isEmpty()) toast(a, "هنوز برای هیچ قلمی صدا نگذاشته‌اید؛ ابتدا از «صدای قلم‌ها» یکی بسازید", "No pen has a sound yet; create one in “Pen sounds” first", long = true)
        AlertDialog.Builder(a).setTitle(title)
            .setItems(labels.toTypedArray()) { _, w -> onPick(if (w == 0) null else owners[w - 1].penId) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------ بسته‌های صدا

    fun showPacks(a: AppCompatActivity, onChanged: () -> Unit) {
        val packs = PenSoundStore.listPacks(a)
        val items = ArrayList<String>()
        items.add(AppLang.t("🎁 بسته‌های آمادهٔ برنامه (کودکانه، طبیعت، رادیو قدیمی)…", "🎁 Built-in packs (Kids, Nature, Old radio)…"))
        items.add(AppLang.t("💾 ذخیرهٔ صداهای فعلی به‌صورت بسته…", "💾 Save current sounds as a pack…"))
        items.add(AppLang.t("📤 ارسال همهٔ صداها (فایل zip)", "📤 Share all sounds (zip file)"))
        items.add(AppLang.t("📥 وارد کردن بسته از فایل zip", "📥 Import a pack from a zip file"))
        for (p in packs) items.add("📦 $p")
        AlertDialog.Builder(a).setTitle(AppLang.t("بسته‌های صدا", "Sound packs"))
            .setItems(items.toTypedArray()) { _, w ->
                when {
                    w == 0 -> showBuiltinPacks(a, onChanged)
                    w == 1 -> savePackDialog(a)
                    w == 2 -> sharePack(a)
                    w == 3 -> importPack(a, onChanged)
                    else -> packActions(a, packs[w - 4], onChanged)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** بسته‌های آمادهٔ درون برنامه: با یک ضربه روی همهٔ قلم‌ها اعمال می‌شود. */
    private fun showBuiltinPacks(a: AppCompatActivity, onChanged: () -> Unit) {
        val packs = PenSoundPacks.Pack.values()
        AlertDialog.Builder(a).setTitle(AppLang.t("🎁 بسته‌های آماده", "🎁 Built-in packs"))
            .setItems(packs.map { AppLang.t(it.fa, it.en) + "\n" + AppLang.t(it.descFa, it.descEn) }.toTypedArray()) { _, w ->
                val pack = packs[w]
                val opts = arrayOf(
                    AppLang.t("روی همهٔ قلم‌ها (قلم‌هایی که صدای خودشان را دارند حفظ شوند)", "For all pens (keep pens that have their own sound)"),
                    AppLang.t("جایگزینی همه (صدای مخصوص قلم‌ها پاک شود)", "Replace everything (clear pens' own sounds)")
                )
                AlertDialog.Builder(a).setTitle(AppLang.t(pack.fa, pack.en)).setItems(opts) { _, mode ->
                    val wd = busy(a, "در حال ساخت صداها…", "Creating the sounds…")
                    thread {
                        val ok = try { PenSoundPacks.apply(a, pack, mode == 1) } catch (_: Throwable) { false }
                        a.runOnUiThread {
                            wd.dismiss()
                            if (ok) {
                                toast(a, "بسته روی همهٔ قلم‌ها اعمال شد", "The pack was applied to all pens")
                                onChanged()
                                PenSoundPlayer.playOnce(a, PenSoundStore.DEFAULT_ID)
                            } else toast(a, "اعمال بسته ناموفق بود", "Applying the pack failed")
                        }
                    }
                }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
    }

    private fun savePackDialog(a: AppCompatActivity) {
        val input = android.widget.EditText(a).apply { hint = AppLang.t("نام بسته (مثلاً طبیعت)", "Pack name (e.g. Nature)") }
        AlertDialog.Builder(a).setTitle(AppLang.t("ذخیرهٔ بسته", "Save pack")).setView(input)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val name = input.text.toString()
                val w = busy(a, "در حال ذخیره…", "Saving…")
                thread {
                    val n = try { PenSoundStore.savePack(a, name) } catch (_: Throwable) { 0 }
                    a.runOnUiThread {
                        w.dismiss()
                        when {
                            n < 0 -> toast(a, "نام بسته معتبر نیست", "Invalid pack name")
                            n == 0 -> toast(a, "هنوز صدایی برای ذخیره نیست", "There are no sounds to save yet")
                            else -> toast(a, "بسته با $n صدا ذخیره شد", "Pack saved with $n sounds")
                        }
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    private fun packActions(a: AppCompatActivity, name: String, onChanged: () -> Unit) {
        val opts = arrayOf(
            AppLang.t("اعمال (قلم‌هایی که صدا دارند حفظ شوند)", "Apply (keep pens that already have sounds)"),
            AppLang.t("اعمال و جایگزینی صداهای هم‌نام", "Apply and replace matching sounds"),
            AppLang.t("ارسال این بسته", "Share this pack"),
            AppLang.t("حذف این بسته", "Delete this pack")
        )
        AlertDialog.Builder(a).setTitle("📦 $name").setItems(opts) { _, w ->
            when (w) {
                0, 1 -> {
                    val wd = busy(a, "در حال اعمال بسته…", "Applying the pack…")
                    thread {
                        val n = try { PenSoundStore.applyPack(a, name, w == 1) } catch (_: Throwable) { -1 }
                        a.runOnUiThread {
                            wd.dismiss()
                            if (n < 0) toast(a, "اعمال بسته ناموفق بود", "Applying the pack failed")
                            else { toast(a, "$n صدا وارد شد", "$n sounds imported"); onChanged() }
                        }
                    }
                }
                2 -> shareFile(a, File(a.filesDir, "pen_sound_packs/${PenSoundStore.safePackName(name)}.zip"))
                else -> AlertDialog.Builder(a).setTitle(AppLang.t("حذف بسته؟", "Delete the pack?"))
                    .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> PenSoundStore.deletePack(a, name) }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
            }
        }.setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
    }

    private fun sharePack(a: AppCompatActivity) {
        val w = busy(a, "در حال ساخت فایل…", "Building the file…")
        thread {
            var file: File? = null
            try {
                val dir = File(a.cacheDir, "share").apply { mkdirs() }
                val f = File(dir, "PenSounds_${System.currentTimeMillis()}.zip")
                val n = f.outputStream().use { PenSoundStore.exportPackZip(a, it) }
                if (n > 0) file = f else f.delete()
            } catch (_: Throwable) {}
            a.runOnUiThread {
                w.dismiss()
                val f = file
                if (f == null) toast(a, "صدایی برای ارسال نیست", "There are no sounds to share") else shareFile(a, f)
            }
        }
    }

    private fun shareFile(a: AppCompatActivity, f: File) {
        try {
            if (!f.exists()) return
            // فایل بسته‌های ذخیره‌شده از پوشهٔ خصوصی است؛ برای اشتراک ابتدا به پوشهٔ share کپی می‌شود
            val dir = File(a.cacheDir, "share").apply { mkdirs() }
            val shareCopy = if (f.parentFile?.absolutePath == dir.absolutePath) f
            else File(dir, f.name).also { f.copyTo(it, overwrite = true) }
            a.startActivity(FreeDesignStore.shareIntent(a, shareCopy))
        } catch (_: Throwable) {
            toast(a, "اشتراک‌گذاری ممکن نشد", "Sharing wasn't possible")
        }
    }

    private fun importPack(a: AppCompatActivity, onChanged: () -> Unit) {
        pickDocument(a, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) { uri ->
            if (uri == null) return@pickDocument
            val w = busy(a, "در حال وارد کردن…", "Importing…")
            thread {
                var n = -1
                var err: String? = null
                try {
                    val ins = a.contentResolver.openInputStream(uri)
                    n = if (ins == null) -1 else ins.use { PenSoundStore.importPackZip(a, it, false) }
                } catch (e: Throwable) { err = e.message }
                a.runOnUiThread {
                    w.dismiss()
                    if (n < 0) toast(a, err ?: "وارد کردن ناموفق بود", err ?: "Import failed", long = true)
                    else { toast(a, "$n صدا وارد شد", "$n sounds imported"); onChanged() }
                }
            }
        }
    }
}
