package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

/** آمار شخصی، نشان‌ها، رتبه و جدول برترین‌ها. */
class MyStatsActivity : BaseDictActivity() {
    private lateinit var box: LinearLayout

    override fun screenTitle(): String = "آمار و نشان‌های من"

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
            local.addView(label("روی همین گوشی", 14f, bold = true))
            line(local, "دیکشنری‌های ساخته‌شده", "${mine.size}")
            line(local, "واژه‌های افزوده‌شده", "$localWords")
            line(local, "دیکشنری‌های منتشرشده", "${DictionaryPublisher.publishedCount(this@MyStatsActivity)}")
            box.addView(local, lp())

            val user = AuthRepository.currentUser()
            var approved = 0L
            if (user == null) {
                box.addView(label("برای دیدن آمار آنلاین، رتبه و جدول برترین‌ها وارد حساب شوید.", 12.5f, secondary = true, center = true), lp(12))
                box.addView(button("ورود / ثبت‌نام") { startActivity(Intent(this@MyStatsActivity, AuthActivity::class.java)) }, lp(8))
            } else {
                val words = FirebaseFirestore.getInstance().collection("words").whereEqualTo("contributorId", user.uid)
                val total = runSafely { Counts.of(words) }
                val appr = runSafely { Counts.of(words.whereEqualTo("status", "approved")) }
                val pend = runSafely { Counts.of(words.whereEqualTo("status", "pending")) }
                val rej = runSafely { Counts.of(words.whereEqualTo("status", "rejected")) }
                approved = appr.getOrNull() ?: 0L
                val online = card()
                online.addView(label("واژه‌های ارسالی به فضای عمومی", 14f, bold = true))
                if (total.isFailure) {
                    online.addView(label(friendlyError(total.exceptionOrNull()!!), 12f, secondary = true), lp(4))
                } else {
                    line(online, "کل ارسال‌ها", "${total.getOrNull()}")
                    line(online, "تأییدشده", "$approved")
                    line(online, "در انتظار", "${pend.getOrNull() ?: 0}")
                    line(online, "ردشده", "${rej.getOrNull() ?: 0}")
                }
                val ranked = runSafely { Leaderboard.mine(user.uid) }.getOrNull() ?: 0L
                val rank = runSafely { Leaderboard.rank(ranked) }.getOrNull() ?: 0L
                line(online, "رتبه در بین مشارکت‌کنندگان", if (rank > 0) "$rank" else "—")
                box.addView(online, lp(10))
            }

            val learn = card()
            learn.addView(label("یادگیری و مرور", 14f, bold = true))
            line(learn, "هدف روزانه", "${StudyProgress.goal(this@MyStatsActivity)} مرور")
            line(learn, "امروز", "${StudyProgress.count(this@MyStatsActivity, 0)} مرور")
            line(learn, "روزهای پیاپی 🔥", "${StudyProgress.streak(this@MyStatsActivity)}")
            line(learn, "بهترین رشته", "${StudyProgress.best(this@MyStatsActivity)} روز")
            val week = StudyProgress.last7(this@MyStatsActivity)
            val peak = (week.maxOrNull() ?: 0).coerceAtLeast(1)
            week.forEachIndexed { i, n ->
                val name = when (i) { 0 -> "امروز"; 1 -> "دیروز"; else -> "$i روز پیش" }
                learn.addView(label("$name:  " + "▮".repeat((n * 12 / peak).coerceAtMost(12)) + "  $n", 12f, secondary = true), lp(3))
            }
            box.addView(learn, lp(10))

            val badges = listOf(
                Triple("نخستین گام", "اولین واژهٔ تأییدشده", approved >= 1),
                Triple("واژه‌ساز", "۱۰ واژهٔ تأییدشده", approved >= 10),
                Triple("پژوهشگر", "۵۰ واژهٔ تأییدشده", approved >= 50),
                Triple("استاد فرهنگ", "۲۰۰ واژهٔ تأییدشده", approved >= 200),
                Triple("گردآورنده", "۱۰۰ واژه در دیکشنری‌های خودتان", localWords >= 100),
                Triple("ناشر", "انتشار دست‌کم یک دیکشنری", DictionaryPublisher.publishedCount(this@MyStatsActivity) >= 1)
            )
            val bc = card()
            bc.addView(label("نشان‌ها", 14f, bold = true))
            for ((name, how, got) in badges) {
                val tv = label((if (got) "🏅 " else "🔒 ") + name + " — " + how, 13f, secondary = !got)
                bc.addView(tv, lp(6))
            }
            box.addView(bc, lp(10))

            val top = runSafely { Leaderboard.top(10) }.getOrNull().orEmpty()
            if (top.isNotEmpty()) {
                val tc = card()
                tc.addView(label("برترین مشارکت‌کنندگان", 14f, bold = true))
                top.forEachIndexed { i, (n, v) -> tc.addView(label("${i + 1}. $n — $v واژه", 13f), lp(4)) }
                box.addView(tc, lp(10))
            }
        }
    }
}
