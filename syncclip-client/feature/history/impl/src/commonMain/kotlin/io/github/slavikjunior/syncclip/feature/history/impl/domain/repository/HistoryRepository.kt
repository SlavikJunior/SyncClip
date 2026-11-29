package io.github.slavikjunior.syncclip.feature.history.impl.domain.repository

import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryCategory
import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryEntry
import kotlinx.coroutines.flow.Flow

internal interface HistoryRepository {
    /** US-023: [categoryId] != null — только записи этой категории. */
    fun observePage(
        query: String,
        categoryId: String? = null,
        limit: Int,
        offset: Int,
    ): Flow<List<HistoryEntry>>
    suspend fun count(query: String): Int

    /** US-023: размер выборки внутри категории. */
    suspend fun countInCategory(categoryId: String): Int

    suspend fun findById(id: String): HistoryEntry?

    /** US-023: категории, включая предустановленные. */
    fun observeCategories(): Flow<List<HistoryCategory>>

    /** US-023: id категорий конкретной записи. */
    fun observeCategoryIds(eventId: String): Flow<List<String>>

    suspend fun setCategory(eventId: String, categoryId: String, assigned: Boolean)

    /**
     * Первая страница без поискового запроса из памяти — для мгновенной
     * отрисовки до первого ответа Room. `null`, если снимка нет.
     */
    suspend fun cachedFirstPage(limit: Int): List<HistoryEntry>?

    /** Удаление только локальное: сервер не получает tombstones. */
    suspend fun delete(id: String)
    suspend fun restore(entry: HistoryEntry)
    suspend fun setPinned(id: String, pinned: Boolean)

    /** US-017: избранное. */
    suspend fun setFavorite(id: String, favorite: Boolean)

    /** Вытеснение только непривязанных записей, по LRU и TTL. */
    suspend fun evictExpired(cutoffMillis: Long, maxCount: Int): Int

    /**
     * US-021: удаление чувствительных записей с истёкшим сроком.
     *
     * @return сколько записей удалено.
     */
    suspend fun clearExpiredSensitive(nowMillis: Long): Int
}
