package com.example.persianfontkeyboard.wordgame.ui

import android.content.Intent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.dictionary.AuthActivity
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.friendlyError
import com.example.persianfontkeyboard.wordgame.data.GameLeaderboard
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.data.LeaderEntry
import com.example.persianfontkeyboard.wordgame.puzzle.PuzzleLeaderboardDialog
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

/**
 * پنجرهٔ «رتبه‌بندی بازیکنان»: رتبهٔ من + ۵۰ بازیکن برتر، با نام، امتیاز و زبان و خطی که بیشترین امتیاز را
 * در آن گرفته‌اند. بازیکنی که ۷ روز بازی نکند خودکار از جدول حذف می‌شود.
 * دکمهٔ «رتبه‌بندی جورچین نگاره» جدول جداگانهٔ پازل تصویری را باز می‌کند.
 */
object GameLeaderboardDialog {

    private fun medal(rank: Int): String = when (rank) {
        1 -> "🥇"
        2 -> "🥈"
        3 -> "🥉"
        else -> "$rank."
    }

    private fun ago(ms: Long): String {
        if (ms <= 0L) return ""
        val days = ((System.currentTimeMillis() - ms) / 86_400_000L).toInt().coerceAtLeast(0)
        return if (days == 0) AppLang.t("امروز", "Today") else AppLang.t("$days روز پیش", "$days days ago")
    }

    private fun where(e: LeaderEntry): String {
        val s = if (e.script.isBlank()) e.languageName else "${e.languageName} · ${e.script}"
        return s
    }

    fun show(a: AppCompatActivity) {
        val st = GameStyle(a)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(st.dp(16), st.dp(12), st.dp(16), st.dp(8))
            layoutDirection = AppLang.layoutDirection
            setBackgroundColor(st.surface)
        }
        val dialog = AlertDialog.Builder(a)
            .setTitle(AppLang.t("رتبه‌بندی بازیکنان", "Player leaderboard"))
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .show()

        fun row(e: LeaderEntry): LinearLayout {
            val r = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                background = if (e.isMe) st.gradientBg(st.withAlpha(st.accent, 70), st.withAlpha(st.accent, 30), 12, st.accent)
                else st.roundBg(st.withAlpha(st.secondary, 25), 0, 12)
                setPadding(st.dp(10), st.dp(8), st.dp(10), st.dp(8))
                contentDescription = AppLang.t("رتبهٔ ${e.rank}، ${e.username}، امتیاز ${e.score}، ${where(e)}", "Rank ${e.rank}, ${e.username}, score ${e.score}, ${where(e)}")
            }
            val top = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            top.addView(st.label(medal(e.rank), 14f, bold = true), LinearLayout.LayoutParams(st.dp(40), -2))
            top.addView(st.label(e.username + if (e.isMe) AppLang.t("  (شما)", "  (you)") else "", 13.5f, bold = true), st.lp(0, 1f))
            top.addView(st.label("${e.score}", 14f, bold = true))
            r.addView(top)
            val sub = StringBuilder(where(e))
            if (e.solved > 0) sub.append(AppLang.t("  ·  ${e.solved} مرحله", "  ·  ${e.solved} levels"))
            val when_ = ago(e.lastPlayedMs)
            if (when_.isNotEmpty()) sub.append(AppLang.t("  ·  آخرین بازی: $when_", "  ·  last game: $when_"))
            r.addView(st.label(sub.toString(), 11.5f, dim = true), st.lp(2))
            return r
        }

        fun load() {
            box.removeAllViews()
            box.addView(
                st.label(
                    AppLang.t("امتیاز بالاترین بازی هر بازیکن (مجموع بهترین امتیاز مرحله‌های یک زبان و خط). ", "The score of each player's best game (the sum of the best level scores of one language and script). ") +
                        AppLang.t("هر کس ${GameLeaderboard.EXPIRE_DAYS} روز بازی نکند خودکار از جدول حذف می‌شود.", "Anyone who doesn't play for ${GameLeaderboard.EXPIRE_DAYS} days is removed from the table automatically."),
                    12f, dim = true
                )
            )
            // جدول جداگانهٔ «جورچین نگاره» (پازل تصویری)
            box.addView(st.button(AppLang.t("🧩 رتبه‌بندی جورچین نگاره", "🧩 Picture puzzle leaderboard"), filled = false) {
                PuzzleLeaderboardDialog.show(a)
            }, st.lp(10))
            if (!AuthRepository.isSignedIn()) {
                box.addView(st.label(AppLang.t("برای دیدن جدول و ثبت امتیازتان وارد حساب شوید؛ نام نمایشی شما همان نام حساب است.", "To see the table and record your score, sign in; your display name is your account name."), 13f, center = true), st.lp(16))
                box.addView(st.button(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up")) {
                    a.startActivity(Intent(a, AuthActivity::class.java))
                    dialog.dismiss()
                }, st.lp(10))
                return
            }
            val sw = SwitchCompat(a).apply {
                text = AppLang.t("امتیاز من در جدول نمایش داده شود", "Show my score in the table")
                textSize = 13f
                setTextColor(st.text)
                isChecked = GameSettings.leaderboard(a)
                minHeight = st.dp(48)
                setOnCheckedChangeListener { _, on ->
                    GameSettings.setLeaderboard(a, on)
                    if (on) {
                        GameLeaderboard.publishAsync(a, force = true)
                        Toast.makeText(a, AppLang.t("امتیاز شما ثبت می‌شود؛ چند لحظه بعد «تازه‌سازی» را بزنید.", "Your score is recorded; tap “Refresh” in a moment."), Toast.LENGTH_SHORT).show()
                    } else {
                        a.lifecycleScope.launch { runCatching { GameLeaderboard.removeMine(a) } }
                        Toast.makeText(a, AppLang.t("امتیاز شما از جدول برداشته شد.", "Your score was removed from the table."), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            box.addView(sw, st.lp(8))
            val status = st.label(AppLang.t("در حال دریافت جدول…", "Receiving the table…"), 13f, center = true, dim = true)
            box.addView(status, st.lp(12))

            a.lifecycleScope.launch {
                val topRes = runCatching { GameLeaderboard.top() }
                val mineRes = runCatching { GameLeaderboard.mine() }
                box.removeView(status)
                val err = topRes.exceptionOrNull() ?: mineRes.exceptionOrNull()
                if (err != null && topRes.getOrNull() == null) {
                    box.addView(st.label(friendlyError(err), 12.5f, center = true), st.lp(12))
                    box.addView(st.button(AppLang.t("تلاش دوباره", "Try again"), filled = false) { load() }, st.lp(8))
                    return@launch
                }
                val mine = mineRes.getOrNull()
                if (mine != null) {
                    box.addView(st.label(AppLang.t("رتبهٔ شما", "Your rank"), 13f, bold = true), st.lp(10))
                    box.addView(row(mine), st.lp(4))
                } else if (GameSettings.leaderboard(a)) {
                    box.addView(st.label(AppLang.t("هنوز امتیازی از شما در جدول نیست؛ یک مرحله را حل کنید.", "You have no score in the table yet; solve a level."), 12.5f, dim = true), st.lp(10))
                }
                val list = topRes.getOrNull().orEmpty()
                box.addView(st.label(AppLang.t("برترین بازیکنان", "Top players"), 13f, bold = true), st.lp(12))
                if (list.isEmpty()) {
                    box.addView(st.label(AppLang.t("هنوز کسی در جدول نیست.", "There is nobody in the table yet."), 12.5f, dim = true), st.lp(6))
                }
                for (e in list) box.addView(row(e), st.lp(6))
                box.addView(st.button(AppLang.t("🔄 تازه‌سازی", "🔄 Refresh"), filled = false) { load() }, st.lp(12))
                if (mine != null) {
                    box.addView(st.button(AppLang.t("حذف امتیاز من از جدول", "Remove my score from the table"), filled = false) {
                        AlertDialog.Builder(a)
                            .setMessage(AppLang.t("امتیاز و رتبهٔ شما از جدول پاک شود؟ با بازی‌کردن دوباره ثبت می‌شود.", "Delete your score and rank from the table? It's recorded again when you play."))
                            .setPositiveButton(AppLang.t("پاک کن", "Delete")) { _, _ ->
                                a.lifecycleScope.launch {
                                    runCatching { GameLeaderboard.removeMine(a) }
                                    load()
                                }
                            }
                            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                            .show()
                    }, st.lp(6))
                }
            }
        }
        load()
    }
}
