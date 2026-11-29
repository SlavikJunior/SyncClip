package io.github.slavikjunior.syncclip.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {

    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE ASC")
    suspend fun all(): List<CategoryEntity>

    /** Идемпотентный сев предустановок: существующие категории не перезаписываются. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoringConflicts(categories: List<CategoryEntity>)

    /** US-023: `-1` — категория с таким именем уже есть. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(category: CategoryEntity): Long

    @Upsert
    suspend fun upsert(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM event_categories WHERE categoryId = :categoryId")
    suspend fun deleteAssignments(categoryId: String)

    @Query("DELETE FROM event_categories WHERE eventId = :eventId")
    suspend fun deleteAssignmentsForEvent(eventId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun assign(entity: EventCategoryEntity)

    @Query("DELETE FROM event_categories WHERE eventId = :eventId AND categoryId = :categoryId")
    suspend fun unassign(eventId: String, categoryId: String)

    @Query("SELECT categoryId FROM event_categories WHERE eventId = :eventId")
    fun observeIdsFor(eventId: String): Flow<List<String>>
}
