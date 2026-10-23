package com.example.persianfontkeyboard.library.di

import android.content.Context
import androidx.room.Room
import com.example.persianfontkeyboard.BuildConfig
import com.example.persianfontkeyboard.library.data.download.AndroidPdfDownloader
import com.example.persianfontkeyboard.library.data.local.GithubCacheDao
import com.example.persianfontkeyboard.library.data.local.HighlightDao
import com.example.persianfontkeyboard.library.data.local.LibraryDatabase
import com.example.persianfontkeyboard.library.data.local.PdfDao
import com.example.persianfontkeyboard.library.data.remote.AuthTokenProvider
import com.example.persianfontkeyboard.library.data.remote.GithubApi
import com.example.persianfontkeyboard.library.data.remote.GithubHeadersInterceptor
import com.example.persianfontkeyboard.library.data.remote.LibraryGithubConfig
import com.example.persianfontkeyboard.library.data.remote.SecureTokenStore
import com.example.persianfontkeyboard.library.data.repository.GithubBooksRepositoryImpl
import com.example.persianfontkeyboard.library.data.repository.HighlightRepositoryImpl
import com.example.persianfontkeyboard.library.data.repository.PdfRepositoryImpl
import com.example.persianfontkeyboard.library.domain.repository.GithubBooksRepository
import com.example.persianfontkeyboard.library.domain.repository.HighlightRepository
import com.example.persianfontkeyboard.library.domain.repository.PdfDownloader
import com.example.persianfontkeyboard.library.domain.repository.PdfRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** scope هم‌عمر با برنامه (برای کارهایی که نباید با بسته شدن صفحه لغو شوند). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object LibraryProvidesModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideAppScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // ── دیتابیس ──
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): LibraryDatabase =
        Room.databaseBuilder(context, LibraryDatabase::class.java, "pdf_library.db").build()

    @Provides fun providePdfDao(db: LibraryDatabase): PdfDao = db.pdfDao()
    @Provides fun provideHighlightDao(db: LibraryDatabase): HighlightDao = db.highlightDao()
    @Provides fun provideGithubCacheDao(db: LibraryDatabase): GithubCacheDao = db.githubCacheDao()

    // ── شبکه ──
    /** برای تغییر مخزن/مسیر/شاخه فقط همین تابع را عوض کنید. */
    @Provides
    @Singleton
    fun provideGithubConfig(): LibraryGithubConfig = LibraryGithubConfig(
        userAgent = "DabireIrani-Android/${BuildConfig.VERSION_NAME}"
    )

    @Provides
    @Singleton
    fun provideOkHttp(config: LibraryGithubConfig, tokenProvider: AuthTokenProvider): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(GithubHeadersInterceptor(config, tokenProvider))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

    @Provides
    @Singleton
    fun provideGithubApi(client: OkHttpClient): GithubApi =
        Retrofit.Builder()
            .baseUrl("https://api.github.com/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GithubApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class LibraryBindsModule {
    @Binds abstract fun bindPdfRepository(impl: PdfRepositoryImpl): PdfRepository
    @Binds abstract fun bindHighlightRepository(impl: HighlightRepositoryImpl): HighlightRepository
    @Binds abstract fun bindGithubRepository(impl: GithubBooksRepositoryImpl): GithubBooksRepository
    @Binds abstract fun bindDownloader(impl: AndroidPdfDownloader): PdfDownloader
    @Binds abstract fun bindTokenProvider(impl: SecureTokenStore): AuthTokenProvider
}
