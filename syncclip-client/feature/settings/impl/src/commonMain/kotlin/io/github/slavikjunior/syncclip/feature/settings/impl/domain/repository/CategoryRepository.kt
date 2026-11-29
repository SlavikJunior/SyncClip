package io.github.slavikjunior.syncclip.feature.settings.impl.domain.repository

import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.CategoryItem
import kotlinx.coroutines.flow.Flow

/** Категории истории (US-023): чтение и управление из настроек. */
internal interface CategoryRepository {

    fun observe(): Flow<List<CategoryItem>>

    /**
     * Создаёт категорию.
     *
     * @return `null`, если имя пустое/слишком длинное или уже занято.
     */
    suspend fun create(name: String): CategoryItem?

    /** Удаляет категорию вместе со связями записей; сами записи остаются. */
    suspend fun delete(id: String)
}
