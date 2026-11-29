package io.github.slavikjunior.syncclip.feature.history.impl.data.repository

import io.github.slavikjunior.syncclip.core.database.CategoryDao
import io.github.slavikjunior.syncclip.core.database.CategoryEntity
import io.github.slavikjunior.syncclip.core.database.EventCategoryEntity
import io.github.slavikjunior.syncclip.core.database.PresetCategories
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** DAO категорий в памяти: те же контракты, без Room. */
internal class FakeCategoryDao(
    initial: List<CategoryEntity> = PresetCategories.ALL,
) : CategoryDao {

    private val categories = MutableStateFlow(initial)
    private val assignments = MutableStateFlow<Set<EventCategoryEntity>>(emptySet())

    override fun observeAll(): Flow<List<CategoryEntity>> = categories.map { list ->
        list.sortedBy { it.name.lowercase() }
    }

    override suspend fun all(): List<CategoryEntity> = categories.value

    override suspend fun insertIgnoringConflicts(categories: List<CategoryEntity>) {
        val existing = this.categories.value.map { it.id }.toSet()
        this.categories.value += categories.filterNot { it.id in existing }
    }

    override suspend fun insert(category: CategoryEntity): Long {
        if (categories.value.any { it.name.equals(category.name, ignoreCase = true) }) return -1
        categories.value = categories.value + category
        return 1
    }

    override suspend fun upsert(category: CategoryEntity) {
        categories.value = categories.value.filterNot { it.id == category.id } + category
    }

    override suspend fun delete(id: String) {
        categories.value = categories.value.filterNot { it.id == id }
    }

    override suspend fun deleteAssignments(categoryId: String) {
        assignments.value = assignments.value.filterNot { it.categoryId == categoryId }.toSet()
    }

    override suspend fun deleteAssignmentsForEvent(eventId: String) {
        assignments.value = assignments.value.filterNot { it.eventId == eventId }.toSet()
    }

    override suspend fun assign(entity: EventCategoryEntity) {
        assignments.value = assignments.value + entity
    }

    override suspend fun unassign(eventId: String, categoryId: String) {
        assignments.value = assignments.value.filterNot {
            it.eventId == eventId && it.categoryId == categoryId
        }.toSet()
    }

    override fun observeIdsFor(eventId: String): Flow<List<String>> = assignments.map { set ->
        set.filter { it.eventId == eventId }.map { it.categoryId }.sorted()
    }
}
