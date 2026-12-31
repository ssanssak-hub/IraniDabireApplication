package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import org.json.JSONArray
import org.json.JSONObject

/**
 * پروفایل ظاهر یکپارچه: تنظیمات متن + سایز فونت پیش‌فرض اپ + تم + پس‌زمینه نمایش.
 * فونت سفارشی اضافه نمی‌شود؛ همیشه فونت پیش‌فرض برنامه.
 */
object AppearanceProfile {

    private const val PREFS = "appearance_profiles"
    private const val KEY_LIST = "profiles"
    private const val KEY_ACTIVE = "active_name"
    private const val MAX = 12

    data class Profile(
        val name: String,
        val textSettings: TextSettings,
        val textSizeSp: Float,
        val themeId: String,
        val darkMode: Boolean,
        val backgroundPath: String?,
        val backgroundPresetId: String?,
        val backgroundMode: String
    )

    fun list(context: Context): List<Profile> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LIST, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = o.optString("name").trim()
                if (name.isEmpty()) return@mapNotNull null
                val ts = o.optJSONObject("text")?.let { TextSettings.fromJson(it) } ?: TextSettings()
                Profile(
                    name = name,
                    textSettings = ts.copy(textSizeSp = o.optDouble("size", TextSizeManager.DEFAULT_SP.toDouble()).toFloat()),
                    textSizeSp = o.optDouble("size", TextSizeManager.DEFAULT_SP.toDouble()).toFloat(),
                    themeId = o.optString("theme", "classic"),
                    darkMode = o.optBoolean("dark", false),
                    backgroundPath = o.optString("bgPath").takeIf { it.isNotBlank() },
                    backgroundPresetId = o.optString("bgPreset").takeIf { it.isNotBlank() },
                    backgroundMode = o.optString("bgMode", KeyboardBackgroundManager.Mode.ORIGINAL.name)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun activeName(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ACTIVE, null)

    private fun write(context: Context, profiles: List<Profile>) {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(JSONObject().apply {
                put("name", p.name)
                put("text", TextSettings.toJson(p.textSettings))
                put("size", p.textSizeSp.toDouble())
                put("theme", p.themeId)
                put("dark", p.darkMode)
                put("bgPath", p.backgroundPath ?: "")
                put("bgPreset", p.backgroundPresetId ?: "")
                put("bgMode", p.backgroundMode)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LIST, arr.toString()).apply()
    }

    fun captureCurrent(context: Context, name: String): Profile {
        val ts = TextSettings.load(context)
        val size = TextSizeManager.get(context)
        return Profile(
            name = name.trim().ifEmpty { AppLang.t("پروفایل", "Profile") },
            textSettings = ts.copy(textSizeSp = size),
            textSizeSp = size,
            themeId = ThemeManager.currentTheme(context).id,
            darkMode = ThemeManager.isDark(context),
            backgroundPath = ThemeManager.backgroundPath(context),
            backgroundPresetId = ThemeManager.backgroundPresetId(context),
            backgroundMode = KeyboardBackgroundManager.mode(context).name
        )
    }

    fun saveCurrent(context: Context, name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        val list = list(context).filter { it.name != n }.toMutableList()
        if (list.size >= MAX) return false
        list.add(0, captureCurrent(context, n))
        write(context, list)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ACTIVE, n).apply()
        return true
    }

    fun delete(context: Context, name: String) {
        write(context, list(context).filter { it.name != name })
        if (activeName(context) == name) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_ACTIVE).apply()
        }
    }

    /**
     * اعمال پروفایل. فونت همیشه پیش‌فرض اپ می‌ماند (عمداً فونت سفارشی اعمال نمی‌شود).
     * @return true اگر تم/حالت تاریک عوض شد و Activity باید recreate شود.
     */
    fun apply(activity: AppCompatActivity, profile: Profile, onTextApplied: (TextSettings) -> Unit): Boolean {
        val size = profile.textSizeSp.coerceIn(TextSizeManager.MIN_SP, 60f)
        TextSizeManager.set(activity, size)
        val ts = profile.textSettings.copy(textSizeSp = size).normalized()
        TextSettings.save(activity, ts)
        onTextApplied(ts)

        // پس‌زمینه
        ThemeManager.clearBackground(activity)
        if (!profile.backgroundPresetId.isNullOrBlank()) {
            KeyboardBackgroundManager.savePreset(activity, profile.backgroundPresetId)
        } else if (!profile.backgroundPath.isNullOrBlank()) {
            ThemeManager.setBackgroundPath(activity, profile.backgroundPath)
        }
        runCatching {
            KeyboardBackgroundManager.setMode(
                activity,
                KeyboardBackgroundManager.Mode.valueOf(profile.backgroundMode)
            )
        }

        val themeChanged = ThemeManager.currentTheme(activity).id != profile.themeId
        val darkChanged = ThemeManager.isDark(activity) != profile.darkMode
        if (themeChanged || darkChanged) {
            // ThemeManager internal prefs
            activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit()
                .putString("app_theme_id", profile.themeId)
                .putBoolean("dark_mode_enabled", profile.darkMode)
                .apply()
        }
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ACTIVE, profile.name).apply()
        if (darkChanged) {
            val mode = if (profile.darkMode) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO
            AppCompatDelegate.setDefaultNightMode(mode)
        }
        return themeChanged || darkChanged
    }

    fun showManager(
        activity: AppCompatActivity,
        onApplied: (TextSettings) -> Unit,
        onNeedRecreate: () -> Unit
    ) {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val profiles = list(activity).toMutableList()
        val labels = profiles.map {
            val mark = if (it.name == activeName(activity)) "✓ " else ""
            "$mark${it.name}  (${it.textSizeSp.toInt()}sp)"
        }.toMutableList()
        labels.add(AppLang.t("＋ ذخیره ظاهر فعلی", "＋ Save the current look"))

        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("پروفایل ظاهر", "Look profile"))
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == profiles.size) {
                    val input = EditText(activity).apply {
                        hint = AppLang.t("نام پروفایل", "Profile name")
                        setSingleLine()
                    }
                    AlertDialog.Builder(activity).setTitle(AppLang.t("ذخیره ظاهر فعلی", "Save the current look")).setView(input)
                        .setMessage(AppLang.t("فونت پیش‌فرض اپ + سایز + تنظیمات متن + تم + پس‌زمینه ذخیره می‌شود.", "The app's default font + size + text settings + theme + background are saved."))
                        .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                            val name = input.text.toString().trim()
                            if (saveCurrent(activity, name)) {
                                Toast.makeText(activity, AppLang.t("ذخیره شد: $name", "Saved: $name"), Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(activity, AppLang.t("نام خالی است یا ظرفیت پر است (حداکثر $MAX)", "The name is empty or the capacity is full (at most $MAX)"), Toast.LENGTH_SHORT).show()
                            }
                        }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
                } else {
                    val p = profiles[which]
                    AlertDialog.Builder(activity).setTitle(p.name)
                        .setItems(arrayOf(AppLang.t("اعمال", "Apply"), AppLang.t("حذف", "Delete"))) { _, op ->
                            when (op) {
                                0 -> {
                                    val needRecreate = apply(activity, p, onApplied)
                                    Toast.makeText(activity, AppLang.t("پروفایل «${p.name}» اعمال شد", "The profile “${p.name}” was applied"), Toast.LENGTH_SHORT).show()
                                    if (needRecreate) onNeedRecreate()
                                }
                                1 -> {
                                    delete(activity, p.name)
                                    Toast.makeText(activity, AppLang.t("حذف شد", "Deleted"), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }.setNegativeButton(AppLang.t("بستن", "Close"), null).showPersian()
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }
}
