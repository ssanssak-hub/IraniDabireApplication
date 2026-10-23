package com.example.persianfontkeyboard.library.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** هر PDF یک رکورد: نام، منبع، مسیر فایل، آخرین صفحه، تاریخ آخرین مطالعه. */
@Entity(tableName = "pdfs", indices = [Index("remoteKey")])
data class PdfEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** نام PdfSource: LOCAL / LINK / GITHUB */
    val source: String,
    val filePath: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val lastPage: Int = 0,
    val lastReadAt: Long? = null,
    val addedAt: Long,
    val remoteKey: String? = null
)

/** هایلایت مجازی؛ مستطیل‌ها به‌صورت JSON از مختصات نسبی (۰ تا ۱) ذخیره می‌شوند. */
@Entity(
    tableName = "highlights",
    foreignKeys = [
        ForeignKey(
            entity = PdfEntity::class,
            parentColumns = ["id"],
            childColumns = ["pdfId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["pdfId", "page"])]
)
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pdfId: Long,
    val page: Int,
    val rectsJson: String,
    val color: Int,
    val note: String? = null,
    val createdAt: Long
)

/** کش لیست کتاب‌های گیت‌هاب. */
@Entity(tableName = "github_books", primaryKeys = ["cacheKey", "path"])
data class GithubBookEntity(
    val cacheKey: String,
    val path: String,
    val name: String,
    val folder: String,
    val sizeBytes: Long,
    val sha: String,
    val branch: String,
    val downloadUrl: String
)

/** زمان آخرین دریافت موفق (برای انقضای یک‌ساعته؛ لیست خالی هم کش حساب می‌شود). */
@Entity(tableName = "github_cache_meta")
data class GithubCacheMetaEntity(
    @PrimaryKey val cacheKey: String,
    val fetchedAt: Long
)
