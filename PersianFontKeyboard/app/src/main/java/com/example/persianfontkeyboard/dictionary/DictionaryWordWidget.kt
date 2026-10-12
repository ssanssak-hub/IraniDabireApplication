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

/**
 * ویجت «واژهٔ روز» از فرهنگ واژگان: هر روز یک واژه از علاقه‌مندی‌ها (اگر داشته باشید) یا همهٔ دیکشنری‌ها.
 * واژه با فونت برنامه/دیکشنری به‌صورت تصویر کشیده می‌شود (RemoteViews فونت سفارشی ندارد).
 */
class DictionaryWordWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = DictionaryRepository.get(context)
                repo.ensureSeeded()
                val favs = repo.favoriteIds()
                var pool = if (favs.isNotEmpty()) repo.search("", "", "", "", 2000, 0, favOnly = true) else emptyList()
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
        if (w == null) {
            v.setTextViewText(R.id.widget_farsi, "هنوز واژه‌ای در فرهنگ واژگان نیست")
            v.setTextViewText(R.id.widget_phonetic, "")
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
        v.setImageViewBitmap(R.id.widget_term, termBitmap(w.term, tf, WordFormat.isRtl(w)))
        v.setTextViewText(R.id.widget_farsi, w.farsi.ifBlank { w.english })
        v.setTextViewText(R.id.widget_phonetic, w.phonetic)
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

    private fun termBitmap(text: String, tf: Typeface, rtl: Boolean): Bitmap {
        val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            color = Color.WHITE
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
