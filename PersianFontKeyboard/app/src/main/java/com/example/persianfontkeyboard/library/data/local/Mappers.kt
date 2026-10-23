package com.example.persianfontkeyboard.library.data.local

import com.example.persianfontkeyboard.library.domain.model.GithubBook
import com.example.persianfontkeyboard.library.domain.model.Highlight
import com.example.persianfontkeyboard.library.domain.model.NormRect
import com.example.persianfontkeyboard.library.domain.model.PdfDocument
import com.example.persianfontkeyboard.library.domain.model.PdfSource
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

private val gson = Gson()
private val rectListType = object : TypeToken<List<NormRect>>() {}.type

fun PdfEntity.toDomain() = PdfDocument(
    id = id,
    name = name,
    source = runCatching { PdfSource.valueOf(source) }.getOrDefault(PdfSource.LOCAL),
    filePath = filePath,
    sizeBytes = sizeBytes,
    pageCount = pageCount,
    lastPage = lastPage,
    lastReadAt = lastReadAt,
    addedAt = addedAt,
    remoteKey = remoteKey
)

fun HighlightEntity.toDomain(): Highlight {
    val rects: List<NormRect> = runCatching {
        gson.fromJson<List<NormRect>>(rectsJson, rectListType)
    }.getOrNull().orEmpty()
    return Highlight(id, pdfId, page, rects, color, note, createdAt)
}

fun Highlight.toEntity() = HighlightEntity(
    id = id,
    pdfId = pdfId,
    page = page,
    rectsJson = gson.toJson(rects),
    color = color,
    note = note,
    createdAt = createdAt
)

fun GithubBookEntity.toDomain() = GithubBook(path, name, folder, sizeBytes, sha, branch, downloadUrl)

fun GithubBook.toEntity(cacheKey: String) =
    GithubBookEntity(cacheKey, path, name, folder, sizeBytes, sha, branch, downloadUrl)
