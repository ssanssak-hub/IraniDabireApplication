package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

/** آمار شخصی، نشان‌ها، رتبه و جدول برترین‌ها. */
class MyStatsActivity : BaseDictActivity() {
    private lateinit var box: LinearLayout

    override fun screenTitle(): String = AppLang.t("آمار و نشان‌های من", "My statistics and badges")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(box, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun line(c: LinearLayout, title: String, value: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(label(title, 13.5f), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label(value, 14f, bold = true))
        c.addView(row, lp(6))
    }

    private fun render() {
        lifecycleScope.launch {
            box.removeAllViews()
            val repo = DictionaryRepository.get(this@MyStatsActivity)
            repo.ensureSeeded()
            val mine = repo.allDictionaries().filter { it.dictionary.canEdit() }
            val localWords = mine.sumOf { it.wordCount }

            val local = card()
            local.addView(label(AppLang.t("روی همین گوشی", "On this phone"), 14f, bold = true))
            line(local, AppLang.t("دیکشنری‌های ساخته‌شده", "Dictionaries created"), "${mine.size}")
            line(local, AppLang.t("واژه‌های افزوده‌شده", "Words added"), "$localWords")
            line(local, AppLang.t("دیکشنری‌های منتشرشده", "Published dictionaries"), "${DictionaryPublisher.publishedCount(this@MyStatsActivity)}")
            box.addView(local, lp())

            val user = AuthRepository.currentUser()
            var approved = 0L
            if (user == null) {
                box.addView(label(AppLang.t("برای دیدن آمار آنلاین، رتبه و جدول برترین‌ها وارد حساب شوید.", "To see online statistics, rank and the leaderboard, sign in."), 12.5f, secondary = true, center = true), lp(12))
                box.addView(button(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up")) { startActivity(Intent(this@MyStatsActivity, AuthActivity::class.java)) }, lp(8))
            } else {
                val words = FirebaseFirestore.getInstance().collection("words").whereEqualTo("contributorId", user.uid)
                val total = runSafely { Counts.of(words) }
                val appr = runSafely { Counts.of(words.whereEqualTo("status", "approved")) }
                val pend = runSafely { Counts.of(words.whereEqualTo("status", "pending")) }
                val rej = runSafely { Counts.of(words.whereEqualTo("status", "rejected")) }
                approved = appr.getOrNull() ?: 0L
                val online = card()
                online.addView(label(AppLang.t("واژه‌های ارسالی به فضای عمومی", "Words sent to the public space"), 14f, bold = true))
                if (total.isFailure) {
                    online.addView(label(friendlyError(total.exceptionOrNull()!!), 12f, secondary = true), lp(4))
                } else {
                    line(online, AppLang.t("کل ارسال‌ها", "Total submissions"), "${total.getOrNull()}")
                    line(online, AppLang.t("تأییدشده", "Approved"), "$approved")
                    line(online, AppLang.t("در انتظار", "Pending"), "${pend.getOrNull() ?: 0}")
                    line(online, AppLang.t("ردشده", "Rejected"), "${rej.getOrNull() ?: 0}")
                }
                val ranked = runSafely { Leaderboard.mine(user.uid) }.getOrNull() ?: 0L
                val rank = runSafely { Leaderboard.rank(ranked) }.getOrNull() ?: 0L
                line(online, AppLang.t("رتبه در بین مشارکت‌کنندگان", "Rank among contributors"), if (rank > 0) "$rank" else "—")
                box.addView(online, lp(10))
            }

            val learn = card()
            learn.addView(label(AppLang.t("یادگیری و مرور", "Learning and review"), 14f, bold = true))
            line(learn, AppLang.t("هدف روزانه", "Daily goal"), AppLang.t("${StudyProgress.goal(this@MyStatsActivity)} مرور", "${StudyProgress.goal(this@MyStatsActivity)} reviews"))
            line(learn, AppLang.t("امروز", "Today"), AppLang.t("${StudyProgress.count(this@MyStatsActivity, 0)} مرور", "${StudyProgress.count(this@MyStatsActivity, 0)} reviews"))
            line(learn, AppLang.t("روزهای پیاپی 🔥", "Days in a row 🔥"), "${StudyProgress.streak(this@MyStatsActivity)}")
            line(learn, AppLang.t("بهترین رشته", "Best streak"), AppLang.t("${StudyProgress.best(this@MyStatsActivity)} روز", "${StudyProgress.best(this@MyStatsActivity)} days"))
            val week = StudyProgress.last7(this@MyStatsActivity)
            val peak = (week.maxOrNull() ?: 0).coerceAtLeast(1)
            week.forEachIndexed { i, n ->
                val name = when (i) { 0 -> AppLang.t("امروز", "Today"); 1 -> AppLang.t("دیروز", "Yesterday"); else -> AppLang.t("$i روز پیش", "$i days ago") }
                learn.addView(label("$name:  " + "▮".repeat((n * 12 / peak).coerceAtMost(12)) + "  $n", 12f, secondary = true), lp(3))
            }
            box.addView(learn, lp(10))

            val badges = listOf(
                Triple(AppLang.t("نخستین گام", "First step"), AppLang.t("اولین واژهٔ تأییدشده", "First approved word"), approved >= 1),
                Triple(AppLang.t("واژه‌ساز", "Wordsmith"), AppLang.t("۱۰ واژهٔ تأییدشده", "10 approved words"), approved >= 10),
                Triple(AppLang.t("پژوهشگر", "Researcher"), AppLang.t("۵۰ واژهٔ تأییدشده", "50 approved words"), approved >= 50),
                Triple(AppLang.t("استاد فرهنگ", "Master of lexicon"), AppLang.t("۲۰۰ واژهٔ تأییدشده", "200 approved words"), approved >= 200),
                Triple(AppLang.t("گردآورنده", "Collector"), AppLang.t("۱۰۰ واژه در دیکشنری‌های خودتان", "100 words in your own dictionaries"), localWords >= 100),
                Triple(AppLang.t("ناشر", "Publisher"), AppLang.t("انتشار دست‌کم یک دیکشنری", "Publishing at least one dictionary"), DictionaryPublisher.publishedCount(this@MyStatsActivity) >= 1)
            )
            val bc = card()
            bc.addView(label(AppLang.t("نشان‌ها", "Badges"), 14f, bold = true))
            for ((name, how, got) in badges) {
                val tv = label((if (got) "🏅 " else "🔒 ") + name + " — " + how, 13f, secondary = !got)
                bc.addView(tv, lp(6))
            }
            box.addView(bc, lp(10))

            val top = runSafely { Leaderboard.top(10) }.getOrNull().orEmpty()
            if (top.isNotEmpty()) {
                val tc = card()
                tc.addView(label(AppLang.t("برترین مشارکت‌کنندگان", "Top contributors"), 14f, bold = true))
                top.forEachIndexed { i, (n, v) -> tc.addView(label(AppLang.t("${i + 1}. $n — $v واژه", "${i + 1}. $n — $v words"), 13f), lp(4)) }
                box.addView(tc, lp(10))
            }
        }
    }
}
