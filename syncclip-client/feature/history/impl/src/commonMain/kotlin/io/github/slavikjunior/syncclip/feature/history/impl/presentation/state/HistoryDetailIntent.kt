package io.github.slavikjunior.syncclip.feature.history.impl.presentation.state

internal sealed interface HistoryDetailIntent {

    data object Load : HistoryDetailIntent

    data object Delete : HistoryDetailIntent

    data object TogglePin : HistoryDetailIntent

    /**
     * US-020: копирование через gateway, а не напрямую в системный буфер.
     * Прямая вставка выглядит для наблюдателя как пользовательское
     * копирование и создаёт дубль записи в истории.
     */
    data object Copy : HistoryDetailIntent

    /** US-023: назначить/снять категорию у записи. */
    data class ToggleCategory(val categoryId: String) : HistoryDetailIntent

    data object Back : HistoryDetailIntent
}
