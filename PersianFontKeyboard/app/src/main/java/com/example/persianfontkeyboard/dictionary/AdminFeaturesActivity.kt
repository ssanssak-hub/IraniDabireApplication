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
import com.example.persianfontkeyboard.AppLang

/**
 * «کنترل ویژگی‌ها» در پنل ادمین:
 *  • هوش مصنوعی و تالار گفتگو برای همهٔ کاربران (فقط ادمین اصلی: admins/{uid}.super = true)
 *  • غیرفعال کردن تالار برای یک یا چند کاربر خاص (با آیدی اختصاصی؛ هر ادمین): «فقط خواندن» یا «غیرفعال کامل»
 */
class AdminFeaturesActivity : BaseDictActivity() {

    override fun screenTitle(): String = AppLang.t("کنترل ویژگی‌ها", "Feature control")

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

        content.addView(label(AppLang.t("برای همهٔ کاربران", "For all users"), 15f, bold = true))
        globalBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(globalBox, lp(6))

        content.addView(label(AppLang.t("تالار گفتگو برای کاربران خاص", "Forum for specific users"), 15f, bold = true), lp(18))
        content.addView(buildBanForm(), lp(6))
        content.addView(label(AppLang.t("کاربران دارای محدودیت", "Restricted users"), 13f, secondary = true), lp(14))
        bansBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(bansBox, lp(6))

        addBarAction(AppLang.t("بازخوانی", "Reload")) { loadAll() }
        loadAll()
    }

    private fun loadAll() {
        loadGlobal()
        loadBans()
    }

    // ───────────────────────── کلیدهای سراسری ─────────────────────────

    private fun loadGlobal() {
        globalBox.removeAllViews()
        globalBox.addView(label(AppLang.t("در حال بارگیری…", "Loading…"), 13f, secondary = true))
        lifecycleScope.launch {
            if (!(try { AuthRepository.isAdmin() } catch (_: Throwable) { false })) {
                globalBox.removeAllViews()
                globalBox.addView(label(AppLang.t("این بخش فقط برای ادمین است.", "This section is for admins only."), 13f, center = true))
                return@launch
            }
            superAdmin = AppFeatures.isSuperAdmin()
            val st = AppFeatures.state(force = true)
            globalBox.removeAllViews()
            globalBox.addView(featureCard(AppLang.t("🤖 هوش مصنوعی (ترجمه با AI و Claude در تالار)", "🤖 AI (translation with AI and Claude in the forum)"), st.ai) { on ->
                AppFeatures.set(ai = on, chat = null)
            })
            globalBox.addView(featureCard(AppLang.t("🗨 تالار گفتگو", "🗨 Forum"), st.chat) { on ->
                AppFeatures.set(ai = null, chat = on)
            }, lp(8))
            globalBox.addView(featureCard(AppLang.t("🌐 ترجمهٔ هوش مصنوعی برنامه (در «موتور ترجمه»)", "🌐 App AI translation (in the “Translation engine”)"), st.translateAi) { on ->
                AppFeatures.set(ai = null, chat = null, translateAi = on)
            }, lp(8))
            globalBox.addView(featureCard(AppLang.t("🧩 افزودن و دانلود بستهٔ ترجمه (فایل از گوشی، GitHub، Hugging Face) توسط کاربران", "🧩 Users adding/downloading translation packs (phone file, GitHub, Hugging Face)"), st.packs) { on ->
                AppFeatures.set(ai = null, chat = null, packs = on)
            }, lp(8))
            if (!superAdmin) {
                globalBox.addView(
                    label(AppLang.t("تغییر این کلیدها فقط برای «ادمین اصلی» است (سند admins/UID با فیلد super = true).", "Changing these switches is only for the “main admin” (the document admins/UID with the field super = true)."), 11.5f, secondary = true),
                    lp(6)
                )
            }
        }
    }

    private fun featureCard(title: String, on: Boolean, apply: suspend (Boolean) -> Unit): LinearLayout {
        val c = card()
        c.addView(label(title, 14f, bold = true))
        c.addView(label(if (on) AppLang.t("وضعیت: روشن برای همه", "Status: on for everyone") else AppLang.t("وضعیت: ⛔ خاموش برای همه", "Status: ⛔ off for everyone"), 12.5f, secondary = true), lp(3))
        val b = button(if (on) AppLang.t("خاموش کردن برای همه", "Turn off for everyone") else AppLang.t("روشن کردن برای همه", "Turn on for everyone"), filled = !on) {
            if (busy) return@button
            AlertDialog.Builder(this)
                .setTitle(if (on) AppLang.t("خاموش کردن؟", "Turn off?") else AppLang.t("روشن کردن؟", "Turn on?"))
                .setMessage(
                    if (on) AppLang.t("«$title» برای همهٔ کاربران خاموش می‌شود (ادمین‌ها در تالار همچنان دسترسی دارند).", "“$title” will be turned off for all users (admins still have access in the forum).")
                    else AppLang.t("«$title» دوباره برای همه روشن می‌شود.", "“$title” will be turned on again for everyone.")
                )
                .setPositiveButton(AppLang.t("تأیید", "Confirm")) { _, _ ->
                    busy = true
                    lifecycleScope.launch {
                        try {
                            apply(!on)
                            toast(AppLang.t("انجام شد.", "Done."))
                        } catch (e: Throwable) {
                            toast(if (e.message?.contains("PERMISSION_DENIED") == true) AppLang.t("فقط ادمین اصلی می‌تواند این کلید را عوض کند.", "Only the main admin can change this switch.") else (e.message ?: AppLang.t("انجام نشد.", "It wasn't done.")))
                        } finally {
                            busy = false
                            loadGlobal()
                        }
                    }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
        b.isEnabled = superAdmin
        c.addView(b, lp(8))
        return c
    }

    // ───────────────────────── محدودیت تالار برای کاربران خاص ─────────────────────────

    private fun buildBanForm(): LinearLayout {
        val c = card()
        c.addView(label(AppLang.t("آیدی اختصاصی یک یا چند کاربر را بنویسید (با فاصله، ویرگول یا خط جدید جدا کنید).", "Write the personal ID of one or more users (separate with spaces, commas or new lines)."), 12f, secondary = true))
        val handles = input(AppLang.t("مثلاً: ali_k  sara12", "For example: ali_k  sara12"))
        handles.minLines = 2
        c.addView(handles, lp(6))
        val modeSp = spinner(listOf(AppLang.t("فقط خواندن (نمی‌تواند پیام بدهد)", "Read only (can't post)"), AppLang.t("غیرفعال کامل (نه می‌خواند نه می‌نویسد)", "Fully disabled (neither reads nor writes)")))
        c.addView(modeSp, lp(8))
        val reason = input(AppLang.t("دلیل (اختیاری)", "Reason (optional)"))
        c.addView(reason, lp(6))
        c.addView(button(AppLang.t("اعمال محدودیت تالار", "Apply forum restriction"), filled = true) {
            val list = handles.text.toString().lowercase(Locale.ROOT).split(Regex("[\\s,،;]+")).map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() }.distinct()
            if (list.isEmpty()) { toast(AppLang.t("آیدی‌ای وارد نشده.", "No ID was entered.")); return@button }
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
                    (if (ok.isNotEmpty()) AppLang.t("اعمال شد: ${ok.joinToString("، ")}", "Applied: ${ok.joinToString(", ")}") else "") +
                        (if (failed.isNotEmpty()) AppLang.t("  ناموفق/نامعتبر: ${failed.joinToString("، ")}", "  Failed/invalid: ${failed.joinToString(", ")}") else "")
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
                bansBox.addView(label(AppLang.t("بارگیری فهرست ناموفق بود (فقط ادمین): ${e.message ?: ""}", "Loading the list failed (admin only): ${e.message ?: ""}"), 12.5f, secondary = true))
                return@launch
            }
            if (docs.isEmpty()) {
                bansBox.addView(label(AppLang.t("کاربری محدود نشده است.", "No user is restricted."), 13f, secondary = true))
                return@launch
            }
            val fmt = SimpleDateFormat("yyyy/MM/dd", Locale.US)
            for (d in docs) {
                val uid = d.id
                val handle = d.getString("handle").orEmpty().ifBlank { d.getString("name").orEmpty() }.ifBlank { uid.take(8) }
                val mode = if (d.getString("mode") == "block") AppLang.t("غیرفعال کامل", "Fully disabled") else AppLang.t("فقط خواندن", "Read only")
                val at = d.getTimestamp("at")?.toDate()?.let { fmt.format(Date(it.time)) } ?: ""
                val reason = d.getString("reason").orEmpty()
                val c = card()
                c.addView(label("@$handle — $mode", 14f, bold = true))
                c.addView(label(at + if (reason.isNotBlank()) " • $reason" else "", 11.5f, secondary = true), lp(3))
                c.addView(button(AppLang.t("رفع محدودیت", "Lift restriction"), filled = false) {
                    lifecycleScope.launch {
                        try { ChatRepository.unban(uid); toast(AppLang.t("محدودیت برداشته شد.", "The restriction was lifted.")); loadBans() }
                        catch (e: Throwable) { toast(e.message ?: AppLang.t("انجام نشد.", "It wasn't done.")) }
                    }
                }, lp(6))
                bansBox.addView(c, lp(8))
            }
        }
    }
}
