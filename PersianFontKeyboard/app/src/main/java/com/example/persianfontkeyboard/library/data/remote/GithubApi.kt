package com.example.persianfontkeyboard.library.data.remote

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** فقط درخواست‌های GET (خواندنی) — هیچ عملیات نوشتنی روی مخزن وجود ندارد. */
interface GithubApi {

    /** کل درخت فایل‌ها در یک درخواست (به‌جای یک درخواست برای هر پوشه). */
    @GET("repos/{owner}/{repo}/git/trees/{branch}")
    suspend fun getTree(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("branch") branch: String,
        @Query("recursive") recursive: Int = 1
    ): Response<GitTreeDto>

    /** فقط وقتی لازم است که نام شاخه اشتباه باشد (برای پیدا کردن default_branch). */
    @GET("repos/{owner}/{repo}")
    suspend fun getRepo(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<RepoDto>
}

data class GitTreeDto(
    val sha: String? = null,
    val truncated: Boolean = false,
    val tree: List<GitTreeItemDto> = emptyList()
)

data class GitTreeItemDto(
    val path: String = "",
    /** blob = فایل، tree = پوشه */
    val type: String = "",
    val sha: String = "",
    val size: Long? = null
)

data class RepoDto(
    @SerializedName("default_branch") val defaultBranch: String? = null
)
