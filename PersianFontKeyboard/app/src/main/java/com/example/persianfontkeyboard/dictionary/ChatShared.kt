package com.example.persianfontkeyboard.dictionary

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.BackgroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.EmojiText
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.translate.WordHighlight
import java.io.File
import java.lang.ref.WeakReference

/** بخش‌های مشترک سه گفتگو: تالار آفلاین، تالار عمومی و پیام‌های ذخیره‌شده. */

/** منوی «نگه‌داشتن دکمهٔ ارسال» مثل تلگرام: کارت کوچکی درست بالای دکمه. */
object SendHoldMenu {
    class Item(val label: String, val action: () -> Unit)

    fun show(act: Activity, anchor: View, items: List<Item>) {
        if (act.isFinishing) return
        anchor.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val dlg = Dialog(act, android.R.style.Theme_Translucent_NoTitleBar)
        val root = FrameLayout(act).apply {
            setBackgroundColor(0x66000000)
            setOnClickListener { dlg.dismiss() }
        }
        val list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        for (item in items) {
            list.addView(TextView(act).apply {
                text = item.label
                textSize = 15f
                setTextColor(TextColorManager.getColor(act))
                textDirection = AppLang.textDirection
                minWidth = dp(230)
                setPadding(dp(18), dp(13), dp(18), dp(13))
                setOnClickListener { dlg.dismiss(); item.action() }
            }, LinearLayout.LayoutParams(-1, -2))
        }
        val card = ScrollView(act).apply {
            background = GradientDrawable().apply {
                setColor(ThemeManager.themeColor(act, R.attr.appSurface))
                cornerRadius = dp(16).toFloat()
            }
            elevation = dp(8).toFloat()
            addView(list)
        }
        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val screen = act.resources.displayMetrics
        val onRight = loc[0] + anchor.width / 2 > screen.widthPixels / 2
        root.addView(card, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or (if (onRight) Gravity.RIGHT else Gravity.LEFT)).apply {
            leftMargin = dp(12)
            rightMargin = dp(12)
            bottomMargin = (act.window.decorView.height - loc[1] + dp(8)).coerceAtLeast(dp(72))
        })
        dlg.setContentView(root)
        dlg.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        dlg.show()
    }
}

/** «خواندن با صدا» با هایلایت کلمه (همان رفتار تالار آفلاین). */
class ChatSpeaker(private val act: Activity) {
    private class Target(val tv: WeakReference<TextView>, val raw: String, val base: () -> CharSequence)

    private val targets = HashMap<String, Target>()
    private var current: String? = null
    private var word = -1

    fun bind(id: String, tv: TextView, raw: String, base: () -> CharSequence) {
        targets[id] = Target(WeakReference(tv), raw, base)
        if (current == id) paint()
    }

    /** آیکون بلندگوی زیر متن پیام. */
    fun icon(id: String, tint: Int): ImageView = ImageView(act).apply {
        val d = act.resources.displayMetrics.density
        setImageResource(R.drawable.ic_btn_speak)
        imageTintList = ColorStateList.valueOf(tint)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val p = (6 * d).toInt()
        setPadding(p, p, p, p)
        contentDescription = AppLang.t("خواندن با صدا", "Read aloud")
        layoutParams = LinearLayout.LayoutParams((34 * d).toInt(), (34 * d).toInt())
        setOnClickListener { toggle(id) }
    }

    fun toggle(id: String) {
        if (current == id) {
            SpeechQuick.stop()
            restore()
            return
        }
        restore()
        val t = targets[id] ?: return
        current = id
        word = -1
        SpeechQuick.speakHighlighted(
            act, t.raw,
            onWord = { i -> if (current == id) { word = i; paint() } },
            onEnd = { if (current == id) restore() }
        )
    }

    private fun paint() {
        val t = targets[current ?: return] ?: return
        val tv = t.tv.get() ?: return
        val r = WordHighlight.wordRanges(t.raw).getOrNull(word) ?: return
        val sb = SpannableStringBuilder(t.base())
        if (r[1] <= sb.length) {
            val c = (tv.currentTextColor and 0x00FFFFFF) or 0x55000000
            sb.setSpan(BackgroundColorSpan(c), r[0], r[1], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        EmojiText.setText(tv, sb)
    }

    private fun restore() {
        val t = targets[current ?: return]
        current = null
        word = -1
        t?.tv?.get()?.let { EmojiText.setText(it, t.base()) }
    }

    fun release() {
        if (current != null) SpeechQuick.stop()
        current = null
        targets.clear()
    }
}

/**
 * داده‌های محلی «پیام‌های ذخیره‌شده»: پیوست‌ها (عکس، فیلم، فایل، وویس و …) و واکنش‌ها.
 * فقط روی همین گوشی می‌مانند؛ متن‌ها همچنان با حساب کاربر همگام می‌شوند.
 */
object SavedLocal {
    private const val PREFIX = "saved_local"

    /** هر حساب فایل خودش را دارد تا پیوست‌های یک کاربر برای حساب دیگرِ همین گوشی دیده نشود. */
    private fun file(c: Context) = File(
        c.applicationContext.filesDir, "${PREFIX}_${AuthRepository.currentUser()?.uid.orEmpty()}.jsonl"
    )
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("saved_local", Context.MODE_PRIVATE)

    @Synchronized
    fun all(c: Context): List<OfflineMsg> = read(file(c))

    private fun read(f: File): List<OfflineMsg> = try {
        if (!f.exists()) emptyList() else {
            val now = System.currentTimeMillis()
            f.readLines(Charsets.UTF_8).mapNotNull { OfflineTalarProtocol.decode(it.toByteArray(Charsets.UTF_8), now) }
        }
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    private fun write(c: Context, list: List<OfflineMsg>) {
        try {
            // اول فایل موقت، تا بسته شدن ناگهانی برنامه فهرست قبلی را خراب نکند
            val f = file(c)
            val tmp = File(f.path + ".tmp")
            tmp.writeText(list.joinToString("") { String(OfflineTalarProtocol.encode(it), Charsets.UTF_8) + "\n" }, Charsets.UTF_8)
            if (!tmp.renameTo(f)) tmp.delete()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun add(c: Context, senderId: String, text: String, att: OfflineAttach): Boolean {
        val m = OfflineTalarProtocol.newMessage(senderId, "", text, System.currentTimeMillis(), att = att) ?: return false
        write(c, all(c) + m)
        return true
    }

    @Synchronized
    fun remove(c: Context, id: String) = write(c, all(c).filter { it.id != id })

    /** پیوست‌های همهٔ حساب‌ها، تا پاک‌سازی حافظه فایل حساب دیگر را حذف نکند. */
    @Synchronized
    fun referencedFileIds(c: Context): Set<String> =
        c.applicationContext.filesDir.listFiles { f -> f.name.startsWith(PREFIX) && f.name.endsWith(".jsonl") }
            .orEmpty().flatMap { read(it) }.mapNotNull { m -> m.att?.fid?.takeIf { it.isNotEmpty() } }.toSet()

    /** واکنش‌ها به شکل «ثابت|متحرک». */
    fun reaction(c: Context, id: String): Pair<String, String> {
        val v = prefs(c).getString("r_$id", "").orEmpty()
        return v.substringBefore('|') to v.substringAfter('|', "")
    }

    fun setReaction(c: Context, id: String, fixed: String, anim: String) {
        val e = prefs(c).edit()
        if (fixed.isEmpty() && anim.isEmpty()) e.remove("r_$id") else e.putString("r_$id", "$fixed|$anim")
        e.apply()
    }
}
