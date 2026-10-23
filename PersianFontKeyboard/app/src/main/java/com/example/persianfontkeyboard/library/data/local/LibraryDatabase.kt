package com.example.persianfontkeyboard.library.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * دیتابیس جداگانهٔ کتابخانهٔ PDF (جدا از دیتابیس فرهنگ واژگان تا
 * مهاجرت‌ها و نسخه‌های آن‌ها به هم گره نخورد).
 */
@Database(
    entities = [PdfEntity::class, HighlightEntity::class, GithubBookEntity::class, GithubCacheMetaEntity::class],
    version = 1,
    exportSchema = false
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun pdfDao(): PdfDao
    abstract fun highlightDao(): HighlightDao
    abstract fun githubCacheDao(): GithubCacheDao
}
