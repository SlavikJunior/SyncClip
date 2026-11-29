package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state

internal sealed interface StatisticsIntent {

    data object Load : StatisticsIntent

    data object FindDuplicates : StatisticsIntent

    /** US-030: показать все копии текста. */
    data class ExpandDuplicates(val text: String) : StatisticsIntent

    data object RequestDeleteDuplicates : StatisticsIntent

    data object ConfirmDeleteDuplicates : StatisticsIntent

    data object DismissConfirm : StatisticsIntent

    data object DismissError : StatisticsIntent
}

internal sealed interface StatisticsEffect {
    data class ShowMessage(
        val message: org.jetbrains.compose.resources.StringResource,
        val args: List<Any> = emptyList(),
    ) : StatisticsEffect
}
