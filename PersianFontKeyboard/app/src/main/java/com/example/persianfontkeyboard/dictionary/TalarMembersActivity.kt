package com.example.persianfontkeyboard.dictionary

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.showStyled
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch

/**
 * اعضای تالار: تعداد کل، تعداد و فهرست آنلاین‌ها (زنده)، فهرست همهٔ اعضا (صفحه‌به‌صفحه) و جستجوی آیدی.
 * هر ردیف آواتار + نام + @آیدی دارد؛ لمس = نمایه. ادمین اصلی با ضربهٔ طولانی می‌تواند پیام‌های آن کاربر را پاک کند.
 */
class TalarMembersActivity : BaseDictActivity() {

    override fun screenTitle(): String = AppLang.t("اعضای تالار", "Forum members")

    private lateinit var summary: TextView
    private lateinit var onlineBox: LinearLayout
    private lateinit var allBox: LinearLayout
    private lateinit var searchBox: LinearLayout
    private lateinit var moreBtn: Button
    private lateinit var query: EditText

    private var presenceReg: ListenerRegistration? = null
    private var online: List<OnlineUser> = emptyList()
    private var total = -1L
    private var cursor: DocumentSnapshot? = null
    private var ended = false
    private var loading = false
    private var superAdmin = false
    private val shownUids = HashSet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        summary = label("", 15f, bold = true)
        content.addView(summary)

        // جستجوی دقیق با آیدی
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        query = input(AppLang.t("جستجو با آیدی (مثلاً ali_k)", "Search by ID (e.g. ali_k)"))
        row.addView(query, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button(AppLang.t("بیاب", "Find")) { search() }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
        content.addView(row, lp(10))
        searchBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(searchBox, lp(6))

        content.addView(label(AppLang.t("🟢 آنلاین‌ها", "🟢 Online"), 14f, bold = true), lp(16))
        onlineBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(onlineBox, lp(6))

        content.addView(label(AppLang.t("👥 همهٔ اعضا", "👥 All members"), 14f, bold = true), lp(16))
        allBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(allBox, lp(6))
        moreBtn = button(AppLang.t("نمایش بیشتر", "Show more"), filled = false) { loadMore() }
        content.addView(moreBtn, lp(8))

        lifecycleScope.launch {
            superAdmin = runCatching { AppFeatures.isSuperAdmin() }.getOrDefault(false)
        }
        lifecycleScope.launch {
            total = runCatching { TalarMembers.count() }.getOrDefault(-1L)
            refreshSummary()
        }
        loadMore()
    }

    override fun onStart() {
        super.onStart()
        presenceReg = TalarPresence.listen(
            onData = { list -> online = TalarPresence.onlineOnly(list, System.currentTimeMillis()); renderOnline(); refreshSummary() },
            onError = { }
        )
    }

    override fun onStop() {
        presenceReg?.remove()
        presenceReg = null
        super.onStop()
    }

    private fun refreshSummary() {
        val t = if (total >= 0) talarNum(total) else "…"
        summary.text = AppLang.t(
            "👥 $t عضو  •  🟢 ${talarNum(online.size.toLong())} آنلاین",
            "👥 $t members  •  🟢 ${talarNum(online.size.toLong())} online"
        )
    }

    private fun renderOnline() {
        onlineBox.removeAllViews()
        if (online.isEmpty()) {
            onlineBox.addView(label(AppLang.t("اکنون کسی آنلاین نیست.", "Nobody is online right now."), 12.5f, secondary = true))
            return
        }
        for (u in online) {
            onlineBox.addView(row(u.uid, u.name, u.handle, u.emoji, u.color, isOnline = true), lp(4))
        }
    }

    private fun loadMore() {
        if (loading || ended) return
        loading = true
        moreBtn.isEnabled = false
        lifecycleScope.launch {
            runSafely { TalarMembers.page(cursor) }
                .onSuccess { page ->
                    cursor = page.last ?: cursor
                    ended = page.end
                    val onlineIds = online.map { it.uid }.toHashSet()
                    for (m in page.members) {
                        if (!shownUids.add(m.uid)) continue
                        allBox.addView(row(m.uid, m.name, m.handle, m.emoji, m.color, onlineIds.contains(m.uid)), lp(4))
                    }
                    moreBtn.visibility = if (ended) View.GONE else View.VISIBLE
                    if (shownUids.isEmpty() && ended) {
                        allBox.addView(label(AppLang.t("هنوز عضوی نمایه نساخته است.", "Nobody has created a profile yet."), 12.5f, secondary = true))
                    }
                }
                .onFailure { toast(friendlyError(it)) }
            loading = false
            moreBtn.isEnabled = true
        }
    }

    private fun search() {
        val h = ProfileRepository.normalizeHandle(query.text.toString())
        searchBox.removeAllViews()
        if (h.isEmpty()) return
        lifecycleScope.launch {
            runSafely { ProfileRepository.publicByHandle(h) }
                .onSuccess { p ->
                    if (p == null) {
                        searchBox.addView(label(AppLang.t("کاربری با این آیدی پیدا نشد.", "No user with this ID."), 12.5f, secondary = true))
                    } else {
                        searchBox.addView(row(p.uid, p.name, p.handle, p.emoji, p.color, online.any { it.uid == p.uid }))
                    }
                }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    /** یک ردیف عضو: آواتار + نام + @آیدی + نقطهٔ آنلاین. */
    private fun row(uid: String, name: String, handle: String, emoji: String, colorIdx: Int, isOnline: Boolean): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(color(R.attr.appSurface), 0, 12)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { startActivity(UserProfileActivity.intent(this@TalarMembersActivity, uid = uid, handle = handle)) }
            setOnLongClickListener { if (superAdmin && uid != AuthRepository.currentUser()?.uid) { askDeleteAll(uid, name, handle); true } else false }
        }
        val av = AvatarFactory.view(this, name, emoji, colorIdx, 40)
        r.addView(av, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(10) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(name.ifBlank { "—" }, 14f, bold = true))
        if (handle.isNotBlank()) col.addView(label("@$handle", 11.5f, secondary = true))
        r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (isOnline) r.addView(label("🟢", 12f))
        return r
    }

    private fun askDeleteAll(uid: String, name: String, handle: String) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پاک‌کردن پیام‌های ${name.ifBlank { "@$handle" }}؟", "Delete all messages of ${name.ifBlank { "@$handle" }}?"))
            .setMessage(AppLang.t("همهٔ پیام‌های این کاربر در تالار برای همیشه حذف می‌شود.", "All of this user's messages in the forum will be deleted permanently."))
            .setPositiveButton(AppLang.t("پاک شود", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { TalarAdminOps.deleteAllByUser(uid) }
                        .onSuccess { toast(AppLang.t("${talarNum(it.toLong())} پیام حذف شد.", "$it messages deleted.")) }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
