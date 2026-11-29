package io.github.slavikjunior.syncclip.feature.history.impl.presentation.state

import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryCategory

internal data class HistoryDetailUiState(
    val entry: HistoryEntryUi? = null,
    val isLoading: Boolean = true,
    /** US-023: все категории для пикера. */
    val categories: List<HistoryCategory> = emptyList(),
    /** US-023: какие категории назначены записи. */
    val assignedCategoryIds: Set<String> = emptySet(),
)
