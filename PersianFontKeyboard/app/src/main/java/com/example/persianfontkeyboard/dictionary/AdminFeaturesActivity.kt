package com.example.persianfontkeyboard.dictionary

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.showStyled
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * «کنترل ویژگی‌ها» در پنل ادمین:
 *  • هوش مصنوعی و تالار گفتگو برای همهٔ کاربران (فقط ادمین اصلی: admins/{uid}.super = true)
 *  • غیرفعال کردن تالار برای یک یا چند کاربر خاص (با آیدی اختصاصی؛ هر ادمین): «فقط خواندن» یا «غیرفعال کامل»
 */
class AdminFeaturesActivity : BaseDictActivity() {

    override fun screenTitle(): String = "کنترل ویژگی‌ها"

    private lateinit var globalBox: LinearLayout
    private lateinit var bansBox: LinearLayout
    private var superAdmin = false
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(label("برای همهٔ کاربران", 15f, bold = true))
        globalBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(globalBox, lp(6))

        content.addView(label("تالار گفتگو برای کاربران خاص", 15f, bold = true), lp(18))
        content.addView(buildBanForm(), lp(6))
        content.addView(label("کاربران دارای محدودیت", 13f, secondary = true), lp(14))
        bansBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(bansBox, lp(6))

        addBarAction("بازخوانی") { loadAll() }
        loadAll()
    }

    private fun loadAll() {
        loadGlobal()
        loadBans()
    }

    // ───────────────────────── کلیدهای سراسری ─────────────────────────

    private fun loadGlobal() {
        globalBox.removeAllViews()
        globalBox.addView(label("در حال بارگیری…", 13f, secondary = true))
        lifecycleScope.launch {
            if (!(try { AuthRepository.isAdmin() } catch (_: Throwable) { false })) {
                globalBox.removeAllViews()
                globalBox.addView(label("این بخش فقط برای ادمین است.", 13f, center = true))
                return@launch
            }
            superAdmin = AppFeatures.isSuperAdmin()
            val st = AppFeatures.state(force = true)
            globalBox.removeAllViews()
            globalBox.addView(featureCard("🤖 هوش مصنوعی (ترجمه با AI و Claude در تالار)", st.ai) { on ->
                AppFeatures.set(ai = on, chat = null)
            })
            globalBox.addView(featureCard("🗨 تالار گفتگو", st.chat) { on ->
                AppFeatures.set(ai = null, chat = on)
            }, lp(8))
            if (!superAdmin) {
                globalBox.addView(
                    label("تغییر این دو کلید فقط برای «ادمین اصلی» است (سند admins/UID با فیلد super = true).", 11.5f, secondary = true),
                    lp(6)
                )
            }
        }
    }

    private fun featureCard(title: String, on: Boolean, apply: suspend (Boolean) -> Unit): LinearLayout {
        val c = card()
        c.addView(label(title, 14f, bold = true))
        c.addView(label(if (on) "وضعیت: روشن برای همه" else "وضعیت: ⛔ خاموش برای همه", 12.5f, secondary = true), lp(3))
        val b = button(if (on) "خاموش کردن برای همه" else "روشن کردن برای همه", filled = !on) {
            if (busy) return@button
            AlertDialog.Builder(this)
                .setTitle(if (on) "خاموش کردن؟" else "روشن کردن؟")
                .setMessage(
                    if (on) "«$title» برای همهٔ کاربران خاموش می‌شود (ادمین‌ها در تالار همچنان دسترسی دارند)."
                    else "«$title» دوباره برای همه روشن می‌شود."
                )
                .setPositiveButton("تأیید") { _, _ ->
                    busy = true
                    lifecycleScope.launch {
                        try {
                            apply(!on)
                            toast("انجام شد.")
                        } catch (e: Throwable) {
                            toast(if (e.message?.contains("PERMISSION_DENIED") == true) "فقط ادمین اصلی می‌تواند این کلید را عوض کند." else (e.message ?: "انجام نشد."))
                        } finally {
                            busy = false
                            loadGlobal()
                        }
                    }
                }
                .setNegativeButton("انصراف", null)
                .showStyled()
        }
        b.isEnabled = superAdmin
        c.addView(b, lp(8))
        return c
    }

    // ───────────────────────── محدودیت تالار برای کاربران خاص ─────────────────────────

    private fun buildBanForm(): LinearLayout {
        val c = card()
        c.addView(label("آیدی اختصاصی یک یا چند کاربر را بنویسید (با فاصله، ویرگول یا خط جدید جدا کنید).", 12f, secondary = true))
        val handles = input("مثلاً: ali_k  sara12")
        handles.minLines = 2
        c.addView(handles, lp(6))
        val modeSp = spinner(listOf("فقط خواندن (نمی‌تواند پیام بدهد)", "غیرفعال کامل (نه می‌خواند نه می‌نویسد)"))
        c.addView(modeSp, lp(8))
        val reason = input("دلیل (اختیاری)")
        c.addView(reason, lp(6))
        c.addView(button("اعمال محدودیت تالار", filled = true) {
            val list = handles.text.toString().lowercase(Locale.ROOT).split(Regex("[\\s,،;]+")).map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() }.distinct()
            if (list.isEmpty()) { toast("آیدی‌ای وارد نشده."); return@button }
            if (busy) return@button
            val mode = if (modeSp.selectedItemPosition == 1) "block" else "mute"
            busy = true
            lifecycleScope.launch {
                val ok = ArrayList<String>()
                val failed = ArrayList<String>()
                for (h in list) {
                    try {
                        val uid = FirebaseFirestore.getInstance().collection("handles").document(h).get().await().getString("uid")
                        if (uid.isNullOrBlank()) { failed.add(h); continue }
                        ChatRepository.ban(uid, h, mode, reason.text.toString().trim(), h)
                        ok.add(h)
                    } catch (_: Throwable) {
                        failed.add(h)
                    }
                }
                busy = false
                toast(
                    (if (ok.isNotEmpty()) "اعمال شد: ${ok.joinToString("، ")}" else "") +
                        (if (failed.isNotEmpty()) "  ناموفق/نامعتبر: ${failed.joinToString("، ")}" else "")
                )
                if (ok.isNotEmpty()) { handles.setText(""); loadBans() }
            }
        }, lp(10))
        return c
    }

    private fun loadBans() {
        bansBox.removeAllViews()
        lifecycleScope.launch {
            val docs = try {
                FirebaseFirestore.getInstance().collection("chatBans").limit(200).get().await().documents
            } catch (e: Throwable) {
                bansBox.addView(label("بارگیری فهرست ناموفق بود (فقط ادمین): ${e.message ?: ""}", 12.5f, secondary = true))
                return@launch
            }
            if (docs.isEmpty()) {
                bansBox.addView(label("کاربری محدود نشده است.", 13f, secondary = true))
                return@launch
            }
            val fmt = SimpleDateFormat("yyyy/MM/dd", Locale.US)
            for (d in docs) {
                val uid = d.id
                val handle = d.getString("handle").orEmpty().ifBlank { d.getString("name").orEmpty() }.ifBlank { uid.take(8) }
                val mode = if (d.getString("mode") == "block") "غیرفعال کامل" else "فقط خواندن"
                val at = d.getTimestamp("at")?.toDate()?.let { fmt.format(Date(it.time)) } ?: ""
                val reason = d.getString("reason").orEmpty()
                val c = card()
                c.addView(label("@$handle — $mode", 14f, bold = true))
                c.addView(label(at + if (reason.isNotBlank()) " • $reason" else "", 11.5f, secondary = true), lp(3))
                c.addView(button("رفع محدودیت", filled = false) {
                    lifecycleScope.launch {
                        try { ChatRepository.unban(uid); toast("محدودیت برداشته شد."); loadBans() }
                        catch (e: Throwable) { toast(e.message ?: "انجام نشد.") }
                    }
                }, lp(6))
                bansBox.addView(c, lp(8))
            }
        }
    }
}
