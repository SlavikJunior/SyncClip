package io.github.slavikjunior.syncclip.feature.settings.impl.data.repository

import io.github.slavikjunior.syncclip.core.database.CategoryDao
import io.github.slavikjunior.syncclip.core.database.CategoryEntity
import io.github.slavikjunior.syncclip.core.database.PresetCategories
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.CategoryItem
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.CategoryNameRules
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository.CategoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlin.uuid.Uuid

/** Цвета кастомных категорий: тот же набор, что у пресетов. */
private val CATEGORY_COLORS: List<Long> = PresetCategories.ALL.map { it.color }

private val PRESET_IDS: Set<String> = PresetCategories.ALL.map { it.id }.toSet()

internal class RoomCategoryRepository(
    private val dao: CategoryDao,
) : CategoryRepository {

    override fun observe(): Flow<List<CategoryItem>> = dao.observeAll()
        // На чистой базе миграционные INSERT'ы не выполняются — сев при чтении.
        .onStart { dao.insertIgnoringConflicts(PresetCategories.ALL) }
        .map { list ->
            list.map { it.toItem() }
        }

    override suspend fun create(name: String): CategoryItem? {
        val normalized = CategoryNameRules.normalize(name)
        if (!CategoryNameRules.isValid(normalized)) return null
        val entity = CategoryEntity(
            id = "custom-${Uuid.random()}",
            name = normalized,
            color = CATEGORY_COLORS[normalized.hashCode().mod(CATEGORY_COLORS.size)],
        )
        // `-1` — SQLite не вставил строку: имя уже занято.
        return if (dao.insert(entity) != -1L) entity.toItem() else null
    }

    override suspend fun delete(id: String) {
        dao.deleteAssignments(id)
        dao.delete(id)
    }

    private fun CategoryEntity.toItem(): CategoryItem = CategoryItem(
        id = id,
        name = name,
        color = color,
        isPreset = id in PRESET_IDS,
    )
}
