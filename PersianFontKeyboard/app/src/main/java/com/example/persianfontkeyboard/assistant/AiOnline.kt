package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.text.InputType
import android.util.Base64
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * مدل آنلاین اختیاری (هر سرویس سازگار با OpenAI) با کلید خود کاربر. پیش‌فرض خاموش است.
 * کلید با AndroidKeyStore رمز می‌شود و فقط با HTTPS به همان نشانی فرستاده می‌شود.
 */
object AiOnline {
    private const val ALIAS = "ai_online_key_v1"
    private const val DEFAULT_URL = "https://api.openai.com/v1"

    private fun prefs(c: Context) = c.getSharedPreferences("ai_online", Context.MODE_PRIVATE)
    private fun url(c: Context) = prefs(c).getString("url", DEFAULT_URL).orEmpty().trim().trimEnd('/')
    private fun model(c: Context) = prefs(c).getString("model", "").orEmpty().trim()
    fun host(c: Context) = runCatching { URL(url(c)).host }.getOrDefault("")

    fun enabled(c: Context) = prefs(c).getBoolean("on", false) && url(c).startsWith("https://") &&
        model(c).isNotEmpty() && prefs(c).contains("key")

    /** مدلی (گوشی یا آنلاین) برای جواب دادن هست؟ */
    fun ready(c: Context) = enabled(c) || AiModel.file(c).exists()

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun saveKey(c: Context, key: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secret()) }
        val data = cipher.iv + cipher.doFinal(key.toByteArray())
        prefs(c).edit().putString("key", Base64.encodeToString(data, Base64.NO_WRAP)).apply()
    }

    private fun key(c: Context): String {
        val data = Base64.decode(prefs(c).getString("key", "").orEmpty(), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, data, 0, 12))
        }
        return String(cipher.doFinal(data, 12, data.size - 12))
    }

    /** اگر آنلاین روشن باشد و تصویر/صدا در کار نباشد آنلاین، وگرنه مدل گوشی. فقط روی نخ مدل. */
    fun ask(c: Context, system: String, user: String, stop: () -> Boolean = { false },
            onPart: ((String) -> Unit)? = null, images: List<String> = emptyList()): String =
        if (images.isEmpty() && enabled(c)) online(c, system, user, stop, onPart)
        else AiRuntime.ask(c, system, user, stop, onPart, images)

    /** فقط مدل آنلاین؛ برای مقایسهٔ دو مدل. فقط وقتی [enabled] باشد. */
    fun askRemote(c: Context, system: String, user: String, stop: () -> Boolean): String {
        check(enabled(c)) { "مدل آنلاین روشن نیست" }
        return online(c, system, user, stop, null)
    }

    private fun online(c: Context, system: String, user: String, stop: () -> Boolean, onPart: ((String) -> Unit)?): String {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user))
        val body = JSONObject().put("model", model(c)).put("messages", messages).put("stream", true).toString()
        val link = URL(url(c) + "/chat/completions")
        val con = link.openConnection() as HttpURLConnection
        try {
            con.requestMethod = "POST"
            con.connectTimeout = 15_000; con.readTimeout = 90_000
            // تغییر مسیر دنبال نمی‌شود تا کلید به نشانی دیگری نرود
            con.instanceFollowRedirects = false
            con.doOutput = true
            con.setRequestProperty("Content-Type", "application/json")
            con.setRequestProperty("Authorization", "Bearer ${key(c)}")
            con.outputStream.use { it.write(body.toByteArray()) }
            if (con.responseCode !in 200..299) {
                val why = con.errorStream?.bufferedReader()?.use { it.readText().take(200) }.orEmpty()
                error("سرویس آنلاین خطای ${con.responseCode} داد. $why")
            }
            if (!con.contentType.orEmpty().contains("event-stream")) {
                return JSONObject(con.inputStream.bufferedReader().use { it.readText() })
                    .getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                    .let { if (it.isNull("content")) "" else it.optString("content") }
            }
            val all = StringBuilder()
            con.inputStream.bufferedReader().use { reader ->
                while (!stop()) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val json = JSONObject(data)
                    json.optJSONObject("error")?.let { error("سرویس آنلاین: ${it.optString("message")}") }
                    val delta = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: continue
                    if (delta.isNull("content")) continue
                    all.append(delta.optString("content"))
                    onPart?.invoke(all.toString())
                }
            }
            return all.toString()
        } finally { con.disconnect() }
    }

    fun settings(act: Activity) {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 16) }
        box.addView(TextView(act).apply {
            text = "با روشن کردن این گزینه، پرسش شما، سابقهٔ گفت‌وگو، حافظه، نام و متن فایل‌ها به سرویس زیر فرستاده می‌شود و ممکن است هزینه داشته باشد. تصویر و صدا با مدل گوشی بررسی می‌شوند."
        })
        val on = CheckBox(act).apply { text = "استفاده از مدل آنلاین"; isChecked = prefs(act).getBoolean("on", false) }
        box.addView(on)
        fun field(hintText: String, value: String, type: Int) = EditText(act).apply {
            hint = hintText; setText(value); inputType = type; textDirection = android.view.View.TEXT_DIRECTION_LTR
            box.addView(this)
        }
        val address = field("نشانی (https://…/v1)", url(act), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val name = field("نام مدل", model(act), InputType.TYPE_CLASS_TEXT)
        val secretBox = field(if (prefs(act).contains("key")) "کلید ذخیره شده (خالی = بدون تغییر)" else "کلید API", "",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        box.addView(android.widget.Button(act).apply {
            text = "🔌 آزمایش اتصال (تنظیمات ذخیره‌شده)"
            setOnClickListener {
                fun show(m: String) = android.widget.Toast.makeText(act, m, android.widget.Toast.LENGTH_LONG).show()
                if (!enabled(act)) { show("اول تنظیمات را کامل، روشن و ذخیره کنید"); return@setOnClickListener }
                isEnabled = false
                Thread {
                    val result = runCatching { askRemote(act.applicationContext, "Reply with OK.", "OK") { false } }
                    act.runOnUiThread {
                        isEnabled = true
                        show(result.fold({ "اتصال برقرار است ✅" }, { "ناموفق: ${it.message}" }))
                    }
                }.start()
            }
        })
        AlertDialog.Builder(act).setTitle("مدل آنلاین (کلید شخصی)").setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("ذخیره") { _, _ ->
                val newUrl = address.text.toString().trim()
                // کلیدِ یک سرویس به سرویس دیگر فرستاده نمی‌شود
                val moved = runCatching { URL(newUrl).host }.getOrDefault("") != host(act)
                val edit = prefs(act).edit().putBoolean("on", on.isChecked).putString("url", newUrl)
                    .putString("model", name.text.toString().trim())
                if (moved) edit.remove("key")
                edit.apply()
                val typed = secretBox.text.toString().trim()
                val saved = typed.isEmpty() || runCatching { saveKey(act, typed) }.isSuccess
                val message = when {
                    !saved -> "ذخیرهٔ امن کلید ممکن نشد"
                    on.isChecked && !enabled(act) -> "برای روشن شدن: نشانی https، نام مدل و کلید لازم است"
                    else -> "ذخیره شد"
                }
                android.widget.Toast.makeText(act, message, android.widget.Toast.LENGTH_LONG).show()
            }
            .setNeutralButton("پاک کردن کلید") { _, _ -> prefs(act).edit().remove("key").putBoolean("on", false).apply() }
            .setNegativeButton("لغو", null).showPersian()
    }
}
