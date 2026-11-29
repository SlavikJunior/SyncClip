package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state

import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DuplicateCopy
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DuplicateGroup
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.HistoryStatistics
import org.jetbrains.compose.resources.StringResource

internal data class StatisticsUiState(
    val statistics: HistoryStatistics = HistoryStatistics(),
    val duplicates: List<DuplicateGroup> = emptyList(),
    /** US-030: раскрытая группа и её копии. */
    val expandedText: String? = null,
    val copies: List<DuplicateCopy> = emptyList(),
    val isLoading: Boolean = true,
    val isDeleting: Boolean = false,
    /** US-030: список дубликатов уже найден. */
    val duplicatesLoaded: Boolean = false,
    val confirmDelete: Boolean = false,
    val error: StringResource? = null,
)
