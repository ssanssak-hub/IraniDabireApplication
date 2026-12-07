package com.example.persianfontkeyboard

import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

/** پنجره‌های خروجی صدادار: موسیقی پس‌زمینهٔ ویدیو و انتخاب برای GIF/WebP که صدا ندارند. */
object PenSoundExportUi {

    private fun dp(a: AppCompatActivity, v: Int) = (v * a.resources.displayMetrics.density + 0.5f).toInt()

    /**
     * انتخاب موسیقی پس‌زمینه برای فیلم MP4. موسیقی هر وقت صدای قلم یا خوانش پخش می‌شود خودکار کم‌صدا می‌شود.
     * [onStart] با موسیقی (یا null برای «بدون موسیقی») صدا زده می‌شود.
     */
    fun showMusicDialog(a: AppCompatActivity, onStart: (PenMusic?) -> Unit) {
        var music = PenSoundStore.music(a)
        var vol = ((music?.volume ?: 0.6f) * 100).toInt()
        var duck = ((music?.duck ?: 0.25f) * 100).toInt()
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 4))
        }
        val name = TextView(a).apply { textSize = 13f }
        fun refreshName() {
            name.text = music?.let { "🎵 ${it.label}" } ?: AppLang.t("موسیقی‌ای انتخاب نشده است", "No music selected")
        }
        refreshName()
        box.addView(name)
        box.addView(android.widget.Button(a).apply {
            isAllCaps = false
            text = AppLang.t("📁 انتخاب فایل موسیقی", "📁 Pick a music file")
            setOnClickListener {
                PenSoundDialog.pickAudio(a) { uri ->
                    if (uri == null) return@pickAudio
                    val wait = AlertDialog.Builder(a).setMessage(AppLang.t("در حال خواندن موسیقی…", "Reading the music…"))
                        .setView(ProgressBar(a).apply { isIndeterminate = true }).setCancelable(false).create().also { it.show() }
                    val ctx = a.applicationContext
                    thread {
                        val m = PenSoundStore.setMusicFromUri(ctx, uri)
                        a.runOnUiThread {
                            wait.dismiss()
                            if (a.isFinishing || a.isDestroyed) return@runOnUiThread
                            if (m == null) Toast.makeText(a, AppLang.t("فایل موسیقی معتبر نبود یا بیش از ۲۵ مگابایت بود", "Invalid music file, or larger than 25 MB"), Toast.LENGTH_SHORT).show()
                            else { music = m; refreshName() }
                        }
                    }
                }
            }
        })
        fun bar(title: (Int) -> String, value: Int, set: (Int) -> Unit) {
            val lab = TextView(a).apply { text = title(value); textSize = 12f }
            val sb = SeekBar(a).apply {
                max = 100; progress = value
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { lab.text = title(p); set(p) }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            box.addView(lab); box.addView(sb)
        }
        bar({ AppLang.t("بلندی موسیقی: $it٪", "Music volume: $it%") }, vol) { vol = it }
        bar({ AppLang.t("بلندی موسیقی هنگام صدای قلم: $it٪ (کمتر = کاهش بیشتر)", "Music level while pens sound: $it% (lower = more reduction)") }, duck) { duck = it }
        box.addView(TextView(a).apply {
            textSize = 11f
            text = AppLang.t("موسیقی تکرار می‌شود تا کل فیلم را بپوشاند، در آغاز و پایان نرم محو می‌شود و هنگام صدای قلم‌ها و خوانش خودکار کم‌صدا می‌شود.",
                "The music loops to cover the whole video, fades in and out, and automatically lowers while pen sounds or narration play.")
        })
        AlertDialog.Builder(a)
            .setTitle(AppLang.t("🎵 فیلم MP4 با موسیقی پس‌زمینه", "🎵 MP4 video with background music"))
            .setView(android.widget.ScrollView(a).apply { addView(box) })
            .setPositiveButton(AppLang.t("ساخت فیلم", "Create video")) { _, _ ->
                val m = music
                if (m == null) { onStart(null); return@setPositiveButton }
                PenSoundStore.saveMusicLevels(a, vol / 100f, duck / 100f)
                onStart(m.copy(volume = vol / 100f, duck = duck / 100f))
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /**
     * GIF/WebP/APNG صدا ندارند. چهار راه: ۰ = MP4 صدادار، ۱ = همان فرمت بی‌صدا، ۲ = همان فرمت + فایل صدا،
     * ۳ = MP4 کوتاه و بی‌صدا + فایل صدا. [onChoice] با (انتخاب، «دوباره نپرس») صدا زده می‌شود.
     */
    fun askAnimSound(a: AppCompatActivity, formatName: String, onChoice: (Int, Boolean) -> Unit) {
        val opts = arrayOf(
            AppLang.t("🎬 MP4 صدادار (پیشنهادی)", "🎬 MP4 with sound (recommended)"),
            AppLang.t("$formatName بی‌صدا", "$formatName without sound"),
            AppLang.t("$formatName + فایل صدای جدا (M4A)", "$formatName + separate sound file (M4A)"),
            AppLang.t("MP4 کوتاه و بی‌صدا + فایل صدای جدا", "Short silent MP4 + separate sound file")
        )
        var remember = false
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 4))
        }
        var dlg: AlertDialog? = null
        for ((i, label) in opts.withIndex()) {
            box.addView(android.widget.Button(a).apply {
                isAllCaps = false
                text = label
                setOnClickListener { dlg?.dismiss(); onChoice(i, remember) }
            })
        }
        box.addView(CheckBox(a).apply {
            text = AppLang.t("این انتخاب را یادآوری کن و دوباره نپرس", "Remember this choice and don't ask again")
            setOnCheckedChangeListener { _, on -> remember = on }
        })
        dlg = AlertDialog.Builder(a)
            .setTitle(AppLang.t("$formatName صدا ندارد", "$formatName can't carry sound"))
            .setView(box)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
