package io.github.slavikjunior.syncclip.feature.history.impl.domain.model

/**
 * Категория истории (US-023).
 *
 * [color] — ARGB без зависимости от Compose: палитра остаётся в UI-слое.
 */
internal data class HistoryCategory(
    val id: String,
    val name: String,
    val color: Long,
)
