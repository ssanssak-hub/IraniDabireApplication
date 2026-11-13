package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.widget.TextView
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlin.random.Random
import com.example.persianfontkeyboard.AppLang

/** نمایهٔ عمومی کاربر؛ contacts فقط شامل مواردی است که خود کاربر «نمایش برای همه» کرده است. */
data class UserProfile(
    val uid: String,
    val handle: String,
    val name: String,
    val bio: String = "",
    val emoji: String = "",
    val color: Int = 0,
    val joinedAt: Long = 0L,
    val contacts: Map<String, String> = emptyMap()
)

/** نمایهٔ خودم همراه با همهٔ مقدارها (حتی پنهان‌ها) و وضعیت نمایش هرکدام. */
data class MyProfileData(
    val profile: UserProfile?,
    val values: Map<String, String>,
    val visible: Map<String, Boolean>
)

/** ورودی ذخیرهٔ نمایه. */
data class ProfileInput(
    val name: String,
    val handle: String,
    val bio: String,
    val emoji: String,
    val color: Int,
    val values: Map<String, String>,
    val visible: Map<String, Boolean>
)

/** یک راه ارتباطی که کاربر می‌تواند بگذارد. */
data class ContactField(val key: String, val title: String, val icon: String, val hint: String, val kind: Int)

object ContactFields {
    const val PHONE = 0
    const val EMAIL = 1
    const val HANDLE = 2
    const val URL = 3
    const val TEXT = 4

    /** برچسب دلخواه «پلتفرم دیگر» در این کلید ذخیره می‌شود. */
    const val OTHER_LABEL = "otherLabel"

    val all: List<ContactField> = listOf(
        ContactField("phone", "شماره تلفن", "📞", "مثلاً 09121234567 یا +491701234567", PHONE),
        ContactField("email", "ایمیل", "✉️", "name@example.com", EMAIL),
        ContactField("telegram", "آیدی تلگرام", "✈️", "@username", HANDLE),
        ContactField("whatsapp", "واتساپ", "🟢", "شمارهٔ واتساپ با کد کشور", PHONE),
        ContactField("instagram", "اینستاگرام", "📷", "@username", HANDLE),
        ContactField("eitaa", "ایتا", "🔷", "@username", HANDLE),
        ContactField("rubika", "روبیکا", "🟣", "@username", HANDLE),
        ContactField("bale", "بله", "🟩", "@username", HANDLE),
        ContactField("github", "گیت‌هاب", "🐙", "username", HANDLE),
        ContactField("x", "ایکس (توییتر)", "🐦", "@username", HANDLE),
        ContactField("website", "وب‌سایت", "🌐", "https://…", URL),
        ContactField("other", "پلتفرم دیگر", "🔗", "آیدی یا لینک", TEXT)
    )

    fun find(key: String): ContactField? = all.firstOrNull { it.key == key }

    fun toAsciiDigits(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when (ch) {
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private val HANDLE_RE = Regex("^[A-Za-z0-9_.]{3,40}$")
    private val PHONE_RE = Regex("^\\+?[0-9]{7,15}$")

    /** مقدار را پاک‌سازی می‌کند؛ خروجی خالی = ندارد. */
    fun normalize(f: ContactField, raw: String): String {
        val v = raw.trim()
        if (v.isEmpty()) return ""
        return when (f.kind) {
            PHONE -> toAsciiDigits(v).replace(Regex("[\\s\\-()]"), "")
            EMAIL -> v.lowercase()
            HANDLE -> v.removePrefix("@").substringAfterLast('/').trim()
            URL -> if (v.startsWith("http://") || v.startsWith("https://")) v else "https://$v"
            else -> v.take(100)
        }
    }

    /** پیام خطا یا null اگر درست است (مقدار خالی همیشه درست است). */
    fun validate(f: ContactField, normalized: String): String? {
        if (normalized.isEmpty()) return null
        return when (f.kind) {
            PHONE -> if (PHONE_RE.matches(normalized)) null else AppLang.t("«${f.title}» درست نیست (فقط رقم، با + اختیاری در ابتدا).", "“${f.title}” isn't valid (digits only, with an optional + at the start).")
            EMAIL -> if (android.util.Patterns.EMAIL_ADDRESS.matcher(normalized).matches()) null else AppLang.t("قالب ایمیل درست نیست.", "The email format isn't correct.")
            HANDLE -> if (HANDLE_RE.matches(normalized)) null else AppLang.t("«${f.title}» باید ۳ تا ۴۰ نویسهٔ انگلیسی، رقم، _ یا . باشد.", "“${f.title}” must be 3 to 40 English letters, digits, _ or .")
            URL -> if (normalized.length <= 100 && android.util.Patterns.WEB_URL.matcher(normalized).matches()) null
            else AppLang.t("آدرس وب‌سایت درست نیست.", "The website address isn't valid.")
            else -> if (normalized.length <= 100) null else AppLang.t("حداکثر ۱۰۰ نویسه.", "At most 100 characters.")
        }
    }

    /** اینتنت باز کردن این راه ارتباطی؛ null = فقط کپی. */
    fun openIntent(key: String, value: String): Intent? {
        val v = value.trim()
        if (v.isEmpty()) return null
        val uri: Uri? = when (key) {
            "phone" -> Uri.parse("tel:$v")
            "email" -> Uri.parse("mailto:$v")
            "telegram" -> Uri.parse("https://t.me/$v")
            "whatsapp" -> Uri.parse("https://wa.me/${v.removePrefix("+")}")
            "instagram" -> Uri.parse("https://instagram.com/$v")
            "eitaa" -> Uri.parse("https://eitaa.com/$v")
            "rubika" -> Uri.parse("https://rubika.ir/$v")
            "bale" -> Uri.parse("https://ble.ir/$v")
            "github" -> Uri.parse("https://github.com/$v")
            "x" -> Uri.parse("https://x.com/$v")
            "website" -> Uri.parse(v)
            else -> if (v.startsWith("http://") || v.startsWith("https://")) Uri.parse(v) else null
        }
        if (uri == null) return null
        return Intent(if (key == "phone") Intent.ACTION_DIAL else Intent.ACTION_VIEW, uri)
    }
}

/** آواتار دایره‌ای: ایموجی (اگر انتخاب شده) وگرنه حرف اول نام روی رنگ انتخابی. */
object AvatarFactory {
    private val PALETTE = intArrayOf(
        0xFF5C6BC0.toInt(), 0xFF26A69A.toInt(), 0xFFEF5350.toInt(), 0xFFAB47BC.toInt(),
        0xFF42A5F5.toInt(), 0xFF66BB6A.toInt(), 0xFFFFA726.toInt(), 0xFF8D6E63.toInt(),
        0xFFEC407A.toInt(), 0xFF26C6DA.toInt(), 0xFF7E57C2.toInt(), 0xFF78909C.toInt()
    )
    const val COLOR_COUNT = 12

    fun color(idx: Int): Int = PALETTE[((idx % COLOR_COUNT) + COLOR_COUNT) % COLOR_COUNT]

    fun colorIndexFor(seed: String): Int = (seed.hashCode() and 0x7fffffff) % COLOR_COUNT

    fun view(ctx: Context, name: String, emoji: String, colorIdx: Int, sizeDp: Int): TextView {
        val density = ctx.resources.displayMetrics.density
        return TextView(ctx).apply {
            text = emoji.ifBlank { name.trim().firstOrNull()?.toString() ?: "؟" }
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = sizeDp * 0.42f
            setTypeface(Typeface.DEFAULT_BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color(colorIdx))
            }
            minimumWidth = (sizeDp * density).toInt()
            minimumHeight = (sizeDp * density).toInt()
        }
    }
}

/**
 * آیدی اختصاصی و نمایهٔ کاربر.
 *  - handles/{handle}: رزرو یکتای آیدی (uid مالک)؛ در تراکنش همراه با نمایه ساخته می‌شود.
 *  - profiles/{uid}: نمایهٔ عمومی (فقط برای کاربران واردشده خواندنی). مقدارهای تماسِ «پنهان» هرگز اینجا نمی‌آیند.
 *  - profilePrivate/{uid}: همهٔ مقدارهای تماس + وضعیت نمایش (فقط خود کاربر).
 */
object ProfileRepository {
    private const val PREFS = "profile_cache"
    val HANDLE_RE = Regex("^[a-z][a-z0-9_]{2,19}$")
    val RESERVED = setOf(
        "admin", "administrator", "claude", "anthropic", "support", "dabire", "system", "moderator",
        "mod", "root", "official", "bot", "ai", "null", "undefined", "help", "staff", "owner"
    )

    private fun db() = FirebaseFirestore.getInstance()
    private fun ctx(): Context = FirebaseApp.getInstance().applicationContext
    private fun prefs() = ctx().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Volatile
    private var mem: Pair<String, String>? = null   // uid → handle

    fun normalizeHandle(raw: String): String = raw.trim().removePrefix("@").lowercase()

    /** پیام خطا یا null اگر آیدی مجاز است. */
    fun validateHandle(h: String): String? = when {
        !HANDLE_RE.matches(h) -> AppLang.t("آیدی باید ۳ تا ۲۰ نویسه، فقط حروف کوچک انگلیسی، رقم و _ باشد و با حرف شروع شود.", "The ID must be 3 to 20 characters, only lowercase English letters, digits and _, and start with a letter.")
        h in RESERVED -> AppLang.t("این آیدی رزرو شده است.", "This ID is reserved.")
        else -> null
    }

    /** آیدی ذخیره‌شدهٔ کاربر فعلی (همگام و بدون شبکه)؛ خالی = هنوز ساخته/خوانده نشده. */
    fun cachedHandle(): String {
        val uid = AuthRepository.currentUser()?.uid ?: return ""
        mem?.let { if (it.first == uid) return it.second }
        val p = prefs()
        if (p.getString("uid", null) == uid) {
            val h = p.getString("handle", "").orEmpty()
            if (h.isNotBlank()) mem = uid to h
            return h
        }
        return ""
    }

    private fun remember(uid: String, handle: String) {
        mem = uid to handle
        prefs().edit().putString("uid", uid).putString("handle", handle).apply()
    }

    private fun ts(d: DocumentSnapshot, f: String): Long =
        runCatching { d.getTimestamp(f)?.toDate()?.time ?: 0L }.getOrDefault(0L)

    private fun parse(d: DocumentSnapshot): UserProfile? {
        if (!d.exists()) return null
        val contacts = (d.get("contacts") as? Map<*, *>)?.entries
            ?.mapNotNull { e ->
                val k = e.key?.toString() ?: return@mapNotNull null
                val v = e.value?.toString() ?: return@mapNotNull null
                if (v.isBlank()) null else k to v
            }?.toMap() ?: emptyMap()
        return UserProfile(
            uid = d.getString("uid") ?: d.id,
            handle = d.getString("handle").orEmpty(),
            name = d.getString("name").orEmpty(),
            bio = d.getString("bio").orEmpty(),
            emoji = d.getString("emoji").orEmpty(),
            color = (d.getLong("color") ?: 0L).toInt(),
            joinedAt = ts(d, "createdAt"),
            contacts = contacts
        )
    }

    suspend fun publicByUid(uid: String): UserProfile? = parse(db().collection("profiles").document(uid).get().await())

    suspend fun uidForHandle(handle: String): String? {
        val d = db().collection("handles").document(normalizeHandle(handle)).get().await()
        return if (d.exists()) d.getString("uid") else null
    }

    suspend fun publicByHandle(handle: String): UserProfile? = uidForHandle(handle)?.let { publicByUid(it) }

    suspend fun isHandleFree(handle: String): Boolean {
        val uid = AuthRepository.currentUser()?.uid
        val d = db().collection("handles").document(handle).get().await()
        return !d.exists() || d.getString("uid") == uid
    }

    /** نمایهٔ خودم با مقدارهای پنهان؛ profile = null یعنی هنوز ساخته نشده. */
    suspend fun loadMine(): MyProfileData {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val p = publicByUid(uid)
        val priv = db().collection("profilePrivate").document(uid).get().await()
        val values = (priv.get("values") as? Map<*, *>)?.entries
            ?.associate { it.key.toString() to (it.value?.toString() ?: "") } ?: emptyMap()
        val visible = (priv.get("visible") as? Map<*, *>)?.entries
            ?.associate { it.key.toString() to (it.value == true) } ?: emptyMap()
        if (p != null) remember(uid, p.handle)
        return MyProfileData(p, values, visible)
    }

    /**
     * ذخیرهٔ نمایه + رزرو آیدی در یک تراکنش (آیدی یکتاست؛ اگر دیگری دارد خطا می‌دهد).
     * اگر آیدی عوض شود، آیدی قبلی آزاد می‌شود.
     */
    suspend fun save(input: ProfileInput) {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val uid = user.uid
        val handle = normalizeHandle(input.handle)
        validateHandle(handle)?.let { throw IllegalArgumentException(it) }
        val name = input.name.trim()
        if (name.isEmpty() || name.length > 40) throw IllegalArgumentException(AppLang.t("نام نمایشی باید ۱ تا ۴۰ نویسه باشد.", "The display name must be 1 to 40 characters."))
        if (input.bio.length > 200) throw IllegalArgumentException(AppLang.t("درباره‌ام حداکثر ۲۰۰ نویسه است.", "About me is at most 200 characters."))

        val publicContacts = HashMap<String, Any>()
        val privValues = HashMap<String, Any>()
        val privVisible = HashMap<String, Any>()
        for ((k, v) in input.values) {
            if (v.isBlank()) continue
            privValues[k] = v
            val vis = input.visible[k] == true
            privVisible[k] = vis
            if (vis) publicContacts[k] = v
        }
        // برچسب «پلتفرم دیگر» همراه خودش نمایش داده می‌شود
        input.values[ContactFields.OTHER_LABEL]?.takeIf { it.isNotBlank() }?.let {
            if (publicContacts.containsKey("other")) publicContacts[ContactFields.OTHER_LABEL] = it
        }

        if (!isHandleFree(handle)) throw IllegalStateException(AppLang.t("این آیدی قبلاً گرفته شده است؛ آیدی دیگری انتخاب کنید.", "This ID has already been taken; choose another ID."))

        val handles = db().collection("handles")
        val pRef = db().collection("profiles").document(uid)
        val privRef = db().collection("profilePrivate").document(uid)
        db().runTransaction { tx ->
            val hSnap = tx.get(handles.document(handle))
            val pSnap = tx.get(pRef)
            if (hSnap.exists() && hSnap.getString("uid") != uid) {
                throw IllegalStateException(AppLang.t("این آیدی قبلاً گرفته شده است؛ آیدی دیگری انتخاب کنید.", "This ID has already been taken; choose another ID."))
            }
            val oldHandle = pSnap.getString("handle")
            if (!hSnap.exists()) {
                tx.set(
                    handles.document(handle),
                    hashMapOf<String, Any>("uid" to uid, "createdAt" to FieldValue.serverTimestamp())
                )
            }
            if (!oldHandle.isNullOrBlank() && oldHandle != handle) tx.delete(handles.document(oldHandle))
            val created: Any = pSnap.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
            tx.set(
                pRef,
                hashMapOf<String, Any>(
                    "uid" to uid,
                    "handle" to handle,
                    "name" to name,
                    "bio" to input.bio.trim(),
                    "emoji" to input.emoji.trim().take(8),
                    "color" to input.color.coerceIn(0, AvatarFactory.COLOR_COUNT - 1).toLong(),
                    "contacts" to publicContacts,
                    "createdAt" to created,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            tx.set(privRef, hashMapOf<String, Any>("values" to privValues, "visible" to privVisible))
            null
        }.await()

        remember(uid, handle)
        // نام نمایشی در Firebase Auth و سند کاربر هم هم‌گام می‌شود
        if (user.displayName != name) {
            runCatching {
                user.updateProfile(
                    com.google.firebase.auth.UserProfileChangeRequest.Builder().setDisplayName(name).build()
                ).await()
            }
            runCatching {
                db().collection("users").document(uid)
                    .set(hashMapOf<String, Any>("username" to name), com.google.firebase.firestore.SetOptions.merge())
                    .await()
            }
        }
    }

    /**
     * آیدی کاربر فعلی را برمی‌گرداند؛ اگر هنوز ندارد، یک آیدی آزاد خودکار می‌سازد
     * (بعداً از «پروفایل من» قابل تغییر است). هیچ‌وقت خطا پرتاب نمی‌کند؛ ناموفق = "".
     */
    suspend fun currentHandle(): String {
        val user = AuthRepository.currentUser() ?: return ""
        cachedHandle().takeIf { it.isNotBlank() }?.let { return it }
        return try {
            val existing = publicByUid(user.uid)
            if (existing != null && existing.handle.isNotBlank()) {
                remember(user.uid, existing.handle)
                return existing.handle
            }
            val name = user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore('@').orEmpty().ifBlank { AppLang.t("کاربر", "User") }
            var base = (user.email?.substringBefore('@') ?: "user").lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }
            if (base.isEmpty() || !base[0].isLetter()) base = "user$base"
            base = base.take(12)
            for (i in 0 until 8) {
                val candidate = base + "_" + (1000 + Random.nextInt(9000))
                if (validateHandle(candidate) != null) continue
                if (!isHandleFree(candidate)) continue
                val ok = runCatching {
                    save(ProfileInput(name.take(40), candidate, "", "", AvatarFactory.colorIndexFor(user.uid), emptyMap(), emptyMap()))
                }.isSuccess
                if (ok) return candidate
            }
            ""
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            ""
        }
    }

    /** «نام (@آیدی)» برای نوشتن در دیکشنری‌ها و فایل‌های ساخته‌شده. */
    suspend fun authorLabel(): String {
        val name = AuthRepository.displayName()
        val h = if (AuthRepository.isSignedIn()) currentHandle() else ""
        return when {
            h.isBlank() -> name
            name.isBlank() || name.equals(h, ignoreCase = true) -> "@$h"
            else -> "$name (@$h)"
        }
    }

    /** حذف نمایه و آزادسازی آیدی (هنگام حذف حساب). */
    suspend fun deleteMine() {
        val uid = AuthRepository.currentUser()?.uid ?: return
        val p = runCatching { publicByUid(uid) }.getOrNull()
        runCatching { db().collection("profilePrivate").document(uid).delete().await() }
        runCatching { db().collection("profiles").document(uid).delete().await() }
        if (p != null && p.handle.isNotBlank()) runCatching { db().collection("handles").document(p.handle).delete().await() }
        prefs().edit().clear().apply()
        mem = null
    }
}
