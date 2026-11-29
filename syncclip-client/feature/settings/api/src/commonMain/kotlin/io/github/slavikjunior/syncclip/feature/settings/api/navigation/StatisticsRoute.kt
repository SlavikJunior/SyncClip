package io.github.slavikjunior.syncclip.feature.settings.api.navigation

import io.github.slavikjunior.syncclip.shared.model.NavKey
import kotlinx.serialization.Serializable

/**
 * Статистика использования и поиск дубликатов (US-029, US-030).
 *
 * [openDuplicates] — экран сразу прокручивает к секции дубликатов: кнопка
 * «Найти дубликаты» в настройках ведёт сюда же, отдельного маршрута нет.
 */
@Serializable
public data class StatisticsRoute(val openDuplicates: Boolean = false) : NavKey
