package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.R
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled

/** پروفایل من: نام، آیدی اختصاصی، درباره‌ام، آواتار و راه‌های ارتباطی با کنترل نمایش برای هرکدام. */
class ProfileEditActivity : BaseDictActivity() {

    private lateinit var content: LinearLayout
    private lateinit var avatarHolder: LinearLayout
    private lateinit var nameBox: EditText
    private lateinit var handleBox: EditText
    private lateinit var handleStatus: TextView
    private lateinit var bioBox: EditText
    private val rows = HashMap<String, Pair<EditText, SwitchCompat>>()
    private lateinit var otherLabelBox: EditText
    private var emoji = ""
    private var colorIdx = 0
    private var busy = false

    override fun screenTitle(): String = "پروفایل و آیدی من"

    private val emojis = listOf(
        "", "😀", "😎", "🤓", "🦁", "🐯", "🦊", "🐼", "🦉", "🐉", "🌙", "⭐",
        "🔥", "🌿", "📚", "✍️", "🏺", "🗿", "🪶", "🎨", "🎧", "🧠", "🚀", "🌍"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(28))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        if (!AuthRepository.isSignedIn()) {
            content.addView(label("برای ساخت پروفایل ابتدا وارد حساب شوید.", 13f, center = true, secondary = true), lp(24))
            content.addView(button("ورود / ثبت‌نام") { startActivity(Intent(this, AuthActivity::class.java)); finish() }, lp(10))
            return
        }
        content.addView(label("در حال دریافت…", 12f, center = true, secondary = true), lp(24))
        lifecycleScope.launch {
            // اگر آیدی ندارد، یکی خودکار ساخته می‌شود تا فرم همیشه مقدار داشته باشد
            runSafely { ProfileRepository.currentHandle() }
            runSafely { ProfileRepository.loadMine() }
                .onSuccess { build(it) }
                .onFailure {
                    content.removeAllViews()
                    content.addView(label(friendlyError(it), 12.5f, center = true, secondary = true), lp(24))
                }
        }
    }

    private fun build(d: MyProfileData) {
        content.removeAllViews()
        val p = d.profile
        emoji = p?.emoji.orEmpty()
        colorIdx = p?.color ?: AvatarFactory.colorIndexFor(AuthRepository.currentUser()?.uid.orEmpty())

        // ─── آواتار ───
        avatarHolder = LinearLayout(this).apply { gravity = Gravity.CENTER }
        content.addView(avatarHolder, lp(0))
        refreshAvatar()
        val colorRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        for (i in 0 until AvatarFactory.COLOR_COUNT) {
            val dot = View(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(AvatarFactory.color(i))
                }
                setOnClickListener { colorIdx = i; refreshAvatar() }
            }
            colorRow.addView(dot, LinearLayout.LayoutParams(dp(22), dp(22)).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        val colorScroll = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        colorScroll.addView(colorRow)
        content.addView(colorScroll, lp(8))
        content.addView(button("انتخاب ایموجی آواتار", filled = false) { pickEmoji() }, lp(6))

        // ─── نام و آیدی ───
        content.addView(label("نام نمایشی", 11.5f, secondary = true), lp(14))
        nameBox = input("نام شما (حداکثر ۴۰ نویسه)").apply {
            filters = arrayOf(InputFilter.LengthFilter(40))
            setText(p?.name ?: AuthRepository.displayName())
        }
        content.addView(nameBox, lp(2))

        content.addView(label("آیدی اختصاصی (یکتا)", 11.5f, secondary = true), lp(12))
        handleBox = input("مثلاً ali_dabir").apply {
            filters = arrayOf(InputFilter.LengthFilter(20))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            textDirection = View.TEXT_DIRECTION_LTR
            setText(p?.handle.orEmpty())
        }
        content.addView(handleBox, lp(2))
        handleStatus = label(
            "این آیدی کنار نظرها، دیکشنری‌هایی که می‌سازید و ارسال‌هایتان به گیت‌هاب و پیام‌های تالار نمایش داده می‌شود.",
            11f, secondary = true
        )
        content.addView(handleStatus, lp(4))
        content.addView(button("بررسی آزاد بودن آیدی", filled = false) { checkHandle() }, lp(4))

        content.addView(label("درباره‌ام", 11.5f, secondary = true), lp(12))
        bioBox = input("چند خط دربارهٔ خودتان (اختیاری، حداکثر ۲۰۰ نویسه)", 2).apply {
            filters = arrayOf(InputFilter.LengthFilter(200))
            setText(p?.bio.orEmpty())
        }
        content.addView(bioBox, lp(2))

        // ─── راه‌های ارتباطی ───
        content.addView(label("راه‌های ارتباطی", 14f, bold = true), lp(20))
        content.addView(
            label(
                "هر مورد را که پر کنید، با کلید کنارش مشخص می‌کنید دیگران ببینند یا نه. موارد خاموش فقط برای خودتان می‌ماند " +
                    "و هرگز در نمایهٔ عمومی ذخیره نمی‌شود.",
                11.5f, secondary = true
            ),
            lp(4)
        )
        rows.clear()
        for (f in ContactFields.all) {
            val c = card()
            c.addView(label("${f.icon}  ${f.title}", 13f, bold = true))
            val et = input(f.hint).apply {
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setText(d.values[f.key].orEmpty())
            }
            c.addView(et, lp(6))
            if (f.key == "other") {
                otherLabelBox = input("نام پلتفرم (مثلاً لینکدین)").apply {
                    setText(d.values[ContactFields.OTHER_LABEL].orEmpty())
                }
                c.addView(otherLabelBox, lp(6))
            }
            val sw = SwitchCompat(this).apply {
                text = "نمایش برای دیگران"
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = d.visible[f.key] == true
            }
            c.addView(sw, lp(6))
            content.addView(c, lp(8))
            rows[f.key] = et to sw
        }

        content.addView(button("ذخیره") { save() }, lp(20))
        content.addView(button("👁 دیدن نمایهٔ عمومی من", filled = false) {
            val uid = AuthRepository.currentUser()?.uid.orEmpty()
            startActivity(UserProfileActivity.intent(this, uid = uid))
        }, lp(8))
    }

    private fun refreshAvatar() {
        avatarHolder.removeAllViews()
        val name = if (::nameBox.isInitialized) nameBox.text.toString() else AuthRepository.displayName()
        avatarHolder.addView(
            AvatarFactory.view(this, name, emoji, colorIdx, 84),
            LinearLayout.LayoutParams(dp(84), dp(84))
        )
    }

    private fun pickEmoji() {
        val labels = emojis.map { if (it.isEmpty()) "بدون ایموجی (حرف اول نام)" else it }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("ایموجی آواتار")
            .setItems(labels) { _, i -> emoji = emojis[i]; refreshAvatar() }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun checkHandle() {
        val h = ProfileRepository.normalizeHandle(handleBox.text.toString())
        ProfileRepository.validateHandle(h)?.let { handleStatus.text = "✗ $it"; return }
        handleStatus.text = "در حال بررسی…"
        lifecycleScope.launch {
            runSafely { ProfileRepository.isHandleFree(h) }
                .onSuccess { handleStatus.text = if (it) "✓ «@$h» آزاد است." else "✗ «@$h» را کس دیگری گرفته است." }
                .onFailure { handleStatus.text = friendlyError(it) }
        }
    }

    private fun save() {
        if (busy) return
        val handle = ProfileRepository.normalizeHandle(handleBox.text.toString())
        ProfileRepository.validateHandle(handle)?.let { toast(it); return }
        val values = LinkedHashMap<String, String>()
        val visible = LinkedHashMap<String, Boolean>()
        for (f in ContactFields.all) {
            val (et, sw) = rows[f.key] ?: continue
            val v = ContactFields.normalize(f, et.text.toString())
            ContactFields.validate(f, v)?.let { toast(it); return }
            if (v.isNotEmpty()) {
                values[f.key] = v
                visible[f.key] = sw.isChecked
            }
        }
        if (::otherLabelBox.isInitialized) {
            val l = otherLabelBox.text.toString().trim().take(30)
            if (l.isNotEmpty()) values[ContactFields.OTHER_LABEL] = l
        }
        busy = true
        lifecycleScope.launch {
            runSafely {
                ProfileRepository.save(
                    ProfileInput(
                        nameBox.text.toString(), handle, bioBox.text.toString(), emoji, colorIdx, values, visible
                    )
                )
            }.onSuccess {
                busy = false
                toast("پروفایل ذخیره شد.")
                finish()
            }.onFailure {
                busy = false
                toast(friendlyError(it))
            }
        }
    }
}
