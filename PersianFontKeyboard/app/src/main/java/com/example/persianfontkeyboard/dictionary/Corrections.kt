package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.gson.Gson
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

/** پیشنهاد اصلاح یک واژهٔ عمومی از طرف کاربر (در انتظار بازبینی ادمین). */
data class Correction(
    val id: String,
    val wordId: String,
    val term: String,
    val proposerId: String,
    val proposerName: String,
    val status: String,
    val reason: String,
    val original: WordEntity,
    val proposed: WordEntity,
    val createdAt: Long
)

/** یک نسخهٔ قبلی از واژه (پیش از اصلاح، ویرایش ادمین یا بازگردانی). */
data class HistoryEntry(
    val id: String,
    val word: WordEntity,
    val byName: String,
    val at: Long,
    val kind: String,
    val note: String,
    val changed: List<String>
) {
    val kindLabel: String
        get() = when (kind) {
            "correction" -> AppLang.t("اصلاح پذیرفته‌شده", "Correction accepted")
            "admin-edit" -> AppLang.t("ویرایش ادمین", "Admin edit")
            "revert" -> AppLang.t("بازگردانی", "Restore")
            "bulk" -> AppLang.t("ویرایش گروهی", "Bulk edit")
            else -> kind
        }
}

/**
 * پیشنهاد اصلاح + تاریخچهٔ نسخه‌ها برای واژه‌های عمومی (کالکشن words در Firestore).
 *  • کاربر فقط «پیشنهاد» می‌دهد (corrections/{id})؛ هیچ واژه‌ای بدون تأیید ادمین عوض نمی‌شود.
 *  • با هر تغییرِ ادمین، نسخهٔ قبلی در words/{id}/history ذخیره می‌شود تا اشتباه قابل برگشت باشد.
 *  • هنگام تأیید فقط فیلدهایی اعمال می‌شوند که پیشنهاددهنده عوض کرده؛ پس اگر واژه در این فاصله
 *    جای دیگری اصلاح شده باشد، آن تغییرات از بین نمی‌روند.
 */
object Corrections {
    private const val COL = "corrections"
    private const val MAX_JSON = 30_000
    private val gson = Gson()

    private fun db() = FirebaseFirestore.getInstance()
    private fun word(id: String) = db().collection("words").document(id)

    private class F(
        val label: String,
        val get: (WordEntity) -> String,
        /** فیلد(های) این بخش را از src روی target کپی می‌کند */
        val take: (WordEntity, WordEntity) -> WordEntity
    )

    private fun cognateText(w: WordEntity): String =
        CognateJson.parse(w.cognates).joinToString("؛ ") { c -> "${c.language}: ${c.form}" }

    private val FIELDS: List<F> = listOf(
        F(AppLang.t("واژه", "Word"), { it.term }, { t, s -> t.copy(term = s.term) }),
        F(AppLang.t("ترجمهٔ فارسی", "Persian translation"), { it.farsi }, { t, s -> t.copy(farsi = s.farsi) }),
        F(AppLang.t("ترجمهٔ انگلیسی", "English translation"), { it.english }, { t, s -> t.copy(english = s.english) }),
        F(AppLang.t("آوانگاری", "Transcription"), { it.phonetic }, { t, s -> t.copy(phonetic = s.phonetic) }),
        F(AppLang.t("زبان", "Language"), { LanguageCatalog.displayName(it.language) }, { t, s -> t.copy(language = s.language) }),
        F(AppLang.t("دبیره", "Script"), { it.script }, { t, s -> t.copy(script = s.script) }),
        F(AppLang.t("نوع واژه", "Word type"), { it.partOfSpeech }, { t, s -> t.copy(partOfSpeech = s.partOfSpeech) }),
        F(AppLang.t("ریشه‌شناسی", "Etymology"), { it.etymology }, { t, s -> t.copy(etymology = s.etymology) }),
        F(AppLang.t("یادداشت", "Note"), { it.notes }, { t, s -> t.copy(notes = s.notes) }),
        F(AppLang.t("مثال‌ها", "Examples"), { it.examples.joinToString("؛ ") }, { t, s -> t.copy(examples = s.examples) }),
        F(AppLang.t("مترادف‌ها", "Synonyms"), { it.synonyms.joinToString("، ") }, { t, s -> t.copy(synonyms = s.synonyms) }),
        F(AppLang.t("متضادها", "Antonyms"), { it.antonyms.joinToString("، ") }, { t, s -> t.copy(antonyms = s.antonyms) }),
        F(AppLang.t("برچسب‌ها", "Tags"), { it.tags.joinToString("، ") }, { t, s -> t.copy(tags = s.tags) }),
        F(AppLang.t("خط ایرانی", "Iranian script"), { it.iranianWriting }, { t, s -> t.copy(iranianWriting = s.iranianWriting, showIranian = s.showIranian) }),
        F(
            AppLang.t("منبع", "Source"),
            { if (it.sourceBook.isBlank()) "" else it.sourceBook + if (it.sourcePage > 0) "، ص ${it.sourcePage}" else "" },
            { t, s -> t.copy(sourceBook = s.sourceBook, sourceKey = s.sourceKey, sourcePage = s.sourcePage) }
        ),
        F(AppLang.t("هم‌ریشه‌ها", "Cognates"), { cognateText(it) }, { t, s -> t.copy(cognates = s.cognates) })
    )

    /** تفاوت دو نسخه: (نام فیلد، مقدار قبلی، مقدار تازه). */
    fun diff(a: WordEntity, b: WordEntity): List<Triple<String, String, String>> =
        FIELDS.mapNotNull { f ->
            val x = f.get(a).trim()
            val y = f.get(b).trim()
            if (x != y) Triple(f.label, x, y) else null
        }

    /** فقط فیلدهایی را که بین original و proposed فرق دارند روی نسخهٔ فعلی current اعمال می‌کند. */
    fun applyChanges(current: WordEntity, original: WordEntity, proposed: WordEntity): WordEntity {
        var out = current
        for (f in FIELDS) if (f.get(original).trim() != f.get(proposed).trim()) out = f.take(out, proposed)
        return out.copy(updatedAt = System.currentTimeMillis()).reindexed()
    }

    fun formatTime(ms: Long): String = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(ms))

    private fun encode(w: WordEntity): String = gson.toJson(w)

    private fun decode(json: String): WordEntity? =
        runCatching { gson.fromJson(json, WordEntity::class.java)?.reindexed() }.getOrNull()

    private fun uid(): String =
        AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))

    // ───────────────────────── کاربر ─────────────────────────

    suspend fun submit(wordDocId: String, original: WordEntity, proposed: WordEntity, note: String) {
        val uid = uid()
        val changed = diff(original, proposed).map { it.first }
        if (changed.isEmpty()) throw IllegalStateException(AppLang.t("تغییری نسبت به نسخهٔ فعلی نداده‌اید.", "You haven't changed anything compared with the current version."))
        val o = encode(original)
        val p = encode(proposed)
        if (o.length > MAX_JSON || p.length > MAX_JSON) throw IllegalStateException(AppLang.t("حجم واژه برای پیشنهاد بیش از حد است.", "The word is too large for a suggestion."))
        db().collection(COL).add(
            hashMapOf<String, Any>(
                "wordId" to wordDocId,
                "term" to original.term,
                "proposerId" to uid,
                "proposerName" to AuthRepository.displayName(),
                "status" to "pending",
                "reason" to note.trim().take(300),
                "rejectReason" to "",
                "changed" to changed,
                "originalJson" to o,
                "proposedJson" to p,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    // ───────────────────────── ادمین ─────────────────────────

    private fun correctionOf(d: DocumentSnapshot): Correction? {
        val o = decode(d.getString("originalJson").orEmpty()) ?: return null
        val p = decode(d.getString("proposedJson").orEmpty()) ?: return null
        val at = try { d.getTimestamp("createdAt")?.toDate()?.time ?: 0L } catch (e: Exception) { 0L }
        return Correction(
            id = d.id,
            wordId = d.getString("wordId").orEmpty(),
            term = d.getString("term").orEmpty(),
            proposerId = d.getString("proposerId").orEmpty(),
            proposerName = d.getString("proposerName").orEmpty().ifBlank { "—" },
            status = d.getString("status") ?: "pending",
            reason = d.getString("reason").orEmpty(),
            original = o,
            proposed = p,
            createdAt = at
        )
    }

    suspend fun pending(limit: Long = 50): List<Correction> {
        val snap = db().collection(COL).whereEqualTo("status", "pending").limit(limit).get().await()
        return snap.documents.mapNotNull { correctionOf(it) }.sortedBy { it.createdAt }
    }

    /** نسخهٔ فعلی را در تاریخچه می‌گذارد، پیشنهاد را روی آن اعمال می‌کند و به پیشنهاددهنده خبر می‌دهد. */
    suspend fun approve(c: Correction) {
        val admin = uid()
        val current = DictionaryRemote.fetchById(c.wordId)
            ?: throw IllegalStateException(AppLang.t("واژهٔ اصلی دیگر وجود ندارد.", "The original word no longer exists."))
        val changed = diff(c.original, c.proposed).map { it.first }
        writeHistory(c.wordId, current, "correction", AppLang.t("پیشنهاد ${c.proposerName}: ${c.reason}", "Suggestion by ${c.proposerName}: ${c.reason}"), changed, c.id)
        DictionaryRemote.updateWord(c.wordId, applyChanges(current, c.original, c.proposed))
        db().collection(COL).document(c.id).update(
            mapOf<String, Any>("status" to "approved", "reviewedBy" to admin, "reviewedAt" to FieldValue.serverTimestamp())
        ).await()
        if (c.proposerId.isNotBlank() && c.proposerId != admin) {
            runCatching {
                NotificationRepository.create(
                    c.proposerId, NotificationRepository.TYPE_WORD_REVIEW,
                    AppLang.t("اصلاح شما پذیرفته شد", "Your correction was accepted"), AppLang.t("اصلاح پیشنهادی شما برای «${c.term}» اعمال شد. سپاس!", "Your suggested correction for “${c.term}” was applied. Thank you!"), c.wordId
                )
                Leaderboard.bump(c.proposerId, c.proposerName)
            }
        }
    }

    suspend fun reject(c: Correction, reason: String) {
        val admin = uid()
        db().collection(COL).document(c.id).update(
            mapOf<String, Any>(
                "status" to "rejected", "rejectReason" to reason,
                "reviewedBy" to admin, "reviewedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        if (c.proposerId.isNotBlank() && c.proposerId != admin) {
            runCatching {
                NotificationRepository.create(
                    c.proposerId, NotificationRepository.TYPE_WORD_REVIEW,
                    AppLang.t("اصلاح شما اعمال نشد", "Your correction wasn't applied"),
                    AppLang.t("پیشنهاد اصلاح «${c.term}» پذیرفته نشد.", "The correction suggestion for “${c.term}” wasn't accepted.") + if (reason.isNotBlank()) AppLang.t(" دلیل: $reason", " Reason: $reason") else "",
                    ""
                )
            }
        }
    }

    // ───────────────────────── تاریخچه ─────────────────────────

    suspend fun writeHistory(
        wordDocId: String,
        snapshot: WordEntity,
        kind: String,
        note: String,
        changed: List<String> = emptyList(),
        correctionId: String = ""
    ) {
        val uid = uid()
        word(wordDocId).collection("history").add(
            hashMapOf<String, Any>(
                "snapshotJson" to encode(snapshot),
                "by" to uid,
                "byName" to AuthRepository.displayName(),
                "kind" to kind,
                "note" to note.take(300),
                "changed" to changed,
                "correctionId" to correctionId,
                "at" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun history(wordDocId: String, limit: Long = 30): List<HistoryEntry> {
        val snap = word(wordDocId).collection("history")
            .orderBy("at", Query.Direction.DESCENDING).limit(limit).get().await()
        return snap.documents.mapNotNull { d ->
            val w = decode(d.getString("snapshotJson").orEmpty()) ?: return@mapNotNull null
            val at = try { d.getTimestamp("at")?.toDate()?.time ?: 0L } catch (e: Exception) { 0L }
            HistoryEntry(
                id = d.id,
                word = w,
                byName = d.getString("byName").orEmpty().ifBlank { "—" },
                at = at,
                kind = d.getString("kind").orEmpty(),
                note = d.getString("note").orEmpty(),
                changed = (d.get("changed") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
            )
        }
    }

    /** بازگرداندن واژه به یک نسخهٔ قدیمی (خودِ این کار هم در تاریخچه ثبت می‌شود). */
    suspend fun revert(wordDocId: String, entry: HistoryEntry) {
        val current = DictionaryRemote.fetchById(wordDocId)
            ?: throw IllegalStateException(AppLang.t("واژه دیگر وجود ندارد.", "The word no longer exists."))
        val changed = diff(current, entry.word).map { it.first }
        writeHistory(wordDocId, current, "revert", AppLang.t("بازگردانی به نسخهٔ ${formatTime(entry.at)}", "Restore to the version of ${formatTime(entry.at)}"), changed)
        DictionaryRemote.updateWord(wordDocId, entry.word.copy(id = current.id, updatedAt = System.currentTimeMillis()).reindexed())
    }
}
