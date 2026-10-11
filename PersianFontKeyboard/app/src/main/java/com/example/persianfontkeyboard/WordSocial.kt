package com.example.persianfontkeyboard.dictionary

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

data class WordComment(val id: String, val text: String, val author: String, val authorId: String, val at: Long)

/** لایک/دیزلایک و نظرات روی واژه‌های عمومی (words/{id}/votes و comments). */
object WordSocial {
    private fun word(id: String) = FirebaseFirestore.getInstance().collection("words").document(id)

    /** (لایک، دیزلایک، رأی من: 1 / -1 / 0) */
    suspend fun summary(wordId: String): Triple<Long, Long, Int> {
        val votes = word(wordId).collection("votes")
        val up = Counts.of(votes.whereEqualTo("v", 1))
        val down = Counts.of(votes.whereEqualTo("v", -1))
        val uid = AuthRepository.currentUser()?.uid
        val mine = if (uid == null) 0 else (votes.document(uid).get().await().getLong("v") ?: 0L).toInt()
        return Triple(up, down, mine)
    }

    /** رأی دوباره‌زدنِ همان مقدار آن را برمی‌دارد. */
    suspend fun vote(wordId: String, v: Int, current: Int) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException("ابتدا وارد حساب شوید.")
        val doc = word(wordId).collection("votes").document(uid)
        if (current == v) doc.delete().await() else doc.set(hashMapOf<String, Any>("v" to v)).await()
    }

    suspend fun comments(wordId: String): List<WordComment> {
        val snap = word(wordId).collection("comments")
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(20).get().await()
        return snap.documents.map {
            val at = try { it.getTimestamp("createdAt")?.toDate()?.time ?: 0L } catch (e: Exception) { 0L }
            WordComment(it.id, it.getString("text") ?: "", it.getString("authorName") ?: "—", it.getString("authorId") ?: "", at)
        }
    }

    suspend fun addComment(wordId: String, text: String) {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException("ابتدا وارد حساب شوید.")
        word(wordId).collection("comments").add(
            hashMapOf<String, Any>(
                "text" to text.take(500),
                "authorId" to user.uid,
                "authorName" to AuthRepository.displayName(),
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun deleteComment(wordId: String, id: String) {
        word(wordId).collection("comments").document(id).delete().await()
    }
}
