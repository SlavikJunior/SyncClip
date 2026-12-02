package io.github.slavikjunior.syncclip.feature.history.impl.data.repository

import io.github.slavikjunior.syncclip.core.database.CategoryDao
import io.github.slavikjunior.syncclip.core.database.CategoryEntity
import io.github.slavikjunior.syncclip.core.database.ClipboardEventDao
import io.github.slavikjunior.syncclip.core.database.EventCategoryEntity
import io.github.slavikjunior.syncclip.core.database.PresetCategories
import io.github.slavikjunior.syncclip.core.database.escapeLikePattern
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.feature.history.impl.data.cache.HistoryPageCache
import io.github.slavikjunior.syncclip.feature.history.impl.data.mapper.toDomain
import io.github.slavikjunior.syncclip.feature.history.impl.data.mapper.toEntity
import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryCategory
import io.github.slavikjunior.syncclip.feature.history.impl.domain.model.HistoryEntry
import io.github.slavikjunior.syncclip.feature.history.impl.domain.repository.HistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart

internal class RoomHistoryRepository(
    private val dao: ClipboardEventDao,
    private val categories: CategoryDao,
    private val pageCache: HistoryPageCache,
) : HistoryRepository {

    override fun observePage(
        query: String,
        categoryId: String?,
        limit: Int,
        offset: Int,
    ): Flow<List<HistoryEntry>> {
        val source = if (categoryId == null) {
            dao.observeSearchPage(escapeLikePattern(query), limit, offset)
        } else {
            dao.observeCategoryPage(categoryId, limit, offset)
        }
        return source
            .map { entities -> entities.map { it.toDomain() } }
            .onEach { page ->
                AppLog.d(
                    "HistoryRepo",
                    "page",
                    "rows" to page.size,
                    "query" to AppLog.length(query),
                    "category" to categoryId,
                    "limit" to limit,
                    "offset" to offset,
                )
                if (query.isEmpty() && categoryId == null && offset == 0) {
                    pageCache.putFirstPage(limit, page)
                }
            }
    }

    override suspend fun cachedFirstPage(limit: Int): List<HistoryEntry>? = pageCache.firstPage(limit)

    override suspend fun count(query: String): Int = dao.count(escapeLikePattern(query))

    override suspend fun countInCategory(categoryId: String): Int = dao.countInCategory(categoryId)

    override suspend fun findById(id: String): HistoryEntry? = dao.findById(id)?.toDomain()

    override fun observeCategories(): Flow<List<HistoryCategory>> =
        categories.observeAll()
            // Сев идемпотентен: на чистой базе Room не выполняет миграционные
            // INSERT'ы, поэтому пресеты добавляются при первом чтении.
            .onStart { categories.insertIgnoringConflicts(PresetCategories.ALL) }
            .map { list -> list.map { it.toDomain() } }

    override fun observeCategoryIds(eventId: String): Flow<List<String>> =
        categories.observeIdsFor(eventId)

    override suspend fun setCategory(eventId: String, categoryId: String, assigned: Boolean) {
        AppLog.d("HistoryRepo", "setCategory", "entry" to eventId, "category" to categoryId, "assigned" to assigned)
        if (assigned) {
            categories.assign(EventCategoryEntity(eventId = eventId, categoryId = categoryId))
        } else {
            categories.unassign(eventId, categoryId)
        }
        pageCache.invalidate()
    }

    override suspend fun delete(id: String) {
        AppLog.i("HistoryRepo", "delete", "entry" to id)
        dao.deleteWithAssignments(listOf(id))
        pageCache.invalidate()
    }

    override suspend fun restore(entry: HistoryEntry) {
        AppLog.i("HistoryRepo", "restore", "entry" to entry.id)
        dao.upsert(entry.toEntity())
        pageCache.invalidate()
    }

    override suspend fun setPinned(id: String, pinned: Boolean) {
        AppLog.d("HistoryRepo", "setPinned", "entry" to id, "pinned" to pinned)
        dao.setPinned(id, pinned)
        pageCache.invalidate()
    }

    override suspend fun setFavorite(id: String, favorite: Boolean) {
        AppLog.d("HistoryRepo", "setFavorite", "entry" to id, "favorite" to favorite)
        dao.setFavorite(id, favorite)
        pageCache.invalidate()
    }

    override suspend fun clearExpiredSensitive(nowMillis: Long): Int {
        val ids = dao.expiredSensitiveIds(nowMillis)
        if (ids.isEmpty()) return 0
        AppLog.i("HistoryRepo", "clearExpiredSensitive", "count" to ids.size)
        // Записи и связи категорий удаляются одной транзакцией.
        dao.deleteWithAssignments(ids)
        pageCache.invalidate()
        return ids.size
    }

    override suspend fun evictExpired(cutoffMillis: Long, maxCount: Int): Int {
        val ids = dao.expiredUnpinnedIds(cutoffMillis).toMutableSet()
        val total = dao.count("")
        if (total > maxCount) {
            // LRU-вытеснение только непривязанных записей; число кандидатов
            // ограничено сверху, чтобы не читать всю историю в память.
            ids += dao.oldestUnpinnedIds((total - maxCount).coerceAtMost(EVICTION_BATCH))
        }
        if (ids.isEmpty()) return 0
        AppLog.i("HistoryRepo", "evictExpired", "count" to ids.size, "maxCount" to maxCount)
        dao.deleteWithAssignments(ids.toList())
        pageCache.invalidate()
        return ids.size
    }

    private companion object {
        const val EVICTION_BATCH = 200
    }
}