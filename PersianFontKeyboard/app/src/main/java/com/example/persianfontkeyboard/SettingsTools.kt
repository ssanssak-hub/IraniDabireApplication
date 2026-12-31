package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/** پشتیبان، بازیابی و بازنشانیِ تنظیمات متن و میانبرها (از راه کلیپ‌بورد). */
object SettingsTools {
    private val FILES = listOf("text_settings", "shortcut_prefs")
    private const val MARK = "pfk_settings"

    fun show(act: Activity, onChanged: () -> Unit) {
        val items = arrayOf(
            AppLang.t("کپی پشتیبان تنظیمات", "Copy a settings backup"),
            AppLang.t("بازیابی از کلیپ‌بورد", "Restore from clipboard"),
            AppLang.t("بازنشانی متن و میانبرها", "Reset text and shortcuts")
        )
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("پشتیبان و بازنشانی", "Backup and reset"))
            .setItems(items) { _, i ->
                val clip = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                when (i) {
                    0 -> {
                        clip.setPrimaryClip(ClipData.newPlainText(MARK, export(act)))
                        toast(act, AppLang.t("پشتیبان کپی شد؛ آن را جایی نگه دارید", "Backup copied; keep it somewhere safe"))
                    }
                    1 -> {
                        val raw = clip.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                        confirm(act, AppLang.t("تنظیمات فعلی جایگزین شود؟", "Replace the current settings?")) {
                            if (restore(act, raw)) {
                                onChanged()
                                toast(act, AppLang.t("تنظیمات بازیابی شد", "Settings restored"))
                            } else toast(act, AppLang.t("متن کلیپ‌بورد پشتیبان معتبری نیست", "The clipboard isn't a valid backup"))
                        }
                    }
                    2 -> confirm(act, AppLang.t("تنظیمات متن و میانبرها به حالت اول برگردد؟", "Reset text and shortcut settings?")) {
                        val before = export(act)
                        FILES.forEach { act.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().apply() }
                        TextSizeManager.set(act, TextSizeManager.DEFAULT_SP)
                        TextColorManager.setColor(act, null)
                        onChanged()
                        AlertDialog.Builder(act)
                            .setMessage(AppLang.t("بازنشانی انجام شد.", "Reset done."))
                            .setPositiveButton(AppLang.t("باشه", "OK"), null)
                            .setNegativeButton(AppLang.t("برگرداندن", "Undo")) { _, _ -> restore(act, before); onChanged() }
                            .show()
                    }
                }
            }.show()
    }

    private fun toast(c: Context, m: String) = Toast.makeText(c, m, Toast.LENGTH_LONG).show()

    private fun confirm(act: Activity, message: String, ok: () -> Unit) {
        AlertDialog.Builder(act)
            .setMessage(message)
            .setPositiveButton(AppLang.t("بله", "Yes")) { _, _ -> ok() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .show()
    }

    /** هر مقدار با نوعش ذخیره می‌شود تا هنگام بازیابی نوع آن عوض نشود. */
    private fun export(c: Context): String {
        val root = JSONObject().put(MARK, 1)
        for (file in FILES) {
            val obj = JSONObject()
            for ((key, v) in c.getSharedPreferences(file, Context.MODE_PRIVATE).all) {
                val pair = when (v) {
                    is Boolean -> JSONArray().put("b").put(v)
                    is Int -> JSONArray().put("i").put(v)
                    is Long -> JSONArray().put("l").put(v)
                    is Float -> JSONArray().put("f").put(v.toDouble())
                    is String -> JSONArray().put("s").put(v)
                    is Set<*> -> JSONArray().put("S").put(JSONArray(v.toList()))
                    else -> null
                }
                if (pair != null) obj.put(key, pair)
            }
            // اندازه و رنگ جای دیگری هم نگه داشته می‌شوند؛ مقدار فعلی‌شان در پشتیبان نوشته می‌شود
            if (file == "text_settings") {
                obj.put("text_size_sp", JSONArray().put("f").put(TextSizeManager.get(c).toDouble()))
                obj.put("text_color", JSONArray().put("i").put(TextColorManager.customColor(c) ?: 0))
            }
            root.put(file, obj)
        }
        return root.toString()
    }

    /** اول کل متن خوانده می‌شود؛ اگر جایی خراب باشد هیچ چیزی تغییر نمی‌کند. */
    private fun restore(c: Context, raw: String): Boolean = try {
        val root = JSONObject(raw)
        require(root.getInt(MARK) == 1)
        val editors = FILES.map { file ->
            val obj = root.getJSONObject(file)
            val old = c.getSharedPreferences(file, Context.MODE_PRIVATE)
            val e = old.edit().clear()
            for (key in obj.keys()) {
                val p = obj.getJSONArray(key)
                val value: Any = when (p.getString(0)) {
                    "b" -> p.getBoolean(1)
                    "i" -> p.getInt(1)
                    "l" -> p.getLong(1)
                    "f" -> p.getDouble(1).toFloat()
                    "s" -> p.getString(1)
                    else -> p.getJSONArray(1).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                }
                // نوع متفاوت با مقدار فعلی، بعداً باعث کرش می‌شود
                val current = old.all[key]
                require(current == null || current.javaClass == value.javaClass || (current is Set<*> && value is Set<*>))
                when (value) {
                    is Boolean -> e.putBoolean(key, value)
                    is Int -> e.putInt(key, value)
                    is Long -> e.putLong(key, value)
                    is Float -> e.putFloat(key, value)
                    is String -> e.putString(key, value)
                    is Set<*> -> e.putStringSet(key, value.map { it.toString() }.toSet())
                }
            }
            e
        }
        editors.forEach { it.apply() }
        val text = c.getSharedPreferences("text_settings", Context.MODE_PRIVATE)
        if (text.contains("text_size_sp")) {
            TextSizeManager.set(c, text.getFloat("text_size_sp", TextSizeManager.DEFAULT_SP))
        }
        if (text.contains("text_color")) {
            TextColorManager.setColor(c, text.getInt("text_color", 0).takeIf { it != 0 })
        }
        true
    } catch (_: Exception) {
        false
    }
}
