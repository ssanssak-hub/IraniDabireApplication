package com.example.persianfontkeyboard.dictionary

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.widget.RemoteViews
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.HomeWidgetKind
import com.example.persianfontkeyboard.HomeWidgetSettings

/**
 * ویجت «واژهٔ روز» از فرهنگ واژگان: هر روز یک واژه از علاقه‌مندی‌ها (اگر داشته باشید) یا همهٔ دیکشنری‌ها.
 * واژه با فونت برنامه/دیکشنری به‌صورت تصویر کشیده می‌شود (RemoteViews فونت سفارشی ندارد).
 */
class DictionaryWordWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_SPEAK = "com.example.persianfontkeyboard.DICT_WIDGET_SPEAK"
        private const val EXTRA_WORD_ID = "word_id"
    }

    /** دکمهٔ 🔊 ویجت: صدای ضبط‌شده یا تلفظ ماشینی همان واژه‌ای که روی ویجت است. */
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_SPEAK) {
            val wordId = intent.getStringExtra(EXTRA_WORD_ID).orEmpty()
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val w = DictionaryRepository.get(context).word(wordId)
                    if (w == null) pending.finish() else WordSpeaker.speakThen(context, w) { pending.finish() }
                } catch (e: Exception) {
                    pending.finish()
                }
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = DictionaryRepository.get(context)
                repo.ensureSeeded()
                val favs = repo.favoriteIds()
                // منبع واژه از «ویجت صفحه اصلی» (اول علاقه‌مندی‌ها / همهٔ واژه‌ها)
                val favFirst = HomeWidgetSettings.dictSource(context) == HomeWidgetSettings.DictSource.FAVORITES_FIRST
                var pool = if (favFirst && favs.isNotEmpty()) repo.search("", "", "", "", 2000, 0, favOnly = true) else emptyList()
                if (pool.isEmpty()) pool = repo.search("", "", "", "", 2000, 0).filter { it.farsi.isNotBlank() }
                val day = System.currentTimeMillis() / (24L * 60 * 60 * 1000)
                val word = if (pool.isEmpty()) null else pool[(day % pool.size).toInt()]
                val fonts = repo.dictionaryFonts()
                for (id in ids) manager.updateAppWidget(id, build(context, id, word, fonts))
            } finally {
                pending.finish()
            }
        }
    }

    private fun build(c: Context, widgetId: Int, w: WordEntity?, fonts: Map<String, String>): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_dictionary_word)
        // ظاهر و گزینه‌ها از «ویجت صفحه اصلی» (منوی اصلی) می‌آید
        val pal = HomeWidgetSettings.palette(c, HomeWidgetKind.DICTIONARY)
        val scale = HomeWidgetSettings.textSize(c).scale
        val showMeaning = HomeWidgetSettings.showMeaning(c)
        v.setInt(R.id.widget_root, "setBackgroundResource", pal.bgRes)
        v.setTextColor(R.id.widget_title, pal.secondary)
        v.setTextColor(R.id.widget_farsi, pal.primary)
        v.setTextColor(R.id.widget_phonetic, pal.secondary)
        v.setTextViewTextSize(R.id.widget_title, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * scale)
        v.setTextViewTextSize(R.id.widget_farsi, android.util.TypedValue.COMPLEX_UNIT_SP, 16f * scale)
        v.setTextViewTextSize(R.id.widget_phonetic, android.util.TypedValue.COMPLEX_UNIT_SP, 12f * scale)
        // متن‌های ثابت ویجت را از زبان برنامه می‌گیریم (نه زبان سیستم گوشی)
        v.setTextViewText(R.id.widget_title, AppLang.t("واژهٔ روز · فرهنگ واژگان", "Word of the day · Dictionary"))
        v.setContentDescription(R.id.widget_term, AppLang.t("واژه", "Word"))
        v.setContentDescription(R.id.widget_iranian, AppLang.t("نگارش با دبیرهٔ ایرانی", "Write with Iranian script"))
        v.setContentDescription(R.id.widget_speak, AppLang.t("پخش تلفظ", "Play pronunciation"))
        if (w == null) {
            v.setTextViewText(R.id.widget_farsi, AppLang.t("هنوز واژه‌ای در فرهنگ واژگان نیست", "There is no word in the Dictionary yet"))
            v.setTextViewText(R.id.widget_phonetic, "")
            v.setViewVisibility(R.id.widget_iranian, android.view.View.GONE)
            v.setViewVisibility(R.id.widget_speak, android.view.View.GONE)
            v.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    c, widgetId, Intent(c, DictionaryHubActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            return v
        }
        val base = AncientGlyphs.baseTypeface(c) ?: Typeface.DEFAULT
        val tf = FontResolver.forWord(c, w, fonts[w.dictionaryId], base)
        v.setImageViewBitmap(R.id.widget_term, termBitmap(w.term, tf, WordFormat.isRtl(w), pal.glyph))
        v.setTextViewText(R.id.widget_farsi, w.farsi.ifBlank { w.english })
        v.setTextViewText(R.id.widget_phonetic, w.phonetic)
        v.setViewVisibility(R.id.widget_farsi, if (showMeaning) android.view.View.VISIBLE else android.view.View.GONE)
        v.setViewVisibility(R.id.widget_phonetic, if (showMeaning) android.view.View.VISIBLE else android.view.View.GONE)

        // نگارش دبیرهٔ ایرانی: همیشه با فونت پیش‌فرض برنامه (به‌صورت تصویر)
        if (w.showIranian && w.iranianWriting.isNotBlank() && HomeWidgetSettings.showIranian(c)) {
            v.setImageViewBitmap(R.id.widget_iranian, iranianBitmap(w.iranianWriting, base, pal.glyph))
            v.setViewVisibility(R.id.widget_iranian, android.view.View.VISIBLE)
        } else {
            v.setViewVisibility(R.id.widget_iranian, android.view.View.GONE)
        }

        // دکمهٔ تلفظ: 🔊 صدای واقعی، 🔈 تلفظ ماشینی (اگر آوانگاری یا ترجمه دارد)
        val real = w.audioPath.isNotBlank() || w.audioUrl.startsWith("https://")
        if (HomeWidgetSettings.showSpeak(c) && (real || w.phonetic.isNotBlank() || w.farsi.isNotBlank())) {
            v.setViewVisibility(R.id.widget_speak, android.view.View.VISIBLE)
            v.setTextViewText(R.id.widget_speak, if (real) "🔊" else "🔈")
            v.setOnClickPendingIntent(
                R.id.widget_speak,
                PendingIntent.getBroadcast(
                    c, widgetId + 100_000,
                    Intent(c, DictionaryWordWidget::class.java).setAction(ACTION_SPEAK).putExtra(EXTRA_WORD_ID, w.id),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        } else {
            v.setViewVisibility(R.id.widget_speak, android.view.View.GONE)
        }
        v.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(
                c, widgetId,
                Intent(c, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        return v
    }

    private fun iranianBitmap(text: String, tf: Typeface, textColor: Int): Bitmap {
        val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            color = textColor
            textSize = 64f
        }
        val width = 900
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setIncludePad(false)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        val bmp = Bitmap.createBitmap(width, layout.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        layout.draw(Canvas(bmp))
        return bmp
    }

    private fun termBitmap(text: String, tf: Typeface, rtl: Boolean, textColor: Int): Bitmap {
        val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            color = textColor
            textSize = 120f
        }
        val width = 900
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
            .setIncludePad(false)
            .build()
        val bmp = Bitmap.createBitmap(width, layout.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        layout.draw(Canvas(bmp))
        return bmp
    }
}
