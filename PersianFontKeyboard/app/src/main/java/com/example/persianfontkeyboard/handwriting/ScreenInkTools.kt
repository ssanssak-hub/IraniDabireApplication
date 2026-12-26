package com.example.persianfontkeyboard.handwriting

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.showStyled
import org.json.JSONObject

/** گزارش تمرین و پشتیبان‌گیری از آموخته‌ها. */
object ScreenInkTools {

    private fun toast(c: Context, fa: String, en: String) =
        Toast.makeText(c, AppLang.t(fa, en), Toast.LENGTH_LONG).show()

    fun showReport(act: AppCompatActivity) {
        val misses = ScreenInkData.misses(act)
        val hits = ScreenInkData.hits(act)
        val words = misses.entries.sortedByDescending { it.value }.take(10)
        val letters = HashMap<Char, Int>()
        for ((w, n) in misses) for (ch in w.toSet()) if (ch.isLetter()) letters[ch] = (letters[ch] ?: 0) + n
        val message = if (words.isEmpty()) {
            AppLang.t("هنوز اشتباهی ثبت نشده است.", "No mistakes have been recorded yet.")
        } else {
            AppLang.t("واژه‌های پراشتباه:\n", "Most missed words:\n") +
                words.joinToString("\n") {
                    "• ${it.key} — " + AppLang.t("${it.value} اشتباه، ${hits[it.key] ?: 0} درست", "${it.value} wrong, ${hits[it.key] ?: 0} right")
                } +
                AppLang.t("\n\nحرف‌هایی که بیشتر در آن‌ها هست:\n", "\n\nLetters they contain most:\n") +
                letters.entries.sortedByDescending { it.value }.take(6).joinToString("  ") { it.key.toString() }
        }
        val b = AlertDialog.Builder(act)
            .setTitle(AppLang.t("گزارش تمرین", "Practice report"))
            .setMessage(message)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
        if (words.isNotEmpty()) {
            b.setPositiveButton(AppLang.t("تمرین همین‌ها", "Practice these")) { _, _ ->
                PahlaviPractice.show(act, words.map { it.key })
            }
        }
        b.showStyled()
    }

    fun export(act: AppCompatActivity) {
        var launcher: ActivityResultLauncher<String>? = null
        launcher = act.activityResultRegistry.register(
            "screen_ink_export", ActivityResultContracts.CreateDocument("application/json")
        ) { uri: Uri? ->
            launcher?.unregister()
            if (uri != null) {
                try {
                    val json = JSONObject()
                        .put("type", "screen-ink-backup")
                        .put("memory", ScreenInkMemory.export(act))
                        .put("data", ScreenInkData.export(act))
                    act.contentResolver.openOutputStream(uri)!!.use { it.write(json.toString().toByteArray()) }
                    toast(act, "پشتیبان ذخیره شد.", "Backup saved.")
                } catch (e: Exception) {
                    toast(act, "ذخیرهٔ پشتیبان ناموفق بود.", "Saving the backup failed.")
                }
            }
        }
        launcher.launch("handwriting-learning.json")
    }

    fun import(act: AppCompatActivity) {
        var launcher: ActivityResultLauncher<Array<String>>? = null
        launcher = act.activityResultRegistry.register(
            "screen_ink_import", ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->
            launcher?.unregister()
            if (uri != null) {
                try {
                    val text = act.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    val json = JSONObject(text)
                    require(json.optString("type") == "screen-ink-backup")
                    ScreenInkMemory.import(act, json.getJSONArray("memory"))
                    ScreenInkData.import(act, json.getJSONObject("data"))
                    toast(act, "آموخته‌ها بازیابی شد.", "Learned data restored.")
                } catch (e: Exception) {
                    toast(act, "این فایل پشتیبان معتبر نیست.", "This is not a valid backup file.")
                }
            }
        }
        launcher.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
    }
}
