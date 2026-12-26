package com.example.persianfontkeyboard

import android.content.Context
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID

/** تنظیمات «به‌روزرسانی خودکار و حذف لینک مرده» در «پخش زنده شبکه‌های تلویزیونی و رادیویی». */
object TvrUpdateSettings {
    private const val PREFS = "sat_update"

    /** گزینه‌های «چند بار پشت‌سرهم مرده». */
    val THRESHOLD_CHOICES = intArrayOf(2, 3, 5)

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** به‌روزرسانی روزانهٔ پس‌زمینه (پیش‌فرض روشن). */
    fun autoEnabled(c: Context): Boolean = p(c).getBoolean("auto", true)
    fun setAutoEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("auto", v).apply()

    /** false = وای‌فای یا اینترنت موبایل (بدون رومینگ)؛ true = فقط وای‌فای/شبکهٔ بدون محدودیت حجم. */
    fun wifiOnly(c: Context): Boolean = p(c).getBoolean("wifi_only", false)
    fun setWifiOnly(c: Context, v: Boolean) = p(c).edit().putBoolean("wifi_only", v).apply()

    /** کنار گذاشتن خودکار لینک‌هایی که چند بار پشت‌سرهم مرده‌اند (پیش‌فرض روشن). */
    fun autoRemoveDead(c: Context): Boolean = p(c).getBoolean("auto_remove", true)
    fun setAutoRemoveDead(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_remove", v).apply()

    fun deadThreshold(c: Context): Int = p(c).getInt("dead_thr", TvrDeadLogic.DEFAULT_THRESHOLD).coerceIn(1, 10)
    fun setDeadThreshold(c: Context, v: Int) = p(c).edit().putInt("dead_thr", v.coerceIn(1, 10)).apply()

    fun lastBackground(c: Context): Long = p(c).getLong("last_bg", 0L)
    fun setLastBackground(c: Context, ms: Long) = p(c).edit().putLong("last_bg", ms).apply()
}

/** وضعیت ماندگار: تاریخچهٔ گزارش‌ها و مبنای مقایسهٔ لینک‌ها (برای شمارش «تازه» و «منقضی»). */
object TvrUpdateState {
    private const val PREFS = "sat_update"
    private const val BASELINE = "sat_url_baseline.bin"
    private val lock = Any()

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun reports(c: Context): List<TvrUpdateReport> = synchronized(lock) { TvrUpdateReport.decodeList(p(c).getString("reports", null)) }

    fun lastReport(c: Context): TvrUpdateReport? = reports(c).firstOrNull()

    /** گزارش تازه را ذخیره می‌کند. [background] = در پس‌زمینه ساخته شده و کاربر هنوز ندیده؛ بار بعد صفحه آن را نشان می‌دهد. */
    fun addReport(c: Context, r: TvrUpdateReport, background: Boolean) {
        synchronized(lock) {
            val list = TvrUpdateReport.pushHistory(TvrUpdateReport.decodeList(p(c).getString("reports", null)), r)
            val e = p(c).edit().putString("reports", TvrUpdateReport.encodeList(list))
            if (background) e.putLong("unseen", r.time)
            e.apply()
        }
    }

    /** گزارش پس‌زمینه‌ای که هنوز نشان داده نشده، یا null. */
    fun unseen(c: Context): TvrUpdateReport? {
        val t = p(c).getLong("unseen", 0L)
        if (t <= 0L) return null
        return reports(c).firstOrNull { it.time == t }
    }

    fun markSeen(c: Context) = p(c).edit().remove("unseen").apply()

    fun loadBaseline(c: Context): Set<Int>? = synchronized(lock) {
        try {
            val f = File(c.applicationContext.filesDir, BASELINE)
            if (!f.isFile) return@synchronized null
            DataInputStream(f.inputStream().buffered()).use { ins ->
                val n = ins.readInt()
                if (n < 0 || n > 5_000_000) return@synchronized null
                val out = HashSet<Int>(n * 2)
                repeat(n) { out.add(ins.readInt()) }
                out
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun saveBaseline(c: Context, hashes: Collection<Int>) {
        synchronized(lock) {
            try {
                val f = File(c.applicationContext.filesDir, BASELINE)
                DataOutputStream(f.outputStream().buffered()).use { out ->
                    out.writeInt(hashes.size)
                    for (h in hashes) out.writeInt(h)
                }
            } catch (_: Throwable) {
            }
        }
    }
}

/** مخزن‌های دلخواه گیت‌هاب/هاگینگ‌فیس که کاربر اضافه کرده است. */
object TvrCustomRepos {
    private const val PREFS = "sat_custom_repos"
    private val lock = Any()

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(c: Context): List<TvrCustomRepo> = synchronized(lock) { TvrCustomRepo.decodeList(p(c).getString("list", null)) }

    private fun write(c: Context, l: List<TvrCustomRepo>) = p(c).edit().putString("list", TvrCustomRepo.encodeList(l)).apply()

    /** مخزن را اضافه می‌کند؛ null اگر همین مخزن (با همین شاخه و مسیر) قبلاً هست. */
    fun add(c: Context, spec: TvrRepoSpec, title: String): TvrCustomRepo? = synchronized(lock) {
        val cur = TvrCustomRepo.decodeList(p(c).getString("list", null))
        if (cur.any { it.spec.key == spec.key }) return@synchronized null
        val r = TvrCustomRepo("repo_" + UUID.randomUUID().toString().take(8), spec, title.trim().ifBlank { spec.defaultTitle() }, true, System.currentTimeMillis())
        write(c, cur + r)
        r
    }

    fun setEnabled(c: Context, id: String, on: Boolean) = synchronized(lock) {
        val cur = TvrCustomRepo.decodeList(p(c).getString("list", null))
        write(c, cur.map { if (it.id == id) TvrCustomRepo(it.id, it.spec, it.title, on, it.addedAt) else it })
    }

    fun remove(c: Context, id: String) {
        synchronized(lock) {
            write(c, TvrCustomRepo.decodeList(p(c).getString("list", null)).filter { it.id != id })
        }
        try {
            File(c.applicationContext.cacheDir, "satellite_tv").listFiles()?.filter { it.name.startsWith("repo_${id}_") }?.forEach { it.delete() }
        } catch (_: Throwable) {
        }
    }
}
