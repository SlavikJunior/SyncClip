package io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository

import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DuplicateCopy
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DuplicateGroup
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.HistoryStatistics

/** Статистика и дубликаты истории (US-029, US-030). */
internal interface HistoryInsightsRepository {

    suspend fun statistics(nowMillis: Long): HistoryStatistics

    /** Топ дубликатов по числу копий. */
    suspend fun duplicates(limit: Int = MAX_DUPLICATE_GROUPS): List<DuplicateGroup>

    /** Все копии одного текста, свежие первыми (US-030: раскрытие строки). */
    suspend fun copies(text: String): List<DuplicateCopy>

    /**
     * Оставляет по одной (самой свежей) записи на каждый текст.
     *
     * @return сколько копий удалено.
     */
    suspend fun deleteDuplicates(): Int

    companion object {
        const val MAX_DUPLICATE_GROUPS: Int = 100
    }
}
