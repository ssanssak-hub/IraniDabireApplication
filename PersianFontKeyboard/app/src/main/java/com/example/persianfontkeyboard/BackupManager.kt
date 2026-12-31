package com.example.persianfontkeyboard

import android.content.Context
import com.example.persianfontkeyboard.security.AppLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * پشتیبان‌گیری و بازیابی: متن‌های ذخیره‌شده (.txt) و تنظیمات برنامه
 * (تم، فونت، رنگ متن، کاراکترهای محبوب، پریست‌های زیرنویس) در یک فایل zip.
 *
 * عکس‌ها، PDFها، فیلم‌ها و عکس پس‌زمینه‌ی کیبورد در پشتیبان نیستند.
 */
object BackupManager {

    private const val FORMAT_VERSION = 1
    private const val MAX_ENTRY_BYTES = 8 * 1024 * 1024

    private val PREF_FILES = listOf(
        "app_prefs",
        "font_prefs",
        "quick_chars_prefs",
        "shortcut_prefs",
        "subtitle_presets",
        "main_menu_prefs",
        // علاقه‌مندی‌های واژگان، پیشرفت کارت‌های مرور و کوییز، تنظیم واژهٔ روز
        "converter_prefs",
        "review_prefs",
        "quiz_prefs",
        "daily_word_prefs",
        // تنظیمات و ویرایش‌های تور آموزشی اولیه (خود فایل تور دوباره دانلود می‌شود)
        "onboarding_prefs",
        // تنظیمات «سامانه قلم نوری» (نوع قلم، منحنی و واسنجی فشار، دکمهٔ قلم و …)
        "stylus_prefs",
        // تنظیمات کلی صدای قلم‌ها (روشن/خاموش، بلندی، صدا در ویدیو و ویرایشگر)
        "pen_sound_prefs",
        // تنظیمات «واژه با دست‌خط» و پنجرهٔ «نوشتن با دست‌خط» (فعال/غیرفعال، بخش‌ها، نوار کوچک، بستن خودکار، …)
        "handwriting_prefs",
        // رندر خودکار حروف: تاریخچهٔ مقایسه/تمرین، کالیبره و صف مرور
        "glyph_compare_history",
        "glyph_calibration",
        "glyph_review_queue"
    )

    /** این کلیدها مخصوص همین دستگاه‌اند و بازیابی‌شان فایده‌ای ندارد. */
    private val SKIP_KEYS = setOf(
        "last_installed_version",
        "last_seen_changelog",
        "keyboard_background_path"
    )

    private val SAFE_TEXT_NAME = Regex("^[A-Za-z0-9._-]{1,120}\\.txt$")

    class RestoreResult(val texts: Int, val settings: Int)

    fun suggestedFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "dabireh_backup_$stamp.zip"
    }

    private fun textsDir(context: Context): File = context.getExternalFilesDir(null) ?: context.filesDir

    private fun listTextFiles(context: Context): List<File> =
        if (AppLock.isDecoy(context)) emptyList() else textsDir(context).listFiles { f -> f.isFile && SAFE_TEXT_NAME.matches(f.name) }?.toList()
            ?: emptyList()

    // ---------------------------------------------------------------------------------
    // ساخت پشتیبان
    // ---------------------------------------------------------------------------------

    /** خروجی: تعداد متن‌هایی که در پشتیبان ذخیره شد. */
    fun writeBackup(context: Context, out: OutputStream): Int {
        var textCount = 0
        ZipOutputStream(out).use { zip ->
            val meta = JSONObject()
                .put("app", "PersianFontKeyboard")
                .put("format", FORMAT_VERSION)
                .put("appVersion", AppInfo.fullVersion)
                .put("created", System.currentTimeMillis())
            putEntry(zip, "meta.json", meta.toString().toByteArray(Charsets.UTF_8))

            for (name in PREF_FILES) {
                val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                val json = JSONObject()
                for ((key, value) in prefs.all) {
                    if (name == "app_prefs" && key in SKIP_KEYS) continue
                    val item = encodeValue(value) ?: continue
                    json.put(key, item)
                }
                putEntry(zip, "prefs/$name.json", json.toString().toByteArray(Charsets.UTF_8))
            }

            for (file in listTextFiles(context)) {
                putEntry(zip, "texts/${file.name}", file.readBytes())
                textCount++
            }

            // صدای قلم‌ها (وویس‌ها)؛ فایل‌های بزرگ‌تر از ۸ مگابایت در پشتیبان نمی‌آیند
            try { PenSoundStore.writeBackupEntries(context, zip) } catch (_: Exception) {}
        }
        return textCount
    }

    /**
     * پشتیبان را در پوشهٔ موقت می‌نویسد و فایلش را برمی‌گرداند تا با «اشتراک‌گذاری» به هر فضای ابری
     * (گوگل‌درایو، تلگرام، ایمیل و ...) فرستاده شود. پشتیبان‌های موقتِ قبلی پاک می‌شوند.
     */
    fun createShareFile(context: Context): Pair<File, Int> {
        val dir = File(context.cacheDir, "backups").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, suggestedFileName())
        val count = file.outputStream().use { writeBackup(context, it) }
        return file to count
    }

    private fun putEntry(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun encodeValue(value: Any?): JSONObject? = when (value) {
        is String -> JSONObject().put("t", "s").put("v", value)
        is Int -> JSONObject().put("t", "i").put("v", value)
        is Long -> JSONObject().put("t", "l").put("v", value)
        is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
        is Boolean -> JSONObject().put("t", "b").put("v", value)
        is Set<*> -> {
            val arr = JSONArray()
            for (s in value) if (s is String) arr.put(s)
            JSONObject().put("t", "ss").put("v", arr)
        }
        else -> null
    }

    // ---------------------------------------------------------------------------------
    // بازیابی
    // ---------------------------------------------------------------------------------

    /** خطای قابل‌نمایش به کاربر را به‌صورت IllegalArgumentException پرتاب می‌کند. */
    fun restoreBackup(context: Context, input: InputStream): RestoreResult {
        val prefsData = HashMap<String, JSONObject>()
        val texts = LinkedHashMap<String, ByteArray>()
        var hasMeta = false
        var soundJson: String? = null
        val soundTmp = PenSoundStore.importTmpDir(context)

        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val name = entry.name
                val bytes = readLimited(zip)
                when {
                    name == "meta.json" -> {
                        val meta = JSONObject(String(bytes, Charsets.UTF_8))
                        if (meta.optString("app") != "PersianFontKeyboard") {
                            throw IllegalArgumentException(AppLang.t("این فایل، پشتیبان این برنامه نیست", "This file isn't a backup of this app"))
                        }
                        hasMeta = true
                    }
                    name.startsWith("prefs/") && name.endsWith(".json") -> {
                        val prefName = name.removePrefix("prefs/").removeSuffix(".json")
                        if (prefName in PREF_FILES) {
                            prefsData[prefName] = JSONObject(String(bytes, Charsets.UTF_8))
                        }
                    }
                    name == "pensounds/pack.json" -> soundJson = String(bytes, Charsets.UTF_8)
                    name.startsWith("pensounds/files/") -> {
                        val fileName = name.removePrefix("pensounds/files/")
                        if (PenSoundStore.isSafeFileName(fileName)) {
                            try { File(soundTmp, fileName).writeBytes(bytes) } catch (_: Exception) {}
                        }
                    }
                    name.startsWith("texts/") -> {
                        val fileName = name.removePrefix("texts/")
                        if (SAFE_TEXT_NAME.matches(fileName)) texts[fileName] = bytes
                    }
                }
            }
        }

        if (!hasMeta) throw IllegalArgumentException(AppLang.t("فایل پشتیبان معتبر نیست", "The backup file isn't valid"))

        var settingsCount = 0
        for ((prefName, json) in prefsData) {
            val editor = context.getSharedPreferences(prefName, Context.MODE_PRIVATE).edit()
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (prefName == "app_prefs" && key in SKIP_KEYS) continue
                val item = json.optJSONObject(key) ?: continue
                try {
                    var known = true
                    when (item.getString("t")) {
                        "s" -> editor.putString(key, item.getString("v"))
                        "i" -> editor.putInt(key, item.getInt("v"))
                        "l" -> editor.putLong(key, item.getLong("v"))
                        "f" -> editor.putFloat(key, item.getDouble("v").toFloat())
                        "b" -> editor.putBoolean(key, item.getBoolean("v"))
                        "ss" -> {
                            val arr = item.getJSONArray("v")
                            val set = HashSet<String>()
                            for (i in 0 until arr.length()) set.add(arr.getString(i))
                            editor.putStringSet(key, set)
                        }
                        else -> known = false
                    }
                    if (known) settingsCount++
                } catch (_: Exception) {
                    // کلید خراب را نادیده می‌گیریم
                }
            }
            editor.commit()
        }

        var textCount = 0
        val dir = textsDir(context)
        if (!dir.exists()) dir.mkdirs()
        for ((fileName, bytes) in texts) {
            val target = uniqueFile(dir, fileName)
            target.writeBytes(bytes)
            textCount++
        }

        PenSoundStore.invalidateSettingsCache()
        // صدای قلم‌ها: قلمی که همین حالا صدای خودش را دارد دست نمی‌خورد
        try {
            val sj = soundJson
            if (sj != null) PenSoundStore.importPackDir(context, sj, soundTmp, false)
        } catch (_: Exception) {
        } finally {
            soundTmp.deleteRecursively()
        }

        // اگر اعلان روزانهٔ واژهٔ روز در پشتیبان روشن بوده، زمان‌بندی‌اش دوباره ساخته می‌شود
        try {
            if (DailyWord.isNotifyEnabled(context)) DailyWord.setNotifyEnabled(context, true)
        } catch (_: Exception) {
        }
        try {
            if (ReviewReminder.isEnabled(context)) ReviewReminder.setEnabled(context, true)
        } catch (_: Exception) {
        }

        return RestoreResult(textCount, settingsCount)
    }

    private fun readLimited(zip: ZipInputStream): ByteArray {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        while (true) {
            val n = zip.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_ENTRY_BYTES) {
                throw IllegalArgumentException(AppLang.t("فایل پشتیبان بیش از حد بزرگ است", "The backup file is too large"))
            }
        }
        return out.toByteArray()
    }

    /** متنی که با همین نام وجود دارد هرگز بازنویسی نمی‌شود. */
    private fun uniqueFile(dir: File, name: String): File {
        var file = File(dir, name)
        if (!file.exists()) return file
        val base = name.removeSuffix(".txt")
        var counter = 1
        while (file.exists()) {
            file = File(dir, "${base}_restored$counter.txt")
            counter++
        }
        return file
    }
}
