package com.example.persianfontkeyboard.library.domain.usecase

import com.example.persianfontkeyboard.library.domain.model.Highlight
import com.example.persianfontkeyboard.library.domain.repository.HighlightRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveHighlightsUseCase @Inject constructor(private val repo: HighlightRepository) {
    operator fun invoke(pdfId: Long): Flow<List<Highlight>> = repo.observeForPdf(pdfId)
}

class AddHighlightUseCase @Inject constructor(private val repo: HighlightRepository) {
    suspend operator fun invoke(h: Highlight): Long = repo.add(h)
}

class DeleteHighlightUseCase @Inject constructor(private val repo: HighlightRepository) {
    suspend operator fun invoke(id: Long) = repo.delete(id)
}
