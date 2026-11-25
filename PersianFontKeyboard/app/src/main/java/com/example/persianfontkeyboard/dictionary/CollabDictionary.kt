package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.persianfontkeyboard.AppLang
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * دیکشنری مشارکتی
 *
 * سازنده هنگام ساخت دیکشنری گزینهٔ «اجازه ویرایش به دیگران» را روشن می‌کند. از آن پس هر کاربر واردشده
 * می‌تواند واژه بیفزاید و واژه‌های قفل‌نشده را ویرایش کند. مالکیت همیشه با سازنده است.
 *
 *  ▪ نام، توضیحات، زبان، دبیره (خط)، جهت نوشتار، فونت پیش‌فرض، فیلدهای سفارشی و آیدی سازنده را فقط
 *    سازنده یا ادمین اصلی می‌تواند عوض کند.
 *  ▪ قفل واژه: سازنده و ادمین اصلی می‌توانند هر واژه‌ای را قفل کنند (مثلاً واژهٔ خودشان یا واژه‌ای که
 *    دیگران افزوده‌اند و درستی‌اش را بررسی کرده‌اند). واژهٔ قفل‌شده را دیگران نمی‌توانند ویرایش یا حذف کنند.
 *  ▪ برداشتن قفل: سازنده (برای قفل‌های خودش) و ادمین اصلی (برای همهٔ قفل‌ها). قفلِ ادمین اصلی را
 *    سازنده نمی‌تواند بردارد.
 *
 * همین قاعده‌ها در firebase/firestore.rules (مجموعهٔ collabDictionaries) هم اجرا می‌شوند؛ اینجا فقط برای پیام
 * دوستانه و پنهان‌کردن دکمه‌هاست و امنیت واقعی با قوانین سرور است.
 */
object CollabLockRole {
    const val OWNER = "owner"   // قفل سازنده
    const val SUPER = "super"   // قفل ادمین اصلی
}

/** کسی که می‌خواهد کاری انجام دهد. uid خالی = وارد حساب نشده. */
data class CollabActor(val uid: String, val isOwner: Boolean, val isSuper: Boolean) {
    val signedIn: Boolean get() = uid.isNotBlank()
}

/** منطق خالص دسترسی‌ها (بدون اندروید و Firebase؛ آزمون‌پذیر). */
object CollabPermissions {

    /** افزودن واژهٔ تازه: وقتی دیکشنری باز است، یا برای سازنده و ادمین اصلی. */
    fun canAddWord(open: Boolean, a: CollabActor): Boolean =
        a.signedIn && (open || a.isOwner || a.isSuper)

    /** ویرایش محتوای یک واژه. */
    fun canEditWord(open: Boolean, locked: Boolean, lockRole: String, a: CollabActor): Boolean {
        if (!a.signedIn) return false
        if (a.isSuper) return true
        if (!open && !a.isOwner) return false
        if (!locked) return true
        // واژهٔ قفل‌شده: فقط سازنده، آن هم اگر قفل از ادمین اصلی نباشد
        return a.isOwner && lockRole != CollabLockRole.SUPER
    }

    /** قفل‌کردن یک واژه (دست‌کم یکی از سازنده یا ادمین اصلی). */
    fun canLock(locked: Boolean, lockRole: String, a: CollabActor): Boolean {
        if (!a.signedIn || !(a.isOwner || a.isSuper)) return false
        // قفلِ ادمین اصلی را سازنده نمی‌تواند با قفل خودش جایگزین کند
        return !(locked && lockRole == CollabLockRole.SUPER && !a.isSuper)
    }

    fun canUnlock(lockRole: String, a: CollabActor): Boolean =
        a.signedIn && (a.isSuper || (a.isOwner && lockRole != CollabLockRole.SUPER))

    fun canDeleteWord(open: Boolean, locked: Boolean, lockRole: String, authorId: String, a: CollabActor): Boolean {
        if (!a.signedIn) return false
        if (a.isSuper) return true
        if (a.isOwner) return !(locked && lockRole == CollabLockRole.SUPER)
        // مشارکت‌کنندهٔ عادی فقط واژهٔ قفل‌نشدهٔ خودش را و تا وقتی دیکشنری باز است
        return open && !locked && authorId == a.uid
    }

    /** نام، توضیحات، زبان، دبیره، جهت، فونت، فیلدهای سفارشی، آیدی و باز/بسته‌بودن. */
    fun canEditMeta(a: CollabActor): Boolean = a.signedIn && (a.isOwner || a.isSuper)

    fun canDeleteDictionary(a: CollabActor): Boolean = a.signedIn && (a.isOwner || a.isSuper)

    /** نقشی که روی قفل ثبت می‌شود. */
    fun lockRoleFor(a: CollabActor): String = if (a.isSuper) CollabLockRole.SUPER else CollabLockRole.OWNER
}

/** خطایی که پیامش برای نمایش به کاربر آماده است. */
class CollabException(message: String) : Exception(message)

/** اطلاعات پایهٔ یک دیکشنری مشارکتی آنلاین. */
data class CollabMeta(
    val id: String,
    val name: String,
    val description: String,
    val language: String,
    val script: String,
    val direction: String,
    val defaultFont: String,
    val customFields: String,
    val open: Boolean,
    val ownerId: String,
    val ownerName: String,
    val ownerHandle: String,
    val createdAt: Long,
    val updatedAt: Long
) {
    /** نام سازنده برای نمایش: «نام (@آیدی)». */
    fun ownerLabel(): String = when {
        ownerHandle.isBlank() -> ownerName
        ownerName.isBlank() || ownerName.equals(ownerHandle, ignoreCase = true) -> "@$ownerHandle"
        else -> "$ownerName (@$ownerHandle)"
    }

    fun toRemoteDictionary(): RemoteDictionary = RemoteDictionary(
        id = id, name = name, description = description, language = language, script = script,
        direction = direction, author = ownerLabel(), wordCount = 0, version = 1, sizeBytes = 0L,
        updatedAt = updatedAt, level = "", downloadUrl = "", chunkCount = 0, customFields = customFields,
        collab = true, ownerId = ownerId, open = open
    )
}

/** ثبت دیکشنری‌های مشارکتی روی این گوشی: شناسهٔ آنلاین ← زمان آخرین همگام‌سازی. */
object CollabRegistry {
    private fun prefs(c: Context) = c.getSharedPreferences("collab_dictionaries", Context.MODE_PRIVATE)

    fun localId(remoteId: String) = "collab_$remoteId"

    fun isInstalled(c: Context, remoteId: String): Boolean = prefs(c).contains(remoteId)

    fun lastSync(c: Context, remoteId: String): Long = prefs(c).getLong(remoteId, 0L)

    fun markSynced(c: Context, remoteId: String) {
        prefs(c).edit().putLong(remoteId, System.currentTimeMillis()).apply()
    }

    fun remove(c: Context, remoteId: String) {
        prefs(c).edit().remove(remoteId).apply()
    }
}

/** ارتباط با Firestore: collabDictionaries/{id} و زیرمجموعهٔ words. */
object CollabRemote {
    const val DICTS = "collabDictionaries"
    const val WORDS = "words"
    private const val PAGE = 400L
    private const val SUPER_TTL_MS = 5 * 60 * 1000L

    private fun db() = FirebaseFirestore.getInstance()
    private fun dictRef(id: String) = db().collection(DICTS).document(id)

    // ------------------------------------------------------------------ کمکی

    private fun offlineMsg() = AppLang.t(
        "اتصال اینترنت ضعیف یا قطع است؛ دیکشنری مشارکتی برای نوشتن به اینترنت نیاز دارد.",
        "The internet is weak or lost; a collaborative dictionary needs the internet for writing."
    )

    private suspend fun <T> net(ms: Long = 20_000L, block: suspend () -> T): T {
        var done = false
        var value: T? = null
        withTimeoutOrNull(ms) {
            value = block()
            done = true
        }
        if (!done) throw CollabException(offlineMsg())
        @Suppress("UNCHECKED_CAST")
        return value as T
    }

    /** خطای تراکنش ممکن است داخل خطای دیگری پیچیده شده باشد. */
    private fun unwrap(e: Throwable): Throwable {
        var t: Throwable? = e
        var depth = 0
        while (t != null && depth < 6) {
            if (t is CollabException) return t
            t = t.cause
            depth++
        }
        return e
    }

    /** متن دوستانه برای هر خطای این بخش. */
    fun errorText(e: Throwable): String {
        val u = unwrap(e)
        if (u is CollabException) return u.message.orEmpty()
        if (u is FirebaseFirestoreException && u.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            return AppLang.t(
                "دسترسی مجاز نیست: ممکن است واژه قفل شده یا سازنده ویرایش دیگران را بسته باشد. همگام‌سازی کنید و دوباره امتحان کنید.",
                "Access isn't allowed: the word may be locked or the owner may have closed editing for others. Sync and try again."
            )
        }
        return friendlyError(u)
    }

    private fun needSignIn() = CollabException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))

    private fun millis(d: DocumentSnapshot, f: String): Long = try {
        d.getTimestamp(f)?.toDate()?.time ?: 0L
    } catch (e: Exception) {
        0L
    }

    private fun strList(v: Any?): List<String> =
        (v as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()

    // ------------------------------------------------------------------ نقش‌ها

    @Volatile
    private var superCache: Triple<String, Boolean, Long>? = null

    /** آیا کاربر فعلی ادمین اصلی است؟ (چند دقیقه کش می‌شود.) */
    suspend fun isSuperAdmin(): Boolean {
        val uid = AuthRepository.currentUser()?.uid ?: return false
        superCache?.let { if (it.first == uid && System.currentTimeMillis() - it.third < SUPER_TTL_MS) return it.second }
        val v = AppFeatures.isSuperAdmin()
        superCache = Triple(uid, v, System.currentTimeMillis())
        return v
    }

    /** نقش کاربر فعلی نسبت به یک دیکشنری (ownerId = شناسهٔ سازنده). */
    suspend fun actor(ownerId: String): CollabActor {
        val uid = AuthRepository.currentUser()?.uid.orEmpty()
        if (uid.isBlank()) return CollabActor("", isOwner = false, isSuper = false)
        return CollabActor(uid, isOwner = uid == ownerId, isSuper = isSuperAdmin())
    }

    // ------------------------------------------------------------------ دیکشنری

    fun parseMeta(d: DocumentSnapshot): CollabMeta? {
        val name = d.getString("name") ?: return null
        return CollabMeta(
            id = d.id,
            name = name,
            description = d.getString("description").orEmpty(),
            language = d.getString("language").orEmpty(),
            script = d.getString("script").orEmpty(),
            direction = if (d.getString("direction") == "ltr") "ltr" else "rtl",
            defaultFont = d.getString("defaultFont").orEmpty(),
            customFields = d.getString("customFields") ?: "[]",
            open = d.getBoolean("open") ?: true,
            ownerId = d.getString("ownerId").orEmpty(),
            ownerName = d.getString("ownerName").orEmpty(),
            ownerHandle = d.getString("ownerHandle").orEmpty(),
            createdAt = millis(d, "createdAt"),
            updatedAt = millis(d, "updatedAt")
        )
    }

    suspend fun list(limit: Long = 100): List<CollabMeta> {
        val snap = net { db().collection(DICTS).limit(limit).get().await() }
        return snap.documents.mapNotNull { parseMeta(it) }.sortedBy { it.name }
    }

    suspend fun get(id: String): CollabMeta? {
        val d = net { dictRef(id).get().await() }
        return if (d.exists()) parseMeta(d) else null
    }

    /** تعداد واژه‌ها با کوئری شمارشی (بدون دانلود واژه‌ها). */
    suspend fun countWords(id: String): Int {
        val r = net { dictRef(id).collection(WORDS).count().get(AggregateSource.SERVER).await() }
        return r.count.toInt()
    }

    /** ساخت دیکشنری مشارکتی؛ سازنده = کاربر فعلی و مالکیت هرگز عوض نمی‌شود. */
    suspend fun create(
        name: String, description: String, language: String, script: String, direction: String,
        defaultFont: String, customFields: String, open: Boolean
    ): CollabMeta {
        val user = AuthRepository.currentUser() ?: throw needSignIn()
        val id = UUID.randomUUID().toString()
        val data = hashMapOf<String, Any>(
            "name" to name,
            "description" to description,
            "language" to language,
            "script" to script,
            "direction" to if (direction == "ltr") "ltr" else "rtl",
            "defaultFont" to defaultFont,
            "customFields" to customFields,
            "open" to open,
            "ownerId" to user.uid,
            "ownerName" to AuthRepository.displayName(),
            "ownerHandle" to ProfileRepository.cachedHandle(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        net { dictRef(id).set(data).await() }
        return get(id) ?: throw CollabException(AppLang.t("ساخت دیکشنری مشارکتی ثبت نشد.", "The collaborative dictionary wasn't recorded."))
    }

    /** ویرایش اطلاعات دیکشنری: فقط سازنده یا ادمین اصلی (قوانین سرور هم همین را می‌خواهند). */
    suspend fun updateMeta(
        id: String, name: String, description: String, language: String, script: String,
        direction: String, defaultFont: String, customFields: String, open: Boolean
    ): CollabMeta {
        val user = AuthRepository.currentUser() ?: throw needSignIn()
        val meta = get(id) ?: throw CollabException(AppLang.t("این دیکشنری دیگر وجود ندارد.", "This dictionary no longer exists."))
        if (!CollabPermissions.canEditMeta(actor(meta.ownerId))) {
            throw CollabException(AppLang.t(
                "فقط سازندهٔ دیکشنری یا ادمین اصلی می‌تواند اطلاعات دیکشنری مشارکتی را تغییر دهد.",
                "Only the dictionary's owner or the main admin can change a collaborative dictionary's info."
            ))
        }
        val data = hashMapOf<String, Any>(
            "name" to name,
            "description" to description,
            "language" to language,
            "script" to script,
            "direction" to if (direction == "ltr") "ltr" else "rtl",
            "defaultFont" to defaultFont,
            "customFields" to customFields,
            "open" to open,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        // آیدی سازنده فقط وقتی خودِ سازنده ویرایش می‌کند با نمایهٔ فعلی‌اش هماهنگ می‌شود
        if (user.uid == meta.ownerId) data["ownerHandle"] = ProfileRepository.cachedHandle()
        net { dictRef(id).update(data).await() }
        return get(id) ?: meta
    }

    /** حذف کامل دیکشنری و واژه‌هایش (سازنده یا ادمین اصلی). واژه‌های قفلِ ادمین اصلی را فقط خودِ ادمین اصلی می‌تواند پاک کند. */
    suspend fun deleteDictionary(id: String) {
        val meta = get(id) ?: return
        if (!CollabPermissions.canDeleteDictionary(actor(meta.ownerId))) {
            throw CollabException(AppLang.t("فقط سازنده یا ادمین اصلی می‌تواند دیکشنری مشارکتی را حذف کند.", "Only the owner or the main admin can delete a collaborative dictionary."))
        }
        while (true) {
            val snap = net { dictRef(id).collection(WORDS).limit(PAGE).get().await() }
            if (snap.isEmpty) break
            var removed = 0
            for (d in snap.documents) {
                try {
                    net { d.reference.delete().await() }
                    removed++
                } catch (e: CollabException) {
                    throw e
                } catch (e: Exception) {
                    // واژهٔ قفلِ ادمین اصلی: برای سازنده حذف‌شدنی نیست؛ رد می‌شود
                }
            }
            if (removed == 0) break
        }
        // صدای واژه‌ها تا وقتی سند دیکشنری هست (قوانین Storage به آن نیاز دارند) پاک می‌شود
        purgeAudio(id)
        net { dictRef(id).delete().await() }
    }

    // ------------------------------------------------------------------ صدای واژه (داخل خود Firestore)

    const val AUDIO = "audio"

    /** سقف حجم صدای مشارکتی (بایت). برای تلفظ چند ثانیه‌ای کافی است و جا برای Base64 و سند ۱ مگابایتی می‌ماند. */
    const val MAX_AUDIO_BYTES = 180 * 1024

    /** صدای آمادهٔ ارسال: داده (Base64)، پسوند و شناسهٔ نسخه. */
    class AudioPayload(val base64: String, val ext: String, val rev: String)

    /**
     * فایل صوتی را برای ذخیره در Firestore آماده می‌کند. صدای بزرگ‌تر از [MAX_AUDIO_BYTES] پذیرفته نمی‌شود
     * (دیکشنری مشارکتی بدون Storage کار می‌کند؛ صدا باید کوتاه باشد).
     */
    fun audioPayload(file: File): AudioPayload {
        if (!file.isFile || file.length() <= 0L) {
            throw CollabException(AppLang.t("فایل صوتی خالی است.", "The audio file is empty."))
        }
        if (file.length() > MAX_AUDIO_BYTES) {
            val kb = file.length() / 1024
            throw CollabException(
                AppLang.t(
                    "حجم صدا ${kb} کیلوبایت است؛ صدای دیکشنری مشارکتی باید کمتر از ${MAX_AUDIO_BYTES / 1024} کیلوبایت (چند ثانیه) باشد.",
                    "The audio is $kb KB; a collaborative dictionary's audio must be under ${MAX_AUDIO_BYTES / 1024} KB (a few seconds)."
                )
            )
        }
        val ext = file.extension.lowercase().filter { it.isLetterOrDigit() }.take(5).ifEmpty { "m4a" }
        val safeExt = if (ext in AUDIO_EXTS) ext else "m4a"
        return AudioPayload(
            Base64.encodeToString(file.readBytes(), Base64.NO_WRAP),
            safeExt,
            UUID.randomUUID().toString().replace("-", "").take(16)
        )
    }

    private val AUDIO_EXTS = setOf("m4a", "mp3", "ogg", "opus", "wav", "amr", "3gp", "webm", "flac", "aac")

    /** صدای آنلاین یک واژه: (پسوند، بایت‌ها) یا null اگر نیست. */
    suspend fun fetchAudio(dictId: String, wordId: String): Pair<String, ByteArray>? {
        val d = net(30_000L) { dictRef(dictId).collection(AUDIO).document(wordId).get().await() }
        if (!d.exists()) return null
        val data = d.getString("data") ?: return null
        val ext = d.getString("ext")?.takeIf { it in AUDIO_EXTS } ?: "m4a"
        val bytes = try { Base64.decode(data, Base64.NO_WRAP) } catch (_: Exception) { return null }
        return if (bytes.isEmpty() || bytes.size > MAX_AUDIO_BYTES + 4096) null else ext to bytes
    }

    /** همهٔ سندهای صدای یک دیکشنری را پاک می‌کند (هنگام حذف دیکشنری). */
    private suspend fun purgeAudio(dictId: String) {
        try {
            while (true) {
                val snap = net(30_000L) { dictRef(dictId).collection(AUDIO).limit(PAGE).get().await() }
                if (snap.isEmpty) break
                var removed = 0
                for (d in snap.documents) {
                    try {
                        net(20_000L) { d.reference.delete().await() }
                        removed++
                    } catch (_: Throwable) {
                    }
                }
                if (removed == 0) break
            }
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------------ واژه‌ها

    private fun contentMap(w: WordEntity): HashMap<String, Any> = hashMapOf(
        "term" to w.term,
        "termKey" to w.termKey,
        "farsi" to w.farsi,
        "english" to w.english,
        "phonetic" to w.phonetic,
        "language" to w.language,
        "script" to w.script,
        "partOfSpeech" to w.partOfSpeech,
        "etymology" to w.etymology,
        "notes" to w.notes,
        "examples" to w.examples,
        "synonyms" to w.synonyms,
        "antonyms" to w.antonyms,
        "searchTerms" to w.searchTerms,
        "tags" to w.tags,
        "audioUrl" to w.audioUrl,
        "imageUrl" to w.imageUrl,
        "iranianWriting" to w.iranianWriting,
        "showIranian" to w.showIranian,
        "latinWriting" to w.latinWriting,
        "arabicWriting" to w.arabicWriting,
        "phonemic" to w.phonemic,
        "showHandwriting" to w.showHandwriting,
        "sourceBook" to w.sourceBook,
        "sourceKey" to w.sourceKey,
        "sourcePage" to w.sourcePage,
        "cognates" to w.cognates,
        "custom" to w.customValues()
    )

    /** سند واژهٔ آنلاین ← واژهٔ محلی (id واژه = id سند). */
    fun wordFromDoc(d: DocumentSnapshot, localDictId: String): WordEntity? {
        val term = d.getString("term") ?: return null
        val langText = d.getString("language").orEmpty()
        val locked = d.getBoolean("locked") == true
        return WordEntity(
            id = d.id,
            dictionaryId = localDictId,
            term = term,
            farsi = d.getString("farsi").orEmpty(),
            english = d.getString("english").orEmpty(),
            phonetic = d.getString("phonetic").orEmpty(),
            language = LanguageCatalog.byId(langText)?.id ?: LanguageCatalog.find(langText)?.id ?: langText,
            script = d.getString("script").orEmpty(),
            partOfSpeech = d.getString("partOfSpeech").orEmpty(),
            etymology = d.getString("etymology").orEmpty(),
            notes = d.getString("notes").orEmpty(),
            examples = strList(d.get("examples")),
            synonyms = strList(d.get("synonyms")),
            antonyms = strList(d.get("antonyms")),
            tags = strList(d.get("tags")),
            audioUrl = d.getString("audioUrl").orEmpty(),
            imageUrl = d.getString("imageUrl").orEmpty(),
            iranianWriting = d.getString("iranianWriting").orEmpty(),
            showIranian = d.getBoolean("showIranian") ?: true,
            latinWriting = d.getString("latinWriting").orEmpty(),
            arabicWriting = d.getString("arabicWriting").orEmpty(),
            phonemic = d.getString("phonemic").orEmpty(),
            showHandwriting = d.getBoolean("showHandwriting") ?: true,
            sourceBook = d.getString("sourceBook").orEmpty(),
            sourceKey = d.getString("sourceKey").orEmpty(),
            sourcePage = (d.getLong("sourcePage") ?: 0L).toInt(),
            cognates = d.getString("cognates").orEmpty(),
            status = "approved",
            contributorId = d.getString("authorId").orEmpty(),
            createdAt = millis(d, "createdAt"),
            updatedAt = millis(d, "updatedAt"),
            custom = CustomFieldsJson.valuesToJson(
                (d.get("custom") as? Map<*, *>)?.entries
                    ?.associate { it.key.toString() to (it.value?.toString() ?: "") } ?: emptyMap()
            ),
            collabLocked = locked,
            collabLockedBy = if (locked) d.getString("lockedBy").orEmpty() else "",
            collabLockRole = if (locked) d.getString("lockedByRole").orEmpty() else "",
            collabAuthorName = authorLabel(d, "authorName", "authorHandle"),
            collabEditorName = d.getString("editorName").orEmpty(),
            collabAudioRev = d.getString("audioRev").orEmpty()
        ).reindexed(strList(d.get("searchTerms")))
    }

    private fun authorLabel(d: DocumentSnapshot, nameKey: String, handleKey: String): String {
        val n = d.getString(nameKey).orEmpty()
        val h = d.getString(handleKey).orEmpty()
        return when {
            h.isBlank() -> n
            n.isBlank() || n.equals(h, ignoreCase = true) -> "@$h"
            else -> "$n (@$h)"
        }
    }

    /** همهٔ واژه‌های یک دیکشنری (صفحه‌به‌صفحه). onProgress تعداد واژه‌های دریافت‌شده تا اینجا را می‌دهد. */
    suspend fun fetchWords(id: String, localDictId: String, onProgress: (Int) -> Unit = {}): List<WordEntity> {
        val out = ArrayList<WordEntity>()
        var last: DocumentSnapshot? = null
        while (true) {
            var q = dictRef(id).collection(WORDS).orderBy(FieldPath.documentId()).limit(PAGE)
            val after = last
            if (after != null) q = q.startAfter(after)
            val snap = net(30_000L) { q.get().await() }
            for (d in snap.documents) wordFromDoc(d, localDictId)?.let { out.add(it) }
            onProgress(out.size)
            if (snap.size() < PAGE) break
            last = snap.documents.last()
        }
        return out
    }

    /** یک واژه را از سرور تازه می‌خواند (برای بررسی قفل پیش از ویرایش). */
    suspend fun fetchWord(dictId: String, wordId: String, localDictId: String): WordEntity? {
        val d = net { dictRef(dictId).collection(WORDS).document(wordId).get().await() }
        return if (d.exists()) wordFromDoc(d, localDictId) else null
    }

    /**
     * ذخیرهٔ واژه (افزودن یا ویرایش) با بررسی دسترسی در یک تراکنش.
     * lockOnCreate: فقط هنگام افزودن، و فقط برای سازنده/ادمین اصلی؛ واژه از همان ابتدا قفل ثبت می‌شود.
     * واژهٔ ذخیره‌شده (با فیلدهای قفل و نام‌ها) را برمی‌گرداند.
     */
    suspend fun saveWord(
        dictId: String, localDictId: String, w: WordEntity, lockOnCreate: Boolean = false,
        audio: AudioPayload? = null, removeAudio: Boolean = false
    ): WordEntity {
        val user = AuthRepository.currentUser() ?: throw needSignIn()
        val superAdmin = isSuperAdmin()
        val dRef = dictRef(dictId)
        val wRef = dRef.collection(WORDS).document(w.id)
        val aRef = dRef.collection(AUDIO).document(w.id)
        val name = AuthRepository.displayName()
        val handle = ProfileRepository.cachedHandle()
        try {
            net(25_000L) {
                db().runTransaction<Boolean> { tx ->
                    val dSnap = tx.get(dRef)
                    if (!dSnap.exists()) {
                        throw CollabException(AppLang.t("این دیکشنری مشارکتی دیگر وجود ندارد.", "This collaborative dictionary no longer exists."))
                    }
                    val ownerId = dSnap.getString("ownerId").orEmpty()
                    val open = dSnap.getBoolean("open") ?: true
                    val actor = CollabActor(user.uid, ownerId == user.uid, superAdmin)
                    val wSnap = tx.get(wRef)
                    if (wSnap.exists()) {
                        val locked = wSnap.getBoolean("locked") == true
                        val role = wSnap.getString("lockedByRole").orEmpty()
                        if (!CollabPermissions.canEditWord(open, locked, role, actor)) {
                            throw CollabException(
                                if (locked) AppLang.t("این واژه قفل شده است و فقط سازنده یا ادمین اصلی می‌تواند آن را ویرایش کند.", "This word is locked; only the owner or the main admin can edit it.")
                                else AppLang.t("سازندهٔ دیکشنری ویرایش دیگران را بسته است.", "The dictionary's owner has closed editing for others.")
                            )
                        }
                        val data = contentMap(w)
                        data["editorId"] = user.uid
                        data["editorName"] = name
                        data["updatedAt"] = FieldValue.serverTimestamp()
                        if (audio != null) {
                            data["audioRev"] = audio.rev
                            tx.set(aRef, audioDoc(audio, user.uid))
                        } else if (removeAudio) {
                            data["audioRev"] = ""
                            tx.delete(aRef)
                        }
                        tx.update(wRef, data)
                    } else {
                        if (!CollabPermissions.canAddWord(open, actor)) {
                            throw CollabException(AppLang.t("سازندهٔ دیکشنری افزودن واژه به دیگران را بسته است.", "The dictionary's owner has closed adding words for others."))
                        }
                        val data = contentMap(w)
                        data["authorId"] = user.uid
                        data["authorName"] = name
                        data["authorHandle"] = handle
                        data["editorId"] = user.uid
                        data["editorName"] = name
                        val canLock = lockOnCreate && (actor.isOwner || actor.isSuper)
                        data["locked"] = canLock
                        data["lockedBy"] = if (canLock) user.uid else ""
                        data["lockedByRole"] = if (canLock) CollabPermissions.lockRoleFor(actor) else ""
                        if (canLock) data["lockedAt"] = FieldValue.serverTimestamp()
                        data["createdAt"] = FieldValue.serverTimestamp()
                        data["updatedAt"] = FieldValue.serverTimestamp()
                        data["audioRev"] = audio?.rev ?: ""
                        if (audio != null) tx.set(aRef, audioDoc(audio, user.uid))
                        tx.set(wRef, data)
                    }
                    true
                }.await()
            }
        } catch (e: Throwable) {
            throw unwrapOrSelf(e)
        }
        return fetchWord(dictId, w.id, localDictId)
            ?: throw CollabException(AppLang.t("ذخیره در دیکشنری مشارکتی تأیید نشد؛ همگام‌سازی کنید.", "Saving to the collaborative dictionary wasn't confirmed; sync."))
    }

    private fun audioDoc(a: AudioPayload, uid: String): HashMap<String, Any> = hashMapOf(
        "data" to a.base64,
        "ext" to a.ext,
        "rev" to a.rev,
        "authorId" to uid,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun unwrapOrSelf(e: Throwable): Throwable {
        val u = unwrap(e)
        return if (u is CollabException) u else e
    }

    /** قفل‌کردن یا برداشتن قفل. واژهٔ تازه‌شده را برمی‌گرداند. */
    suspend fun setLock(dictId: String, localDictId: String, wordId: String, lock: Boolean): WordEntity {
        val user = AuthRepository.currentUser() ?: throw needSignIn()
        val superAdmin = isSuperAdmin()
        val dRef = dictRef(dictId)
        val wRef = dRef.collection(WORDS).document(wordId)
        try {
            net(25_000L) {
                db().runTransaction<Boolean> { tx ->
                    val dSnap = tx.get(dRef)
                    if (!dSnap.exists()) throw CollabException(AppLang.t("این دیکشنری مشارکتی دیگر وجود ندارد.", "This collaborative dictionary no longer exists."))
                    val actor = CollabActor(user.uid, dSnap.getString("ownerId").orEmpty() == user.uid, superAdmin)
                    val wSnap = tx.get(wRef)
                    if (!wSnap.exists()) throw CollabException(AppLang.t("این واژه دیگر وجود ندارد.", "This word no longer exists."))
                    val locked = wSnap.getBoolean("locked") == true
                    val role = wSnap.getString("lockedByRole").orEmpty()
                    if (lock) {
                        if (!CollabPermissions.canLock(locked, role, actor)) {
                            throw CollabException(
                                if (locked) AppLang.t("این واژه را ادمین اصلی قفل کرده است.", "The main admin locked this word.")
                                else AppLang.t("فقط سازنده یا ادمین اصلی می‌تواند واژه را قفل کند.", "Only the owner or the main admin can lock a word.")
                            )
                        }
                        tx.update(
                            wRef,
                            hashMapOf<String, Any>(
                                "locked" to true,
                                "lockedBy" to user.uid,
                                "lockedByRole" to CollabPermissions.lockRoleFor(actor),
                                "lockedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        if (!CollabPermissions.canUnlock(role, actor)) {
                            throw CollabException(
                                if (locked) AppLang.t("قفل را ادمین اصلی گذاشته است و فقط خودش می‌تواند آن را بردارد.", "The main admin set this lock and only they can remove it.")
                                else AppLang.t("فقط سازنده یا ادمین اصلی می‌تواند قفل را بردارد.", "Only the owner or the main admin can remove a lock.")
                            )
                        }
                        tx.update(
                            wRef,
                            hashMapOf<String, Any>(
                                "locked" to false,
                                "lockedBy" to "",
                                "lockedByRole" to "",
                                "lockedAt" to FieldValue.delete()
                            )
                        )
                    }
                    true
                }.await()
            }
        } catch (e: Throwable) {
            throw unwrapOrSelf(e)
        }
        return fetchWord(dictId, wordId, localDictId) ?: throw CollabException(AppLang.t("این واژه دیگر وجود ندارد.", "This word no longer exists."))
    }

    /** حذف واژه با بررسی دسترسی. */
    suspend fun deleteWord(dictId: String, wordId: String) {
        val user = AuthRepository.currentUser() ?: throw needSignIn()
        val superAdmin = isSuperAdmin()
        val dRef = dictRef(dictId)
        val wRef = dRef.collection(WORDS).document(wordId)
        val aRef = dRef.collection(AUDIO).document(wordId)
        try {
            net(25_000L) {
                db().runTransaction<Boolean> { tx ->
                    val dSnap = tx.get(dRef)
                    if (!dSnap.exists()) throw CollabException(AppLang.t("این دیکشنری مشارکتی دیگر وجود ندارد.", "This collaborative dictionary no longer exists."))
                    val actor = CollabActor(user.uid, dSnap.getString("ownerId").orEmpty() == user.uid, superAdmin)
                    val open = dSnap.getBoolean("open") ?: true
                    val wSnap = tx.get(wRef)
                    if (wSnap.exists()) {
                        val locked = wSnap.getBoolean("locked") == true
                        val role = wSnap.getString("lockedByRole").orEmpty()
                        val author = wSnap.getString("authorId").orEmpty()
                        if (!CollabPermissions.canDeleteWord(open, locked, role, author, actor)) {
                            throw CollabException(
                                if (locked) AppLang.t("واژهٔ قفل‌شده را فقط سازنده یا ادمین اصلی می‌تواند حذف کند.", "Only the owner or the main admin can delete a locked word.")
                                else AppLang.t("شما فقط واژه‌هایی را که خودتان افزوده‌اید می‌توانید حذف کنید.", "You can only delete words you added yourself.")
                            )
                        }
                        if (wSnap.getString("audioRev").orEmpty().isNotBlank()) tx.delete(aRef)
                        tx.delete(wRef)
                    }
                    true
                }.await()
            }
        } catch (e: Throwable) {
            throw unwrapOrSelf(e)
        }
    }
}

/** صدای دیکشنری مشارکتی: دریافت از Firestore به فایل‌های محلی، و آماده‌سازی برای انتشار در گیت‌هاب. */
object CollabAudio {
    /**
     * صدای آنلاین واژه‌هایی را که فایل محلی معتبر ندارند می‌گیرد و در ذخیرهٔ صدای برنامه می‌گذارد.
     * هر صدا یک خواندن Firestore است. تعداد صداهای دریافت‌شده را برمی‌گرداند.
     */
    suspend fun pull(
        ctx: Context, repo: DictionaryRepository, remoteId: String, localDictId: String,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Int = withContext(Dispatchers.IO) {
        val need = repo.wordsOf(localDictId).filter {
            it.collabAudioRev.isNotBlank() && (it.audioPath.isBlank() || !AudioStore.exists(ctx, it.audioPath))
        }
        var ok = 0
        need.forEachIndexed { i, w ->
            withContext(Dispatchers.Main) { onProgress(i, need.size) }
            try {
                val got = CollabRemote.fetchAudio(remoteId, w.id)
                if (got != null) {
                    val tmp = AudioStore.tempFile(ctx, got.first)
                    tmp.writeBytes(got.second)
                    val name = AudioStore.adopt(ctx, tmp)
                    repo.saveWord(w.copy(audioPath = name))
                    ok++
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // این صدا دریافت نشد؛ در همگام‌سازی بعدی دوباره امتحان می‌شود
            }
        }
        withContext(Dispatchers.Main) { onProgress(need.size, need.size) }
        ok
    }

    private fun download(url: String, out: File): Boolean {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", "DabireIrani-App")
            if (conn.responseCode != 200) return false
            var total = 0L
            conn.inputStream.use { ins ->
                out.outputStream().use { os ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > AudioStore.MAX_LOCAL_BYTES) return false
                        os.write(buf, 0, n)
                    }
                }
            }
            total > 0L
        } catch (_: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    /**
     * صدای آنلاین واژه‌ها (audioUrl) را روی گوشی می‌گیرد تا خروجی/انتشار گیت‌هاب صدا را همراه داشته باشد
     * (لینک Storage با حذف دیکشنری از کار می‌افتد). تعداد صداهای دریافت‌شده را برمی‌گرداند.
     */
    suspend fun cacheForPublish(
        ctx: Context, repo: DictionaryRepository, dictId: String, onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Int = withContext(Dispatchers.IO) {
        val need = repo.wordsOf(dictId).filter {
            it.audioUrl.startsWith("https://") && (it.audioPath.isBlank() || !AudioStore.exists(ctx, it.audioPath))
        }
        var ok = 0
        need.forEachIndexed { i, w ->
            onProgress(i, need.size)
            val ext = Uri.parse(w.audioUrl).lastPathSegment?.substringAfterLast('.', "")
                ?.lowercase()?.filter { c -> c.isLetterOrDigit() }?.takeIf { e -> e.length in 2..4 } ?: "m4a"
            val tmp = AudioStore.tempFile(ctx, ext)
            if (download(w.audioUrl, tmp)) {
                val name = AudioStore.adopt(ctx, tmp)
                repo.saveWord(w.copy(audioPath = name))
                ok++
            } else {
                tmp.delete()
            }
        }
        onProgress(need.size, need.size)
        ok
    }
}
