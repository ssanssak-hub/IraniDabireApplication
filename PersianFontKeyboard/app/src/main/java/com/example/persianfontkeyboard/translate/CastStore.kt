package com.example.persianfontkeyboard.translate

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest

/** تنظیمات «پنل صداها». */
object CastSettings {
    private const val PREFS = "dub_cast_prefs"
    const val UNKNOWN_DEFAULT = 0
    const val UNKNOWN_PREVIOUS = 1
    const val UNKNOWN_FEMALE = 2
    const val UNKNOWN_MALE = 3

    fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("enabled", v).apply()
    fun onDownload(c: Context) = prefs(c).getBoolean("on_download", true)
    fun setOnDownload(c: Context, v: Boolean) = prefs(c).edit().putBoolean("on_download", v).apply()
    fun snapOnset(c: Context) = prefs(c).getBoolean("snap", true)
    fun setSnapOnset(c: Context, v: Boolean) = prefs(c).edit().putBoolean("snap", v).apply()
    fun autoFx(c: Context) = prefs(c).getBoolean("auto_fx", true)
    fun setAutoFx(c: Context, v: Boolean) = prefs(c).edit().putBoolean("auto_fx", v).apply()
    /** کاهش هوشمند: هنگام دوبله فقط باند گفتارِ صدای اصلی پایین بیاید، نه کل صدا (ماشین، پرنده، موسیقی بماند). */
    fun smartDuck(c: Context) = prefs(c).getBoolean("smart_duck", true)
    fun setSmartDuck(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("smart_duck", v).apply()
        com.example.persianfontkeyboard.mediatext.DubDuck.smart = v
    }
    /** وقتی جنسیت گوینده قابل تشخیص نیست چه شود. */
    fun unknownPolicy(c: Context) = prefs(c).getInt("unknown", UNKNOWN_PREVIOUS)
    fun setUnknownPolicy(c: Context, v: Int) = prefs(c).edit().putInt("unknown", v).apply()
}

/** ذخیرهٔ هر فیلم در files/dub_cast/<key>.json */
object CastStore {
    private fun dir(c: Context) = File(c.filesDir, "dub_cast").apply { mkdirs() }

    fun keyOfPath(ref: String): String {
        val path = if (ref.startsWith("file://")) Uri.parse(ref).path ?: ref else ref
        val f = File(path)
        val sig = if (f.isFile) "p:$path:${f.length()}" else "u:$ref"
        return MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
    }

    fun keyOfUri(uri: Uri): String = keyOfPath(uri.toString())

    fun load(c: Context, key: String): CastRoster? = try {
        val f = File(dir(c), "$key.json")
        if (!f.isFile) null else CastRoster().takeIf { it.loadJson(f.readText()) }
    } catch (_: Throwable) {
        null
    }

    fun save(c: Context, key: String, r: CastRoster) {
        try {
            val f = File(dir(c), "$key.json")
            val tmp = File(dir(c), "$key.tmp")
            tmp.writeText(r.toJson())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        } catch (_: Throwable) {
        }
    }

    fun delete(c: Context, key: String) {
        try { File(dir(c), "$key.json").delete() } catch (_: Throwable) { }
    }
}
