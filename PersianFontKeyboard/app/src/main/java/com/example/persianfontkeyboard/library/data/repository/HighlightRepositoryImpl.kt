package com.example.persianfontkeyboard.library.data.repository

import com.example.persianfontkeyboard.library.data.local.HighlightDao
import com.example.persianfontkeyboard.library.data.local.toDomain
import com.example.persianfontkeyboard.library.data.local.toEntity
import com.example.persianfontkeyboard.library.domain.model.Highlight
import com.example.persianfontkeyboard.library.domain.repository.HighlightRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HighlightRepositoryImpl @Inject constructor(
    private val dao: HighlightDao
) : HighlightRepository {

    override fun observeForPdf(pdfId: Long): Flow<List<Highlight>> =
        dao.observeForPdf(pdfId).map { list -> list.map { it.toDomain() } }

    override suspend fun add(highlight: Highlight): Long = dao.insert(highlight.toEntity())

    override suspend fun updateColor(id: Long, color: Int) = dao.updateColor(id, color)

    override suspend fun delete(id: Long) = dao.deleteById(id)
}
