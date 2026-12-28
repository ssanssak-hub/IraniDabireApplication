package com.example.persianfontkeyboard

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.WordEntity
import kotlinx.coroutines.launch

/**
 * صفحهٔ «واژهٔ روز»: واژه‌ی امروز با شکل دبیره، آوانویسی و معنی،
 * افزودن به کارت‌های مرور، و روشن/خاموش‌کردن اعلان روزانه.
 * اعلان و ویجت هم با لمس به همین صفحه می‌آیند.
 */
class DailyWordActivity : AppCompatActivity() {

    private var glyphTypeface: Typeface = Typeface.DEFAULT
    private lateinit var content: LinearLayout
    private lateinit var notifySwitch: SwitchCompat
    private var ignoreSwitch = false
    private val audio by lazy { AudioHelper(this) }
    private lateinit var extrasBox: LinearLayout

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun textColor(): Int = TextColorManager.getColor(this)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                DailyWord.setNotifyEnabled(this, true)
                Toast.makeText(this, AppLang.t("اعلان روزانه روشن شد (ساعت ۹ صبح)", "Daily notification turned on (9 AM)"), Toast.LENGTH_LONG).show()
            } else {
                setSwitch(false)
                Toast.makeText(this, AppLang.t("بدون اجازهٔ اعلان، اعلان روزانه روشن نمی‌شود", "Without notification permission, the daily notification can't be turned on"), Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        glyphTypeface = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        bar.addView(
            ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                setBackgroundResource(android.R.color.transparent)
                contentDescription = AppLang.t("بازگشت", "Back")
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = AppLang.t("واژهٔ روز", "Word of the day")
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(20))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.DAILY_WORD)
        com.example.persianfontkeyboard.wordgame.data.WordMarks.preload(this)

        build()
    }

    private fun label(text: String, sizeSp: Float, bold: Boolean = false, center: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(textColor())
            textDirection = AppLang.textDirection
            setLineSpacing(0f, 1.2f)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
            if (center) gravity = Gravity.CENTER_HORIZONTAL
        }

    private fun params(top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(top) }

    private fun accentButton(text: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(color(R.attr.appOnAccent))
            backgroundTintList = ColorStateList.valueOf(color(R.attr.appAccent))
            setOnClickListener { onClick() }
        }

    private fun setSwitch(on: Boolean) {
        ignoreSwitch = true
        notifySwitch.isChecked = on
        ignoreSwitch = false
    }

    private fun renderExtras(e: WordEntity, loaded: Boolean) {
        extrasBox.removeAllViews()
        val iranian = DailyWordExtras.iranianOf(e)
        if (iranian.isNotBlank()) {
            extrasBox.addView(label(AppLang.t("نگارش با دبیرهٔ ایرانی", "Writing in Iranian script"), 11.5f, center = true), params())
            extrasBox.addView(
                TextView(this).apply {
                    text = iranian
                    typeface = glyphTypeface
                    textSize = 30f
                    setTextColor(textColor())
                    gravity = Gravity.CENTER
                    textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
                    setBackgroundColor(color(R.attr.appSurface))
                    setPadding(dp(10), dp(14), dp(10), dp(14))
                },
                params(4)
            )
        } else if (loaded) {
            extrasBox.addView(
                label(AppLang.t("نگارش دبیرهٔ ایرانی این واژه هنوز ثبت نشده؛ می‌توانید آن را در فرهنگ واژگان به همین واژه اضافه کنید.", "The Iranian-script writing of this word isn't recorded yet; you can add it to this word in the dictionary."), 10.5f, center = true),
                params()
            )
        }
        val real = audio.hasVoice(e)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(
            accentButton(if (real) AppLang.t("🔊 پخش تلفظ", "🔊 Play pronunciation") else AppLang.t("🔈 تلفظ تقریبی", "🔈 Approximate pronunciation")) {
                audio.playWord(e, { Toast.makeText(this, it, Toast.LENGTH_LONG).show() })
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            accentButton(AppLang.t("🐢 آهسته", "🐢 Slow")) {
                audio.playWord(e, { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }, slow = true)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        extrasBox.addView(row, params(8))
    }

    override fun onDestroy() {
        audio.release()
        super.onDestroy()
    }

    private fun build() {
        content.removeAllViews()
        val word = DailyWord.today()
        val glyph = word.converted()

        content.addView(label(word.script.title, 12.5f, center = true), params())

        content.addView(
            TextView(this).apply {
                text = glyph
                typeface = glyphTypeface
                textSize = 52f
                setTextColor(textColor())
                gravity = Gravity.CENTER
                textDirection = if (word.script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                setBackgroundColor(color(R.attr.appSurface))
                setPadding(dp(10), dp(26), dp(10), dp(26))
            },
            params(8)
        )
        content.addView(label(word.latin, 18f, bold = true, center = true), params(12))
        content.addView(label(word.localMeaning, 14f, center = true), params(4))
        // دست‌خط واژه (اگر ثبت شده باشد) زیر خود واژه
        val hwHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(hwHolder, params(10))
        com.example.persianfontkeyboard.handwriting.HandwritingUi.fillText(
            this, hwHolder, listOf(glyph, word.latin),
            com.example.persianfontkeyboard.handwriting.HandwritingSettings.Place.DAILY, 110, tryWords = false
        )
        content.addView(com.example.persianfontkeyboard.wordgame.ui.MarkWidgets.selfCheckRow(this, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_DAILY, word.script.title, glyph), params(12))

        // صدا و نگارش دبیرهٔ ایرانی (از فرهنگ واژگان)
        extrasBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(extrasBox, params(10))
        renderExtras(DailyWordExtras.fallback(word), loaded = false)
        lifecycleScope.launch {
            val e = try { DailyWordExtras.load(this@DailyWordActivity, word) } catch (ex: Exception) { null }
            renderExtras(e ?: DailyWordExtras.fallback(word), loaded = true)
        }

        val fav = accentButton("") {}
        fun refreshFav() {
            val isFav = WordFavorites.get(this, word.script).contains(word.key)
            fav.text = if (isFav) AppLang.t("از کارت‌های مرور حذف شود", "Remove from review cards") else AppLang.t("افزودن به کارت‌های مرور", "Add to review cards")
        }
        fav.setOnClickListener {
            val now = WordFavorites.toggle(this, word)
            refreshFav()
            Toast.makeText(
                this,
                if (now) AppLang.t("به علاقه‌مندی‌ها و کارت‌های مرور افزوده شد", "Added to favorites and review cards") else AppLang.t("از علاقه‌مندی‌ها حذف شد", "Removed from favorites"),
                Toast.LENGTH_SHORT
            ).show()
        }
        refreshFav()
        content.addView(fav, params(16))

        content.addView(accentButton(AppLang.t("کپی واژه", "Copy word")) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("dabireh", glyph))
            Toast.makeText(this, AppLang.t("واژه کپی شد", "Word copied"), Toast.LENGTH_SHORT).show()
        }, params(6))

        content.addView(accentButton(AppLang.t("اشتراک‌گذاری", "Share")) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "$glyph\n${word.latin} = ${word.meaning}\n(${word.script.title})")
            }
            startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری واژهٔ روز", "Share the word of the day")))
        }, params(6))

        content.addView(accentButton(AppLang.t("جدول الفبای این دبیره", "Alphabet table of this script")) {
            startActivity(
                Intent(this, AlphabetTableActivity::class.java)
                    .putExtra(AlphabetTableActivity.EXTRA_SCRIPT_INDEX, AncientScript.values().indexOf(word.script))
            )
        }, params(6))

        content.addView(accentButton(AppLang.t("کارت‌های مرور", "Review cards")) {
            startActivity(Intent(this, ReviewCardsActivity::class.java))
        }, params(6))

        notifySwitch = SwitchCompat(this).apply {
            text = AppLang.t("اعلان روزانهٔ واژهٔ روز (ساعت ۹ صبح)", "Daily notification of the word of the day (9 AM)")
            setTextColor(textColor())
            textSize = 13f
            isChecked = DailyWord.isNotifyEnabled(this@DailyWordActivity)
            setOnCheckedChangeListener { _, checked ->
                if (ignoreSwitch) return@setOnCheckedChangeListener
                if (!checked) {
                    DailyWord.setNotifyEnabled(this@DailyWordActivity, false)
                    Toast.makeText(this@DailyWordActivity, AppLang.t("اعلان روزانه خاموش شد", "Daily notification turned off"), Toast.LENGTH_SHORT).show()
                } else if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    DailyWord.setNotifyEnabled(this@DailyWordActivity, true)
                    Toast.makeText(this@DailyWordActivity, AppLang.t("اعلان روزانه روشن شد (ساعت ۹ صبح)", "Daily notification turned on (9 AM)"), Toast.LENGTH_LONG).show()
                }
            }
        }
        content.addView(notifySwitch, params(18))

        content.addView(
            SwitchCompat(this).apply {
                text = AppLang.t("نمایش واژهٔ روز در منوی اصلی", "Show the word of the day in the main menu")
                setTextColor(textColor())
                textSize = 13f
                isChecked = DailyWord.showInMenu(this@DailyWordActivity)
                setOnCheckedChangeListener { _, checked -> DailyWord.setShowInMenu(this@DailyWordActivity, checked) }
            },
            params(10)
        )

        content.addView(
            label(
                AppLang.t("ویجت: انگشت را روی یک جای خالی از صفحهٔ خانه نگه دارید، «ویجت‌ها» را باز کنید و ویجت دبیره ایرانی را اضافه کنید تا واژهٔ روز همیشه روی صفحه باشد.", "Widget: hold your finger on an empty spot on the home screen, open “Widgets” and add the Iranian Script widget so the word of the day is always on screen."),
                11.5f
            ),
            params(14)
        )
    }
}
