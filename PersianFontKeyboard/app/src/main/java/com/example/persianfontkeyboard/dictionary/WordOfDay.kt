package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.DailyWord
import com.example.persianfontkeyboard.DailyWordActivity
import com.example.persianfontkeyboard.DailyWordExtras
import com.example.persianfontkeyboard.IraniDabireh
import com.example.persianfontkeyboard.MainMenuStyler
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.localMeaning
import com.google.android.material.navigation.NavigationView
import kotlinx.coroutines.launch

/**
 * کارت «واژهٔ روز» زیر کارت حساب در منوی اصلی. همان واژهٔ صفحهٔ «واژهٔ روز»، اعلان و ویجت
 * ([DailyWord.today]) را با نگارش دبیرهٔ ایرانی و تلفظ نشان می‌دهد؛ لمس آن همان صفحه را باز می‌کند.
 * نمایش کارت از داخل صفحهٔ «واژهٔ روز» روشن/خاموش می‌شود.
 */
object WordOfDay {
    fun install(act: AppCompatActivity, nav: NavigationView) {
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val holder = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            tag = MainMenuStyler.HEADER_TAG
        }
        nav.addHeaderView(holder)

        val audio = AudioHelper(act)
        act.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = audio.release()
        })

        var renderedKey = ""
        fun render() {
            if (!DailyWord.showInMenu(act)) {
                holder.removeAllViews()
                holder.setPadding(0, 0, 0, 0)
                renderedKey = ""
                return
            }
            val word = DailyWord.today()
            if (renderedKey == word.key && holder.childCount > 0) return
            renderedKey = word.key

            val accent = ThemeManager.themeColor(act, R.attr.appAccent)
            val textColor = ThemeManager.themeColor(act, R.attr.appText)
            val secondary = ThemeManager.themeColor(act, R.attr.appSecondaryText)
            fun line(value: String, size: Float, color: Int) = TextView(act).apply {
                text = value
                textSize = size
                setTextColor(color)
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            }

            val title = line(11.5f, secondary).apply {
                text = AppLang.t("📅 واژهٔ روز", "📅 Word of the day") + " · " + word.script.title
            }
            val iranian = line(22f, textColor).apply {
                typeface = AncientGlyphs.baseTypeface(act)
                text = runCatching { IraniDabireh.convert(word.latin) }.getOrDefault("")
                visibility = if (text.isBlank()) View.GONE else View.VISIBLE
            }
            val pronunciation = line(14f, accent).apply {
                text = listOf(word.latin, word.phonemic).filter { it.isNotBlank() }.joinToString("  ")
            }
            val meaning = line(12.5f, textColor).apply { text = word.localMeaning }

            var entity = DailyWordExtras.fallback(word)
            val speak = TextView(act).apply {
                text = "🔊"
                textSize = 20f
                gravity = Gravity.CENTER
                minWidth = dp(44)
                minHeight = dp(44)
                contentDescription = AppLang.t("پخش تلفظ", "Play pronunciation")
                setOnClickListener {
                    audio.playWord(entity, { msg -> Toast.makeText(act, msg, Toast.LENGTH_LONG).show() })
                }
            }
            val info = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(title)
                addView(iranian)
                addView(pronunciation)
                addView(meaning)
            }
            val card = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = AppLang.layoutDirection
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(ColorUtils.compositeColors(ColorUtils.setAlphaComponent(accent, 16), ThemeManager.themeColor(act, R.attr.appSurface)))
                    setStroke(dp(1), ColorUtils.setAlphaComponent(accent, 90))
                }
                addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                addView(speak)
                setOnClickListener {
                    (act.findViewById<DrawerLayout>(R.id.drawerLayout))?.closeDrawer(nav)
                    act.startActivity(Intent(act, DailyWordActivity::class.java))
                }
            }
            holder.removeAllViews()
            holder.setPadding(dp(12), dp(8), dp(12), 0)
            holder.addView(card, LinearLayout.LayoutParams(-1, -2))

            // نگارش ایرانیِ ثبت‌شده در فرهنگ (اگر باشد) و صدای ضبط‌شده جایگزین نسخهٔ خودکار می‌شوند
            act.lifecycleScope.launch {
                runSafely { DailyWordExtras.load(act, word) }.getOrNull()?.let { found ->
                    entity = found
                    val saved = DailyWordExtras.iranianOf(found)
                    if (saved.isNotBlank()) {
                        iranian.text = saved
                        iranian.visibility = View.VISIBLE
                    }
                }
            }
        }

        render()
        act.findViewById<DrawerLayout>(R.id.drawerLayout)?.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerStateChanged(newState: Int) {
                if (newState != DrawerLayout.STATE_IDLE) render()
            }
        })
    }
}
