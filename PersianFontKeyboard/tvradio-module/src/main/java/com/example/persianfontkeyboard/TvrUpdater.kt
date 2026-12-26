package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.tvradio.TvRadioLinkWorker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * مسیر کامل یک «به‌روزرسانی»: دریافت از همهٔ منبع‌ها ← آزمون سلامت لینک‌های مهم (علاقه‌مندی‌ها، اخیر، کانال‌های دارای
 * لینک مرده و جایگزین‌هایشان) ← کنار گذاشتن لینک‌های چندبار مرده و آوردن جایگزین سالم ← ساخت «گزارش به‌روزرسانی».
 * هم دکمهٔ دستی و هم کارگر روزانهٔ پس‌زمینه از همین‌جا می‌گذرند. باید روی نخ پس‌زمینه صدا زده شود.
 */
object TvrUpdater {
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
        onLoaded: (List<StreamItem>) -> Unit = {},
        onStatus: (String) -> Unit = {}
    ): TvrUpdateReport {
        val app = ctx.applicationContext
        onStatus(AppLang.t("در حال دریافت فهرست‌ها از منبع‌ها…", "Downloading the lists from the sources…"))
        val r = TvrRepo.load(app, true)
        onLoaded(r.items)
        val droppedBefore = TvrHealth.lastDroppedLinks()

        if (!r.fromNetwork) {
            val rep = TvrUpdateReport(System.currentTimeMillis(), auto, true, r.sources, r.totalLinks, 0, 0, 0, 0, 0, false, 0, TvrHealth.quarantinedCount(app), 0, emptyList())
            TvrUpdateState.addReport(app, rep, background)
            return rep
        }

        // وضعیت پیش از آزمون: کانال‌های «مسئله‌دار» (لینک مرده یا کنارگذاشته‌شده دارند) و وضعیت بهترین لینکشان
        val problem = LinkedHashSet<String>(TvrHealth.lastDroppedKeys())
        val preBest = HashMap<String, Int>()
        val deadBest = ArrayList<String>()
        for (item in r.items) {
            val st = TvrHealth.status(app, item.best.url)
            preBest[item.key] = st
            if (st == TvrHealth.DEAD) deadBest.add(item.key)
            if (item.variants.any { TvrHealth.status(app, it.url) == TvrHealth.DEAD }) problem.add(item.key)
        }
        val favs = TvrStore.favorites(app).filter { TvrRepo.find(it) != null }
        val recents = TvrStore.recents(app).filter { TvrRepo.find(it) != null }
        val keys = TvrReportLogic.selectKeys(problem, favs, recents, deadBest, plan.maxItems)
        val g1 = keys.filter { it in problem }.mapNotNull { TvrRepo.find(it) }
        val g2 = keys.filter { it !in problem }.mapNotNull { TvrRepo.find(it) }

        val deadline = System.currentTimeMillis() + plan.budgetMs
        val stop = { cancelled() || System.currentTimeMillis() > deadline }
        val progress = { d: Int, t: Int -> onStatus(AppLang.t("در حال آزمودن لینک‌ها… $d از $t", "Testing links… $d of $t")) }
        var tested = 0
        var ok = 0
        var dead = 0
        var suspect = false
        fun add(s: TvrHealth.Summary) {
            tested += s.tested; ok += s.ok; dead += s.dead
            if (s.suspect) suspect = true
        }
        try {
            if (g1.isNotEmpty()) add(TvrHealth.check(app, g1, true, stop, progress, 4))
            if (g2.isNotEmpty() && !stop()) add(TvrHealth.check(app, g2, true, stop, progress, 3))
        } catch (_: Throwable) {
        }

        // لینک‌های سالم جلو می‌آیند و لینک‌های چندبار مرده (با جایگزین) کنار می‌روند
        TvrRepo.rebuild(app)
        val post = HashMap<String, Int>()
        for (k in problem) TvrRepo.find(k)?.let { post[k] = TvrHealth.status(app, it.best.url) }
        val refreshed = TvrReportLogic.refreshed(problem, preBest, post)
        val names = refreshed.mapNotNull { TvrRepo.find(it)?.name }
        val dropped = (TvrHealth.lastDroppedLinks() - droppedBefore).coerceAtLeast(0)
        if (StreamSmartSettings.healthyAuto(app)) {
            try { TvrHealthyList.rebuild(app, TvrRepo.current) } catch (_: Throwable) { }
        }
        val rep = TvrUpdateReport(
            System.currentTimeMillis(), auto, false, r.sources, r.totalLinks, r.added, r.removed, tested, ok, dead, suspect,
            dropped, TvrHealth.quarantinedCount(app), refreshed.size, names.take(30)
        )
        TvrUpdateState.addReport(app, rep, background)
        return rep
    }
}

/** زمان‌بندی به‌روزرسانی روزانهٔ پس‌زمینه (WorkManager). */
object TvrUpdateScheduler {
    private const val WORK = "tvradio_auto_update_daily"

    /** با هر بار اجرای برنامه و ورود به صفحهٔ تلویزیون و رادیو صدا زده می‌شود. */
    fun ensureScheduled(c: Context) = schedule(c, false)

    /** بعد از تغییر تنظیمات: قیدها (شبکه) هم به‌روز می‌شوند. */
    fun onSettingsChanged(c: Context) = schedule(c, true)

    private fun schedule(c: Context, replace: Boolean) {
        try {
            val app = c.applicationContext
            val wm = WorkManager.getInstance(app)
            if (!TvrUpdateSettings.autoEnabled(app) || !TvrStore.noticeAccepted(app)) {
                wm.cancelUniqueWork(WORK)
                return
            }
            val net = if (TvrUpdateSettings.wifiOnly(app)) NetworkType.UNMETERED else NetworkType.NOT_ROAMING
            val constraints = Constraints.Builder().setRequiredNetworkType(net).setRequiresBatteryNotLow(true).build()
            wm.enqueueUniquePeriodicWork(
                WORK,
                if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<TvRadioLinkWorker>(24, TimeUnit.HOURS).setConstraints(constraints).build()
            )
        } catch (_: Throwable) {
        }
    }
}
