package com.example.persianfontkeyboard.library.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfDao {
    @Query("SELECT * FROM pdfs ORDER BY COALESCE(lastReadAt, addedAt) DESC")
    fun observeAll(): Flow<List<PdfEntity>>

    @Query("SELECT * FROM pdfs WHERE id = :id")
    fun observe(id: Long): Flow<PdfEntity?>

    @Query("SELECT * FROM pdfs WHERE id = :id")
    suspend fun get(id: Long): PdfEntity?

    @Query("SELECT * FROM pdfs WHERE remoteKey = :key LIMIT 1")
    suspend fun findByRemoteKey(key: String): PdfEntity?

    @Insert
    suspend fun insert(entity: PdfEntity): Long

    @Query("UPDATE pdfs SET lastPage = :page, lastReadAt = :time WHERE id = :id")
    suspend fun updateLastPage(id: Long, page: Int, time: Long)

    @Query("DELETE FROM pdfs WHERE id = :id")
    suspend fun deleteById(id: Long)

    // ── همگام‌سازی با «پی‌دی‌اف‌های ذخیره‌شده» ──
    @Query("SELECT * FROM pdfs")
    suspend fun all(): List<PdfEntity>

    @Query("UPDATE pdfs SET filePath = :path, sizeBytes = :size WHERE id = :id")
    suspend fun updatePath(id: Long, path: String, size: Long)

    @Query("UPDATE pdfs SET name = :name, filePath = :path WHERE id = :id")
    suspend fun updateNameAndPath(id: Long, name: String, path: String)

    @Query("UPDATE pdfs SET sizeBytes = :size, pageCount = :pages, lastPage = :lastPage WHERE id = :id")
    suspend fun updateMeta(id: Long, size: Long, pages: Int, lastPage: Int)
}

@Dao
interface HighlightDao {
    @Query("SELECT * FROM highlights WHERE pdfId = :pdfId ORDER BY page, createdAt")
    fun observeForPdf(pdfId: Long): Flow<List<HighlightEntity>>

    @Insert
    suspend fun insert(entity: HighlightEntity): Long

    @Query("UPDATE highlights SET color = :color WHERE id = :id")
    suspend fun updateColor(id: Long, color: Int)

    @Query("DELETE FROM highlights WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
abstract class GithubCacheDao {
    @Query("SELECT * FROM github_books WHERE cacheKey = :key ORDER BY name COLLATE NOCASE")
    abstract suspend fun books(key: String): List<GithubBookEntity>

    @Query("SELECT * FROM github_cache_meta WHERE cacheKey = :key")
    abstract suspend fun meta(key: String): GithubCacheMetaEntity?

    @Query("DELETE FROM github_books WHERE cacheKey = :key")
    abstract suspend fun deleteBooks(key: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertBooks(list: List<GithubBookEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertMeta(meta: GithubCacheMetaEntity)

    /** جایگزینی اتمیک کش: یا همه ثبت می‌شود یا هیچ. */
    @Transaction
    open suspend fun replace(key: String, list: List<GithubBookEntity>, meta: GithubCacheMetaEntity) {
        deleteBooks(key)
        insertBooks(list)
        upsertMeta(meta)
    }
}
