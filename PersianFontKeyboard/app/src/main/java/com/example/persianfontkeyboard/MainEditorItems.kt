package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.Spanned
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * مدیریت چیزهایی که از «طراحی آزاد» به ویرایشگر اصلی فرستاده می‌شوند و حذف‌کردنشان:
 *
 *  ▪ متن مستقل (بلوک متنِ با قلم)
 *  ▪ کل طراحی (بلوک طراحی)
 *  ▪ صدای قلم‌ها (صدای درج و صدای زمینه)
 *  ▪ پس‌زمینهٔ آماده (و جلوه‌اش)
 *
 * با نگه‌داشتن انگشت روی هر بلوک در ویرایشگر اصلی، منوی حذف/تبدیل باز می‌شود.
 * نصب این رفتار از [BrushTextEditor.attach] انجام می‌شود، پس برای هر ویرایشگری که بلوک می‌گیرد خودکار فعال است.
 */
object MainEditorItems {

    private const val PREFS = "app_prefs"
    private const val KEY_SOUND_MUTED = "main_editor_pen_sound_muted"
    private const val KEY_HINT_COUNT = "main_editor_block_hint_count"
    private const val MAX_HINTS = 3
    private const val ORPHAN_AGE_MS = 7L * 24 * 60 * 60 * 1000

    private class Hit(val brush: BrushTextBlockSpan?, val design: DesignBlockSpan?) {
        val span: Any get() = brush ?: design!!
    }

    private val handler = Handler(Looper.getMainLooper())
    private val installed = java.util.WeakHashMap<TextView, Boolean>()
    @Volatile private var purged = false

    // ------------------------------------------------------------ صدای قلم در ویرایشگر اصلی

    /** آیا صدای قلم‌ها در ویرایشگر اصلی بی‌صدا شده است؟ (صدای خود طراحی آزاد را عوض نمی‌کند.) */
    fun isSoundMuted(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SOUND_MUTED, false)

    fun setSoundMuted(ctx: Context, muted: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SOUND_MUTED, muted).apply()
        if (muted) try { PenSoundPlayer.stopAll() } catch (_: Throwable) {}
    }

    // ------------------------------------------------------------ نصب

    /** نگه‌داشتن روی بلوک ← منوی حذف/تبدیل. چند بار صدا زدن بی‌اثر است. */
    @Suppress("ClickableViewAccessibility")
    fun install(edit: TextView) {
        if (installed.containsKey(edit)) return
        installed[edit] = true
        purgeOrphans(edit)

        val slop = ViewConfiguration.get(edit.context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var pending: Hit? = null
        val fire = Runnable {
            val hit = pending ?: return@Runnable
            pending = null
            // جلوی انتخاب‌شدن متن زیر بلوک (نگه‌داشتنِ معمولیِ ویرایشگر) گرفته می‌شود
            edit.cancelLongPress()
            edit.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            showBlockActions(edit, hit)
        }
        edit.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    handler.removeCallbacks(fire)
                    pending = hitAt(edit, ev.x, ev.y)
                    if (pending != null) handler.postDelayed(fire, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    if (pending != null && hypot(ev.x - downX, ev.y - downY) > slop) {
                        handler.removeCallbacks(fire)
                        pending = null
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(fire)
                    pending = null
                }
            }
            false // بقیهٔ رفتار ویرایشگر (مکان‌نما، اسکرول…) دست‌نخورده می‌ماند
        }
    }

    /** یک یادآوری کوتاه (چند بار اول) که بلوک با نگه‌داشتن قابل حذف است. */
    fun hintOnce(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val n = p.getInt(KEY_HINT_COUNT, 0)
        if (n >= MAX_HINTS) return
        p.edit().putInt(KEY_HINT_COUNT, n + 1).apply()
        Toast.makeText(
            ctx,
            AppLang.t("برای حذف یا تبدیل به متن ساده، انگشت را روی آن نگه دارید", "To delete it or turn it into plain text, press and hold it"),
            Toast.LENGTH_LONG
        ).show()
    }

    // ------------------------------------------------------------ پیدا کردن بلوکِ زیر انگشت

    private fun hitAt(edit: TextView, x: Float, y: Float): Hit? {
        val e = edit.text as? Spanned ?: return null
        val layout = edit.layout ?: return null
        val lx = x - edit.totalPaddingLeft + edit.scrollX
        val ly = y - edit.totalPaddingTop + edit.scrollY
        if (ly < 0f || ly > layout.height) return null
        val line = layout.getLineForVertical(ly.toInt())
        val ls = layout.getLineStart(line)
        val le = layout.getLineEnd(line)

        fun covers(st: Int, en: Int): Boolean {
            if (st < ls || st >= le || en <= st) return false
            val x1 = layout.getPrimaryHorizontal(st)
            val x2 = layout.getPrimaryHorizontal(min(en, le))
            return lx >= min(x1, x2) && lx <= max(x1, x2)
        }

        for (s in e.getSpans(ls, le, BrushTextBlockSpan::class.java)) {
            if (covers(e.getSpanStart(s), e.getSpanEnd(s))) return Hit(s, null)
        }
        for (s in e.getSpans(ls, le, DesignBlockSpan::class.java)) {
            if (covers(e.getSpanStart(s), e.getSpanEnd(s))) return Hit(null, s)
        }
        return null
    }

    private fun allBlocks(edit: TextView): List<Hit> {
        val e = edit.text as? Spanned ?: return emptyList()
        val out = ArrayList<Pair<Int, Hit>>()
        for (s in e.getSpans(0, e.length, BrushTextBlockSpan::class.java)) out.add(e.getSpanStart(s) to Hit(s, null))
        for (s in e.getSpans(0, e.length, DesignBlockSpan::class.java)) out.add(e.getSpanStart(s) to Hit(null, s))
        return out.sortedBy { it.first }.map { it.second }
    }

    // ------------------------------------------------------------ منوی کارها

    private fun showBlockActions(edit: TextView, hit: Hit) {
        val ctx = edit.context
        val isDesign = hit.design != null
        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()

        labels.add(
            if (isDesign) AppLang.t("حذف این طراحی از ویرایشگر", "Delete this design from the editor")
            else AppLang.t("حذف این متن (همراه با نوشته‌اش)", "Delete this text (with its characters)")
        )
        actions.add {
            if (deleteBlock(edit, hit.span)) {
                Toast.makeText(ctx, AppLang.t("حذف شد", "Deleted"), Toast.LENGTH_SHORT).show()
            }
        }

        hit.brush?.let { b ->
            labels.add(AppLang.t("تبدیل به متن ساده (نوشته می‌ماند؛ قلم و افکت برداشته می‌شود)", "Turn into plain text (keeps the characters; removes the pen and effects)"))
            actions.add { removeBlockKeepText(edit, b) }
        }

        val n = allBlocks(edit).size
        if (n > 1) {
            labels.add(AppLang.t("حذف همهٔ موارد طراحی آزاد ($n مورد)", "Delete all Free Design items ($n items)"))
            actions.add {
                AlertDialog.Builder(ctx)
                    .setTitle(AppLang.t("حذف همهٔ موارد", "Delete all items"))
                    .setMessage(AppLang.t("همهٔ متن‌ها و طراحی‌های فرستاده‌شده از طراحی آزاد از ویرایشگر حذف شوند؟", "Delete all texts and designs sent from Free Design from the editor?"))
                    .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                        for (h in allBlocks(edit).reversed()) deleteBlock(edit, h.span)
                        Toast.makeText(ctx, AppLang.t("حذف شد", "Deleted"), Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showPersian()
            }
        }

        val muted = isSoundMuted(ctx)
        labels.add(
            if (muted) AppLang.t("روشن‌کردن دوبارهٔ صدای قلم در ویرایشگر اصلی", "Turn the pen sound back on in the main editor")
            else AppLang.t("حذف صدای قلم از ویرایشگر اصلی (بی‌صدا)", "Remove the pen sound from the main editor (mute)")
        )
        actions.add {
            setSoundMuted(ctx, !muted)
            BrushTextEditor.kick(edit)
            Toast.makeText(
                ctx,
                if (muted) AppLang.t("صدای قلم در ویرایشگر اصلی روشن شد", "Pen sound is on in the main editor")
                else AppLang.t("صدای قلم از ویرایشگر اصلی حذف شد", "Pen sound was removed from the main editor"),
                Toast.LENGTH_SHORT
            ).show()
        }

        if (KeyboardBackgroundManager.hasBackground(ctx)) {
            labels.add(AppLang.t("حذف پس‌زمینهٔ ویرایشگر اصلی", "Remove the main editor background"))
            actions.add {
                KeyboardBackgroundManager.removeMainEditorBackground(ctx)
                reapplyBackground(edit)
                Toast.makeText(ctx, AppLang.t("پس‌زمینه حذف شد", "The background was removed"), Toast.LENGTH_SHORT).show()
            }
        }

        AlertDialog.Builder(ctx)
            .setTitle(
                if (isDesign) AppLang.t("طراحی آزاد (کل طراحی)", "Free Design (whole design)")
                else AppLang.t("متن مستقل از طراحی آزاد", "Independent text from Free Design")
            )
            .setItems(labels.toTypedArray()) { _, which -> actions[which]() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    // ------------------------------------------------------------ حذف

    /** بلوک را همراه نویسه‌هایش (برای طراحی: نویسهٔ جایگاه) از ویرایشگر حذف می‌کند. */
    private fun deleteBlock(edit: TextView, span: Any): Boolean {
        val e = edit.text as? Editable ?: return false
        val st = e.getSpanStart(span)
        val en = e.getSpanEnd(span)
        if (st < 0 || en <= st) return false
        e.delete(st, en)
        (edit as? EditText)?.setSelection(st.coerceIn(0, e.length))
        afterChange(edit)
        return true
    }

    /** فقط قلم/افکت برداشته می‌شود و نوشته به‌صورت متن ساده می‌ماند. */
    private fun removeBlockKeepText(edit: TextView, span: BrushTextBlockSpan) {
        val e = edit.text as? Editable ?: return
        if (e.getSpanStart(span) < 0) return
        e.removeSpan(span)
        afterChange(edit)
        Toast.makeText(edit.context, AppLang.t("به متن ساده تبدیل شد", "Turned into plain text"), Toast.LENGTH_SHORT).show()
    }

    private fun afterChange(edit: TextView) {
        edit.invalidate()
        edit.requestLayout()
        // همگام‌سازی فوری صدای زمینه: با رفتن بلوک، صدای قلمش هم قطع می‌شود
        BrushTextEditor.kick(edit)
    }

    private fun activityOf(ctx: Context): Activity? {
        var c: Context? = ctx
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    /** پس‌زمینهٔ ویرایشگر اصلی را همین لحظه با وضعیت فعلی هماهنگ می‌کند (بعد از حذف، به حالت اول برمی‌گردد). */
    private fun reapplyBackground(edit: TextView) {
        val act = activityOf(edit.context) ?: return
        val views = listOfNotNull<View>(act.findViewById(R.id.textScrollView), act.findViewById(R.id.customKeyboard))
        KeyboardBackgroundManager.apply(act, *views.toTypedArray())
        KeyboardBackgroundManager.applyWholeApp(act)
    }

    // ------------------------------------------------------------ پاک‌سازی فایل‌های طراحیِ حذف‌شده

    /**
     * پوشهٔ طراحی‌هایی که دیگر در متن نیستند (مثلاً بلوکشان حذف شده) و بیش از ۷ روز از آخرین تغییرشان گذشته پاک می‌شود.
     * مهلت ۷ روزه برای این است که طراحیِ تازه‌فرستاده‌شده یا پیش‌نویس هرگز ناخواسته پاک نشود. فقط یک بار در هر اجرا.
     */
    private fun purgeOrphans(edit: TextView) {
        if (purged) return
        purged = true
        val ctx = edit.context.applicationContext
        val used = HashSet<String>()
        (edit.text as? Spanned)?.let { e ->
            for (s in e.getSpans(0, e.length, DesignBlockSpan::class.java)) used.add(s.id.filter { it.isLetterOrDigit() })
        }
        Thread {
            try {
                val root = File(ctx.filesDir, "design_blocks")
                val now = System.currentTimeMillis()
                root.listFiles()?.forEach { d ->
                    if (d.isDirectory && d.name !in used && now - d.lastModified() > ORPHAN_AGE_MS) d.deleteRecursively()
                }
            } catch (_: Exception) {
            }
        }.start()
    }
}
