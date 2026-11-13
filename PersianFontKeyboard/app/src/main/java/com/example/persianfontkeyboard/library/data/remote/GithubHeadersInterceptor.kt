package com.example.persianfontkeyboard.library.data.remote

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import com.example.persianfontkeyboard.AppLang

/**
 * هدرهای لازم GitHub روی همهٔ درخواست‌ها:
 * User-Agent (الزامی)، Accept و نسخهٔ API. توکن (اگر باشد) فقط برای api.github.com.
 * هر درخواست غیر GET همین‌جا رد می‌شود تا هرگز چیزی روی مخزن نوشته نشود.
 */
class GithubHeadersInterceptor(
    private val config: LibraryGithubConfig,
    private val tokenProvider: AuthTokenProvider
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method != "GET") throw IOException(AppLang.t("فقط درخواست GET مجاز است.", "Only GET requests are allowed."))

        val builder = request.newBuilder()
            .header("User-Agent", config.userAgent)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
        if (request.url.host == "api.github.com") {
            tokenProvider.token()?.let { builder.header("Authorization", "Bearer $it") }
        }
        return chain.proceed(builder.build())
    }
}
