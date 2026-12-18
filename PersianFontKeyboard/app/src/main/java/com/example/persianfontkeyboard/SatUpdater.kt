package com.example.persianfontkeyboard

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * مسیر کامل یک «به‌روزرسانی»: دریافت از همهٔ منبع‌ها ← آزمون سلامت لینک‌های مهم (علاقه‌مندی‌ها، اخیر، کانال‌های دارای
 * لینک مرده و جایگزین‌هایشان) ← کنار گذاشتن لینک‌های چندبار مرده و آوردن جایگزین سالم ← ساخت «گزارش به‌روزرسانی».
 * هم دکمهٔ دستی و هم کارگر روزانهٔ پس‌زمینه از همین‌جا می‌گذرند. باید روی نخ پس‌زمینه صدا زده شود.
 */
object SatUpdater {
    /** سقف زمان آزمون (میلی‌ثانیه) و تعداد کانالِ آزموده‌شده. */
    class Plan(val budgetMs: Long, val maxItems: Int)

    val MANUAL = Plan(120_000L, 400)
    val FOREGROUND_AUTO = Plan(60_000L, 200)
    val BACKGROUND = Plan(5 * 60_000L, 600)

    fun run(
        ctx: Context,
        auto: Boolean,
        background: Boolean,
        plan: Plan,
        cancelled: () -> Boolean = { false },
        onLoaded: (List<SatItem>) -> Unit = {},
        onStatus: (String) -> Unit = {}
    ): SatUpdateReport {
        val app = ctx.applicationContext
        onStatus(AppLang.t("در حال دریافت فهرست‌ها از منبع‌ها…", "Downloading the lists from the sources…"))
        val r = SatRepo.load(app, true)
        onLoaded(r.items)
        val droppedBefore = SatHealth.lastDroppedLinks()

        if (!r.fromNetwork) {
            val rep = SatUpdateReport(System.currentTimeMillis(), auto, true, r.sources, r.totalLinks, 0, 0, 0, 0, 0, false, 0, SatHealth.quarantinedCount(app), 0, emptyList())
            SatUpdateState.addReport(app, rep, background)
            return rep
        }

        // وضعیت پیش از آزمون: کانال‌های «مسئله‌دار» (لینک مرده یا کنارگذاشته‌شده دارند) و وضعیت بهترین لینکشان
        val problem = LinkedHashSet<String>(SatHealth.lastDroppedKeys())
        val preBest = HashMap<String, Int>()
        val deadBest = ArrayList<String>()
        for (item in r.items) {
            val st = SatHealth.status(app, item.best.url)
            preBest[item.key] = st
            if (st == SatHealth.DEAD) deadBest.add(item.key)
            if (item.variants.any { SatHealth.status(app, it.url) == SatHealth.DEAD }) problem.add(item.key)
        }
        val favs = SatStore.favorites(app).filter { SatRepo.find(it) != null }
        val recents = SatStore.recents(app).filter { SatRepo.find(it) != null }
        val keys = SatReportLogic.selectKeys(problem, favs, recents, deadBest, plan.maxItems)
        val g1 = keys.filter { it in problem }.mapNotNull { SatRepo.find(it) }
        val g2 = keys.filter { it !in problem }.mapNotNull { SatRepo.find(it) }

        val deadline = System.currentTimeMillis() + plan.budgetMs
        val stop = { cancelled() || System.currentTimeMillis() > deadline }
        val progress = { d: Int, t: Int -> onStatus(AppLang.t("در حال آزمودن لینک‌ها… $d از $t", "Testing links… $d of $t")) }
        var tested = 0
        var ok = 0
        var dead = 0
        var suspect = false
        fun add(s: SatHealth.Summary) {
            tested += s.tested; ok += s.ok; dead += s.dead
            if (s.suspect) suspect = true
        }
        try {
            if (g1.isNotEmpty()) add(SatHealth.check(app, g1, true, stop, progress, 4))
            if (g2.isNotEmpty() && !stop()) add(SatHealth.check(app, g2, true, stop, progress, 3))
        } catch (_: Throwable) {
        }

        // لینک‌های سالم جلو می‌آیند و لینک‌های چندبار مرده (با جایگزین) کنار می‌روند
        SatRepo.rebuild(app)
        val post = HashMap<String, Int>()
        for (k in problem) SatRepo.find(k)?.let { post[k] = SatHealth.status(app, it.best.url) }
        val refreshed = SatReportLogic.refreshed(problem, preBest, post)
        val names = refreshed.mapNotNull { SatRepo.find(it)?.name }
        val dropped = (SatHealth.lastDroppedLinks() - droppedBefore).coerceAtLeast(0)
        if (SatSmartSettings.healthyAuto(app)) {
            try { SatHealthyList.rebuild(app, SatRepo.current) } catch (_: Throwable) { }
        }
        val rep = SatUpdateReport(
            System.currentTimeMillis(), auto, false, r.sources, r.totalLinks, r.added, r.removed, tested, ok, dead, suspect,
            dropped, SatHealth.quarantinedCount(app), refreshed.size, names.take(30)
        )
        SatUpdateState.addReport(app, rep, background)
        return rep
    }
}

/** زمان‌بندی به‌روزرسانی روزانهٔ پس‌زمینه (WorkManager). */
object SatUpdateScheduler {
    private const val WORK = "sat_auto_update_daily"

    /** با هر بار اجرای برنامه و ورود به صفحهٔ ماهواره‌ای صدا زده می‌شود. */
    fun ensureScheduled(c: Context) = schedule(c, false)

    /** بعد از تغییر تنظیمات: قیدها (شبکه) هم به‌روز می‌شوند. */
    fun onSettingsChanged(c: Context) = schedule(c, true)

    private fun schedule(c: Context, replace: Boolean) {
        try {
            val app = c.applicationContext
            val wm = WorkManager.getInstance(app)
            if (!SatUpdateSettings.autoEnabled(app) || !SatStore.noticeAccepted(app)) {
                wm.cancelUniqueWork(WORK)
                return
            }
            val net = if (SatUpdateSettings.wifiOnly(app)) NetworkType.UNMETERED else NetworkType.NOT_ROAMING
            val constraints = Constraints.Builder().setRequiredNetworkType(net).setRequiresBatteryNotLow(true).build()
            wm.enqueueUniquePeriodicWork(
                WORK,
                if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SatUpdateWorker>(24, TimeUnit.HOURS).setConstraints(constraints).build()
            )
        } catch (_: Throwable) {
        }
    }
}

/** کارگر پس‌زمینه: روزی یک بار لینک‌ها را جمع و می‌آزماید؛ گزارش برای بار بعدِ باز شدن صفحه نگه داشته می‌شود. */
class SatUpdateWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val app = applicationContext
        if (!SatUpdateSettings.autoEnabled(app) || !SatStore.noticeAccepted(app)) return Result.success()
        try {
            SatUpdater.run(app, auto = true, background = true, plan = SatUpdater.BACKGROUND, cancelled = { isStopped })
            SatUpdateSettings.setLastBackground(app, System.currentTimeMillis())
        } catch (_: Throwable) {
            // خطای شبکه و مانند آن؛ دورهٔ بعد دوباره تلاش می‌شود
        }
        return Result.success()
    }
}
